package rsat.util

import chisel3._
import chisel3.util._

import scala.annotation.tailrec

/** A module which postpones the input date for "latency" clock cycles.
 *
 * @param w the data width
 */
class RegNextN(w: Int, length: Int, reg_num: Int) extends Module {
  val io = IO(new Bundle {
    val latency = Input(UInt((length).W))
    val input = Input(UInt(w.W))
    val out = Output(UInt(w.W))
  })
  val regArray = RegInit(VecInit(Seq.fill(reg_num)(0.U(w.W))))
  val posReg = RegInit(0.U(length.W))

  when(io.latency > 0.U) {
    io.out := regArray(posReg - io.latency)
    regArray(posReg) := io.input
  }.otherwise {
    io.out := io.input
  }
  posReg := posReg + 1.U

}

object RegUtil {

  @tailrec
  def RegEnableN[T <: Data](d: T, e: Bool, stage: Int, acc: List[T] = Nil): List[T] = {
    require(stage >= 0, s"Number of stage should not be negative, but it is $stage")
    if (stage > 0) {
      val nxt: T = RegEnable(d, 0.U.asTypeOf(chiselTypeOf(d)), e)
      RegEnableN(nxt, e, stage - 1, acc :+ nxt)
    } else acc
  }

  @tailrec
  def RegNextN[T <: Data](d: T, stage: Int, acc: List[T] = Nil): List[T] = {
    require(stage >= 0, s"Number of stage should not be negative, but it is $stage")
    if (stage > 0) { val nxt: T = RegNext(d); RegNextN(nxt, stage - 1, acc :+ nxt) }
    else acc
  }
}
