package unittest.mem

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

class CompGenAddrTest_read(c: CompGenAddr, 
                          node: Map[String, Any],
                          addrStrides: ListBuffer[Int],
                          addrStartAddr: Int,
                          forRange: ListBuffer[Int],
                          forDimensionality: Int,
                          schStrides: ListBuffer[Int],
                          schStartAddr: Int) extends PeekPokeTester(c) with configGen {

    val id = node("id").asInstanceOf[Int]
    val num_node = node("num_node").asInstanceOf[Int]

    val granularity = c.p(CompKey).granularity
    val data_width = c.p(CompKey).data_width
    val decomposer:Int = data_width / granularity
    val decomposerBits: Int = log2Ceil(decomposer)
    val shifter_width = log2Ceil(decomposer+1)
    val memAddrBits = log2Ceil(c.p(CoreKey).spmMemDepth) + decomposer

    val num_ports = c.p(CoreKey).vectorSize
    val affgen = addrGenAffCfgGen(num_node = num_node,
                                  mask_bits = c.p(CoreKey).maskBits,
                                  max_dim = c.p(CoreKey).compDim,
                                  memAddrBits = memAddrBits,
                                  config_width = c.p(MemKey).configBits,
                                  id = id,
                                  addrStrides = addrStrides,
                                  addrStartAddr = addrStartAddr,
                                  forRange = forRange,
                                  forDimensionality = forDimensionality,
                                  schStrides = schStrides,
                                  schStartAddr = schStartAddr,
                                  shifter_width = shifter_width,
                                  cacheLineSizeBits = 1,
                                  dataDecomposer = 4,
                                  replica = 1,
                                  cycInt = c.p(CoreKey).cycInt,
                                  cycDecimal = c.p(CoreKey).cycDecimal)
    poke( c.io.en, false.B)
    poke( c.io.flush, false.B)
    poke( c.io.config.valid, false.B)
    step(1)
    for(i <- 0 until affgen.distinct.length){
        poke( c.io.config.bits, affgen(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    poke( c.io.config.valid, false.B)
    step(5)
    poke( c.io.flush, true.B)
    step(5)
    poke( c.io.flush, false.B)
    poke( c.io.en, true.B)

    for(i<-0 until 50){
        for(idx <- 0 until num_ports){
            val input_value = BigInt(0) ||| (BigInt(data_width, scala.util.Random),data_width)
            poke( c.io.input_ports.bits(idx), input_value.U)
        }
        poke( c.io.input_ports.valid, true.B)
        poke( c.io.cycleCount, (i).U)
        step(1)
    }
}

class CompGenAddrInputTest extends GenericTest( "CompGenAddr_input", (p:Parameters) => new CompGenAddr(Map("id"->5, "num_node"->10),is_input=true,true)(p), (c:CompGenAddr) => new CompGenAddrTest_read(c, 
                                                      node=Map("id"->5, "num_node"->10),
                                                      addrStrides = ListBuffer(1,7),
                                                      addrStartAddr = 0,
                                                      forRange = ListBuffer(0,0),
                                                      forDimensionality=2,
                                                      schStrides = ListBuffer(2,2),
                                                      schStartAddr=2)
                                                      )

class CompGenAddrOutputTest extends GenericTest( "CompGenAddr_output", (p:Parameters) => new CompGenAddr(Map("id"->5, "num_node"->10),is_input=false, true)(p), (c:CompGenAddr) => new CompGenAddrTest_read(c, 
                                                      node=Map("id"->5, "num_node"->10),
                                                      addrStrides = ListBuffer(1,1),
                                                      addrStartAddr = 2,
                                                      forRange = ListBuffer(0,0),
                                                      forDimensionality=2,
                                                      schStrides = ListBuffer(321,245),
                                                      schStartAddr=2)
                                                      )