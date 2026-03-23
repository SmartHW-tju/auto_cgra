package rsat.comp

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
import rsat.top._
import scala.collection.mutable.Map
import unittest._
import scala.collection.mutable.ArrayBuffer
import scala.collection.mutable.ListBuffer
import rsat.comp.bundle.{NxtFuConfigInfoWrapper,FuStoredConfigInfoWrapper}

import rsat.top.config.DefaultConfig

import scala.math._
import chisel3._
import chisel3.util._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec
import unittest.util.CgraTestUtil._


class SWConfigTester(c: SWConfigTest) extends PeekPokeTester(c) {

  val config_str = List(
        "1011110000000111010100000000000000111111111111111111111111111111",
        "1011110001000111110000000000000000011111111111111111111111111111",
        // "1011110100101111000000000000001111111111111111111111111111111111"
  )

    for(i <- 0 until config_str.distinct.length){
        poke( c.io.config.bits, BigInt(config_str(i), 2).U)
        poke( c.io.config.valid, true.B)
        step(5)
    }

  // val config_value = BigInt(config_str, 2)
  // poke( c.io.config.valid, true.B)
  // poke( c.io.config.bits, config_value.U)
  // step(5)
}

class TestSWConfig extends GenericTest( "cfgBits", (p:Parameters) => new SWConfigTest(
    Map("id"->15, "num_node"->23, "num_input"->3,"num_output"->3))(p), (c:SWConfigTest) => new SWConfigTester(c))