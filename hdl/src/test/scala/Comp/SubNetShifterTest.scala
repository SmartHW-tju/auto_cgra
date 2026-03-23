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


class SubNetShifterTest(c: SubnetShifter, decomposer:Int, granularity:Int) extends PeekPokeTester(c) {
  val datawidth = decomposer * granularity
  poke( c.io.en, false.B )
  step(5)
  poke( c.io.en, true.B )
  poke( c.io.input_data, 0x12E3af.U(datawidth.W) )
  poke( c.io.offset, 0.U(log2Ceil(decomposer).W) )
  step(5)
  poke( c.io.offset, 1.U(log2Ceil(decomposer).W) )
  step(5)
  poke( c.io.offset, 2.U(log2Ceil(decomposer).W) )
  step(5)
  poke( c.io.offset, 3.U(log2Ceil(decomposer).W) )
  step(5)
  poke( c.io.offset, 4.U(log2Ceil(decomposer).W) )
  step(5)

}

class ShifterTest extends GenericTest( "Shifter", (p:Parameters) => new SubnetShifter(decomposer=4,granularity=4), (c:SubnetShifter) => new SubNetShifterTest(c, decomposer=8, granularity=16))