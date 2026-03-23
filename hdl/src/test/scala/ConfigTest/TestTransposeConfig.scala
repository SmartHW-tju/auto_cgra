package rsat.mem

import chisel3._
import chisel3.util._
import chiseltest._
import chisel3.iotesters.PeekPokeTester
import scala.math._
import scala.util.Random._
import rsat.top._
import rsat.util.config._
import rsat.mem.module._
import rsat.mem._
import rsat.comp._
import rsat.ctrl._
import unittest.util._
import unittest.util.CgraTestUtil._
import unittest.configGen
import scala.collection.mutable.ListBuffer

import scala.collection.mutable.Map

class TransposeConfigTester(c: TransposeConfigTest) extends PeekPokeTester(c) with configGen {

  val config_str = List(
"9200020000000000",
"9208000000000000",
"9210206060000000",
"9218000000000000",
"9220000000000000",
"9228000000000000",
"9230101000000000",
"9300000000000000",
"9308850500000000",
"9310000000000000",
"9318000000000000",
"9100000000000000",
"9108000000000000",
"9110202828000000",
"9118000000000000",
"9120000000000000",
"9128000000000000",
"9130101000000000"
  )

    for(i <- 0 until config_str.distinct.length){
        poke( c.io.config.bits, BigInt(config_str(i), 16).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }                                                                                                                                         
    step(5)
    
}

class TestTransposeConfig extends GenericTest( "TestCompGenAddrConfig", (p:Parameters) => new TransposeConfigTest(
  Map("id"->18, "num_node"->25, "num_output"->2),true)(p), (c:TransposeConfigTest) => new TransposeConfigTester(c))
