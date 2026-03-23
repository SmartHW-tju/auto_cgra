package rsat.mem.module

import chisel3._
import chiseltest._
import org.scalatest._

import scala.math._
import chisel3._
import chisel3.util._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec
import unittest.util.CgraTestUtil._

class SinglePortSyncReadRAMTest extends AnyFlatSpec with ChiselScalatestTester {

    "SinglePortSyncReadRAMTest" should "pass" in {

    test(new SinglePortSyncReadRAM(8, 32, 256, true, 1, false)) { dut =>
      // Write data to the memory
      dut.enable.poke(true.B)
      dut.writeEnable.poke("b1111".U)
      dut.address.poke(0.U)
      dut.writeData.poke(0x1234abcd.U)
      dut.clock.step()

      // Read data from the memory
      dut.enable.poke(true.B)
      dut.writeEnable.poke(0.U)
      dut.address.poke(0.U)
      dut.clock.step()

      // Check the read data
      dut.readData.expect(0x1234abcd.U)

      dut.enable.poke(true.B)
      dut.writeEnable.poke("b1000".U)
      dut.address.poke(1.U)
      dut.writeData.poke(0x1234abcd.U)
      dut.clock.step()

      // Read data from the memory
      dut.enable.poke(true.B)
      dut.writeEnable.poke(0.U)
      dut.address.poke(1.U)
      dut.clock.step()

      println(dut.readData.peek())

      dut.enable.poke(true.B)
      dut.writeEnable.poke("b0001".U)
      dut.address.poke(2.U)
      dut.writeData.poke(0x1234abcd.U)
      dut.clock.step()

      // Read data from the memory
      dut.enable.poke(true.B)
      dut.writeEnable.poke(0.U)
      dut.address.poke(2.U)
      dut.clock.step()

      println(dut.readData.peek())

    }
  }
}