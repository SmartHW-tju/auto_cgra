package rsat.mem.module.load

import scala.math.pow

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.ctrl.CoreKey
import rsat.ctrl.{GenRMECmdWide, ReadRMEDataWide, ZeroPadding}
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}
import rsat.ctrl.decode.MemDecode
import rsat.mem.bundle.load.TensorLoadBundle
import rsat.mem.module.SinglePortSyncReadRAM
import rsat.ctrl.ISAConstants._
import rsat.ctrl.bundle.me._

/** TensorLoad.
 *
 * Load Cachelines from main memory (DRAM) into SRAM
 * Mux Cachelines to tensor size memory blocks in
 * scratchpads (SRAM). Also, there is support for zero padding, while
 * doing the load. Zero-padding works on the y and x axis, and it is
 * managed by ZeroPadding.
 * Read tensors from SRAM.

 * banks number (BN) = CachLineSize (CS) / Tensor bit size (TS)
 * the number of banks is pow of 2
 * Scratchpad: Seq(BN) {Mem(TensorsNb/BN, TS)}
 * Cacheline: Vec(BN,CS/BN)

 * Load:
 *          Scratchpad
 *       bank1      bank2
 *         |          |
 *        ---        ---
 * wmask-/   \     -/   \
 *       -----      -----
 *        | |        | |
 *  c     | |        | |
 *  a  -----|--------  |
 *  c       |          |
 *  h       |          |
 *  e       |          |
 *  l       |          |
 *  i ------------------
 *  n
 *  e

 */
class TensorLoadWide(
  vectorSize: Int,
  tensorElemBits: Int,
  memDepth: Int,
  writeDelay: Int,
  readIdxDelay: Int,
  rmeDataDeleay: Int,
  isFPGA: Boolean = false,
  debug: Boolean = false
  )(implicit p: Parameters) extends Module {
  val mp = p(CoreKey).memParams

  val tensorSizeBits = (vectorSize*tensorElemBits)
  val memAddrBits = log2Ceil(memDepth)

  val clSizeRatio = mp.dataBits/tensorSizeBits

  val io = IO(new TensorLoadBundle(mp, vectorSize, memAddrBits, tensorElemBits))
  // the delay cycles of write pipe. Needed to deliver singal over physical distance

  val sIdle :: sBusy :: Nil =
    Enum(2)
  val state = RegInit(sIdle)

  val isBusy = state === sBusy
  val localDone = Wire(Bool())
  when(io.start) {
    state := sBusy
  }.elsewhen(localDone) {
    state := sIdle
  }

  val dec = io.inst.asTypeOf(new MemDecode)

  val rmeDataBitsPipe = ShiftRegister(io.rme_rd.data.bits, rmeDataDeleay, en = true.B)
  val rmeDataValidPipe = ShiftRegister(io.rme_rd.data.valid, rmeDataDeleay, resetData = false.B, en = true.B)
  val rmeDataReadyPipe = ShiftRegister(io.rme_rd.data.ready, rmeDataDeleay, resetData = true.B, en = true.B)
  val rmeDataFirePipe = rmeDataValidPipe & rmeDataReadyPipe

  //--------------------------------------
  //--- Generate data load RME command ---
  //--------------------------------------
  val rmeCmd = Module (new GenRMECmdWideTL(vectorSize, tensorElemBits, memDepth, debug))

  rmeCmd.io.start := io.start
  rmeCmd.io.isBusy := isBusy
  rmeCmd.io.inst := io.inst
  rmeCmd.io.baddr := io.baddr
  rmeCmd.io.rmeCmd <> io.rme_rd.cmd
  val readLen = rmeCmd.io.readLen
  val commandsDone = rmeCmd.io.done

  require (mp.dataBits >= tensorSizeBits,
    "-F- Chacheline width must be larger than tensor bit size")
  require(pow(2, log2Ceil(mp.dataBits)) == mp.dataBits,
    "-F- Chacheline width must be pow of 2")
  require(pow(2, log2Ceil(tensorSizeBits)) == tensorSizeBits,
    "-F- Tensor size bits must be pow of 2")

  // me mux puts tensors in a single memory line of Cacheline (CL) bits
  val tensorsInClNb = clSizeRatio
  val tensorsInClNbWidth = log2Ceil(tensorsInClNb)

  //--------------------------------------
  //--- count how many CLs not receved ---
  //--------------------------------------

  // the address size of scratchpad memory
  val clCntIdxWdth = log2Ceil(memDepth/tensorsInClNb) + 1
  // Nb of CLs requestd, not received.
  val clInFlight = Reg(UInt(clCntIdxWdth.W))
  when(io.start) {
    clInFlight := 0.U
  }.elsewhen(isBusy && io.rme_rd.cmd.fire() && !rmeDataFirePipe) {
    clInFlight := clInFlight + readLen
  }.elsewhen(isBusy && io.rme_rd.cmd.fire() && rmeDataFirePipe) {
    clInFlight := clInFlight + readLen - 1.U
  }.elsewhen(isBusy && !io.rme_rd.cmd.fire() && rmeDataFirePipe) {
    assert(clInFlight > 0.U)
    clInFlight := clInFlight - 1.U
  }.otherwise {
    clInFlight := clInFlight
  }

  //---------------------
  //--- Read RME data ---
  //---------------------

  val readData = Module( new ReadRMEDataWide(vectorSize, tensorElemBits, memDepth, debug))
  readData.io.start := io.start
  readData.io.rmeData.valid := rmeDataValidPipe
  readData.io.rmeData.bits := rmeDataBitsPipe
  assert(!readData.io.rmeData.valid || readData.io.rmeData.ready,
    "-F- Expecting const ready. Fix ReadRMEData to receive data piped after ready")
  io.rme_rd.data.ready := readData.io.rmeData.ready
  // write mask defined number of elems strating with offset in SRAM line
  val rdDataWrIdx  = readData.io.destIdx // SP index vector
  val rdDataWrData = readData.io.destData // SP data vector
  val rdDataWrEn   = readData.io.destMask // write enable vector

  //-------------------------
  //--- Fill zero padding ---
  //-------------------------  

  val fillPadding = Module(new ZeroPadding(memDepth, debug))
  fillPadding.io.canWriteMem := !rmeDataFirePipe
  fillPadding.io.inst := io.inst
  fillPadding.io.start := io.start

  val isZeroPadWrite = fillPadding.io.tensorIdx.valid // Store zero filled tensor, zpDestIdx is valid
  val zpDestIdx = fillPadding.io.tensorIdx.bits >>  tensorsInClNbWidth // SP idx
  val zpDestMask =
    if (tensorsInClNb == 1) 1.U
    else  UIntToOH(fillPadding.io.tensorIdx.bits (tensorsInClNbWidth - 1, 0)) // tensor in a memory line
  val paddingDone = fillPadding.io.done    


  //--------------------
  //--- Write memory ---
  //--------------------
  // val tensorFile = Seq.fill(tensorsInClNb) {
  //   SyncReadMem(memDepth/tensorsInClNb, UInt(tensorSizeBits.W))
  // }

  val tensorFile = Seq.fill(tensorsInClNb) {Module (
    new SinglePortSyncReadRAM(tensorSizeBits, tensorSizeBits, memDepth/tensorsInClNb, false, readIdxDelay, isFPGA))
  }

  // direct write
  val directWrIdx = io.tensor.wr.bits.idx >> tensorsInClNbWidth // SP idx

  val directWrMask =Mux(io.tensor.wr.valid, 
      if(tensorsInClNb == 1) 1.U
      else UIntToOH(io.tensor.wr.bits.idx(tensorsInClNbWidth - 1, 0)),// tensor in a memory line
      0.U)

  // THIS directWrData writes continous scratchpad data space
  val directWrData = io.tensor.wr.bits.data.asTypeOf(UInt(tensorSizeBits.W))

  val wmask = Wire(Vec(tensorsInClNb, Bool()))
  for (i <- 0 until tensorsInClNb) {
        wmask(i) :=Mux(ShiftRegister(state === sIdle, writeDelay, resetData = true.B, en = true.B),
            directWrMask(i),
            Mux(ShiftRegister(isZeroPadWrite, writeDelay, resetData = false.B, en = true.B),
              ShiftRegister(zpDestMask(i), writeDelay),
              Mux(ShiftRegister(rmeDataFirePipe, writeDelay, resetData = false.B, en = true.B),
                ShiftRegister(rdDataWrEn(i), writeDelay),
                false.B)))
  }


  val wdata = Wire(Vec(tensorsInClNb, UInt(tensorSizeBits.W)))
  for (i <- 0 until tensorsInClNb){
      val zpDestData = Mux(
        RegNext(dec.is_init, init = false.B),
          Fill(tensorSizeBits/tensorElemBits,
            (BigInt(1) << (tensorElemBits-1)).asUInt(tensorElemBits.W)),
          0.U)
      wdata(i) := Mux(
        ShiftRegister(state === sIdle, writeDelay, resetData = true.B, en = true.B),
        io.tensor.wr.bits.data.asTypeOf(UInt(tensorSizeBits.W)),
        Mux(
          ShiftRegister(isZeroPadWrite, writeDelay, resetData = false.B, en = true.B),
          ShiftRegister(zpDestData /* group size zero */, writeDelay),
          ShiftRegister((rdDataWrData(i).asTypeOf(UInt(tensorSizeBits.W))), writeDelay)))
    }

  val widx = Wire(Vec(tensorsInClNb, UInt(memAddrBits.W)))
  for (i <- 0 until tensorsInClNb) {
        widx(i) :=
          Mux(
            ShiftRegister(state === sIdle, writeDelay, resetData = true.B, en = true.B),
            directWrIdx,
            Mux(
              ShiftRegister(isZeroPadWrite, writeDelay, resetData = false.B, en = true.B),
              ShiftRegister(zpDestIdx, writeDelay),
              ShiftRegister(rdDataWrIdx(i), writeDelay)))
  }

  for (i <- 0 until tensorsInClNb) {
    if (p(VerifKey).trace) {
      when(state =/= sIdle) {
        when (wmask(i)) {
          trace_mgr.Event("+LD_SRAM", " TODO: Reimplement")
        }
      }
    }
    tensorFile(i).enable := io.tensor.rd.idx.valid | wmask(i)
    tensorFile(i).writeEnable := wmask(i)
    tensorFile(i).writeData := wdata(i).asTypeOf(UInt(tensorSizeBits.W))
  }

  if (debug) {
    when(isZeroPadWrite) {
      printf(s"[TensorLoad] ZeroPadWrite data zpDestIdx:%d\n",
        zpDestIdx)
    }
  }

  // read-from-sram
  val rIdx = io.tensor.rd.idx.bits >> tensorsInClNbWidth // SP idx

  for (i <- 0 until tensorsInClNb){
    tensorFile(i).address := Mux(io.tensor.rd.idx.valid & !wmask(i), rIdx, widx(i))
  }
  
  val rMask =Mux(io.tensor.rd.idx.valid,
        if(tensorsInClNb == 1) 1.U
        else UIntToOH(io.tensor.rd.idx.bits(tensorsInClNbWidth - 1, 0)),// tensor in a memory line
        0.U)

  val rdataVec =   for (i <- 0 until tensorsInClNb) yield {
    tensorFile(i).readData 
    }

  val rdata = Wire(UInt(tensorSizeBits.W))
  rdata := Mux1H(ShiftRegister(rMask, readIdxDelay), rdataVec)
  io.tensor.rd.data.bits := rdata.asTypeOf(io.tensor.rd.data.bits.cloneType)

  val rvalid = ShiftRegister(io.tensor.rd.idx.valid, readIdxDelay, resetData = false.B, en = true.B)
  io.tensor.rd.data.valid := rvalid

  // done
  val loadDone = clInFlight === 0.U && commandsDone && state === sBusy
  localDone := loadDone && paddingDone
  io.done := ShiftRegister(localDone, writeDelay, resetData = false.B, en = true.B)
}


class GenRMECmdWideTL(
  vectorSize: Int,
  tensorElemBits: Int,
  memDepth: Int,
  debug: Boolean = false)(
    implicit p: Parameters)
    extends Module {
  val mp = p(CoreKey).memParams
  val io = IO(new Bundle {
    val start = Input(Bool())
    val isBusy = Input(Bool())
    val inst = Input(UInt(INST_BITS.W))
    val baddr = Input(UInt(mp.addrBits.W))
    val rmeCmd = Decoupled(new RMECmd)
    val readLen = Output(UInt((mp.lenBits + 1).W))
    val done = Output(Bool())
  })

  val dec = io.inst.asTypeOf(new MemDecode)


  val cmdGen = Module (new GenRMECmdWide(vectorSize, tensorElemBits, memDepth, debug))

  cmdGen.io.start := io.start
  cmdGen.io.isBusy := io.isBusy
  cmdGen.io.baddr := io.baddr
  io.rmeCmd <> cmdGen.io.rmeCmd
  io.readLen :=  cmdGen.io.readLen
  io.done :=  cmdGen.io.done

  cmdGen.io.ysize := dec.ysize
  cmdGen.io.xsize := dec.xsize
  cmdGen.io.xstride := dec.xstride
  cmdGen.io.dram_offset := dec.dram_offset
  cmdGen.io.sram_offset := dec.sram_offset
  cmdGen.io.xpad_0 := dec.xpad_0
  cmdGen.io.xpad_1 := dec.xpad_1
  cmdGen.io.ypad_0 := dec.ypad_0
  cmdGen.io.updateState := io.rmeCmd.fire()
  cmdGen.io.canSendCmd := true.B
}
