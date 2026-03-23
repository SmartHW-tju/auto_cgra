package rsat.ctrl

import scala.math.pow

import chisel3._
import chisel3.util._

import rsat.ctrl.bundle.me.RMEReadMaster
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}
import rsat.util.config._
import rsat.util.SyncQueue._
import rsat.util.decoupled.VectorSerializer
import rsat.ctrl.ISAConstants._
import rsat.ctrl.bundle.me._

class LoadCFG(
  cfgBits: Int, 
  cfgMemDepth: Int,
  writeDelay: Int,
  rmeDataDeleay: Int,
  debug: Boolean = false
  )(implicit val p: Parameters) extends Module {
  val mp = p(CoreKey).memParams
  val io = IO(new Bundle {
    val start = Input(Bool())
    val done = Output(Bool())
    val dram_offset = Input(UInt(M_DRAM_OFFSET_BITS.W))
    val size = Input(UInt(M_SIZE_BITS.W))
    val baddr = Input(UInt(mp.addrBits.W))
    val rme_rd = new RMEReadMaster
    val cfg = DecoupledIO(UInt(cfgBits.W))
  })

  val clSizeRatio = mp.dataBits/cfgBits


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

  val rmeDataBitsPipe = ShiftRegister(io.rme_rd.data.bits, rmeDataDeleay, en = true.B)
  val rmeDataValidPipe = ShiftRegister(io.rme_rd.data.valid, rmeDataDeleay, resetData = false.B, en = true.B)
  val rmeDataReadyPipe = ShiftRegister(io.rme_rd.data.ready, rmeDataDeleay, resetData = true.B, en = true.B)
  val rmeDataFirePipe = rmeDataValidPipe & rmeDataReadyPipe

  //--------------------------------------
  //--- Generate data load RME command ---
  //--------------------------------------
  val rmeCmd = Module (new CFGGenRMECmdWide(cfgBits, cfgMemDepth, debug))

  rmeCmd.io.start := io.start
  rmeCmd.io.isBusy := isBusy
  rmeCmd.io.baddr := io.baddr
  rmeCmd.io.size := io.size
  rmeCmd.io.dram_offset := io.dram_offset
  rmeCmd.io.rmeCmd <> io.rme_rd.cmd
  val readLen = rmeCmd.io.readLen
  val commandsDone = rmeCmd.io.done

  require (mp.dataBits >= cfgBits,
    "-F- Chacheline width must be larger than tensor bit size")
  require(pow(2, log2Ceil(mp.dataBits)) == mp.dataBits,
    "-F- Chacheline width must be pow of 2")
  require(pow(2, log2Ceil(cfgBits)) == cfgBits,
    "-F- Tensor size bits must be pow of 2")

  // me mux puts tensors in a single memory line of Cacheline (CL) bits
  val tensorsInClNb = clSizeRatio
  val tensorsInClNbWidth = log2Ceil(tensorsInClNb)

  //--------------------------------------
  //--- count how many CLs not receved ---
  //--------------------------------------

  // the address size of scratchpad memory
  val clCntIdxWdth = log2Ceil(cfgMemDepth/tensorsInClNb) + 1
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

  val readData = Module( new CFGReadRMEDataWide(cfgBits, cfgMemDepth, debug))
  readData.io.start := io.start
  readData.io.rmeData.valid := rmeDataValidPipe
  readData.io.rmeData.bits := rmeDataBitsPipe
  assert(!readData.io.rmeData.valid || readData.io.rmeData.ready,
    "-F- Expecting const ready. Fix ReadRMEData to receive data piped after ready")
  io.rme_rd.data.ready := readData.io.rmeData.ready
  // write mask defined number of elems strating with offset in SRAM line

  val rdDataWrData = readData.io.destData // SP data vector
  val rdDataWrEn   = readData.io.destMask // write enable vector

  val cfg_data = Module(new Queue(Vec(tensorsInClNb, UInt(cfgBits.W)), cfgMemDepth))
  val cfg_mask = Module(new Queue(Vec(tensorsInClNb, Bool()), cfgMemDepth))

  val des_data = Module(
    new VectorSerializer(
      UInt(cfgBits.W),
      UInt(cfgBits.W),
      tensorsInClNb,
      1
    )
  )
  val des_mask = Module(
    new VectorSerializer(
      UInt(1.W),
      UInt(1.W),
      tensorsInClNb,
      1
    )
  )

  // state =/= sIdle & rmeDataFirePipe & rdDataWrEn

  cfg_data.io.enq.valid := rmeDataValidPipe
  cfg_data.io.enq.bits := rdDataWrData
  cfg_data.io.enq.ready := DontCare

  cfg_mask.io.enq.valid := rmeDataValidPipe
  cfg_mask.io.enq.bits := rdDataWrEn
  cfg_mask.io.enq.ready := DontCare

  des_data.io.in <> cfg_data.io.deq
  des_mask.io.in <> cfg_mask.io.deq

  io.cfg.valid := des_data.io.out.valid & des_mask.io.out.valid
  des_data.io.out.ready := io.cfg.ready
  des_mask.io.out.ready := io.cfg.ready
  io.cfg.bits := des_data.io.out.bits //.asInstanceOf(UInt(cfgBits.W))

  // done
  val loadDone = clInFlight === 0.U && commandsDone && state === sBusy
  localDone := loadDone
  val localDoneReg = RegInit(false.B)
  when(io.start){
    localDoneReg := false.B
  }.elsewhen(ShiftRegister(localDone, writeDelay, resetData = false.B, en = true.B)){
    localDoneReg := true.B
  }
  val serializerDone = (!des_data.io.out.valid) & (!des_mask.io.out.valid)
  io.done := localDoneReg & serializerDone
}


class CFGGenRMECmdWide(
  cfgBits: Int,
  memDepth: Int,
  debug: Boolean = false
  )(implicit p: Parameters)
    extends Module {
  val mp = p(CoreKey).memParams
  val io = IO(new Bundle {
    val start = Input(Bool())
    val isBusy = Input(Bool())
    val dram_offset = Input(UInt(M_DRAM_OFFSET_BITS.W))
    val size = Input(UInt(M_SIZE_BITS.W))
    val baddr = Input(UInt(mp.addrBits.W))
    val rmeCmd = Decoupled(new RMECmd)
    val readLen = Output(UInt((mp.lenBits + 1).W))
    val done = Output(Bool())
  })
  
  val clBytes = mp.dataBits / 8 // cacheline bytes
  val elemBytes = cfgBits / 8 // bytes in tensor
  // val stride = Wire(Bool()) // flags change to the next row to read
  val numScalarsPerWord = clBytes / elemBytes
  //----------------------------------------
  //--- Count lines of DRAM memory lines ---
  //----------------------------------------

  // calculate address of DRAM memory line begin (initial/stride)
  val dramInitialAddr = (io.dram_offset << log2Ceil(elemBytes)).asTypeOf(UInt(mp.addrBits.W))
  val xferElemInitAddr = io.baddr | dramInitialAddr // SHOULD have + here?
  //aling address to CL size
  // lower bits - elem offset in a cachline
  val dramClAddrAlignNotMask = ((BigInt(1) << log2Ceil(clBytes)) - 1).U.asTypeOf(xferElemInitAddr)
  // upper bits - cacheline alinement
  val dramClAddrAlignMask = ~dramClAddrAlignNotMask
  val xferClInitAddr = xferElemInitAddr & dramClAddrAlignMask
  val rdLineElemBeginAddr = Reg(UInt(mp.addrBits.W)) // DRAM address of size tensors memory line
  val rdLineClBeginAddr = rdLineElemBeginAddr & dramClAddrAlignMask
  // begin of the next DRAM memory line
  val nextLineBeginElemAddr = rdLineElemBeginAddr
  val nextLineBeginClAddr = nextLineBeginElemAddr & dramClAddrAlignMask

  //-----------------------------------------------------
  //--- Calculate current DRAM address of transaction ---
  //-----------------------------------------------------

  val rdLen = Wire(UInt((mp.lenBits + 1).W)) // read cmd transaction length. It is <= maxTransfer
  val rdLineAddr = Reg(UInt(mp.addrBits.W)) // current DRAM address of command
  when (io.start) {
    rdLineAddr := xferClInitAddr
  }.elsewhen (io.rmeCmd.fire()) {
    // when(stride) {
    //   rdLineAddr := nextLineBeginClAddr
    // }.otherwise {
      rdLineAddr := rdLineAddr + (rdLen << log2Ceil(clBytes))
    // }
  }.otherwise {
    rdLineAddr := rdLineAddr
  }

  //total load length in cachelines
  val rdLineBytes = io.size << log2Ceil(elemBytes)

  //First transaction in a line length (1st or stride)
  val maxTransfer = (1 << mp.lenBits).U // max number of pulses in transfer
  val maxTrBytes = maxTransfer << log2Ceil(clBytes)
  val rdLen1stMaxTransBytes = maxTrBytes - rdLineClBeginAddr % maxTrBytes
  // get the number of cachelines till maxTrBytes aligned address
  val rdLen1stMaxTransClNb = rdLen1stMaxTransBytes >> log2Ceil(clBytes)

  //Transaction begin mask. Number of tensors to read from right
  val rd1stPulseOffsetBytes = rdLineElemBeginAddr % clBytes.U
  assert(rd1stPulseOffsetBytes >> log2Ceil(elemBytes) <= numScalarsPerWord.U, "-F- Expecting the number of tensors to skip in CL")
  val rd1stPulseOffsetTensNb =  Wire(UInt((log2Ceil(numScalarsPerWord) + 1).W))
  rd1stPulseOffsetTensNb := rd1stPulseOffsetBytes >> log2Ceil(elemBytes)

  val rdLineClNbTmp = (rdLineBytes + rd1stPulseOffsetBytes) >> log2Ceil(clBytes)
  val rdLineClNb =
    Mux((rdLineBytes + rd1stPulseOffsetBytes) % clBytes.U === 0.U, rdLineClNbTmp, rdLineClNbTmp + 1.U)

  //Transaction end mask. Number of tensors to read from left
  val rdLastPulseBytes =  (rdLineElemBeginAddr + rdLineBytes) % clBytes.U
  assert(rdLastPulseBytes >> log2Ceil(elemBytes) <= (clBytes/elemBytes).U,
    "-F- Expecting the number of active tensors in CL")
  val rdLastPulseTensNb =  Wire(UInt((log2Ceil(clBytes/elemBytes) + 1).W))
  val rdLastPulseTensNbTmp =  rdLastPulseBytes >> log2Ceil(elemBytes)
  rdLastPulseTensNb :=  Mux(rdLastPulseTensNbTmp === 0.U, (clBytes/elemBytes).U, rdLastPulseTensNbTmp)

  //--------------------------------------
  //--- Generate data load RME command ---
  //--------------------------------------

  val rdCmdStartIdxValid = Wire(Bool()) // Command is valid
  val startIssueCmdRead = Wire(Bool()) // First transaction in size transfer
  val rdCmdStartIdx = Reg(UInt(log2Ceil(memDepth).W)) // Scratchpad data block index for the first transaction
  val commandsDone = RegInit(true.B) // Done generating RME commands
  // counts the number of CLs read in a xsize line
  val clReadIdx = Reg(UInt((io.size.getWidth + log2Ceil(elemBytes) - log2Ceil(clBytes)).W))
  val newReadRow = clReadIdx === 0.U // flags the first read of xsize

  // set how many blocks of data being loaded
  commandsDone := commandsDone
  when (io.start) {
    clReadIdx := 0.U
    commandsDone := false.B
  }.elsewhen (io.rmeCmd.fire()) {
    val nextClIdx = clReadIdx + rdLen
    clReadIdx := nextClIdx // THIS IS WHEN A NEW RME CMD HAPPENS
    when (nextClIdx === rdLineClNb) {
      commandsDone := true.B
    }
  }.otherwise {
    clReadIdx := clReadIdx
  }

  // current transaction tensors to read nb in 1st and last pulses
  val rdCmd1stPluseOffsetTensNb = Wire(rd1stPulseOffsetTensNb.cloneType)
  val rdCmdLastPluseTensNb = Wire(rdLastPulseTensNb.cloneType)
  when(newReadRow) {
    // first read in line
    rdCmd1stPluseOffsetTensNb := rd1stPulseOffsetTensNb
  }.otherwise {
    // any other read
    rdCmd1stPluseOffsetTensNb := 0.U
  }
  when (clReadIdx === rdLineClNb - rdLen) {
    // last read in line
    rdCmdLastPluseTensNb := rdLastPulseTensNb
  }.otherwise {
    // any other read
    rdCmdLastPluseTensNb := (clBytes/elemBytes).U
  }

  //when the whole size row read commands are sent, go for the next src row
  // when((clReadIdx === rdLineClNb - rdLen) && io.rmeCmd.fire()) {
  //   stride := true.B
  // }.otherwise {
  //   stride := false.B
  // }

  assert(!io.isBusy || rdLineClNb >= clReadIdx)// define how many cachelines to read at this cycle
  val clRemained = rdLineClNb - clReadIdx
  when (newReadRow) {
    when(clRemained < rdLen1stMaxTransClNb) {
      rdLen := clRemained
    }.otherwise {
      rdLen := rdLen1stMaxTransClNb
    }
  }.otherwise {
    when(clRemained < maxTransfer) {
      rdLen := clRemained
    }.otherwise {
      rdLen := maxTransfer
    }
  }
  // block index of the read data row (size).
  val totalWidth = io.size // width of scratchpad matrix in tensors

  // start to issue read cmd
  rdCmdStartIdxValid := io.isBusy && !commandsDone
  when (io.start) {
    rdCmdStartIdx := 0.U // this index is in tensors
  }.elsewhen (io.isBusy) {
    rdCmdStartIdx := rdCmdStartIdx + totalWidth
  }
  startIssueCmdRead := false.B
  when(newReadRow && rdCmdStartIdxValid) {
    startIssueCmdRead := true.B
  }

  //-------------------------------------
  //--- execute RME data load command ---
  //-------------------------------------
  val rdCmdDestElemIdx = Wire(UInt(log2Ceil(memDepth).W)) // element(tensor) size block index in a scratchpad
  val rdCmdDestElemIdxNext = Reg(rdCmdDestElemIdx.cloneType)
  rdCmdDestElemIdxNext := rdCmdDestElemIdxNext
  rdCmdDestElemIdx := rdCmdDestElemIdxNext

  val rdCmdValid = Wire(Bool())
  // the number of tensors read in transaction
  val rdCmdTransactionTensNb = (rdLen << log2Ceil(clBytes/elemBytes)) - rdCmd1stPluseOffsetTensNb
  //increment scratch pad destination index
  when(rdCmdStartIdxValid) {
    rdCmdValid := true.B
    when(startIssueCmdRead) {
      rdCmdDestElemIdx := rdCmdStartIdx
      rdCmdDestElemIdxNext:= rdCmdStartIdx + rdCmdTransactionTensNb
    }.elsewhen (io.rmeCmd.fire()) {
      // increment block position by transaction length
      rdCmdDestElemIdxNext:= rdCmdDestElemIdxNext + rdCmdTransactionTensNb
    }
  }.otherwise {
    rdCmdValid := false.B
  }

  // read-from-dram
  require(io.rmeCmd.bits.tag.getWidth >= rdCmdDestElemIdx.getWidth +
    rdCmdLastPluseTensNb.getWidth + rdCmd1stPluseOffsetTensNb.getWidth,
    s"-F- Tensor Not enough RME tag bits to store transaction" +
    s" tag. need:${rdCmdDestElemIdx.getWidth + rdCmdLastPluseTensNb.getWidth + rdCmd1stPluseOffsetTensNb.getWidth}")

  io.rmeCmd.valid := rdCmdValid
  io.rmeCmd.bits.addr := rdLineAddr
  io.rmeCmd.bits.len := rdLen - 1.U
  assert(!io.rmeCmd.valid || ((rdLen << log2Ceil(clBytes)) <= maxTrBytes - rdLineAddr % maxTrBytes),
    s"-F- DRAM page alignment failure. DRAM " +
    s"address + len overlaps mp.lenBits*memBlockSize alignment %x %x",
    rdLineAddr, rdLen)
  io.rmeCmd.bits.tag := Cat(rdCmdDestElemIdx, Cat(rdCmd1stPluseOffsetTensNb, rdCmdLastPluseTensNb))
  io.readLen := rdLen
  io.done := commandsDone
}

class CFGReadRMEDataWide(
  cfgBits: Int,
  memDepth: Int,
  debug: Boolean = false
  )(implicit p: Parameters)
    extends Module {
  val mp = p(CoreKey).memParams
  val memAddrBits = log2Ceil(memDepth)
  val wmaskWidth = mp.dataBits/cfgBits
  val clSizeRatio = mp.dataBits/cfgBits
  val io = IO(new Bundle {
    val start = Input(Bool())
    val rmeData = Flipped(Decoupled(new RMEData))
    val destData = Output(Vec(clSizeRatio, UInt(cfgBits.W)))
    val destMask = Output(Vec(clSizeRatio, Bool()))
  })

  io.rmeData.ready := true.B // always ready to read RME data

  val blkIdxWdth = log2Ceil(memDepth) // the size of scratchpad in cache lines

  //decode data destination
  val rmeTagDecode = io.rmeData.bits.tag
  val rmeTagDecodeLast = Reg(rmeTagDecode.cloneType) // store tag to identify a new burst
  val clBytes = mp.dataBits / 8 // cacheline bytes
  val elemBytes = cfgBits / 8 // bytes in tensor
  val rdDataMaskDecodeWidth = if (wmaskWidth == 1) 1 else (log2Ceil(wmaskWidth) + 1)
  val rdDataElemIdx = rmeTagDecode(rmeTagDecode.getWidth - 1, 2 * rdDataMaskDecodeWidth)
  val rdFstOffsetNb = if (rdDataMaskDecodeWidth == 0) {
    0.U
  } else {
    val readOffset  = rmeTagDecode(2 * rdDataMaskDecodeWidth - 1, rdDataMaskDecodeWidth)
    readOffset
  }
  val rdLstNb = if (rdDataMaskDecodeWidth == 0) {
    1.U
  } else {
    val readNb  = rmeTagDecode(rdDataMaskDecodeWidth - 1, 0)
    assert(!io.rmeData.valid || readNb > 0.U,"-F- Expecting some elements to read")
    readNb
  }
  val wrMask1st = if (rdDataMaskDecodeWidth == 0) {
    1.U
  } else {
    Reverse(VecInit(for(idx <- 0 until wmaskWidth) yield {
      idx.U < clSizeRatio.U - rdFstOffsetNb
    }).asUInt)
  }
  val wrMaskLast = if (rdDataMaskDecodeWidth == 0) {
    1.U
  } else {
    VecInit(for(idx <- 0 until wmaskWidth) yield {
      idx.U < rdLstNb
    }).asUInt
  }
  val rdDataElemDestIdx = Wire(UInt(memAddrBits.W)) // this is an idx  of a tensor
  val rdDataElemDestIdxNext = Reg(UInt(memAddrBits.W))
  val rdDataClDestIdx = rdDataElemDestIdx >> log2Ceil(clSizeRatio)
  val rdDataDestElemOffset = rdDataElemDestIdx % clSizeRatio.U

  val rmeTagDecodeLastValid = Wire(Bool())
  val rmeTagDecodeLastValidNext = RegNext(
    next = rmeTagDecodeLastValid,
    init = false.B)
  when(io.start) {
    rmeTagDecodeLastValid :=false.B // reset tag valid
  }.elsewhen(io.rmeData.fire()) {
    rmeTagDecodeLastValid := true.B // set tag valid on a new read
  }.otherwise {
    rmeTagDecodeLastValid := rmeTagDecodeLastValidNext // keep value
  }

  val isFirstPulse = Wire(Bool())
  val isLastPulse = io.rmeData.bits.last
  val wmaskSel =
    Mux(
      isFirstPulse && isLastPulse,
      wrMask1st & wrMaskLast,
      Mux(
        isFirstPulse,
        wrMask1st,
        Mux(
          isLastPulse,
          wrMaskLast,
          ((1 << wmaskWidth) - 1).U)))
  val wmask = Mux(io.rmeData.fire(), wmaskSel, 0.U)
  rdDataElemDestIdx := DontCare
  isFirstPulse := false.B
  when(io.rmeData.fire()) {
    when (
      !rmeTagDecodeLastValidNext ||
      ( rmeTagDecodeLastValidNext &&
        rmeTagDecode.asUInt =/= rmeTagDecodeLast.asUInt)) {

      rmeTagDecodeLast := rmeTagDecode // a new burst
      isFirstPulse := true.B
      rdDataElemDestIdx := rdDataElemIdx
      // dont incrememt first partial read pulse
      rdDataElemDestIdxNext := rdDataElemIdx + PopCount(wmask)
    }.otherwise {
      rdDataElemDestIdxNext := rdDataElemDestIdxNext + PopCount(wmask)
      rdDataElemDestIdx := rdDataElemDestIdxNext
    }
  }


  val srcData  = io.rmeData.bits.data.asTypeOf(Vec(clSizeRatio, UInt(cfgBits.W)))
  val srcOffset = Wire(Vec(clSizeRatio, UInt((log2Ceil(clSizeRatio) + 1).W)))
  val srcIdx = Wire(Vec(clSizeRatio, UInt(log2Ceil(clSizeRatio).W)))

  // D(j+d) = S(j+s)  replace i=j+d --> D(i) = S(i-d+s)
  for (i <- 0 until clSizeRatio) {
    srcOffset(i) := i.U + Mux(isFirstPulse, rdFstOffsetNb, 0.U)
    srcIdx(i) := srcOffset(i) -% rdDataDestElemOffset
    val srcIdxOH = UIntToOH(srcIdx(i))
    io.destData(i) := Mux1H(srcIdxOH,srcData)
    io.destMask(i) := Mux1H(srcIdxOH, wmask)
  }
}
