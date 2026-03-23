package rsat.ctrl.bundle

import chisel3._
import chisel3.util._
import rsat.axi.AXIParams
import rsat.ctrl.config.CtrlParams
import rsat.util.config._
import rsat.ctrl.bundle.me.RMEReadMaster
import rsat.ctrl.ISAConstants._

class FetchInstBundle(val mp: AXIParams, val vp: CtrlParams)(implicit p: Parameters) extends Bundle {
  val launch = Input(Bool())
  val ins_baddr = Input(UInt(mp.addrBits.W))
  val ins_count = Input(UInt(vp.regBits.W))
  val rme_rd = new RMEReadMaster
  val inst = new Bundle {
    val ld = Decoupled(UInt(INST_BITS.W))
    val co = Decoupled(UInt(INST_BITS.W))
    val st = Decoupled(UInt(INST_BITS.W))
  }
  override def cloneType =
    new FetchInstBundle(mp, vp).asInstanceOf[this.type]
}