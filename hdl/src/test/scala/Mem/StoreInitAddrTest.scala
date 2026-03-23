package rsat.mem.module.store


import scala.math._
import chisel3._
import chisel3.util._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec
import unittest.util.CgraTestUtil._
import rsat.ctrl.ISAConstants._

class StoreInitAddrTest extends AnyFlatSpec with ChiselScalatestTester {

    val clSizeRatio: Int = 8
    val xsize: Int = 8
    val ysize: Int = 8
    val sram_offset = 0

    "AffineCtrl_test" should "pass" in {
    test(new StoreInitAddrWide(clSizeRatio, 4)) { dut =>

        dut.io.start.poke(false.B)
        dut.io.xsize.poke(0.U)
        dut.io.ysize.poke(0.U)
        dut.io.sramOffset.poke(0.U)
        dut.clock.step(20)

        dut.io.xsize.poke(xsize.U)
        dut.io.ysize.poke(ysize.U)
        dut.io.sramOffset.poke(sram_offset.U)

        dut.clock.step(20)
        dut.io.start.poke(true.B)
        dut.clock.step(100)
        // for(i <- 0 until 100){
        //     when(dut.io.done.expect(true.B) === 1.U){
        //         dut.io.start.poke(false.B)
        //     }
        //      dut.clock.step(1)
        // }

  
        // for (i <- 0 until 100) {
        //     when(dut.io.done.peek() === true.B) {
        //            dut.io.start.poke(false.B)
        //     }
        // }

        }
    }

}