package rsat.ctrl

import scala.math.pow
import scala.math.sqrt

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.ctrl.CoreKey
import rsat.ctrl.decode.MemDecode
import rsat.ctrl.bundle.me._
import rsat.ctrl.ISAConstants._
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}
//----------------------------
//--- Generate RME commond ---
//----------------------------
// transaction TAG is a data block offset in scratchpad
// Different transactions are identified by atag change
// SAME DESTINATION SUBSEQUENT REQUESTS IN ONE INSTRUCTION LEADS TO UNDEFINED BEHAVIOR

/** case 1: Wide
*       axi_mem_data_bits >= vector_size * data_bits 
*   case 2 : Narrow
*       axi_mem_data_bits < vector_size * data_bits 
*/

//---------------------
//--- case 1: Wide ---
//---------------------
class GenRMECmdWide(
  vectorSize: Int,
  tensorElemBits: Int,
  memDepth: Int,
  debug: Boolean = false
  )(implicit p: Parameters)
    extends Module {
      
  val mp = p(CoreKey).memParams      
  val tensorSizeBits = (vectorSize*tensorElemBits)
  val clSizeRatio = mp.dataBits/tensorSizeBits
  val memAddrBits = log2Ceil(memDepth)


  val io = IO(new Bundle {
    val start = Input(Bool())
    val isBusy = Input(Bool())
    val updateState = Input(Bool())
    val canSendCmd = Input(Bool())
    val baddr = Input(UInt(mp.addrBits.W))
    val rmeCmd = Decoupled(new RMECmd)
    val readLen = Output(UInt((mp.lenBits + 1).W))
    val done = Output(Bool())
    val fstPulseDataStart = Output(UInt((log2Ceil(clSizeRatio) + 1).W))
    val lstPulseDataEnd = Output(UInt((log2Ceil(clSizeRatio) + 1).W))
    val spElemIdx = Output(UInt(memAddrBits.W))

    val ysize = Input(UInt(M_SIZE_BITS.W))
    val xsize = Input(UInt(M_SIZE_BITS.W))
    val xstride = Input(UInt(M_STRIDE_BITS.W))
    val dram_offset = Input(UInt(M_DRAM_OFFSET_BITS.W))
    val sram_offset = Input(UInt(M_SRAM_OFFSET_BITS.W))
    val xpad_0 = Input(UInt(M_PAD_BITS.W))
    val xpad_1 = Input(UInt(M_PAD_BITS.W))
    val ypad_0 = Input(UInt(M_PAD_BITS.W))
  })

  val clBytes = mp.dataBits / 8 // cacheline bytes
  val elemBytes = vectorSize * tensorElemBits / 8 // bytes in tensor
  val stride = Wire(Bool()) // flags change to the next row to read

  //----------------------------------------
  //--- Count lines of DRAM memory lines ---
  //----------------------------------------

  // set which source row of data to read. io.ysize defines the number of rows
  val dramLineIdx = Reg(UInt(io.ysize.getWidth.W)) // current row of stride read
  when (io.start) {
    dramLineIdx := 0.U // 1st row
  }.elsewhen (stride) {
    dramLineIdx := dramLineIdx + 1.U // increment row
  }.otherwise {
    dramLineIdx := dramLineIdx // stay in the row
  }

  // calculate address of DRAM memory line begin (initial/stride)
  val maskOffset = VecInit(Seq.fill(M_DRAM_OFFSET_BITS)(true.B)).asUInt
  val dramInitialAddr = (io.dram_offset << log2Ceil(elemBytes)).asTypeOf(UInt(mp.addrBits.W))
  val xferElemInitAddr = io.baddr | dramInitialAddr // SHOULD have + here?
  //aling address to CL size
  // lower bits - elem offset in a cachline
  val dramClAddrAlignNotMask = ((BigInt(1) << log2Ceil(clBytes)) - 1).U.asTypeOf(xferElemInitAddr)
  // upper bits - cacheline alinement
  val dramClAddrAlignMask = ~dramClAddrAlignNotMask
  val xferClInitAddr = xferElemInitAddr & dramClAddrAlignMask
  val rdLineElemBeginAddr = Reg(UInt(mp.addrBits.W)) // DRAM address of xsize tensors memory line
  val rdLineClBeginAddr = rdLineElemBeginAddr & dramClAddrAlignMask
  // begin of the next DRAM memory line
  val nextLineBeginElemAddr = rdLineElemBeginAddr + (io.xstride << log2Ceil(elemBytes))
  val nextLineBeginClAddr = nextLineBeginElemAddr & dramClAddrAlignMask
  when (io.start) {
    rdLineElemBeginAddr := xferElemInitAddr
  }.elsewhen (stride) {
    rdLineElemBeginAddr := nextLineBeginElemAddr
  }.otherwise {
    rdLineElemBeginAddr := rdLineElemBeginAddr
  }

  //-----------------------------------------------------
  //--- Calculate current DRAM address of transaction ---
  //-----------------------------------------------------

  val rdLen = Wire(UInt((mp.lenBits + 1).W)) // read cmd transaction length. It is <= maxTransfer
  val rdLineAddr = Reg(UInt(mp.addrBits.W)) // current DRAM address of command
  when (io.start) {
    rdLineAddr := xferClInitAddr
  }.elsewhen (io.updateState) {
    when(stride) {
      rdLineAddr := nextLineBeginClAddr
    }.otherwise {
      rdLineAddr := rdLineAddr + (rdLen << log2Ceil(clBytes))
    }
  }.otherwise {
    rdLineAddr := rdLineAddr
  }

  //total load length in cachelines
  val rdLineBytes = io.xsize << log2Ceil(elemBytes)

  //First transaction in a line length (1st or stride)
  //val rdLen1stTrans = Wire(Uint((io.xsize.getWidth + log2Ceil(elemBytes) - log2Ceil(clBytes)).W))
  val maxTransfer = (1 << mp.lenBits).U // max number of pulses in transfer
  val maxTrBytes = maxTransfer << log2Ceil(clBytes)
  val rdLen1stMaxTransBytes = maxTrBytes - rdLineClBeginAddr % maxTrBytes
  // get the number of cachelines till maxTrBytes aligned address
  val rdLen1stMaxTransClNb = rdLen1stMaxTransBytes >> log2Ceil(clBytes)

  //Transaction begin mask. Number of tensors to read from right
  val rd1stPulseOffsetBytes = rdLineElemBeginAddr % clBytes.U
  assert(rd1stPulseOffsetBytes >> log2Ceil(elemBytes) <= clSizeRatio.U,
    "-F- Expecting the number of tensors to skip in CL")
  val rd1stPulseOffsetTensNb =  Wire(UInt((log2Ceil(clSizeRatio) + 1).W))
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
  val startIssueCmdRead = Wire(Bool()) // First transaction in io.xsize transfer
  val rdCmdStartIdx = Reg(UInt(log2Ceil(memDepth).W)) // Scratchpad data block index for the first transaction
  val commandsDone = RegInit(true.B) // Done generating RME commands
  // counts the number of CLs read in a xsize line
  // val clReadIdx = RegInit(0.U((io.xsize.getWidth + log2Ceil(elemBytes) - log2Ceil(clBytes)).W))
  val clReadIdx = Reg(UInt((io.xsize.getWidth + log2Ceil(elemBytes) - log2Ceil(clBytes)).W))

  val newReadRow = clReadIdx === 0.U // flags the first read of io.xsize

  // set how many blocks of data being loaded
  commandsDone := commandsDone
  when (io.start || stride) {
    clReadIdx := 0.U
    commandsDone := false.B
  }.elsewhen (io.updateState) {
    val nextClIdx = clReadIdx + rdLen
    clReadIdx := nextClIdx // THIS IS WHEN A NEW RME CMD HAPPENS
    when (nextClIdx === rdLineClNb && dramLineIdx === io.ysize - 1.U) {
      commandsDone := true.B
    }
  }.otherwise {
    clReadIdx := clReadIdx
  }

  //when the whole xsize row read commands are sent, go for the next src row
  when((clReadIdx === rdLineClNb - rdLen) && (dramLineIdx =/= io.ysize - 1.U) && io.updateState) {
    stride := true.B
  }.otherwise {
    stride := false.B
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

  //when the whole xsize row read commands are sent, go for the next src row
  when((clReadIdx === rdLineClNb - rdLen) && (dramLineIdx =/= io.ysize - 1.U) && io.updateState) {
    stride := true.B
  }.otherwise {
    stride := false.B
  }

  // assert(!io.isBusy || rdLineClNb >= clReadIdx)// define how many cachelines to read at this cycle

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
  // block index of the read data row (xsize). Modified by zero padding
  val totalWidth = io.xsize + io.xpad_0 + io.xpad_1 // width of scratchpad matrix in tensors
  // instead of multiplying total width by ypad_0 do incremental addition.
  //Should cost ypad_0 cycles to issue 1st read cmd
  // counts src matrix with y padding rows of tensors
  val currentRowIdx = Reg(UInt((io.ysize.getWidth + io.ypad_0.getWidth).W))
  // start to issue read cmd
  rdCmdStartIdxValid := currentRowIdx >= io.ypad_0 &&
    currentRowIdx < (io.ysize + io.ypad_0) &&
    io.isBusy &&
    !commandsDone
  when (io.start) {
    currentRowIdx := 0.U
    rdCmdStartIdx := io.sram_offset + io.xpad_0 // this index is in tensors
  }.elsewhen (io.isBusy && (currentRowIdx < io.ypad_0 || stride)) {
    rdCmdStartIdx := rdCmdStartIdx + totalWidth
    currentRowIdx := currentRowIdx + 1.U
  }
  startIssueCmdRead := false.B
  when(newReadRow && rdCmdStartIdxValid) {
    startIssueCmdRead := true.B
  }

  //-------------------------------------
  //--- execute RME data load command ---
  //-------------------------------------

  require(pow(2, log2Ceil(vectorSize)) == vectorSize,
    "-F- Tensor length must be 2^. Using shift and bits to divide.")
  val blkIdxWdth = log2Ceil(memDepth) // the size of scratchpad

  // val rdCmdDestElemIdx = WireInit(0.U(memAddrBits.W)) // element(tensor) size block index in a scratchpad
  // val rdCmdDestElemIdxNext = RegInit(0.U(memAddrBits.W))//Reg(rdCmdDestElemIdx.cloneType)
  val rdCmdDestElemIdx = Wire(UInt(memAddrBits.W)) // element(tensor) size block index in a scratchpad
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
    }.elsewhen (io.updateState) {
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
  io.rmeCmd.valid := rdCmdValid && io.canSendCmd
  io.rmeCmd.bits.addr := rdLineAddr
  io.rmeCmd.bits.len := rdLen - 1.U
  assert(!io.rmeCmd.valid || ((rdLen << log2Ceil(clBytes)) <= maxTrBytes - rdLineAddr % maxTrBytes),
    s"-F- DRAM page alignment failure. DRAM " +
    s"address + len overlaps mp.lenBits*memBlockSize alignment %x %x",
    rdLineAddr, rdLen)
  io.rmeCmd.bits.tag := Cat(rdCmdDestElemIdx, Cat(rdCmd1stPluseOffsetTensNb, rdCmdLastPluseTensNb))
  io.readLen := rdLen
  io.spElemIdx := rdCmdDestElemIdx // scratchpad tensor idx
  io.fstPulseDataStart := rdCmd1stPluseOffsetTensNb // first pulse data start
  io.lstPulseDataEnd := rdCmdLastPluseTensNb // last pulse data end
  io.done := commandsDone
}

//---------------------
//--- case 2: Narrow ---
//---------------------
class GenRMECmdNarrow(
  vectorSize: Int,
  tensorElemBits: Int,
  memDepth: Int, 
  debug: Boolean = false
  )(implicit p: Parameters)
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

  val clBytes = mp.dataBits / 8 // cacheline bytes
  val elemBytes = vectorSize * tensorElemBits / 8 // bytes in tensor
  val sizeFactor = elemBytes/clBytes

  val dec = io.inst.asTypeOf(new MemDecode)

  val rdCmdExtAddr = Reg(UInt(mp.addrBits.W)) // current address in the row
  val maxTransfer = (1 << mp.lenBits).U // max number of blocks in transfer
  // from old data ctrl
  val maskOffset = VecInit(Seq.fill(M_DRAM_OFFSET_BITS)(true.B)).asUInt
  val xfer_init_addr = io.baddr | (maskOffset & (dec.dram_offset << log2Ceil(elemBytes)))
  val maxTrBytes = maxTransfer << (log2Ceil(mp.dataBits) - 3)
  //Align first transfer to maxTrBytes boundary. It occures on every dec.xsize transfer
  //all other transfers in the row will end at maxTrBytes boundary
  val firstMaxTransfer = (maxTrBytes - rdCmdExtAddr % maxTrBytes) >> (log2Ceil(mp.dataBits) - 3)


  //--------------------------------------
  //--- Generate data load RME command ---
  //--------------------------------------

  val rdCmdStartIdxValid = Wire(Bool()) // Command is valid
  val startIssueCmdRead = Wire(Bool()) // First transaction in dec.xsize transfer
  val rdCmdStartIdx = Reg(UInt(log2Ceil(memDepth).W)) // Scratchpad data block index for the first transaction
  val readLen = Wire(UInt((mp.lenBits + 1).W)) // read cmd transaction length. It is <= maxTransfer
  val commandsDone = RegInit(true.B) // Done generating RME commands
  val stride = Wire(Bool()) // flags change to the next row to read
  val blocksReadSize = (dec.xsize << log2Ceil(sizeFactor)) // how many blocks to read in a singl src row
  val blocksReadNb = Reg(blocksReadSize.cloneType)
  val rdCmdExtAddrRowBegin = Reg(UInt(mp.addrBits.W)) // starting address in the row
  val newReadRow = Reg(Bool()) // flags the first read of dec.xsize

  // set which source row of data to read. dec.ysize defines the number of rows
  val srcRowIdx = Reg(UInt(dec.ysize.getWidth.W)) // current row of stride read
  when (io.start) {
    srcRowIdx := 0.U // 1st row
  }.elsewhen (stride) {
    srcRowIdx := srcRowIdx + 1.U // increment row
  }.otherwise {
    srcRowIdx := srcRowIdx // stay in the row
  }

  // set how many blocks of data being loaded
  commandsDone := commandsDone
  when (io.start || stride) {
    blocksReadNb := 0.U
    commandsDone := false.B
  }.elsewhen (io.rmeCmd.fire()) {
    val nextBlRNb = blocksReadNb + readLen
    blocksReadNb := nextBlRNb // THIS IS WHEN A NEW RME CMD HAPPENS
    when (nextBlRNb === blocksReadSize && srcRowIdx === dec.ysize - 1.U) {
      commandsDone := true.B
    }
  }.otherwise {
    blocksReadNb := blocksReadNb
  }

  //when the whole xsize row read commands send, go for the next src row
  when((blocksReadNb === blocksReadSize - readLen) && (srcRowIdx =/= dec.ysize - 1.U) && io.rmeCmd.fire()) {
    stride := true.B
  }.otherwise {
    stride := false.B
  }

  assert(!io.isBusy || blocksReadSize >= blocksReadNb)// define how many block to read at this cycle
  val blocksRemained = blocksReadSize - blocksReadNb
  when (newReadRow) {
    when(blocksRemained < firstMaxTransfer) {
      readLen := blocksRemained
    }.otherwise {
      readLen := firstMaxTransfer
    }
  }.otherwise {
    when(blocksRemained < maxTransfer) {
      readLen := blocksRemained
    }.otherwise {
      readLen := maxTransfer
    }
  }
  // block index of the read data row (xsize). Modified by zero padding
  val totalWidth = dec.xsize + dec.xpad_0 + dec.xpad_1 // width of scratchpad matrix in tensors
  // instead of multiplying total width by ypad_0 do incremental addition.
  //Should cost ypad_0 cycles to issue 1st read cmd
  // counts src matrix with y padding rows of tensors
  val currentRowIdx = Reg(UInt((dec.ysize.getWidth + dec.ypad_0.getWidth).W))
  // start to issue read cmd
  rdCmdStartIdxValid := currentRowIdx >= dec.ypad_0 &&
    currentRowIdx < (dec.ysize + dec.ypad_0) &&
    io.isBusy &&
    !commandsDone
  when (io.start) {
    currentRowIdx := 0.U
    rdCmdStartIdx := dec.sram_offset + dec.xpad_0 // this index is in tensors
  }.elsewhen (io.isBusy && (currentRowIdx < dec.ypad_0 || stride)) {
    rdCmdStartIdx := rdCmdStartIdx + totalWidth
    currentRowIdx := currentRowIdx + 1.U
  }
  startIssueCmdRead := false.B
  when(blocksReadNb === 0.U && rdCmdStartIdxValid) {
    startIssueCmdRead := true.B
  }
  rdCmdExtAddrRowBegin := rdCmdExtAddrRowBegin

  when (io.start) {
    rdCmdExtAddr := xfer_init_addr
    rdCmdExtAddrRowBegin := xfer_init_addr
    newReadRow := true.B
  }.elsewhen (io.rmeCmd.fire()) {
    when(stride) {
      val memRow = rdCmdExtAddrRowBegin + (dec.xstride << log2Ceil(elemBytes))
      rdCmdExtAddr := memRow //  go to the next source matrix row with xstride tensors offset
      rdCmdExtAddrRowBegin := memRow
      newReadRow := true.B
    }.otherwise {
      newReadRow := false.B
      // go to the next tranaction same continous data block
      rdCmdExtAddr := rdCmdExtAddr + (readLen << (log2Ceil(mp.dataBits) - 3))
    }
  }.otherwise {
    rdCmdExtAddr := rdCmdExtAddr
    newReadRow := newReadRow
  }

  //-------------------------------------
  //--- execute RME data load command ---
  //-------------------------------------

  require(pow(2, log2Ceil(vectorSize * tensorElemBits)) == vectorSize * tensorElemBits,
    "-F- Tensor size must be 2^. Using shift and bits to divide.")
  val blkOffset = log2Ceil(sizeFactor)
  val blkIdxWdth = log2Ceil(sizeFactor * memDepth) // the size of scratchpad in blocks

  val rdCmdDestBlockIdx = Wire(UInt(blkIdxWdth.W)) // dataBits size block index in a scratchpad
  val rdCmdDestBlockIdxNext = Reg(rdCmdDestBlockIdx.cloneType) // dataBits size block index in a scratchpad
  rdCmdDestBlockIdxNext := rdCmdDestBlockIdxNext
  rdCmdDestBlockIdx := rdCmdDestBlockIdxNext

  // block position in a scratchpad
  val rdCmdValid = Wire(Bool())
  //increment scratch pad destination index
  when(rdCmdStartIdxValid) {
    rdCmdValid := true.B
    when(startIssueCmdRead) {
      rdCmdDestBlockIdx := rdCmdStartIdx << blkOffset // it is aligned by tensor size
      rdCmdDestBlockIdxNext:= rdCmdDestBlockIdx + readLen
    }.elsewhen (io.rmeCmd.fire()) {
      // increment block position by transaction length
      rdCmdDestBlockIdxNext:= rdCmdDestBlockIdxNext + readLen
    }
  }.otherwise {
    rdCmdValid := false.B
  }
  if(debug) {
    when (io.rmeCmd.fire()) {
      printf(s"[GenRMECmd] cmd data rdCmdDestBlockIdx:%b " +
        s" length:%d \n",
        rdCmdDestBlockIdx,
        readLen)
    }
  }
  // read-from-dram
  require(io.rmeCmd.bits.tag.getWidth >= rdCmdDestBlockIdx.getWidth,
    "-F- Not enough RME tag bits to store transaction tag.")
  io.rmeCmd.valid := rdCmdValid
  io.rmeCmd.bits.addr := rdCmdExtAddr
  io.rmeCmd.bits.len := readLen - 1.U
  assert(!io.rmeCmd.valid || ((readLen << log2Ceil(mp.dataBits/8)) <= (maxTrBytes - rdCmdExtAddr % maxTrBytes)),
    s"-F- DRAM page alignment failure. DRAM " +
    s"address + len overlaps mp.lenBits*memBlockSize alignment %x %x",
    rdCmdExtAddr, readLen)
  io.rmeCmd.bits.tag := rdCmdDestBlockIdx
  io.readLen := readLen
  io.done := commandsDone
}