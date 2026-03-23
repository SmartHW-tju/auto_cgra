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
import scala.collection.mutable.Map
import unittest.configGen
import scala.collection.mutable.ListBuffer

class TransposeTest_portByport(c: Transpose, node: Map[String, Any]) extends PeekPokeTester(c) with configGen{

    val mp = c.p(MemKey).transParams

    val id = node("id").asInstanceOf[Int]
    val num_node = node("num_node").asInstanceOf[Int]
    val num_ports = node("num_output").asInstanceOf[Int]
    val num_ports_in = 1

    val data_width = c.p(CompKey).data_width
    val mem_width = c.p(CoreKey).vectorSize * data_width
    val trans_height = c.p(MemKey).ub_height
    val mask_bits = c.p(CoreKey).maskBits
    val config_type = mp.config_type
    
    val fetch_width: Int = mem_width/data_width
    val rd_wr_addr_width: Int = log2Ceil(trans_height).max(1) + log2Ceil(fetch_width).max(1)
    val port_sel_addr_width = max(log2Ceil(num_ports+1), log2Ceil(fetch_width+1))

    val in2transConfig: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                0, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports, mp.ndim, rd_wr_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(1), ListBuffer(1)),
                                addrStartAddr = ListBuffer(0,0),
                                forRange = ListBuffer(ListBuffer(4),ListBuffer(4)),
                                forDimensionality = ListBuffer(1,1),                        
                                schStrides = ListBuffer(ListBuffer(1),ListBuffer(1)),
                                schStartAddr = ListBuffer(0,0),
                                mode=0)

    val transr2outConfig: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                1, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports, mp.ndim, rd_wr_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(1), ListBuffer(1)),
                                addrStartAddr = ListBuffer(0,0),
                                forRange = ListBuffer(ListBuffer(4),ListBuffer(4)),
                                forDimensionality = ListBuffer(1,1),                        
                                schStrides = ListBuffer(ListBuffer(1),ListBuffer(1)),
                                schStartAddr = ListBuffer(6,6),
                                mode=0)

    val portSelConfig: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                2, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                1, mp.ndim, port_sel_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(1,0)),
                                addrStartAddr = ListBuffer(0),
                                forRange = ListBuffer(ListBuffer(0,4)),
                                forDimensionality = ListBuffer(2),                           
                                schStrides = ListBuffer(ListBuffer(1,1)),
                                schStartAddr = ListBuffer(0),
                                mode=0)

    poke( c.io.en, false.B)
    poke( c.io.flush, false.B)

    step(1)

    step(1)
    for(i <- 0 until in2transConfig.distinct.length){
        poke( c.io.config.bits, in2transConfig(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until transr2outConfig.distinct.length){
        poke( c.io.config.bits, transr2outConfig(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until portSelConfig.distinct.length){
        poke( c.io.config.bits, portSelConfig(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    poke( c.io.config.valid, false.B)
    step(1)

    step(5)
    poke( c.io.flush, true.B)

    step(1)
    poke( c.io.flush, false.B)

    step(1)
    poke( c.io.en, true.B)

    for(i <- 0 until num_ports){
        poke( c.io.output_ports(i).ready, true.B)
    }

    for(i<-0 until 500){
        for(idx <- 0 until num_ports_in){
            val r = scala.util.Random.nextInt(500)
            poke( c.io.input_ports.bits(idx), r.U)
        }
        poke( c.io.input_ports.valid, true.B)
        step(1)
    }
}

class TransposeTest_demo_mode_1(c: Transpose, node: Map[String, Any]) extends PeekPokeTester(c) with configGen{

    val mp = c.p(MemKey).transParams

    val id = node("id").asInstanceOf[Int]
    val num_node = node("num_node").asInstanceOf[Int]
    val num_ports = node("num_output").asInstanceOf[Int]

    val data_width = c.p(CompKey).data_width
    val mem_width = c.p(CoreKey).vectorSize * data_width
    val trans_height = mp.trans_height
    val mask_bits = c.p(CoreKey).maskBits
    val config_type = mp.config_type
    
    val fetch_width: Int = mem_width/data_width
    val rd_wr_addr_width: Int = log2Ceil(trans_height).max(1) + log2Ceil(fetch_width).max(1)
    val port_sel_addr_width = max(log2Ceil(num_ports+1), log2Ceil(fetch_width+1))

    val in2transConfig: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                0, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports, mp.ndim, rd_wr_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(1,1),ListBuffer(1,1)),
                                addrStartAddr = ListBuffer(0,0),
                                forRange = ListBuffer(ListBuffer(2,2),ListBuffer(2,2)),
                                forDimensionality = ListBuffer(2,2),                        
                                schStrides = ListBuffer(ListBuffer(1,1),ListBuffer(1,1)),
                                schStartAddr = ListBuffer(0,0),
                                mode=0)

    val transr2outConfig: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                1, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports, mp.ndim, rd_wr_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(1,1),ListBuffer(1,1)),
                                addrStartAddr = ListBuffer(0,0),
                                forRange = ListBuffer(ListBuffer(2,2), ListBuffer(2,2)),
                                forDimensionality = ListBuffer(2,2),                        
                                schStrides = ListBuffer(ListBuffer(1,1),ListBuffer(1,1)),
                                schStartAddr = ListBuffer(1,1),
                                mode=0)

    val portSelConfig: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                2, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports =1, 
                                mp.ndim, port_sel_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(1,65534)),
                                addrStartAddr = ListBuffer(0),
                                forRange = ListBuffer(ListBuffer(2,2)),
                                forDimensionality = ListBuffer(2),
                                schStrides = ListBuffer(ListBuffer(1,0)),
                                schStartAddr = ListBuffer(0),
                                mode=1)

    poke( c.io.en, false.B)
    poke( c.io.flush, false.B)

    step(1)

    step(1)
    for(i <- 0 until in2transConfig.distinct.length){
        poke( c.io.config.bits, in2transConfig(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until transr2outConfig.distinct.length){
        poke( c.io.config.bits, transr2outConfig(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until portSelConfig.distinct.length){
        poke( c.io.config.bits, portSelConfig(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    poke( c.io.config.valid, false.B)
    step(1)

    step(5)
    poke( c.io.flush, true.B)

    step(1)
    poke( c.io.flush, false.B)

    step(1)
    poke( c.io.en, true.B)

    for(i <- 0 until num_ports){
        poke( c.io.output_ports(i).ready, true.B)
    }

    for(i<-0 until 500){
        for(idx <- 0 until num_ports){
            val r = scala.util.Random.nextInt(500)
            poke( c.io.input_ports.bits(idx), r.U)
        }
        poke( c.io.input_ports.valid, true.B)
        step(1)
    }
}

class TransposeTest_2_Port_portByport extends GenericTest( "Transpose", (p:Parameters) => new Transpose(Map("id"->5, "num_node"->10, "num_output"->2),true)(p), (c:Transpose) => new TransposeTest_portByport(c, node=Map("id"->5, "num_node"->10, "num_output"->2)))
class TransposeTest_2_Port_demo extends GenericTest( "Transpose", (p:Parameters) => new Transpose(Map("id"->5, "num_node"->10, "num_output"->2),true)(p), (c:Transpose) => new TransposeTest_demo_mode_1(c, node=Map("id"->5, "num_node"->10, "num_output"->2)))