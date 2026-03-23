package rsat.mem.bundle

import chisel3._
import chisel3.util._

class AggBundle(inPorts: Int, outPorts: Int, inDW: Int, outDW: Int, cfgDW: Int) extends Bundle {

    // val en = Input(Bool())
    // val writeEnable = Input(Bool())
    // val readEnable = Input(Bool())
    // val flush =Input(Bool())
    // val input_ports = Flipped(Vec(nPorts, DecoupledIO(UInt(inDW.W))))
    // val output_ports = DecoupledIO(UInt(outDW.W))
    // val config = Flipped(ValidIO(UInt(cfgDW.W)))
    // val writeDone = Vec(nPorts, Output(Bool()))
    // val readDone = Vec(nPorts, Output(Bool()))

    val en = Input(Bool())
    val input_ports = Flipped(Vec(inPorts, DecoupledIO(UInt(inDW.W))))
    val output_ports = ValidIO(Vec(outPorts,UInt(inDW.W)))//DecoupledIO(UInt(outDW.W))
    val config = Flipped(ValidIO(UInt(cfgDW.W)))
    val flush =Input(Bool())
    val done = Output(Bool())
    
    override def cloneType: AggBundle.this.type =
    new AggBundle(inPorts, outPorts, inDW, outDW, cfgDW).asInstanceOf[this.type]
}