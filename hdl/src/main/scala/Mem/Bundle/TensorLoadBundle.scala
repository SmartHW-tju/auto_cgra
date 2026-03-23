package rsat.mem.bundle.load

import chisel3._
import chisel3.util._
import rsat.axi.AXIParams
import rsat.util.config._
import rsat.ctrl.bundle.me.RMEReadMaster
import rsat.top.bundle.tensor.TensorClient
import rsat.ctrl.ISAConstants._

class TensorLoadBundle(val mp: AXIParams, vectorSize:Int, memAddrBits:Int, tensorElemBits:Int)(implicit p: Parameters) extends Bundle {
  val start = Input(Bool())
  val done = Output(Bool())
  val inst = Input(UInt(INST_BITS.W))
  val baddr = Input(UInt(mp.addrBits.W))
  val rme_rd = new RMEReadMaster
  val tensor = new TensorClient(vectorSize, memAddrBits, tensorElemBits)

  override def cloneType =
    new TensorLoadBundle(mp, vectorSize, memAddrBits, tensorElemBits).asInstanceOf[this.type]

}