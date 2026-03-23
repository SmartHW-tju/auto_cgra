package rsat.mem.module

import chisel3._
import chisel3.util._

import rsat.mem.bundle.{UBWithSchBundle}


/**
* @param max_dim
* @param addr_width
*/
class AffineCtrl(max_dim: Int, 
            addr_width: Int,
            cyc_width: Int) extends MultiIOModule{
    

    val valid = WireInit(false.B)

    // create IO
    val io = IO(new Bundle{
        val valid = Input(Bool())
        val schEnable = Input(Bool())
        val flush =Input(Bool())
        val cycleCount = Input(UInt(cyc_width.W))
        val addrOut = Output(UInt(addr_width.W))
        val outValid = Output(Bool())
        val done = Output(Bool())
    })

    val config = IO(new UBWithSchBundle(max_dim, addr_width, cyc_width))

    // -----------------------------------------------------------------------
    // -----------------------------------------------------------------------
    // create IteratorDomain
    val iterDom = Module(new ForLoop(max_dim, addr_width))

    // create AddressGenerator
    val addrGen =  Module(new AddrGen(max_dim, addr_width))

    // create ScheduleGenerator
    val schGen = Module(new SchGen(max_dim, cyc_width))

    io.outValid := valid

    val restart = Wire(Bool())

    // connection
    iterDom.io.step := valid && io.valid
    restart := iterDom.io.restart

    addrGen.io.step := valid && io.valid
    addrGen.io.flush := io.flush
    addrGen.io.restart := restart
    addrGen.io.mux_sel := iterDom.io.mux_sel

    valid := schGen.io.valid_output
    schGen.io.finished := restart
    schGen.io.cycle_count := io.cycleCount(cyc_width-1,0)
    schGen.io.mux_sel := iterDom.io.mux_sel
    schGen.io.enable := io.schEnable
    schGen.io.flush := io.flush

    io.addrOut := addrGen.io.addr_out

    addrGen.io.strides := config.addrStrides
    addrGen.io.start_addr := config.addrStartAddr        
    iterDom.io.range := config.forRange
    iterDom.io.dimensionality := config.forDimensionality
    iterDom.io.flush := io.flush
    schGen.io.strides := config.schStrides
    schGen.io.start_addr := config.schStartAddr

    io.done := restart
}

object GenAffineCtrl extends App{
    val max_dim: Int = 6 
    val addr_width: Int = 16
    val cyc_width: Int = 16
  (new chisel3.stage.ChiselStage).emitVerilog(new AffineCtrl(max_dim, addr_width, cyc_width))
}