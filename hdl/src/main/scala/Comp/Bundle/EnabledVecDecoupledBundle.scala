package rsat.comp.bundle

import chisel3._
import chisel3.util._

class EnabledVecDecoupledBundle(nIn:Int, nOut:Int, w:Int) extends Bundle {
  val en = Input(Bool()) // Enable

  // Input
  val input_ports =
    Flipped(Vec(nIn, DecoupledIO(UInt(w.W))))

  // Output
  val output_ports =
    Vec(nOut, DecoupledIO(UInt(w.W)))

  override def cloneType: EnabledVecDecoupledBundle.this.type =
    new EnabledVecDecoupledBundle(nIn, nOut, w).asInstanceOf[this.type]
}