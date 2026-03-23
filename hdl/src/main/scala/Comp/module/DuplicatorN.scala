package rsat.comp.module

import chisel3._
import chisel3.util._
import scala.collection.mutable

class DuplicatorN (num_output: Int,data_width:Int)
  extends Module{
  val io = IO(
    new Bundle{
      val en = Input(Bool())
      val input_port = Flipped(DecoupledIO(UInt(data_width.W)))
      val output_ports = Vec(num_output, DecoupledIO(UInt(data_width.W)))
    }
  )

  private val enable = io.en

  // Broadcast the data bits
  io.output_ports.foreach { output_port =>
    output_port.bits := Mux(enable, io.input_port.bits, 0.U)
  }

  // Broadcast the data valid bit
  io.output_ports.foreach { output_port =>
    output_port.valid := Mux(enable, io.input_port.valid, false.B)
  }

  // When all downstream are ready (AND)
  // then tell upstream that ready
  // io.input_port.ready := Mux(enable, readyVec.reduce(_ || _), false.B)
  io.input_port.ready := Mux(enable, io.output_ports.map(_.ready).reduce(_ || _), false.B)
}
//   // Broadcast the data bits
//   for(output_bits <- io.output_ports.map(_.bits)){
//     output_bits := Mux(enable, io.input_port.bits, 0.U)
//   }

//   // Broadcast the data valid bit
//   for(output_valid <- io.output_ports.map(_.valid)){
//     output_valid := Mux(enable, io.input_port.valid, false.B)
//   }

//   // When all downstream are ready (AND)
//   // then tell upstream that ready
//   io.input_port.ready := Mux(enable, io.output_ports.map(_.ready).reduce(_ || _), false.B)

// }

object GenDupN extends App{
  (new chisel3.stage.ChiselStage).emitVerilog(new DuplicatorN(3,64))
}