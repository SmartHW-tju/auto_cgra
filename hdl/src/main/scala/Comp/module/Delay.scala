package rsat.comp.module

import chisel3._
import chisel3.util._
import rsat.top.Xilinx.fifo

class Delay(data_width: Int,
            max_delay: Int,
            flow_control: Boolean,
            isFPGA: Boolean
            ) extends Module{
  // ------ Create Hardware ------
  // create IO
  val io = IO(new Bundle{
    val en = Input(Bool())
    val in = Flipped(DecoupledIO(UInt(data_width.W)))
    val out = DecoupledIO(UInt(data_width.W))
    val delay = Input(UInt(log2Ceil(1 + max_delay).W))
  })

  var printable_message : Printable = p"hello\n"

  val pipe : Vec[UInt]= if(flow_control) {
    RegInit(VecInit(Seq.fill(1)(0.U(1.W))))
  }else {
    RegInit(VecInit(Seq.fill(max_delay + 1)(0.U((data_width + 1).W))))
  }
  // Head should be Register
  val head_ptr = if(flow_control) {
    RegInit(0.U(1.W))
  }else {
    RegInit(0.U({log2Ceil(max_delay + 1) max 1}.W))
  }
  // Tail is just a offset of head, so it should be wire
  val tail_ptr = if(flow_control) {
    WireInit(0.U(1.W))
  }else {
    WireInit(0.U({log2Ceil(max_delay + 1) max 1}.W))
  }


  if(flow_control){// Delay FIFO

    val fifo_depth = if (max_delay < 16) { 16
                    } else {
                    val rounded_depth = Math.ceil(max_delay.toDouble / 16).toInt * 16
                    rounded_depth }
    
    val fifo_imple = Module(new fifo(data_width, fifo_depth, 2, isFPGA))
    fifo_imple.io.in <> io.in
    io.out <> fifo_imple.io.out
    fifo_imple.io.en := io.en

    printable_message = {
      p"---- queue ----\n"+
        p"OUT: bits = ${io.out.bits}, valid = ${io.out.valid}, ready = ${io.out.ready}\n" +
        p"IN : bits = ${io.in.bits}, valid = ${io.in.valid}, ready = ${io.in.ready}\n" +
        p"enable = ${io.en}" +
        p"---- polyar ----\n"
    }
  }else{// Delay Pipe
    io.in.ready := true.B
    // ------ Logic connections ------
    // Bypass
    val is_bypass : Bool = io.delay === 0.U
    // read from tail
    io.out.bits := Mux(is_bypass, io.in.bits, pipe(head_ptr)(data_width-1,0))
    io.out.valid := Mux(is_bypass, io.in.valid, pipe(head_ptr)(data_width))
    when(io.en){ // Move forward
      // In
      pipe(tail_ptr) := Cat(io.in.valid,io.in.bits)
      // update the pointer
      val nxt_head_ptr = head_ptr + 1.U
      val nxt_tail_ptr = head_ptr + io.delay
      head_ptr := Mux(head_ptr === max_delay.U,0.U,nxt_head_ptr)
      tail_ptr := Mux(nxt_tail_ptr > max_delay.U,nxt_tail_ptr-(max_delay+1).U,nxt_tail_ptr)
    }.otherwise{ // flush the pipe when not enable (clean pipe when reconfigured)
      for(loc <- 0 until max_delay){
        pipe(loc) := 0.U
      }
      head_ptr := 0.U
      tail_ptr := io.delay
    }

    printable_message = {
      val pipe_info = for(pipe_ptr <- 0 until max_delay) yield {
        p"$pipe_ptr : bits = ${pipe(pipe_ptr)(data_width-1,0)}, " +
          p"valid = ${pipe(pipe_ptr)(data_width)}\n"
      }
        p"---- pipe ----\n"+
          p"OUT: bits = ${io.out.bits}, valid = ${io.out.valid}, ready = ${io.out.ready}\n" +
          p"head = $head_ptr, tail = $tail_ptr\n" +
          pipe_info.reduce(_ + _) +
          p"IN : bits = ${io.in.bits}, valid = ${io.in.valid}, ready = ${io.in.ready}\n" +
          p"enable = ${io.en}, delay = ${io.delay}\n"+
          p"---- pipe ----\n"
    }
  }

  // Debug
  when(io.en){
    //printf(printable_message)
  }
}



