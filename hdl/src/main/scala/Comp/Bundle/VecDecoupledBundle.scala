package rsat.comp.bundle

import chisel3._
import chisel3.util._


class VecDecoupledBundle(nIn:Int, nOut:Int, w:Int) extends Bundle {
  val input_ports =
    Flipped(Vec(nIn, DecoupledIO(UInt(w.W))))
  val output_ports =
    Vec(nOut, DecoupledIO(UInt(w.W)))
  override def cloneType: VecDecoupledBundle.this.type =
    new VecDecoupledBundle(nIn, nOut, w).asInstanceOf[this.type]
}
