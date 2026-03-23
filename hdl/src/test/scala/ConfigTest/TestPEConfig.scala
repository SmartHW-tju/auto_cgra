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


class PEConfigTester(c: PEConfigTest) extends PeekPokeTester(c) {

  val config_str = List(
  "9000636468bfffff" 
  )

  for(i <- 0 until config_str.distinct.length){
    poke( c.io.config.bits, BigInt(config_str(i), 16).U)
    poke( c.io.config.valid, true.B)
    step(1)
  }
    step(10)
  }

class TestPEConfig extends GenericTest( "cfgBits", (p:Parameters) => new PEConfigTest(
    Map("id"->4, "num_node"->25, "num_input"->2,"num_output"->2,"instructions"->List("Pass", "Add32x2", "Mul32x2", "Add32", "Mul32")))(p), (c:PEConfigTest) => new PEConfigTester(c))