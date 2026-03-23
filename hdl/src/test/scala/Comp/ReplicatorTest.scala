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


class ReplicatorTest(c: Replicator, decomposer:Int, granularity:Int) extends PeekPokeTester(c) {
  val datawidth = decomposer * granularity
  poke( c.io.en, false.B )
  step(5)
  poke( c.io.en, true.B )
  poke( c.io.input_data, 0x1234.U(datawidth.W) )
  poke( c.io.offset, 1.U(log2Ceil(decomposer).W) )
  poke( c.io.replica, 3.U(log2Ceil(decomposer).W) )
  step(5)
  poke( c.io.offset, 2.U(log2Ceil(decomposer).W) )
  poke( c.io.replica, 1.U(log2Ceil(decomposer).W) )
  step(5)
  poke( c.io.offset, 2.U(log2Ceil(decomposer).W) )
  poke( c.io.replica, 2.U(log2Ceil(decomposer).W) )
  step(5)
  poke( c.io.offset, 3.U(log2Ceil(decomposer).W) )
  poke( c.io.replica, 1.U(log2Ceil(decomposer).W) )
  step(5)
  poke( c.io.offset, 3.U(log2Ceil(decomposer).W) )
  poke( c.io.replica, 2.U(log2Ceil(decomposer).W) )
  step(5)

}

class ReplicatTest extends GenericTest( "Shifter", (p:Parameters) => new Replicator(decomposer=4,granularity=4), (c:Replicator) => new ReplicatorTest(c, decomposer=4, granularity=4))