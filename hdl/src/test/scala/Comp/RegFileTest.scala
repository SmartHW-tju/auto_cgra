package unittest.comp

import chisel3._
import chisel3.util._
import chiseltest._
import chisel3.iotesters.PeekPokeTester
import scala.math._
import scala.util.Random._
import rsat.top._
import rsat.util.config._
import rsat.comp.module._
import rsat.comp._
import rsat.ctrl._
import rsat.top.util.FullInst._
import unittest.util._
import unittest.util.CgraTestUtil._
import scala.collection.mutable.Map


class RegFileTester(c: RegisterFile, numReg: Int, regIdxBits: Int, regBits: Int, readLatency: Int, numRegRead: Int) extends PeekPokeTester(c) {

        // init
  poke( c.io.regReadsValid(0), false.B )
  poke( c.io.regReadsValid(1), false.B )
  poke( c.io.regReadsIdx(0), 0.U(regIdxBits.W) )
  poke( c.io.regReadsIdx(1), 0.U(regIdxBits.W) )
  poke( c.io.regWritesValid, false.B )
  poke( c.io.regWritesIdx, 0.U(regIdxBits.W) )
  poke( c.io.regWritesData, 0.U(regBits.W) )
  poke( c.io.resetRF, false.B )
  step(5)
        // write
  poke( c.io.regWritesValid, true.B )
  poke( c.io.regWritesIdx, 0x0.U(regIdxBits.W) )
  poke( c.io.regWritesData, 0x12E3af.U )
  step(1)
  poke( c.io.regWritesIdx, 0x1.U(regIdxBits.W) )
  poke( c.io.regWritesData, 0xFFF888F.U )
  step(1)
  poke( c.io.regWritesIdx, 0x2.U(regIdxBits.W) )
  poke( c.io.regWritesData, 0x1f8923.U )
  step(1)
  poke( c.io.regWritesValid, false.B )
  step(5)

        // read
  poke( c.io.regReadsValid(0), true.B )
  poke( c.io.regReadsIdx(0), 0x1.U(regIdxBits.W) )
  poke( c.io.regReadsValid(1), true.B )
  poke( c.io.regReadsIdx(1), 0x2.U(regIdxBits.W) )
  step(1)
  expect( c.io.regReadsData(0).bits.asUInt, 0xFFF888F.U)
  expect( c.io.regReadsData(1).bits.asUInt, 0x1f8923.U)
  poke( c.io.regReadsValid(0), false.B)
  poke( c.io.regReadsValid(1), false.B)
  step(5)
  poke( c.io.regReadsIdx(0), 0x2.U(regIdxBits.W))
  poke( c.io.regReadsValid(1), true.B)
  poke( c.io.regReadsIdx(1), 0x0.U(regIdxBits.W))
  step(1)
  expect( c.io.regReadsData(1).bits.asUInt, 0x12E3af.U)
  poke( c.io.regReadsValid(1), false.B)

  step(5)
  poke( c.io.regWritesValid, true.B)
  poke( c.io.regWritesIdx, 0x2.U(regIdxBits.W))
  poke( c.io.regWritesData, 0xfffffff.U)
  step(1)
  poke( c.io.regWritesValid, false.B)
  poke( c.io.regReadsValid(1), true.B)
  poke( c.io.regReadsIdx(1), 0x2.U(regIdxBits.W))
  step(1)
  poke( c.io.regReadsValid(1), false.B)
  expect( c.io.regReadsData(1).bits.asUInt, 0xfffffff.U)
  step(5)

        // resetRF
  poke( c.io.resetRF, true.B)
  step(10)
  poke( c.io.resetRF, false.B)
  poke( c.io.regReadsValid(0), true.B)
  poke( c.io.regReadsIdx(0), 0x1.U(regIdxBits.W))
  step(1)
  expect( c.io.regReadsData(0).bits.asUInt, 0.U)
  step(10)
}

class RegFileTest extends GenericTest( "RegF", (p:Parameters) => new RegisterFile(numReg = 4, regIdxBits = log2Ceil(4), regBits = 64, readLatency = 3, numRegRead = 2), (c:RegisterFile) => new RegFileTester(c, numReg = 4, regIdxBits = log2Ceil(4), regBits = 64, readLatency = 3, numRegRead = 2))