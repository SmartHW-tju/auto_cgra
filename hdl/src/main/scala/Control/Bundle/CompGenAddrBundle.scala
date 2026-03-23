package rsat.ctrl.bundle

import chisel3._
import chisel3.util._

class CompGenAddrBundle(memAddrBits: Int, cycleCountBits:Int, configBits: Int, num_Ports: Int, port_DW: Int)extends Bundle {
  
    val dataValid = Input(Bool())
    val en = Input(Bool())
    val flush = Input(Bool())
    val cycleCount = Input(UInt(cycleCountBits.W))
    val idx = ValidIO(UInt(memAddrBits.W))
    val config = Flipped(ValidIO(UInt(configBits.W)))

    val input_ports = Flipped(ValidIO(Vec(num_Ports,UInt(port_DW.W))))
    val output_ports = ValidIO(Vec(num_Ports,UInt(port_DW.W)))

    // val done = Output(Bool())
  override def cloneType = new CompGenAddrBundle(memAddrBits, cycleCountBits, configBits, num_Ports, port_DW).asInstanceOf[this.type]
}
