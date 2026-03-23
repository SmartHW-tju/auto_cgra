package rsat.mem.bundle

import chisel3._
import chisel3.util._

class TQBBundle(inPorts: Int, outPorts: Int, inDW: Int, outDW: Int, cfgDW: Int) extends Bundle {

    val en = Input(Bool())
    val flush =Input(Bool())
    val input_ports = Flipped(ValidIO(Vec(inPorts,UInt(inDW.W))))//Flipped(ValidIO(UInt(inDW.W)))
    val output_ports = Vec(outPorts, DecoupledIO(UInt(outDW.W)))
    val config = Flipped(ValidIO(UInt(cfgDW.W)))
    val done = Output(Bool())

    override def cloneType: TQBBundle.this.type =
    new TQBBundle(inPorts, outPorts, inDW, outDW, cfgDW).asInstanceOf[this.type]
}