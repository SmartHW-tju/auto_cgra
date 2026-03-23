package rsat.mem.module

import scala.math._
import chisel3._
import chisel3.util._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec
import unittest.util.CgraTestUtil._

class TestAffineCtrl extends AnyFlatSpec with ChiselScalatestTester {

    /*  
        extracted controller for: in2agg
        dim: 4
        range: [4, 4, 16, 1]
        sched stride: [1, 4, 16, 0]
        in data stride: [1, 0, 0, 0]
        sched start: 0
        in data start: 0
        out data stride: [None, None, None, None]
        out data start: None
        mux data start: None
        mux data stride: [None, None, None, None]
        extracted controller for: agg2sram
        dim: 3
        range: [4, 16, 1]
        sched stride: [4, 16, 0]
        in data stride: [1, 4, 0]
        sched start: 4
        in data start: 0
        out data stride: [0, 0, 0]
        out data start: 0
        mux data start: None
        mux data stride: [None, None, None]
    */

    val max_dim: Int = 6 
    val addr_width: Int = log2Ceil(65536)

    "AffineCtrl_test" should "pass" in {
    test(new AffineCtrl(max_dim, addr_width, addr_width)) { dut =>

        dut.io.schEnable.poke(false.B)
        dut.io.flush.poke(false.B)

        dut.clock.step(1)
        // in data stride: [1, 0, 0, 0]
        dut.config.addrStrides(0).poke(1.U)
        dut.config.addrStrides(1).poke(0.U)
        dut.config.addrStrides(2).poke(0.U)
        dut.config.addrStrides(3).poke(0.U)
        dut.config.addrStrides(4).poke(0.U)
        dut.config.addrStrides(5).poke(0.U)

        // in data start: 0
        dut.config.addrStartAddr.poke(0.U)

        // range: [4, 4, 16, 1]

        dut.config.forRange(0).poke(5.U)
        dut.config.forRange(1).poke(0.U)
        dut.config.forRange(2).poke(0.U)
        dut.config.forRange(3).poke(0.U)
        dut.config.forRange(4).poke(0.U)
        dut.config.forRange(5).poke(0.U)

        // dim: 4
        dut.config.forDimensionality.poke(1.U)

        // sched stride: [1, 4, 16, 0]
        dut.config.schStrides(0).poke(1.U)
        dut.config.schStrides(1).poke(0.U)
        dut.config.schStrides(2).poke(0.U)
        dut.config.schStrides(3).poke(0.U)
        dut.config.schStrides(4).poke(0.U)
        dut.config.schStrides(5).poke(0.U)

        // sched start: 0
        dut.config.schStartAddr.poke(0.U)
        dut.clock.step(5)

        dut.io.flush.poke(true.B)
        dut.clock.step(1)
        dut.io.flush.poke(false.B)
        dut.io.valid.poke(true.B)
        dut.io.schEnable.poke(true.B)
        // dut.clock.step(5)

        for(i<-0 until 35){
            if( (i>3 & i<7) | (i>8 & i<16) | (i>17 & i<26)){
                dut.io.valid.poke(false.B)
            }else{
                dut.io.valid.poke(true.B)
            }
            // if(i >10){
            //     dut.io.schEnable.poke(true.B)
            // }
            dut.io.cycleCount.poke(i.U)
            dut.clock.step(1)
        }
  
        }
    }
}