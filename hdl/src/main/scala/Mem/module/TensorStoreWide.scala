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
import rsat.comp.CompKey
import rsat.ctrl.ISAConstants._
import rsat.ctrl.{GenRMECmdWide}

import scala.math.max


/** TensorStore.
 *
 * Store 1D and 2D tensors from out-scratchpad (SRAM) to main memory (DRAM).
 */
class TensorStoreWide(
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
  
  val tensorSizeBits = (vectorSize*tensorElemBits) 

  val granularity = p(CompKey).granularity
  val decomposer = tensorSizeBits / granularity
  val mask_width = log2Ceil(decomposer)

  val memAddrBits = log2Ceil(memDepth)
  val clSizeRatio = mp.dataBits/tensorSizeBits

  val tensorsInClNb = clSizeRatio
  val tensorsInClNbWidth = log2Ceil(tensorsInClNb)

  val io = IO(new TensorStoreBundle(mp, vectorSize, memAddrBits + decomposer, tensorElemBits))
  // Store write is delayed by writeDelay
  // postpone start by the same number of cycles
  // expects instr and baddr are valid from start till done
  val dec = io.inst.asTypeOf(new MemDecode)  
  val is_store = !dec.is_init
  val localStart = ShiftRegister(io.start & is_store, writeDelay, resetData = false.B, en = true.B)
  val initStart = ShiftRegister(io.start & dec.is_init, writeDelay, resetData = false.B, en = true.B)

  val sIdle :: sWriteCmd :: sWriteData :: sWaitWriteData :: sWriteAck :: sInit :: Nil = Enum(6)
  val state = RegInit(sIdle)

  val rmeDataValidPipe = ShiftRegister(io.rme_wr.data.valid, readIdxDelay, resetData = false.B, en = true.B)
  val rmeDataReadyPipe = ShiftRegister(io.rme_wr.data.ready, readIdxDelay, resetData = true.B, en = true.B)
  val rmeDataFirePipe = rmeDataValidPipe & rmeDataReadyPipe

  val cmdGen = Module (new GenRMECmdWide(vectorSize, tensorElemBits, memDepth, debug))
  cmdGen.io.ysize := dec.ysize
  cmdGen.io.xsize := dec.xsize
  cmdGen.io.xstride := dec.xstride
  cmdGen.io.dram_offset := dec.dram_offset
  cmdGen.io.sram_offset := dec.sram_offset
  cmdGen.io.xpad_0 := 0.U
  cmdGen.io.xpad_1 := 0.U
  cmdGen.io.ypad_0 := 0.U

  cmdGen.io.start := localStart
  cmdGen.io.isBusy := state =/= sIdle
  cmdGen.io.baddr := io.baddr
  cmdGen.io.updateState := state === sWriteCmd
  cmdGen.io.canSendCmd := cmdGen.io.updateState
  io.rme_wr.cmd <> cmdGen.io.rmeCmd
  val commandsDone =  cmdGen.io.done

  // latch cmd parameters
  val readLenReg = Reg(cmdGen.io.readLen.cloneType)
  val readLen = Wire(readLenReg.cloneType)
  val fstPulseDataStartReg = Reg(cmdGen.io.fstPulseDataStart.cloneType)
  val fstPulseDataStart = Wire(fstPulseDataStartReg.cloneType)
  val lstPulseDataEndReg = Reg(cmdGen.io.lstPulseDataEnd.cloneType)
  val lstPulseDataEnd = Wire(lstPulseDataEndReg.cloneType)
  val spElemIdxReg = Reg(cmdGen.io.spElemIdx.cloneType)
  val spElemIdx = Wire(spElemIdxReg.cloneType)
  when (cmdGen.io.updateState) {
    readLen    := cmdGen.io.readLen
    readLenReg := readLen
    fstPulseDataStart    := cmdGen.io.fstPulseDataStart
    fstPulseDataStartReg := fstPulseDataStart
    lstPulseDataEnd    := cmdGen.io.lstPulseDataEnd
    lstPulseDataEndReg := lstPulseDataEnd
    spElemIdx    := cmdGen.io.spElemIdx
    spElemIdxReg := spElemIdx
  }.otherwise {
    readLenReg := readLenReg
    readLen    := readLenReg
    fstPulseDataStartReg := fstPulseDataStartReg
    fstPulseDataStart    := fstPulseDataStartReg
    lstPulseDataEndReg := lstPulseDataEndReg
    lstPulseDataEnd    := lstPulseDataEndReg
    spElemIdxReg := spElemIdxReg
    spElemIdx    := spElemIdxReg
  }

  val xcnt = Reg(chiselTypeOf(io.rme_wr.cmd.bits.len))
  xcnt := xcnt

  val addrGen = Module(new StoreInitAddrWide(clSizeRatio, decomposer, debug))
  addrGen.io.start := state === sInit
  addrGen.io.xsize := dec.xsize
  addrGen.io.ysize := dec.ysize
  addrGen.io.sramOffset := dec.sram_offset

  val init_mask = addrGen.io.mask
  val init_addr = addrGen.io.wrIdx
  val initDone = addrGen.io.done    

  // control
  val updateState = Wire(Bool())
  updateState := false.B
  switch(state) {
    is(sIdle) {
      when (localStart) {
        state := sWriteCmd
      }.elsewhen(initStart){
        state := sInit
      }
    }
    is(sWriteCmd) {
      when(io.rme_wr.cmd.fire()) {
        state := sWriteData
        updateState := true.B
        // updateState := false.B
        xcnt := 0.U
      }
    }
    is(sWriteData) {
      when(io.rme_wr.data.fire()) {
        when(xcnt === readLen - 1.U) {
          state := sWriteAck
        }.otherwise {
          // updateState := true.B
          xcnt := xcnt + 1.U
          state := sWaitWriteData
        }
      }
    }
    is(sWaitWriteData) {
      when(rmeDataFirePipe) {
        state := sWriteData
      }
    }
    is(sWriteAck) {
      when(io.rme_wr.ack) {
        when(commandsDone) {
          state := sIdle
        }.otherwise { // stride
          state := sWriteCmd
        }
      }
    }
    is(sInit) {
      when(initDone) {
        state := sIdle
      }
    }
  }


  //--------------------
  //--- Write memory ---
  //--------------------

  val tensorFile = Seq.fill(clSizeRatio) {Module(
    new SinglePortSyncReadRAM(p(CompKey).granularity, tensorSizeBits, memDepth/clSizeRatio, true, readIdxDelay, isFPGA))
  }

  val tensor_wr_idx = ShiftRegister(io.tensor.wr.bits.idx, 1)
  val tensor_wr_valid = ShiftRegister(io.tensor.wr.valid, 1)
  val tensor_wr_data = ShiftRegister(io.tensor.wr.bits.data.asUInt, 1)


  // direct write
  val directWrMaskIdx = tensor_wr_idx >> decomposer.U
  val directWrTensorMaskIdx =
    if(decomposer == 1) io.tensor.wr.valid
    else tensor_wr_idx(decomposer - 1, 0) //Mux(io.tensor.wr.valid, tensor_wr_idx(decomposer - 1, 0), 0.U(decomposer.W))

  val directWrIdx = directWrMaskIdx >> log2Ceil(clSizeRatio).U // SP idx
  val directWrTensorIdx =
    if(clSizeRatio == 1) 0.U
    else directWrMaskIdx(log2Ceil(clSizeRatio) - 1, 0)

  val writeEnable = Wire(Vec(clSizeRatio, Bool()))
  val writeMask = Wire(Vec(clSizeRatio, UInt(decomposer.W)))
  val writeData = Wire(Vec(clSizeRatio, UInt(tensorSizeBits.W)))
  val writeAddr = Wire(Vec(clSizeRatio, UInt(memAddrBits.W)))
  // for (i <- 0 until clSizeRatio) {
  //   writeEnable(i) := ShiftRegister(io.tensor.wr.valid && directWrTensorIdx === i.U, writeDelay, resetData = false.B, en = true.B)
  //   writeData(i) := ShiftRegister(io.tensor.wr.bits.data.asUInt, writeDelay)
  //   writeAddr(i) := ShiftRegister(directWrIdx, writeDelay)
  // }

  for (i <- 0 until clSizeRatio) {
    writeEnable(i) := Mux(state=/=sInit, ShiftRegister(tensor_wr_valid && directWrTensorIdx === i.U, writeDelay, resetData = false.B, en = true.B),
                                    ShiftRegister(init_mask(i), writeDelay, resetData = false.B, en = true.B))

    val zpDestData = Fill(tensorSizeBits/tensorElemBits, 0.U(tensorElemBits.W))

    writeData(i) := Mux(state=/=sInit, ShiftRegister(tensor_wr_data, writeDelay), 
                                      ShiftRegister(zpDestData /* group size zero */, writeDelay))

    writeAddr(i) := Mux(state=/=sInit, ShiftRegister(directWrIdx, writeDelay), 
                                      ShiftRegister(init_addr, writeDelay))
    
    writeMask(i) := Mux(state=/=sInit, Mux(ShiftRegister(tensor_wr_valid && directWrTensorIdx === i.U, writeDelay), ShiftRegister(directWrTensorMaskIdx, writeDelay), 0.U(decomposer.W)),
                                      ShiftRegister(((BigInt(1) << decomposer)-1).U(decomposer.W), writeDelay))

  } 

  //--------------------
  //--- Read memory ---
  //--------------------
  // first pulse doesnt reead whole data size, it is bounded DRAM data alignment
  // ! - data pulse boundary
  // . - tenzor boundary
  // tz - not used
  // TZ - tensor to store
  // =TZ= - first pulse tensor
  //  DRAM !-tz-.-tz-.=TZ=!-TZ-.-TZ-.-TZ-!
  //
  //  SRAM !-tz-.=TZ=.-TZ-!-TZ-.-TZ-.-tz-!

  val isFirstPulse = io.rme_wr.data.fire() && xcnt === 0.U
  assert(state =/= sWriteData || readLen > 0.U)
  val firstPulseTenzorsNb = clSizeRatio.U - fstPulseDataStart
  val isLastPulse = io.rme_wr.data.fire() && xcnt === readLen - 1.U
  val spReadAddrReg = Reg(UInt(M_SRAM_OFFSET_BITS.W))
  val spReadAddr = Wire(spReadAddrReg.cloneType)
  val srcElemOffsetReg = Reg(UInt(log2Ceil(clSizeRatio).W))
  val srcElemOffset = Wire(srcElemOffsetReg.cloneType)
  val incrFstIdx = Mux((spElemIdx % clSizeRatio.U) < fstPulseDataStart.asTypeOf(UInt(width = 8.W)), 0.U , 1.U)
  spReadAddr := DontCare
  when(state === sWriteCmd) {
    // init by data block index
    spReadAddr := spElemIdx >> log2Ceil(clSizeRatio)
    spReadAddrReg := spReadAddr + incrFstIdx
    srcElemOffset := spElemIdx % clSizeRatio.U
    srcElemOffsetReg := (spElemIdx + firstPulseTenzorsNb) % clSizeRatio.U
  }.elsewhen(io.rme_wr.data.fire()) {
    spReadAddrReg := spReadAddrReg + 1.U
    spReadAddr := spReadAddrReg
    srcElemOffset := (spElemIdx + firstPulseTenzorsNb) % clSizeRatio.U
    srcElemOffsetReg := srcElemOffset
  }.otherwise {
    spReadAddrReg := spReadAddrReg
    srcElemOffsetReg := srcElemOffsetReg
    srcElemOffset := srcElemOffsetReg
  }


  val dstData   = Wire(Vec(clSizeRatio, UInt(tensorSizeBits.W)))
  val srcData   = Wire(Vec(clSizeRatio, UInt(tensorSizeBits.W)))
  val srcMemIdx = Wire(Vec(clSizeRatio, spReadAddr.cloneType))
  val dstOffset = Wire(Vec(clSizeRatio, UInt((log2Ceil(clSizeRatio) + 1).W)))
  val dstIdx    = Wire(Vec(clSizeRatio, UInt(log2Ceil(clSizeRatio).W)))
  val readEnable = (state === sWriteCmd) | (state === sWriteData && io.rme_wr.data.fire()) 

  // D(j+d) = S(j+s)  replace i=j+d --> D(i) = S(i-d+s)
  for (i <- 0 until clSizeRatio) {

    //if src offset overflow, incr that dest idx, read next memory row
    val incrIdx = if (clSizeRatio == 1 ) {
      0.U
    } else {
      Mux(i.U >= srcElemOffset, 0.U, 1.U)
    }
    srcMemIdx(i) := spReadAddr + incrIdx

    //read memory
    srcData(i) := tensorFile(i).readData.asTypeOf(UInt(tensorSizeBits.W))

    // crossbar src to dst
    dstOffset(i) := i.U + spElemIdx % clSizeRatio.U
    dstIdx(i) := dstOffset(i)  -% fstPulseDataStart
    dstData(i) := Mux1H(UIntToOH(dstIdx(i)), srcData)

  }

  val rMask =Mux(io.tensor.rd.idx.valid,
        if(tensorsInClNb == 1) 1.U
        else UIntToOH(io.tensor.rd.idx.bits(tensorsInClNbWidth - 1, 0)),// tensor in a memory line
        0.U)
  val rdata = Wire(UInt(tensorSizeBits.W))
  rdata := Mux1H(ShiftRegister(rMask, readIdxDelay), srcData)
  io.tensor.rd.data.bits := rdata.asTypeOf(io.tensor.rd.data.bits.cloneType)
  val rvalid = ShiftRegister(io.tensor.rd.idx.valid, readIdxDelay, resetData = false.B, en = true.B)
  io.tensor.rd.data.valid := rvalid
  val rIdx = io.tensor.rd.idx.bits >> tensorsInClNbWidth // SP idx
  
  // dontTouch(io.tensor.rd)


  // build valid bytes strb
  val tensorSizeBytes = tensorSizeBits/8
  val validBytes = Wire(Vec(clSizeRatio, UInt(tensorSizeBytes.W)))
  val tensorBytesOnes = (BigInt(1) << tensorSizeBytes) - 1
  when(isFirstPulse && !isLastPulse) {
    for (i <- 0 until clSizeRatio) {
      validBytes(i) := Mux(i.U < fstPulseDataStart && fstPulseDataStart =/= 0.U, 0.U, tensorBytesOnes.U)
    }
  }.elsewhen (!isFirstPulse && isLastPulse) {
    for (i <- 0 until clSizeRatio) {
      validBytes(i) := Mux(i.U >= lstPulseDataEnd && lstPulseDataEnd =/= 0.U, 0.U, tensorBytesOnes.U)
    }
  }.elsewhen (isFirstPulse && isLastPulse) {
    for (i <- 0 until clSizeRatio) {
      validBytes(i) := Mux((i.U < fstPulseDataStart  && fstPulseDataStart =/= 0.U)
        || (i.U >= lstPulseDataEnd && lstPulseDataEnd =/= 0.U), 0.U, tensorBytesOnes.U)
    }
  }.otherwise {
    for (i <- 0 until clSizeRatio) {
      validBytes(i) := tensorBytesOnes.U
    }
  }

  for (i <- 0 until clSizeRatio) {
    tensorFile(i).enable := readEnable | writeEnable(i) | rMask(i)
    tensorFile(i).writeEnable := writeMask(i)
    tensorFile(i).address := Mux(io.tensor.rd.idx.valid & !writeEnable(i), rIdx, Mux(readEnable & !writeEnable(i), srcMemIdx(i), writeAddr(i)))
    tensorFile(i).writeData := writeData(i)
  }


  io.rme_wr.data.valid := (state === sWriteData) // ShiftRegister(state === sWriteData, readIdxDelay)
  io.rme_wr.data.bits.data := dstData.asUInt
  io.rme_wr.data.bits.strb := validBytes.asUInt


  // // // disable external read-from-sram requests
  // io.tensor.tieoffRead()

  // io.tensor.rd := DontCare

  // done
  io.done := (state === sWriteAck & commandsDone & io.rme_wr.ack) || (state === sInit & initDone)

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
    //when(io.rme_wr.cmd.fire()) {
    //  printf("[TensorStore] ysize:%x ycnt:%x raddr:%x waddr:%x len:%x rem:%x\n",
    //    ysize, ycnt, spReadAddr, waddr_cur, xlen, xrem)
    //}
    when(io.rme_wr.data.fire()) {
      printf("[TensorStore] data:%x\n", io.rme_wr.data.bits.data)
      printf("[TensorStore] strb:%x\n", io.rme_wr.data.bits.strb)
    }
    when(io.rme_wr.ack) {
      printf("[TensorStore] ack\n")
    }
  }
}
