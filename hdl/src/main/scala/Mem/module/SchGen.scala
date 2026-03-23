package rsat.mem.module
import chisel3._
import chisel3.util._

/**
* @param nIter 
* @param addrWidth 
*/
class SchGen(nIter:Int,
             addrWidth:Int) extends Module{

    // create IO
    val io = IO(new Bundle{
        val flush = Input(Bool())
        val enable = Input(Bool())
        val cycle_count = Input(UInt(addrWidth.W))
        val mux_sel = Input(UInt(log2Ceil(nIter+1).W))
        val finished = Input(Bool())
        val strides = Input(Vec(nIter, UInt(addrWidth.W)))
        val start_addr = Input(UInt(addrWidth.W))
        val valid_output =Output(Bool()) 
    })

    val finished: Bool = io.finished
    val addr_out = WireInit(0.U(addrWidth.W))

    val valid_gate_inv = RegInit(false.B)
    val valid_gate: Bool = (~valid_gate_inv)

    val valid_out: Bool = (io.cycle_count === addr_out) && valid_gate && io.enable
    // valid_out := (io.cycle_count === addr_out) && valid_gate && io.enable

    // val valid_out_reg =  RegInit(false.B)
    // valid_out_reg := valid_out

    io.valid_output := valid_out

    val addr_gen = Module(new AddrGen(nIter, addrWidth))
    addr_gen.io.restart := finished
    addr_gen.io.step := valid_out
    addr_gen.io.mux_sel := io.mux_sel
    addr_gen.io.flush := io.flush
    addr_gen.io.start_addr := io.start_addr
    addr_gen.io.strides := io.strides
    addr_out := addr_gen.io.addr_out

    when(io.flush){
        valid_gate_inv := false.B
    }.elsewhen(finished){
        valid_gate_inv := true.B
    }
}

object GenSchGen extends App{
  (new chisel3.stage.ChiselStage).emitVerilog(new SchGen(6,16))
}