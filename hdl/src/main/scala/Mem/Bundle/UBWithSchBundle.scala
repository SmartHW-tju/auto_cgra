package rsat.mem.bundle

import chisel3._
import chisel3.util._

class UBWithSchBundle(nIter: Int, DW: Int, SchDW: Int) extends UBBundle(nIter, DW) {

    // val addrStrides = Input(Vec(nIter, UInt(DW.W)))
    // val addrStartAddr = Input(UInt(DW.W))

    // val forRange = Input(Vec(nIter, UInt(DW.W)))
    // val forDimensionality = Input(UInt(log2Ceil(nIter+1).W))    

    val schStrides = Input(Vec(nIter, UInt(SchDW.W)))
    val schStartAddr = Input(UInt(SchDW.W))        

    override def cloneType: UBWithSchBundle.this.type =
    new UBWithSchBundle(nIter, DW, SchDW).asInstanceOf[this.type]
}