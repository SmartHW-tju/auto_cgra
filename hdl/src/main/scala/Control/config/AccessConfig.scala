package rsat.ctrl.config

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.util.genericbundle.GenericParameterizedBundle


case class AccessParams() {
  val writeDelay: Int = 1
  val readIdxDelay: Int = 2
  val rmeDataDeleay: Int = 2
  val mem_latency: Int = 2
  val isFPGA: Boolean = false
}

/** AccessBase. Parametrize base class. */
abstract class AccessBase(implicit p: Parameters) extends GenericParameterizedBundle(p)
