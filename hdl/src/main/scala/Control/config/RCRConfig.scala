package rsat.ctrl.config

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.util.genericbundle.GenericParameterizedBundle

/** RSAT Contral Register(Ctrl) parameters.
 *
 * These parameters are used on Ctrl interfaces and modules.
 */
case class CtrlParams() {
  val nCtrl = 4 /** the control requirements for XRT-Managed Kernels */
  val nECnt = 1
  val nVals = 2
  val nPtrs = 9
  val nUCnt = 2
  val nSize = 2
  val regBits = 32
}

/** CtrlBase. Parametrize base class. */
abstract class CtrlBase(implicit p: Parameters) extends GenericParameterizedBundle(p)
