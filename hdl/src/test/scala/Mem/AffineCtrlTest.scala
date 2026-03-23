package rsat.mem.module

import scala.math._
import chisel3._
import chisel3.util._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec
import unittest.util.CgraTestUtil._

class AffineCtrlTest extends AnyFlatSpec with ChiselScalatestTester {

    val max_dim: Int = 4
    val addr_width: Int = 8
    val cyc_width: Int = 8

    val addrStrides = List(2, 0, 0, 0)
    val addrStartAddr = 0
    val forRange = List(0,0,0,0)
    val forDimensionality= 1
    val schStrides = List(2,2,2,2)
    val schStartAddr = 0

    "AffineCtrl_test" should "pass" in {
    test(new AffineCtrl(max_dim, addr_width, cyc_width)) { dut =>

        dut.io.schEnable.poke(false.B)
        dut.io.flush.poke(false.B)

        dut.clock.step(1)
        // in data stride: [1, 0, 0, 0]
        for(i <- 0 until max_dim){
           dut.config.addrStrides(i).poke(addrStrides(i).U)
           dut.config.forRange(i).poke(forRange(i).U)
           dut.config.schStrides(i).poke(schStrides(i).U)
        }
        dut.config.addrStartAddr.poke(addrStartAddr.U)
        dut.config.forDimensionality.poke(forDimensionality.U)
        dut.config.schStartAddr.poke(schStartAddr.U)
        dut.clock.step(5)

        dut.io.flush.poke(true.B)
        dut.clock.step(1)
        dut.io.flush.poke(false.B)
        dut.io.valid.poke(true.B)
        dut.io.schEnable.poke(true.B)
        // dut.clock.step(5)

        for(i<-0 until 100){
            dut.io.valid.poke(true.B)
            dut.io.cycleCount.poke(i.U)
            dut.clock.step(1)
        }
  
        }
    }

}