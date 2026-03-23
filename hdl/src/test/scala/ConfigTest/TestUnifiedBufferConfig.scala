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
import scala.collection.mutable.Map
import unittest.configGen
import scala.collection.mutable.ListBuffer

class UnifiedBufferConfigTester(c: UnifiedBufferConfigTest) extends PeekPokeTester(c) with configGen{


  val config_str = List(
"a100000000400400",
"a100f00000000000",
"a101000000000000",
"a101800481c00000",
"a102000000000000",
"a102900000100000",
"a180000000000000",
"a180800000002000",
"a1810140840c0000",
"a1818f8000000000",
"a080000000000000",
"a080a00300000000",
"a081000000000000",
"a081800900800c00",
"a082000000000000",
"a082910000110000",
  )

    for(i <- 0 until config_str.distinct.length){
        poke( c.io.config.bits, BigInt(config_str(i), 16).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    step(5)

}

class TestUnifiedBufferConfig extends GenericTest( 
  "TestUnifiedBufferConfig", (p:Parameters) => new UnifiedBufferConfigTest(
        Map("id"->20, "num_node"->25, "num_ports"->2),true)(p), (c:UnifiedBufferConfigTest) => new UnifiedBufferConfigTester(c))
