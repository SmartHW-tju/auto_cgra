package rsat.mem.bundle

import chisel3._
import chisel3.util._
import rsat.top.bundle.tensor.TensorClient


class SPMBundle(nPorts: Int, dataBits: Int, cfgBits: Int, addrBits: Int) extends Bundle {
    val input_ports = new TensorClient(nPorts, addrBits:Int, dataBits)
    val output_ports = Vec(nPorts, DecoupledIO(UInt(dataBits.W)))
    val config = Flipped(ValidIO(UInt(cfgBits.W)))
    val writeDone = Vec(nPorts, Output(Bool()))
    val readDone = Vec(nPorts, Output(Bool()))

    override def cloneType: SPMBundle.this.type =
    new SPMBundle(nPorts, dataBits, cfgBits, addrBits).asInstanceOf[this.type]
}