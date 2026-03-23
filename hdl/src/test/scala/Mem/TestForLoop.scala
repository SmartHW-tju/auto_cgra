package rsat.mem.module

import scala.math._
import chisel3._
import chisel3.util._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec
import unittest.util.CgraTestUtil._

class TestForLoop extends AnyFlatSpec with ChiselScalatestTester {

    private val nIter: Int = 6
    private val addrWidth: Int = 16

    "ForLoop_test" should "pass" in {
    test(new ForLoop(nIter, addrWidth)) { dut =>

        for(idx <- 0 until nIter){
            dut.io.range(idx).poke(0.U) 
        }
        dut.io.step.poke(false.B)
        dut.io.dimensionality.poke(0.U)
        dut.clock.step(5)

        for(idx <- 0 until nIter){
            dut.io.range(idx).poke((1).U)  
        }
        // dut.clock.step(10)
        dut.io.step.poke(true.B)
        dut.io.dimensionality.poke(2.U)
        dut.clock.step(300)
    }
    }

}