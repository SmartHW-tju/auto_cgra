package rsat.ctrl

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

class CompGenAddrConfigTester(c: CompGenAddrConfigTest) extends PeekPokeTester(c) with configGen {

  // val affgen = addrGenAffCfgGen(num_node = 23,
  //                               mask_bits = c.p(CoreKey).maskBits,
  //                               max_dim = c.p(CoreKey).compDim,
  //                               memAddrBits = log2Ceil(c.p(CoreKey).spmMemDepth),
  //                               config_width = c.p(CoreKey).configBits,
  //                               id = 22,
  //                               addrStrides = ListBuffer(1,0,0,0,0,0),
  //                               addrStartAddr = 0,
  //                               forRange = ListBuffer(0,0,0,0,0,0),
  //                               forDimensionality = 2,
  //                               schStrides = ListBuffer(2,2,0,0,0,0),
  //                               schStartAddr = 0)

  

  val config_str = List(
    "b800010c20000000",
    "b850000800000000",
    "b881000100008000",
    "b8c0000000000000",
    "b900000000000000",
    "b97ffb0000000000",
    "b980009fffdfffdf",
  )


    for(i <- 0 until config_str.distinct.length){
        poke( c.io.config.bits, BigInt(config_str(i), 16).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    step(5)
    
}

class TestCompGenAddrConfig extends GenericTest( "TestCompGenAddrConfig", (p:Parameters) => new CompGenAddrConfigTest(
  Map("id"->23, "num_node"->23),true)(p), (c:CompGenAddrConfigTest) => new CompGenAddrConfigTester(c))
