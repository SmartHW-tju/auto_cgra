package rsat.mem.bundle

import chisel3._
import chisel3.util._

class UnifiedBufferBundle(inPorts: Int, outPorts: Int, inDW: Int, outDW: Int, cfgDW: Int, cycleDW: Int) extends Bundle {

    // left side is mem engine, right side is PE array
    // gl2r : globle left side to right side
    // gr2l : global right side to left side

    val gl2r_en = Input(Bool())
    val gr2l_en = Input(Bool())

    val gl2r_in_ports = Flipped(ValidIO(Vec(inPorts,UInt(inDW.W))))
    val gl2r_out_ports = Vec(outPorts, DecoupledIO(UInt(outDW.W)))  

    val gr2l_out_ports = ValidIO(Vec(inPorts,UInt(inDW.W)))
    val gr2l_in_ports = Flipped(Vec(outPorts, DecoupledIO(UInt(inDW.W))))
    
    val gr2l_cycleCount = Output(UInt(cycleDW.W))

    val config = Flipped(ValidIO(UInt(cfgDW.W)))
    val flush =Input(Bool())

    val gl2r_done = Output(Bool())
    val gr2l_done = Output(Bool())

    override def cloneType: UnifiedBufferBundle.this.type =
    new UnifiedBufferBundle(inPorts, outPorts, inDW, outDW, cfgDW, cycleDW).asInstanceOf[this.type]
}