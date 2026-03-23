package rsat.mem.module

import chisel3._
import chisel3.util._

/**
* @param nIter 
* @param addrWidth 
*/
class AddrGen(nIter:Int,
            addrWidth:Int) extends Module {
    // create IO
    val io = IO(new Bundle{
        val mux_sel = Input(UInt(log2Ceil(nIter).W))
        val restart = Input(Bool())    
        val step = Input(Bool())
        val flush = Input(Bool())
        val strides = Input(Vec(nIter, UInt(addrWidth.W)))
        val start_addr = Input(UInt(addrWidth.W))
        val addr_out = Output(UInt(addrWidth.W))
    })

    val strides = io.strides
    val startAddr = io.start_addr

    val currAddr = RegInit(0.U(addrWidth.W))

    // val mux_sel: UInt = RegNext(io.mux_sel)
    // val step: Bool = RegNext(io.step)

    when(io.flush){
        currAddr := startAddr
    }.elsewhen(io.step){
        when(io.restart){
            currAddr := startAddr
        }.otherwise{
            currAddr := currAddr + strides(io.mux_sel)
        }
    }
    io.addr_out := currAddr
    }

object GenAddrGen extends App{
  (new chisel3.stage.ChiselStage).emitVerilog(new AddrGen(2,4))
}