package rsat.mem.module

import chisel3._
import chisel3.util._

class SubShifter(inPorts:Int, decomposer:Int,granularity:Int)
  extends Module{

  // Derived Parameter
  val datawidth = decomposer * granularity

  // Hardware
  val io = IO(
    new Bundle{
      val en = Input(Bool())
      val offset = Input(UInt(log2Ceil(decomposer).W))
      val input_data = Input(Vec(inPorts, UInt(datawidth.W)))
      val output_data = Output(Vec(inPorts, UInt(datawidth.W)))
    }
  )

  if(decomposer > 1){
    when(io.en){
      when(io.offset === 0.U){
        io.output_data := io.input_data
      }.otherwise{
        for(i <- 0 until inPorts){
          val mux_cycle_shift = for(offset <- 1 until decomposer) yield {
            offset.U -> Cat(// Notice that this is a left cyclic shift
              io.input_data(i)(datawidth - 1 - offset * granularity,0),
              io.input_data(i)(datawidth - 1,datawidth - offset * granularity)
            )
          }
          io.output_data(i) := MuxLookup(io.offset, io.input_data(i), mux_cycle_shift)
        }
      }
    }.otherwise{
      io.output_data := VecInit(Seq.fill(inPorts)(0.U(datawidth.W)))
    }
  }else{
    when(io.en){
      io.output_data := io.input_data
    }.otherwise{
      io.output_data := VecInit(Seq.fill(inPorts)(0.U(datawidth.W)))
    }
  }
}

object GenSubShifter extends App{
  
  (new chisel3.stage.ChiselStage).emitVerilog(new SubShifter(2,8,16))

}