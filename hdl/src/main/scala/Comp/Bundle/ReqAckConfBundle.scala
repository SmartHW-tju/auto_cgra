package rsat.comp.bundle

import chisel3._
import chisel3.util._

case class ReqAckConfBundle(ww:Int) extends Bundle {
  val valid = Output(Bool())
  val bits = Output(UInt(ww.W))
  val ready = Input(Bool())
  val config = Output(Bool())

  override def cloneType: ReqAckConfBundle.this.type = ReqAckConfBundle(ww).asInstanceOf[this.type]
}