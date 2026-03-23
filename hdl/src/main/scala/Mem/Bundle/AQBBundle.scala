package rsat.mem.bundle

import chisel3._
import chisel3.util._


class AQBBundle(inPorts: Int, outPorts: Int, inDW: Int, outDW: Int, cfgDW: Int) extends Bundle {

    val en = Input(Bool())
    val input_ports = Flipped(Vec(inPorts, DecoupledIO(UInt(inDW.W))))
    val output_ports = ValidIO(Vec(outPorts,UInt(outDW.W)))//DecoupledIO(UInt(outDW.W))
    val config = Flipped(ValidIO(UInt(cfgDW.W)))
    val flush =Input(Bool())
    val done = Output(Bool())
    override def cloneType: AQBBundle.this.type =
    new AQBBundle(inPorts, outPorts, inDW, outDW, cfgDW).asInstanceOf[this.type]
}