
package rsat.mem.module.load

import scala.math.pow
import scala.math.sqrt

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.ctrl.CoreKey
import rsat.ctrl.{GenRMECmdNarrow, ReadRMEDataNarrow, ZeroPadding}
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}
import rsat.ctrl.decode.MemDecode
import rsat.mem.bundle.load.TensorLoadBundle
import rsat.mem.module.SinglePortSyncReadRAM
import rsat.ctrl.ISAConstants._
import rsat.ctrl.bundle.me._

/** TensorLoad.
 *
 * Load 1D and 2D tensors from main memory (DRAM) to input/weight
 * scratchpads (SRAM). Also, there is support for zero padding, while
 * doing the load.
 */
class TensorLoadNarrow(  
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
  val tsSizeRatio = tensorSizeBits/mp.dataBits
  val memAddrBits = log2Ceil(memDepth)

  val io = IO(new TensorLoadBundle(mp, vectorSize, memAddrBits, tensorElemBits))

  val sIdle :: sBusy :: Nil = Enum(2)
  val state = RegInit(sIdle)

  val isBusy = state === sBusy

  val localDone = Wire(Bool())
  when(io.start) {
    state := sBusy
  }.elsewhen(localDone) {
    state := sIdle
  }

  val dec = io.inst.asTypeOf(new MemDecode)

  val rmeDataBitsPipe = RegNext(io.rme_rd.data.bits)
  val rmeDataValidPipe = RegNext(io.rme_rd.data.valid, init = false.B)
  val rmeDataReadyPipe = RegNext(io.rme_rd.data.ready, init = false.B)
  val rmeDataFirePipe = rmeDataValidPipe & rmeDataReadyPipe

  //--------------------------------------
  //--- Generate data load RME command ---
  //--------------------------------------
  val rmeCmd = Module (new GenRMECmdNarrow(vectorSize, tensorElemBits, memDepth, debug))
  rmeCmd.io.start := io.start
  rmeCmd.io.isBusy := isBusy
  rmeCmd.io.inst := io.inst
  rmeCmd.io.baddr := io.baddr
  rmeCmd.io.rmeCmd <> io.rme_rd.cmd
  val readLen = rmeCmd.io.readLen
  val commandsDone = rmeCmd.io.done

  // count how many blocks not receved
  val blkIdxWdth = log2Ceil(tsSizeRatio * memDepth) // the size of scratchpad in blocks
  // Nb of data blocks requestd, not received. TODO: smaller width parameter
  val blocksInFlight = Reg(UInt(blkIdxWdth.W))
  when(io.start) {
    blocksInFlight := 0.U
  }.elsewhen(isBusy && io.rme_rd.cmd.fire() && !rmeDataFirePipe) {
    blocksInFlight := blocksInFlight + readLen
  }.elsewhen(isBusy && io.rme_rd.cmd.fire() && rmeDataFirePipe) {
    blocksInFlight := blocksInFlight + readLen - 1.U
  }.elsewhen(isBusy && !io.rme_rd.cmd.fire() && rmeDataFirePipe) {
    assert(blocksInFlight > 0.U)
    blocksInFlight := blocksInFlight - 1.U
  }.otherwise {
    blocksInFlight := blocksInFlight
  }

  //---------------------
  //--- Read RME data ---
  //---------------------

  val readData = Module( new ReadRMEDataNarrow(vectorSize, tensorElemBits, memDepth, debug))
  readData.io.start := io.start
  readData.io.rmeData.valid := rmeDataValidPipe
  readData.io.rmeData.bits := rmeDataBitsPipe
  assert(!readData.io.rmeData.valid || readData.io.rmeData.ready,
    "-F- Expecting const ready. Fix ReadRMEData to receive data 1 cyce after ready")
  io.rme_rd.data.ready := readData.io.rmeData.ready
  val rdDataDestCol = readData.io.col // this is an index of a col in tensor
  val rdDataDestIdx = readData.io.idx // this is an index of a tensor

  //-------------------------
  //--- Fill zero padding ---
  //-------------------------

  val fillPadding = Module(new ZeroPadding(memDepth, debug))
  fillPadding.io.canWriteMem := !rmeDataFirePipe
  fillPadding.io.inst := RegNext(io.inst) // stage it to move from instr queue
  fillPadding.io.start := RegNext(io.start, init = false.B)// stage it to move from instr que

  val isZeroPadWrite = fillPadding.io.tensorIdx.valid // Store zero filled tensor, zpDestIdx is valid
  val zpDestIdx = fillPadding.io.tensorIdx.bits // Tensor index
  val paddingDone = fillPadding.io.done

  //--------------------
  //--- Write memory ---
  //--------------------

  val splitMemBlockFactor = 1

  // one macro has a RME memory read bit width or read/write group bit width
  //different groups can read/write scratchpad separately
  // val tensorFile = Seq.fill(tsSizeRatio) {
  //   SyncReadMem(memDepth, UInt((mp.dataBits).W))
  // }

  val tensorFile = Seq.fill(tsSizeRatio) { Module(
     new SinglePortSyncReadRAM(mp.dataBits, mp.dataBits, memDepth, false, readIdxDelay, isFPGA))
   }


  //-------------------------------
  //--- Write address vector ------
  //-------------------------------
  // split data to build pipe tree
  val splitFactorL0 = pow(2,log2Ceil(tsSizeRatio) / 2).toInt
  val splitFactorL1 = pow(2,log2Ceil(tsSizeRatio) - log2Ceil(tsSizeRatio) / 2).toInt
  require(splitFactorL0 * splitFactorL1 == tsSizeRatio)
  // tensor load instruction writes a RME data block or a whole tensor
  val waddrTensInstrTmp = Mux(isZeroPadWrite, zpDestIdx, rdDataDestIdx)
  val waddrTensInstrPipe = VecInit((for (j <- 0 until splitFactorL1) yield {
    ShiftRegister(waddrTensInstrTmp, if (writeDelay > 0) 1 else 0)
  }).flatMap(elem => for (k <- 0 until splitFactorL0) yield {
    elem
  }).flatMap(elem => for (k <- 0 until 1) yield {
    ShiftRegister(elem, if (writeDelay < 2) 0 else writeDelay - 1)
  }))
  //ShiftRegister(elem, if (writeDelay < 2) 0 else writeDelay - 1)))

  require(waddrTensInstrPipe.size == tsSizeRatio)

  // val waddrDirect = (VecInit((for (grIdx <- 0 until 1) yield {
  //   io.tensor.wr.bits.idx
  // }).flatMap(elem => for (k <- 0 until 1) yield {elem}))).asTypeOf(
  //   Vec(tsSizeRatio, io.tensor.wr.bits.idx.cloneType)
  // )

  val waddrDirect = (VecInit((for (grIdx <- 0 until 1) yield {
    io.tensor.wr.bits.idx
  }).flatMap(elem => for (k <- 0 until 1) yield {elem}))).asTypeOf(
    Vec(tsSizeRatio, io.tensor.wr.bits.idx.cloneType)
  )
  
  val waddr = Wire(Vec(tsSizeRatio, waddrTensInstrTmp.cloneType))
  for (j <- 0 until tsSizeRatio) {
    waddr(j) := Mux(
      ShiftRegister(state === sIdle, writeDelay, resetData = true.B, en = true.B),
      waddrDirect(j),
      waddrTensInstrPipe(j))
  }

  //-------------------------------
  //--- Write enable vector -------
  //-------------------------------
  val dataOffset = rdDataDestCol
  // get en sygnal and duplicate
  val wenTensInstr = VecInit((for (j <- 0 until tsSizeRatio) yield {
    Mux(isZeroPadWrite, true.B, dataOffset === j.U && rmeDataFirePipe)
  }))

  // val wenDirect = io.tensor.wr.valid.flatMap(elem => for (k <- 0 until tsSizeRatio) yield {elem})
  val wenDirect = io.tensor.wr.valid

  val wen = Wire(Vec(tsSizeRatio, Bool()))
  for (j <- 0 until tsSizeRatio) {
    val statePipe = ShiftRegister(state === sIdle, writeDelay)
    wen(j) := Mux(statePipe, wenDirect,
      ShiftRegister(wenTensInstr(j), writeDelay))
  }

  require(mp.dataBits % tensorElemBits == 0)


  //-------------------------------
  //--- Write data vector ---------
  //-------------------------------
  // val wdataTensInstrDataPipe = VecInit((for (j <- 0 until splitFactorL0) yield {
  //   ShiftRegister(rmeDataBitsPipe.data, if (writeDelay > 0) 1 else 0)
  // }).flatMap(elem => for (k <- 0 until splitFactorL1) yield {
  //   elem
  // }).flatMap(elem => for (k <- 0 until 1) yield {
  //   ShiftRegister(
  //     elem.asTypeOf(Vec(1, UInt((mp.dataBits).W)))(k),
  //     if (writeDelay < 2) 0 else writeDelay - 1)
  // }))
  val wdataTensInstrDataPipe = VecInit((for (j <- 0 until splitFactorL0) yield {
    ShiftRegister(rmeDataBitsPipe.data, if (writeDelay > 0) 1 else 0)
  }).flatMap(elem => for (k <- 0 until splitFactorL1) yield {
    elem
  }).flatMap(elem => ShiftRegister(elem.asTypeOf(Vec(1, UInt((mp.dataBits).W))),
      if (writeDelay < 2) 0 else writeDelay - 1)
  ))

  require(wdataTensInstrDataPipe.size == tsSizeRatio)
  val wdataTensInstr = Wire(Vec(tsSizeRatio, UInt((mp.dataBits).W)))
  for (j <- 0 until tsSizeRatio) {
    // pipe 1 stage paddingControl per group
    val padValue = Mux(RegNext(dec.is_init, init = false.B), Fill(mp.dataBits/tensorElemBits,
      (BigInt(1) << (tensorElemBits-1)).asUInt(tensorElemBits.W)), 0.U)

    wdataTensInstr(j) := Mux(
      ShiftRegister(isZeroPadWrite, writeDelay, resetData = false.B, en = true.B),
      ShiftRegister(padValue /* a single group total data bits */, writeDelay),
      wdataTensInstrDataPipe(j))
  }

  // THIS wdataDirect writes continous scratchpad data space
  // It is WRONG for ACC is batch is > 1
  // maps group data bits to continous sequence of mem blocks
  // but wr(x).bits.data is a window in a tensor
  val wdataDirect = io.tensor.wr.bits.data.flatMap(elem => 
    for (k <- 0 until tsSizeRatio) yield {
    elem.asTypeOf(Vec(tsSizeRatio, UInt((mp.dataBits).W)))(k)
  })
  val wdata = Wire(Vec(tsSizeRatio, UInt((mp.dataBits).W)))
  for (j <- 0 until tsSizeRatio) {
    wdata(j) := Mux(
      ShiftRegister(state === sIdle, writeDelay, resetData = true.B, en = true.B),
      wdataDirect(j),
      wdataTensInstr(j))
  }

  
  for (j <- 0 until tsSizeRatio) {
    tensorFile(j).writeEnable := wen(j)
    tensorFile(j).writeData := wdata(j)
    when(wen(j)) {
      if (p(VerifKey).trace) {
        trace_mgr.Event("+LD_SRAM", " %x ", ShiftRegister(wdata(j), writeDelay, en = true.B))
        when (rdDataDestCol === (tsSizeRatio - 1).U)  {
          trace_mgr.Event("+LD_SRAM", "\n")
        }
      }
    }
  }
  if (debug) {
    when(isZeroPadWrite) {
      printf(s"[TensorLoad] ZeroPadWrite data zpDestIdx:%d\n",
        zpDestIdx)
    }
    when (rmeDataFirePipe) {
      printf(s"[TensorLoad] data rdDataDestCol:%d rdDataDestIdx:%d\n",
        rdDataDestCol,
        rdDataDestIdx)
    }
  }

  // read-from-sram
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

  // done
  val loadDone = blocksInFlight === 0.U && commandsDone && state === sBusy
  localDone := loadDone && paddingDone
  io.done := ShiftRegister(localDone, writeDelay, resetData = false.B, en = true.B)

}