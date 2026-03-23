package rsat.comp.bundle

import chisel3._
import chisel3.util._

class VecDecoupledConfBundle(nIn:Int, nOut:Int, w:Int,conf_w:Int)
  extends EnabledVecDecoupledBundle(nIn, nOut, w){
  val config = Flipped(ValidIO(UInt(conf_w.W)))

  override def cloneType: VecDecoupledConfBundle.this.type =
    new VecDecoupledConfBundle(nIn, nOut, w, conf_w).asInstanceOf[this.type]
}