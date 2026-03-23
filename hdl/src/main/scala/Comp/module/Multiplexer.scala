package rsat.comp.module

import chisel3._
import chisel3.util._

class Multiplexer(width: Int, numIn: Int) extends Module {
 val io = IO(new Bundle {
    val config = Input(UInt(log2Ceil(numIn+1).W))
    val input_ports = Flipped(Vec(numIn, DecoupledIO(UInt(width.W))))
    val output_ports = DecoupledIO(UInt(width.W))
  })
  
  if(numIn > 1){
      // Mux Bits
    val muxBitsLUT = for(idx <- 0 until numIn)yield{
      (idx.U, io.input_ports(idx).bits)
    }
    val bits = MuxLookup(io.config, 0.U, muxBitsLUT)
    io.output_ports.bits := RegNext(bits)

    // Mux Valid
    val muxValidLUT = for(idx <- 0 until numIn)yield{
        (idx.U, io.input_ports(idx).valid)
    }
    val valid = MuxLookup(io.config, false.B, muxValidLUT)
    io.output_ports.valid := RegNext(valid)

    // Mux Ready
    for (idx <- 0 until numIn){
        io.input_ports(idx).ready := Mux(io.config === idx.U, io.output_ports.ready, false.B)
    }
  }else{
      io.output_ports.bits := RegNext(io.input_ports.head.bits)
      io.output_ports.valid := RegNext(io.input_ports.head.valid)
      io.input_ports.head.ready := io.output_ports.ready
  }

  // val mapTable = (0 until numIn).map { i => i.U -> io.input_ports(i).bits }
  // val bits = MuxLookup(io.config, 0.U(width.W), mapTable)

  // io.output_ports.bits := RegNext(bits)
  // io.output_ports.valid := RegNext(io.input_ports(io.config).valid)

  // for(i <- 0 until numIn){
  //   io.input_ports(i).ready := Mux(i.U === io.config, io.output_ports.ready, false.B)
  // }

  // io.input_ports.foreach(_.ready := io.output_ports.ready)
}