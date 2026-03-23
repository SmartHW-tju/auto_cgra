package rsat.ctrl

import scala.math.pow

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.ctrl.CoreKey
import rsat.ctrl.decode.MemDecode
import rsat.ctrl.ISAConstants._

//-------------------------
//--- Fill zero padding ---
//-------------------------

//----------------------------------------------------------------------------
// Fill tensors with zeros is padding is defined
// stride must be used (xstride and ysize) if xpad_0 or xpad_1
// are not zero and matrix xas more than one row of tensors
// zp states enoumerate different types of padding blocks
// TOP - width = dec.xpad_0 + dec.xstride + dec.xpad_1; height = dec.ypad_0
// LEFT - width = dec.xpad_0; height = dec.ysize
// RIGHT - width = dec.xpad_1; height = dec.ysize
// BOT - width = dec.xpad_0 + dec.xstride + dec.xpad_1; height = dec.ypad_1
// BOTH - LEFT+RIGHT
// SKIP - dec.xpad_0 == 0 && dec.xpad_1

//Fill algorithm fills row by row from TOP then sides, then BOT
//----------------------------------------------------------------------------
class ZeroPadding(
  memDepth: Int, 
  debug: Boolean = false
  )(implicit p: Parameters) extends Module {
  val mp = p(CoreKey).memParams
  val io = IO(new Bundle {
    val canWriteMem  = Input(Bool())
    val inst = Input(UInt(INST_BITS.W))
    val tensorIdx = Output(ValidIO(UInt(log2Ceil(memDepth).W)))
    val start  = Input(Bool())
    val done   = Output(Bool())
  })

  val dec = io.inst.asTypeOf(new MemDecode)

  val isZeroPadWrite = Wire(Bool()) // Store zero filled tensor, zpDestIdx is valid
  val zpDestIdx = Wire(dec.sram_offset.cloneType) // Tensor index
  val sZpIdle :: sZpTop :: sZpSideLeft :: sZpSideRight :: sZpSideBoth :: sZpSideSkip :: sZpBot :: Nil =
    Enum(7)
  val zpState = RegInit(sZpIdle)
  val paddingDone = zpState === sZpIdle // Done filling zero tensors
  val zpColIdx = Reg(UInt((dec.xpad_0.getWidth + dec.xsize.getWidth + dec.xpad_1.getWidth).W))
  val zpNewFillBlock = Wire(Bool()) // separate new fill block <-> inside block  row change and column idx calculation
  // Define padding area iterators
  val zpRowIdx = Reg(UInt((dec.ypad_0.getWidth + dec.ysize.getWidth + dec.ypad_1.getWidth).W)) // current padding row
  // current padding column
  val zpDestRowOffset = Reg(dec.sram_offset.cloneType) // one-dimentional offset for zpRowIdx
  zpRowIdx := zpRowIdx
  zpColIdx := zpColIdx
  zpDestRowOffset := zpDestRowOffset
  zpNewFillBlock := false.B

  //state change val
  val zpLastDataRow = zpRowIdx === dec.ypad_0 + dec.ysize - 1.U
  val zpTopLastIdx = dec.xpad_0 + dec.xsize + dec.xpad_1 - 1.U // last index of total width
  val zpWideLineEnd = (zpState === sZpSideBoth || zpState === sZpSideRight) && zpColIdx === zpTopLastIdx
  val zpNarwLineEnd = zpState === sZpSideLeft && zpColIdx === dec.xpad_0 - 1.U
  val zpFillLineEnd = zpWideLineEnd || zpNarwLineEnd

  when(io.start) {
    zpRowIdx := 0.U
    zpDestRowOffset := dec.sram_offset

    zpColIdx := 0.U
    when(dec.xpad_0 === 0.U && dec.xpad_1 =/= 0.U && dec.ypad_0 === 0.U) {
      zpColIdx := dec.xpad_0 + dec.xsize
    }
    when(dec.ypad_0 =/= 0.U) {
      zpState := sZpTop
    }.elsewhen(dec.xpad_0 =/= 0.U && dec.xpad_1 === 0.U) {
      zpState := sZpSideLeft
    }.elsewhen(dec.xpad_0 === 0.U && dec.xpad_1 =/= 0.U) {
      zpState := sZpSideRight
    }.elsewhen(dec.xpad_0 =/= 0.U && dec.xpad_1 =/= 0.U) {
      zpState := sZpSideBoth
    }.elsewhen(dec.ypad_1 =/= 0.U) {
      zpState := sZpSideSkip
    }.otherwise {
      zpState := sZpIdle // nothing to fill
    }
  }.elsewhen(
    io.canWriteMem &&
    zpState  === sZpTop &&
    zpRowIdx === dec.ypad_0 - 1.U &&  /*we know ypad_0 > 0 */
    zpColIdx === zpTopLastIdx) {
    zpNewFillBlock := true.B

    zpColIdx := 0.U
    when(dec.xpad_0 === 0.U && dec.xpad_1 =/= 0.U) {
      zpColIdx := dec.xpad_0 + dec.xsize
    }
    when(dec.xpad_0 =/= 0.U && dec.xpad_1 === 0.U) {
      zpState := sZpSideLeft
    }.elsewhen(dec.xpad_0 === 0.U && dec.xpad_1 =/= 0.U) {
      zpState := sZpSideRight
    }.elsewhen(dec.xpad_0 =/= 0.U && dec.xpad_1 =/= 0.U) {
      zpState := sZpSideBoth
    }.elsewhen(dec.ypad_1 =/= 0.U) {
      zpState := sZpSideSkip
    }.otherwise {
      zpState := sZpIdle // nothing to fill
    }
  }.elsewhen(
    zpLastDataRow &&  // last row before ypad_1
    ( (zpFillLineEnd && io.canWriteMem) || // last zero tensor in xpad_0 or xpad_1
      zpState === sZpSideSkip)) /* no padding in data rows */ {

    zpNewFillBlock := true.B

    when(dec.ypad_1 =/= 0.U) { // also no dec.xpad_1 no xpad_0
      zpColIdx := 0.U // first index for ypad_1 area
      zpState := sZpBot // if more padding is needed go to count data rows
    }.otherwise {
      zpState := sZpIdle // nothing to fill
    }
  }.elsewhen(
    io.canWriteMem &&
    zpState  === sZpBot &&
    zpRowIdx === dec.ypad_0 + dec.ysize + dec.ypad_1 - 1.U &&  /*we know ypad_1 > 0 */
    zpColIdx === zpTopLastIdx) {
    zpNewFillBlock := true.B

    zpColIdx := 0.U
    zpState := sZpIdle
  }.otherwise {
    zpState := zpState
  }
  // allowed to  write memory when data reader is inactive
  isZeroPadWrite := zpState =/= sZpIdle && zpState =/= sZpSideSkip && io.canWriteMem
  zpDestIdx := zpDestRowOffset + zpColIdx

  //increment row
  // and set zpColIdx on a row change
  val incrementRow = Wire(Bool())
  incrementRow := false.B
  when(
    ((((zpState === sZpTop || zpState === sZpSideBoth || zpState === sZpSideRight || zpState === sZpBot) &&
      zpColIdx === zpTopLastIdx) ||
    (zpState === sZpSideLeft  && zpColIdx === dec.xpad_0 - 1.U))&& io.canWriteMem) ||
    zpState === sZpSideSkip) {

    zpDestRowOffset := zpDestRowOffset + zpTopLastIdx + 1.U // count rows in one-dimentional destination matrix
    zpRowIdx := zpRowIdx + 1.U
    incrementRow := true.B
    when(!zpNewFillBlock) { // column may be reset on block type change
      when(zpState === sZpSideRight) {
        zpColIdx := dec.xpad_0 + dec.xsize
      }.otherwise {
        zpColIdx := 0.U
      }
    }
  }

  //increment column if it is not done on block change or row in block change
  when(isZeroPadWrite && !zpNewFillBlock && !incrementRow) {
    when(zpState === sZpSideBoth && zpColIdx === dec.xpad_0 - 1.U) {
      zpColIdx := zpColIdx + dec.xsize + 1.U// skip data tensors

    }.otherwise {
      zpColIdx := zpColIdx + 1.U
    }
  }
  io.done := zpState === sZpIdle
  io.tensorIdx.valid := isZeroPadWrite
  io.tensorIdx.bits := zpDestIdx
}