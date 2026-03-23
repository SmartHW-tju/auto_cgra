package rsat.util.decoupled

import scala.math._
import chisel3._
import chisel3.util._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec
import unittest.util.CgraTestUtil._

class VectorSerializerTest extends AnyFlatSpec with ChiselScalatestTester {

      val genIn             = UInt(16.W)
      val genOut            = UInt(16.W)
      val n                 = 8
      val numScalarsPerWord = 1

    "serialize" should "pass" in {
        test(new VectorSerializer(genIn, genOut, n, numScalarsPerWord)) { dut =>
          dut.io.out.ready.poke(true.B)
          dut.io.in.valid.poke(false.B)
          dut.clock.step(1)
          for(i <- 0 until n){
            dut.io.in.bits(i).poke(i.U)
          }
          dut.io.in.valid.poke(true.B)
          dut.clock.step(1)
          dut.io.in.valid.poke(false.B)
          dut.clock.step(10)

          for(i <- 0 until n){
            dut.io.in.bits(i).poke((2*i).U)
          }
          dut.io.in.valid.poke(true.B)
          dut.clock.step(1)
          dut.io.in.valid.poke(false.B)
          dut.clock.step(10)

        }
      }
}

