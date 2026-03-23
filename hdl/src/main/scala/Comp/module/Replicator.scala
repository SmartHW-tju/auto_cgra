package rsat.comp.module

import chisel3._
import chisel3.util._

class Replicator(decomposer:Int,granularity:Int)
  extends Module{

  // Derived Parameter
  val datawidth = decomposer * granularity

  // Hardware
  val io = IO(
    new Bundle{
      val en = Input(Bool())
      val offset = Input(UInt(log2Ceil(decomposer+1).W))
      val replica = Input(UInt(log2Ceil(decomposer+1).W))
      val input_data = Input(UInt(datawidth.W))
      val output_data = Output(UInt(datawidth.W))
    }
  )

  if(decomposer > 1){
    when(io.en){
      when(io.replica === 0.U){
        io.output_data := io.input_data
      }.otherwise{
        val data_tmp_1 = Wire(UInt(datawidth.W))
        val data_tmp_2 = Wire(UInt(datawidth.W))
        val mux_cycle_shift = for(offset <- 1 until decomposer) yield {
          (offset.U).asTypeOf(UInt(log2Ceil(decomposer).W)) -> Cat(// Notice that this is a left cyclic shift
            0.U((datawidth - offset * granularity).W),
            io.input_data(offset * granularity-1,0)
          )
        }

        data_tmp_1 := MuxLookup(io.offset, io.input_data, mux_cycle_shift)

        // data_tmp_2 := (1 to decomposer).foldLeft(0.U(1.W))((p, index) =>
        // Mux((index.U <= (io.offset * io.replica)) & ((index.U % io.offset) === 0.U), 
        //     ((p.asTypeOf(UInt(datawidth.W)) << (io.offset * granularity.U)).asTypeOf(UInt(datawidth.W)) | data_tmp_1.asTypeOf(UInt(datawidth.W))).asTypeOf(UInt(datawidth.W)),
        //     p.asTypeOf(UInt(datawidth.W))
        //   )
        // )
        // io.output_data := data_tmp_2
        val mux_replica = for(rec <- 1 until decomposer) yield {
          rec.U -> Cat(// Notice that this is a left cyclic shift
            data_tmp_1(datawidth - 1 - rec * granularity, 0), 0.U((rec * granularity).W))
        }

        val tmp = WireInit(VecInit(Seq.fill(decomposer)(0.U(datawidth.W))))
        for(idx <- 1 to decomposer){
          val shiftAmount = Mux(((idx).U <= (io.offset * io.replica-1.U)) & (((idx).U % io.offset) === 0.U), 
                                (idx.U).asTypeOf(UInt(log2Ceil(decomposer+1).W)), 
                                0.U
                              )
          tmp(idx-1) :=  MuxLookup(shiftAmount, 0.U, mux_replica)
        }

        // val shifts = (1 to decomposer).map(index => {
        //   val shiftAmount = Mux((index.U <= (io.offset * io.replica)) & ((index.U % io.offset) === 0.U), (io.offset * granularity.U), 0.U)
        //   val tmp = Mux(shiftAmount =/= 0.U, (data_tmp_1 << shiftAmount).asTypeOf(UInt(datawidth.W)), 0.U)
        //   tmp
        // })
        data_tmp_2 := tmp.reduce(_ | _)
        io.output_data := data_tmp_2 | data_tmp_1
      }
    }.otherwise{
      io.output_data := 0.U
    }
  }else{
    when(io.en){
      io.output_data := io.input_data
    }.otherwise{
      io.output_data := 0.U
    }
  }
}

object ReplicatorGen extends App {
  chisel3.Driver.execute(Array("--target-dir", "generated"), () => new Replicator(32,8))
}