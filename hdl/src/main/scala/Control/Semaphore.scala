package rsat.ctrl

import chisel3._
import chisel3.util._

/** Semaphore.
 *
 * This semaphore is used instead of push/pop fifo, used in the initial
 * version of rsat. This semaphore is incremented (spost) or decremented (swait)
 * depending on the push and pop fields on instructions to prevent RAW and WAR
 * hazards.
 */
class Semaphore(counterBits: Int = 1, counterInitValue: Int = 1) extends Module {
  val io = IO(new Bundle {
    val spost = Input(Bool())
    val swait = Input(Bool())
    val sready = Output(Bool())
  })
  val cnt = RegInit(counterInitValue.U(counterBits.W))
  when(io.spost && !io.swait && cnt =/= ((1 << counterBits) - 1).asUInt) {
    cnt := cnt + 1.U
  }
  when(!io.spost && io.swait && cnt =/= 0.U) { cnt := cnt - 1.U }
  io.sready := cnt =/= 0.U
}
