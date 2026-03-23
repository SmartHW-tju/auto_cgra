package rsat.mem.bundle

import chisel3._
import chisel3.util._

class UBAddrBundle(nIter: Int, DW: Int) extends Bundle {
    val addrStrides = Input(Vec(nIter, UInt(DW.W)))
    val addrStartAddr = Input(UInt(DW.W))

    override def cloneType: UBAddrBundle.this.type =
    new UBAddrBundle(nIter, DW).asInstanceOf[this.type]
}