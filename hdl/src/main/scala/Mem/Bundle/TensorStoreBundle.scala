package rsat.mem.bundle.store

import chisel3._
import chisel3.util._
import rsat.axi.AXIParams
import rsat.util.config._
import rsat.ctrl.bundle.me.RMEWriteMaster
import rsat.top.bundle.tensor.TensorClient
import rsat.ctrl.ISAConstants._

class TensorStoreBundle(val mp: AXIParams, vectorSize:Int, memAddrBits:Int, tensorElemBits:Int)(implicit p: Parameters) extends Bundle {
  val start = Input(Bool())
  val done = Output(Bool())
  val inst = Input(UInt(INST_BITS.W))
  val baddr = Input(UInt(mp.addrBits.W))
  // val rme_rd = new RMEReadMaster
  val rme_wr = new RMEWriteMaster
  val tensor = new TensorClient(vectorSize, memAddrBits, tensorElemBits)

  override def cloneType =
    new TensorStoreBundle(mp, vectorSize, memAddrBits, tensorElemBits).asInstanceOf[this.type]

}