package rsat.mem.module.store

import scala.math.pow

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.ctrl.CoreKey
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}
import rsat.ctrl.decode.MemDecode
import rsat.mem.bundle.store.TensorStoreBundle
import rsat.mem.module.SinglePortSyncReadRAM
import rsat.ctrl.ISAConstants._

/** TensorStore.
 *
 * Store 1D and 2D tensors from out-scratchpad (SRAM) to main memory (DRAM).
 */
class TensorStoreNarrow(
  vectorSize: Int,
  tensorElemBits: Int,
  memDepth: Int,
  writeDelay: Int,
  readIdxDelay: Int,
  rmeDataDeleay: Int,
  isFPGA: Boolean = false,
  debug: Boolean = false
  )(implicit p: Parameters)extends Module {

  val mp = p(CoreKey).memParams
  val memAddrBits = log2Ceil(memDepth)
  val tensorSizeBits = (vectorSize*tensorElemBits)
  val tsSizeRatio = tensorSizeBits / mp.dataBits
  val io = IO(new TensorStoreBundle(mp, vectorSize, memAddrBits, tensorElemBits))

  val numMemBlock = tsSizeRatio
  require(numMemBlock > 0, s"-F- TensorStore doesnt support pulse width" +
    s"wider than tensor width. Needed for stride support vectorSize=${vectorSize}")

  // Store write is delayed by writeDelay
  // postpone start by the same number of cycles
  // expects instr and baddr are valid from start till done
  val dec = io.inst.asTypeOf(new MemDecode)

  val is_store = !dec.is_init
  val localStart = ShiftRegister(io.start & is_store, writeDelay, resetData = false.B, en = true.B)
  val initStart = ShiftRegister(io.start & dec.is_init, writeDelay, resetData = false.B, en = true.B)

  val waddr_cur = Reg(chiselTypeOf(io.rme_wr.cmd.bits.addr))
  val waddr_nxt = Reg(chiselTypeOf(io.rme_wr.cmd.bits.addr))
  val xcnt = Reg(chiselTypeOf(io.rme_wr.cmd.bits.len))
  val xlen = Reg(chiselTypeOf(io.rme_wr.cmd.bits.len))
  val xrem = Reg(chiselTypeOf(dec.xsize))
  val xsize = (dec.xsize << log2Ceil(numMemBlock))
  val xmax = (1 << mp.lenBits).U
  val xmax_bytes = ((1 << mp.lenBits) * mp.dataBits / 8).U
  val ycnt = Reg(chiselTypeOf(dec.ysize))
  val ysize = dec.ysize
  val tag = Reg(UInt(8.W))
  val set = Reg(UInt(8.W))

  val xfer_bytes = Reg(chiselTypeOf(io.rme_wr.cmd.bits.addr))
  val xstride_bytes = dec.xstride << log2Ceil(vectorSize)
  val maskOffset = VecInit(Seq.fill(M_DRAM_OFFSET_BITS)(true.B)).asUInt

  val elemBytes = tensorSizeBits / 8

  val pulse_bytes_bits = log2Ceil(mp.dataBits >> 3)

  val xfer_init_addr = io.baddr | (maskOffset & (dec.dram_offset << log2Ceil(elemBytes)))
  val xfer_split_addr = waddr_cur + xfer_bytes
  val xfer_stride_addr = waddr_nxt + xstride_bytes

  val xfer_init_bytes   = xmax_bytes - xfer_init_addr % xmax_bytes
  val xfer_init_pulses  = xfer_init_bytes >> pulse_bytes_bits
  val xfer_split_bytes  = xmax_bytes - xfer_split_addr % xmax_bytes
  val xfer_split_pulses = xfer_split_bytes >> pulse_bytes_bits
  val xfer_stride_bytes = xmax_bytes - xfer_stride_addr % xmax_bytes
  val xfer_stride_pulses= xfer_stride_bytes >> pulse_bytes_bits

  val sIdle :: sWriteCmd :: sWriteData :: sReadMem :: sWriteAck :: sInit :: Nil = Enum(5)
  val state = RegInit(sIdle)

  // control
  switch(state) {
    is(sIdle) {
      xfer_bytes := xfer_init_bytes
      when (localStart) {
        state := sWriteCmd
        when (xsize < xfer_init_pulses) {
          assert(xsize > 0.U)
          xlen := xsize - 1.U
          xrem := 0.U
        }.otherwise {
          xlen := xfer_init_pulses - 1.U
          assert(xsize >= xfer_init_pulses)
          xrem := xsize - xfer_init_pulses
        }
      }.elsewhen(initStart){
        state := sInit
      }
    }
    is(sWriteCmd) {
      when(io.rme_wr.cmd.ready) {
        state := sWriteData
      }
    }
    is(sWriteData) {
      when(io.rme_wr.data.ready) {
        when(xcnt === xlen) {
          state := sWriteAck
        }.elsewhen(tag === (numMemBlock - 1).U) {
          state := sReadMem
        }
      }
    }
    is(sReadMem) {
      state := sWriteData
    }
    is(sWriteAck) {
      when(io.rme_wr.ack) {
        when(xrem === 0.U) {
          when(ycnt === ysize - 1.U) {
            state := sIdle
          }.otherwise { // stride
            state := sWriteCmd
            xfer_bytes := xfer_stride_bytes
            when(xsize < xfer_stride_pulses) {
              assert(xsize > 0.U)
              xlen := xsize - 1.U
              xrem := 0.U
            }.otherwise {
              xlen := xfer_stride_pulses - 1.U
              assert(xsize >= xfer_stride_pulses)
              xrem := xsize - xfer_stride_pulses
            }
          }
        } // split
        .elsewhen(xrem < xfer_split_pulses) {
          state := sWriteCmd
          xfer_bytes := xfer_split_bytes
          assert(xrem > 0.U)
          xlen := xrem - 1.U
          xrem := 0.U
        }
        .otherwise {
          state := sWriteCmd
          xfer_bytes := xfer_split_bytes
          xlen := xfer_split_pulses - 1.U
          assert(xrem >= xfer_split_pulses)
          xrem := xrem - xfer_split_pulses
        }
      }
    }
    is(sInit) {
      when(initDone) {
        state := sIdle
      }
    }
  }

  //-------------------------
  //--- write-to-sram  ---
  //-------------------------

  val addrGen = Module(new StoreInitAddrNarrow(tsSizeRatio, debug))
  addrGen.io.start := state === sInit
  addrGen.io.xsize := dec.xsize
  addrGen.io.ysize := dec.ysize
  addrGen.io.sramOffset := dec.sram_offset

  val init_write = addrGen.io.wrValide
  val init_addr = addrGen.io.wrIdx
  val initDone = addrGen.io.done  


  // write-to-sram
  // val tensorFile = Module(new SinglePortSyncReadRAM(mp.dataBits, tensorSizeBits, memDepth, true, readIdxDelay, isFPGA))
  val tensorFile = Seq.fill(tsSizeRatio) { Module(
     new SinglePortSyncReadRAM(mp.dataBits, mp.dataBits, memDepth, false, readIdxDelay, isFPGA))
   }

  val wdata_t = Wire(Vec(numMemBlock, UInt(mp.dataBits.W)))
  val no_mask = Wire(Vec(numMemBlock, Bool()))

  wdata_t := DontCare
  no_mask.foreach { m =>
    m := true.B
  }

  //-------------------------------
  //--- Write address vector ------
  //-------------------------------
  // split data to build pipe tree
  val splitFactorL0 = pow(2,log2Ceil(tsSizeRatio) / 2).toInt
  val splitFactorL1 = pow(2,log2Ceil(tsSizeRatio) - log2Ceil(tsSizeRatio) / 2).toInt
  require(splitFactorL0 * splitFactorL1 == tsSizeRatio)
  // tensor load instruction writes a RME data block or a whole tensor
  val waddrTensInstrTmp = Mux(init_write, init_addr, 0.U)
  val waddrTensInstrPipe = VecInit((for (j <- 0 until splitFactorL1) yield {
    ShiftRegister(waddrTensInstrTmp, if (writeDelay > 0) 1 else 0)
  }).flatMap(elem => for (k <- 0 until splitFactorL0) yield {
    elem
  }).flatMap(elem => for (k <- 0 until 1) yield {
    ShiftRegister(elem, if (writeDelay < 2) 0 else writeDelay - 1)
  }))
  //ShiftRegister(elem, if (writeDelay < 2) 0 else writeDelay - 1)))

  require(waddrTensInstrPipe.size == tsSizeRatio)


  val waddrDirect = (VecInit((for (grIdx <- 0 until 1) yield {
    io.tensor.wr.bits.idx
  }).flatMap(elem => for (k <- 0 until 1) yield {elem}))).asTypeOf(
    Vec(tsSizeRatio, io.tensor.wr.bits.idx.cloneType)
  )

  val waddr = Wire(Vec(tsSizeRatio, waddrTensInstrTmp.cloneType))
  for (j <- 0 until tsSizeRatio) {
    waddr(j) := Mux(
      ShiftRegister(state === sInit, writeDelay, resetData = true.B, en = true.B),
      waddrTensInstrPipe(j),
      waddrDirect(j))
  }


  //-------------------------------
  //--- Write enable vector -------
  //-------------------------------

  // get en sygnal and duplicate
  val wenTensInstr = VecInit((for (j <- 0 until tsSizeRatio) yield {
    Mux(init_write, true.B, false.B)
  }))

  // val wenDirect = io.tensor.wr.valid.flatMap(elem => for (k <- 0 until tsSizeRatio) yield {elem})
  val wenDirect = io.tensor.wr.valid

  val wen = Wire(Vec(tsSizeRatio, Bool()))
  for (j <- 0 until tsSizeRatio) {
    val statePipe = ShiftRegister(state === sInit, writeDelay)
    wen(j) := Mux(statePipe, 
      ShiftRegister(wenTensInstr(j), writeDelay),
      wenDirect)
  }

  //-------------------------------
  //--- Write data vector ---------
  //-------------------------------
  val wdataDirect = io.tensor.wr.bits.data.asUInt.asTypeOf(wdata_t)

  val wdataTensInstr = Wire(Vec(tsSizeRatio, UInt((mp.dataBits).W)))
  for (j <- 0 until tsSizeRatio) {
    // pipe 1 stage paddingControl per group
    val zeroValue = Mux(RegNext(dec.is_init, init = false.B), Fill(mp.dataBits/tensorElemBits,
      (BigInt(1) << (tensorElemBits-1)).asUInt(tensorElemBits.W)), 0.U)

    wdataTensInstr(j) := Mux(
      ShiftRegister(init_write, writeDelay, resetData = false.B, en = true.B),
      ShiftRegister(zeroValue, writeDelay),
      0.U)
  }

  val wdata = Wire(Vec(tsSizeRatio, UInt((mp.dataBits).W)))
  for (j <- 0 until tsSizeRatio) {
    wdata(j) := Mux(
      ShiftRegister(state === sInit, writeDelay, resetData = true.B, en = true.B),
      wdataTensInstr(j),
      wdataDirect(j))
  }

  for (j <- 0 until tsSizeRatio) {
    tensorFile(j).writeEnable := wen(j)
    tensorFile(j).writeData := wdata(j)
  }


  // val writeAddr = ShiftRegister(io.tensor.wr.bits.idx, writeDelay, en = true.B)
  // tensorFile.writeEnable := Mux(ShiftRegister(io.tensor.wr.valid, writeDelay, en = true.B), no_mask.asTypeOf(UInt(numMemBlock.W)), 0.U)
  // tensorFile.writeData := ShiftRegister(inWrData.asUInt, writeDelay, en = true.B)


  //-------------------------------
  //------ read from sram ---------
  //-------------------------------

  // to DRAM
  val stride = state === sWriteAck &
    io.rme_wr.ack &
    xcnt === xlen + 1.U &
    xrem === 0.U &
    ycnt =/= ysize - 1.U

  when(state === sIdle) {
    ycnt := 0.U
  }.elsewhen(stride) {
    ycnt := ycnt + 1.U
  }

  when((state === sWriteCmd) || (tag === (numMemBlock - 1).U)) {
    tag := 0.U
  }.elsewhen(io.rme_wr.data.fire()) {
    tag := tag + 1.U
  }

  when(
    state === sWriteCmd || ((state =/= sReadMem) && (set === (1 - 1).U) && (tag === (numMemBlock - 1).U))) {
    set := 0.U
  }.elsewhen(io.rme_wr.data.fire() && (tag === (numMemBlock - 1).U)) {
    set := set + 1.U
  }

  val raddr_cur = Reg(UInt(memAddrBits.W))
  val raddr_nxt = Reg(UInt(memAddrBits.W))
  when(state === sIdle) {
    raddr_cur := dec.sram_offset
    raddr_nxt := dec.sram_offset
  }.elsewhen(io.rme_wr.data.fire() && (tag === (numMemBlock - 1).U)) {
    raddr_cur := raddr_cur + 1.U
  }.elsewhen(stride) {
    raddr_cur := raddr_nxt + dec.xsize
    raddr_nxt := raddr_nxt + dec.xsize
  }

  val mdata = VecInit(for (i <- 0 until tsSizeRatio) yield {
        tensorFile(i).readData
      }).asTypeOf(chiselTypeOf(wdata_t)) //tensorFile.readData.asTypeOf(chiselTypeOf(wdata_t))

  // write-to-dram
  when(state === sIdle) {
    waddr_cur := xfer_init_addr
    waddr_nxt := xfer_init_addr
  }.elsewhen(state === sWriteAck && io.rme_wr.ack && xrem =/= 0.U) {
    waddr_cur := xfer_split_addr
  }.elsewhen(stride) {
    waddr_cur := xfer_stride_addr
    waddr_nxt := xfer_stride_addr
  }

  io.rme_wr.cmd.valid := state === sWriteCmd
  io.rme_wr.cmd.bits.addr := waddr_cur
  io.rme_wr.cmd.bits.len := xlen
  io.rme_wr.cmd.bits.tag := dec.sram_offset

  io.rme_wr.data.valid := state === sWriteData
  io.rme_wr.data.bits.data := mdata(tag)
  io.rme_wr.data.bits.strb := Fill(io.rme_wr.data.bits.strb.getWidth, true.B)

  when(state === sWriteCmd) {
    xcnt := 0.U
  }.elsewhen(io.rme_wr.data.fire()) {
    xcnt := xcnt + 1.U
  }

  // to compute
  val rvalid = ShiftRegister(io.tensor.rd.idx.valid, readIdxDelay + 1, resetData = false.B, en = true.B)
  io.tensor.rd.data.valid := rvalid

  for (i <- 0 until tsSizeRatio){
    tensorFile(i).address := Mux(io.tensor.rd.idx.valid & !wen(i), io.tensor.rd.idx.bits, waddr(i))
    tensorFile(i).enable := io.tensor.rd.idx.valid | wen(i)
  }

  val memsInGroup = tsSizeRatio
  io.tensor.rd.data.bits :=VecInit(for (i <- 0 until tsSizeRatio) yield {
        tensorFile(i).readData
      }).asTypeOf(io.tensor.rd.data.bits)


  // tensorFile.enable := (state === sWriteCmd) | (state === sReadMem) | (state === sWriteData) | ShiftRegister(io.tensor.wr.valid, writeDelay, en = true.B)
  // tensorFile.address := Mux((state === sReadMem) || (state === sWriteData), raddr_cur, writeAddr)
  
  val read_to_dram = (state === sWriteCmd) | (state === sReadMem) | (state === sWriteData)
  val read_to_compute = io.tensor.rd.idx.valid
  for (i <- 0 until tsSizeRatio) {
    tensorFile(i).enable := read_to_compute | read_to_dram | wen(i)
    tensorFile(i).address := Mux(read_to_compute & !wen(i), io.tensor.rd.idx.bits, 
                                      Mux(read_to_dram, raddr_cur, waddr(i)))
  }

  // // disable external read-from-sram requests
  // io.tensor.tieoffRead()
  // io.tensor.rd := DontCare
  // done
  io.done := state === (sWriteAck & io.rme_wr.ack & xrem === 0.U & (ycnt === ysize - 1.U)) || (state === sInit & initDone)

  // trace
  if (p(VerifKey).trace) {
    when(io.tensor.wr.valid) {
      trace_mgr.Event("ST_SRAM", "%x", io.tensor.wr.bits.idx)
      io.tensor.wr.bits.data.foreach { tensor =>
          trace_mgr.Event("+ST_SRAM", " %x", tensor)
      }
      trace_mgr.Event("+ST_SRAM", "\n")
    }
  }

  // debug
  if (debug) {
    when(io.rme_wr.cmd.fire()) {
      printf("[TensorStore] ysize:%x ycnt:%x raddr:%x waddr:%x len:%x rem:%x\n",
        ysize, ycnt, raddr_cur, waddr_cur, xlen, xrem)
    }
    when(io.rme_wr.data.fire()) {
      printf("[TensorStore] data:%x\n", io.rme_wr.data.bits.data)
      printf("[TensorStore] strb:%x\n", io.rme_wr.data.bits.strb)
    }
    when(io.rme_wr.ack) {
      printf("[TensorStore] ack\n")
    }
  }
}
