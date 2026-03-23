package rsat.ctrl.bundle.ctrl

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.axi._
import rsat.mem.config._
import rsat.ctrl.CoreKey

/** CtrlMaster.
 *
 * This is the master interface used by Ctrl in the CtrlShell to control
 * the Core unit.
 */
class CtrlMaster(allPtrs:Int=7)(implicit p: Parameters) extends Bundle {
  val vp = p(CoreKey).ctrlParams
  val mp = p(CoreKey).memParams
  val start = Output(Bool())
  val finish = Input(Bool())
  val idle = Input(Bool())
  val ecnt = Vec(vp.nECnt, Flipped(ValidIO(UInt(vp.regBits.W))))
  val vals = Output(Vec(vp.nVals, UInt(vp.regBits.W)))
  val ptrs = Output(Vec(allPtrs, UInt(mp.addrBits.W)))
  val ucnt = Vec(vp.nUCnt, Flipped(ValidIO(UInt(vp.regBits.W))))
  // val size = Output(Vec(vp.nSize, UInt(mp.addrBits.W)))
}

/** CtrlClient.
 *
 * This is the client interface used by the Core module to communicate
 * to the Ctrl in the VTAShell.
 */
class CtrlClient(allPtrs:Int=7)(implicit p: Parameters) extends Bundle {
  val vp = p(CoreKey).ctrlParams
  val mp = p(CoreKey).memParams
  val start = Input(Bool())
  val finish = Output(Bool())
  val idle = Output(Bool())
  val ecnt = Vec(vp.nECnt, ValidIO(UInt(vp.regBits.W)))
  val vals = Input(Vec(vp.nVals, UInt(vp.regBits.W)))
  val ptrs = Input(Vec(allPtrs, UInt(mp.addrBits.W)))
  // val size = Input(Vec(vp.nSize, UInt(mp.addrBits.W)))
  val ucnt = Vec(vp.nUCnt, ValidIO(UInt(vp.regBits.W)))
}