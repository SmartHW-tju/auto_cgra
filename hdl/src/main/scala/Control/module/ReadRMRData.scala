package rsat.ctrl

import scala.math.pow

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.ctrl.bundle.me._
import rsat.ctrl.ISAConstants._
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}

//---------------------
//--- Read RME data ---
//---------------------
//----------------------------------------------------------------------------
// Read RME data. Generate Memory index and data
// transaction TAG is a data block offset in scratchpad
// Different transactions are identified by atag change
// SAME DESTINATION SUBSEQUENT REQUESTS IN ONE INSTRUCTION LEADS TO UNDEFINED BEHAVIOR
//----------------------------------------------------------------------------
/** case 1: Wide
*       axi_mem_data_bits >= vector_size * data_bits 
*   case 2 : Narrow
*       axi_mem_data_bits < vector_size * data_bits 
*/

//---------------------
//--- case 1: Wide ---
//---------------------
class ReadRMEDataWide(
  vectorSize: Int,
  tensorElemBits: Int,
  memDepth: Int,
  debug: Boolean = false
  )(implicit p: Parameters)
    extends Module {
  val mp = p(CoreKey).memParams
  val tensorSizeBits = (vectorSize*tensorElemBits)
  val memAddrBits = log2Ceil(memDepth)
  val wmaskWidth = mp.dataBits/tensorSizeBits
  val clSizeRatio = mp.dataBits/tensorSizeBits
  val io = IO(new Bundle {
    val start = Input(Bool())
    val rmeData = Flipped(Decoupled(new RMEData))
    val destIdx  = Output(Vec(clSizeRatio, UInt(memAddrBits.W)))
    val destData = Output(Vec(clSizeRatio, UInt(tensorSizeBits.W)))
    val destMask = Output(Vec(clSizeRatio, Bool()))
  })

  io.rmeData.ready := true.B // always ready to read RME data

  val blkIdxWdth = log2Ceil(memDepth) // the size of scratchpad in cache lines

  //decode data destination
  val rmeTagDecode = io.rmeData.bits.tag
  val rmeTagDecodeLast = Reg(rmeTagDecode.cloneType) // store tag to identify a new burst
  val clBytes = mp.dataBits / 8 // cacheline bytes
  val elemBytes = tensorSizeBits / 8 // bytes in tensor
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


  val srcData  = io.rmeData.bits.data.asTypeOf(Vec(clSizeRatio, UInt(tensorSizeBits.W)))
  val srcOffset = Wire(Vec(clSizeRatio, UInt((log2Ceil(clSizeRatio) + 1).W)))
  val srcIdx = Wire(Vec(clSizeRatio, UInt(log2Ceil(clSizeRatio).W)))

  // D(j+d) = S(j+s)  replace i=j+d --> D(i) = S(i-d+s)
  for (i <- 0 until clSizeRatio) {
    srcOffset(i) := i.U + Mux(isFirstPulse, rdFstOffsetNb, 0.U)
    srcIdx(i) := srcOffset(i) -% rdDataDestElemOffset
    val srcIdxOH = UIntToOH(srcIdx(i))
    io.destData(i) := Mux1H(srcIdxOH,srcData)
    io.destMask(i) := Mux1H(srcIdxOH, wmask)

    //if dest offset overflow, incr that dest idx
    val incrIdx = if (clSizeRatio == 1 ) {
      0.U
    } else {
      Mux(srcOffset(i) >= rdDataDestElemOffset, 0.U, 1.U)
    }
    io.destIdx(i) := rdDataClDestIdx + incrIdx
  }
}

//---------------------
//--- case 2: Narrow ---
//---------------------
class ReadRMEDataNarrow(
  vectorSize: Int,
  tensorElemBits: Int,
  memDepth: Int,
  debug: Boolean = false
  )(implicit p: Parameters)
    extends Module {
  val mp = p(CoreKey).memParams
  val memAddrBits = log2Ceil(memDepth)
  val tensorSizeBits = vectorSize * tensorElemBits
  val tsSizeRatio = tensorSizeBits / mp.dataBits
  val io = IO(new Bundle {
    val start = Input(Bool())
    val rmeData = Flipped(Decoupled(new RMEData))
    val idx = Output(UInt(memAddrBits.W))
    val col = Output(UInt(log2Ceil(tsSizeRatio).W))
  })

  io.rmeData.ready := true.B // always ready to read RME data

  require(pow(2, log2Ceil(tensorSizeBits)) == tensorSizeBits,
    "-F- Tensor bit size must be 2^. Using shift and bits to divide.")
  require(tsSizeRatio >= 1,
    "-F- Tensor bit size must equal or greater than read puls width.")

  val blkOffsetWidth = log2Ceil(tsSizeRatio)


  val rdDataDestCol = Wire(UInt(blkOffsetWidth.W)) // this is an index of a cl in a tensor
  val rdDataDestIdx = Wire(UInt(M_SRAM_OFFSET_BITS.W)) // this is an index of a tensor
  io.rmeData.ready := true.B // always ready to read RME data

  //decode data destination
  val rmeTagDecode = io.rmeData.bits.tag
  val rmeTagDecodeLast = Reg(rmeTagDecode.cloneType) // store tag to identify a new burst
  val rdDataIdx = rmeTagDecode(rmeTagDecode.getWidth - 1, blkOffsetWidth)
  val rdDataCol = if (tsSizeRatio == 1) 0.U else rmeTagDecode(blkOffsetWidth - 1, 0)
  val rdDataDestColNext = Reg(rdDataDestCol.cloneType) // this is an index in a col in tensor
  val rdDataDestIdxNext = Reg(UInt(M_SRAM_OFFSET_BITS.W)) // this is an index of a tensor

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
  rdDataDestCol := DontCare
  rdDataDestIdx := DontCare
  when(io.rmeData.fire()) {
    when (
      !rmeTagDecodeLastValidNext ||
      ( rmeTagDecodeLastValidNext &&
        rmeTagDecode.asUInt =/= rmeTagDecodeLast.asUInt)) {

      rmeTagDecodeLast := rmeTagDecode // a new burst
      rdDataDestCol := rdDataCol
      rdDataDestIdx := rdDataIdx
      rdDataDestColNext := rdDataCol + 1.U //increment col in tensor
      rdDataDestIdxNext := rdDataIdx
    }.otherwise {
      rdDataDestCol := rdDataDestColNext //continue burst read
      rdDataDestColNext := rdDataDestColNext + 1.U //increment col in tensor
      rdDataDestIdx := rdDataDestIdxNext
      when(rdDataDestCol === (tsSizeRatio - 1).U) {
        rdDataDestIdxNext := rdDataDestIdxNext + 1.U //increment tensor index
      }
    }
    if (p(VerifKey).trace) {
      when(rdDataDestCol === rdDataCol && rdDataDestIdx === rdDataIdx) {
        trace_mgr.Event(s"LD_SRAM", " %x %x", rdDataDestIdx, rdDataDestCol)
      }
    }
  }

  io.idx := rdDataDestIdx
  io.col := rdDataDestCol
}