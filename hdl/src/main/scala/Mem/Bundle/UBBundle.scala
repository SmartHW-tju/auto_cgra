package rsat.mem.bundle

import chisel3._
import chisel3.util._

class UBBundle(nIter: Int, DW: Int) extends Bundle {

    val addrStrides = Input(Vec(nIter, UInt(DW.W)))
    val addrStartAddr = Input(UInt(DW.W))

    val forRange = Input(Vec(nIter, UInt(DW.W)))
    val forDimensionality = Input(UInt(log2Ceil(nIter+1).W))    

    override def cloneType: UBBundle.this.type =
    new UBBundle(nIter, DW).asInstanceOf[this.type]
}