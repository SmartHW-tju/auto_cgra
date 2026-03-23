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

class TestUnifiedBuffer(c: UnifiedBuffer, node: Map[String, Any]) extends PeekPokeTester(c) with configGen{

    val mp = c.p(MemKey).ubParams

    val id = node("id").asInstanceOf[Int]
    val num_node = node("num_node").asInstanceOf[Int]
    val num_ports = node("num_ports").asInstanceOf[Int]

    val data_width = c.p(CompKey).data_width
    val mem_width = c.p(CoreKey).vectorSize * data_width
    val mem_height = c.p(MemKey).ub_height
    val mask_bits = c.p(CoreKey).maskBits
    val config_type = mp.config_type
    
    val fetch_width: Int = mem_width/data_width

    val granularity = c.p(CompKey).granularity
    val decomposer:Int = data_width / granularity
    val mask_addr_width = max(log2Ceil(decomposer),1)
    // val rd_wr_addr_width: Int = log2Ceil(mem_height).max(1) + log2Ceil(fetch_width).max(1)
    // val port_sel_addr_width = max(log2Ceil(num_ports+1), log2Ceil(fetch_width+1))

    val addr_width = mp.addr_width
    val rd_wr_addr_width: Int = max(log2Ceil(mem_height).max(1) + log2Ceil(fetch_width).max(1), addr_width)
    val port_sel_addr_width = max(max(log2Ceil(num_ports+1), log2Ceil(fetch_width+1)), addr_width)

    val gl2r_in_Config: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                1, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports = num_ports, 
                                mp.ndim, rd_wr_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(1,1), ListBuffer(1,1)),
                                addrStartAddr = ListBuffer(0,255),
                                forRange = ListBuffer(ListBuffer(0,2),ListBuffer(0,2)),
                                forDimensionality = ListBuffer(2,2),                        
                                schStrides = ListBuffer(ListBuffer(1,1),ListBuffer(1,1)),
                                schStartAddr = ListBuffer(0,0),
                                mode=0)

    val gl2r_out_Config: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                2, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports = num_ports, 
                                mp.ndim, rd_wr_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(2), ListBuffer(2)),
                                addrStartAddr = ListBuffer(0,0),
                                forRange = ListBuffer(ListBuffer(2),ListBuffer(2)),
                                forDimensionality = ListBuffer(1,1),                        
                                schStrides = ListBuffer(ListBuffer(1),ListBuffer(1)),
                                schStartAddr = ListBuffer(6,6),
                                mode=0)

    val gl2r_sel_Config: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                3, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports = 1, 
                                mp.ndim, port_sel_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(1,255)),
                                addrStartAddr = ListBuffer(0),
                                forRange = ListBuffer(ListBuffer(0,2)),
                                forDimensionality = ListBuffer(2),
                                schStrides = ListBuffer(ListBuffer(1,1)),
                                schStartAddr = ListBuffer(0),
                                mode=0)
    val gl2r_shifter_Config: IndexedSeq[BigInt] = affShifterCfgGen(id, 
                                num_node, 
                                4, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports = 1, 
                                mp.ndim, mask_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(0,0),ListBuffer(0,0)),
                                addrStartAddr = ListBuffer(0,0), 
                                decomposer = c.p(CompKey).data_width/c.p(CompKey).granularity,
                                offset = 2,
                                replica = 1)

    val gr2l_in_Config: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                5, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports = num_ports, 
                                mp.ndim, rd_wr_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(2), ListBuffer(2)),
                                addrStartAddr = ListBuffer(0,0),
                                forRange = ListBuffer(ListBuffer(2),ListBuffer(2)),
                                forDimensionality = ListBuffer(1,1),                        
                                schStrides = ListBuffer(ListBuffer(1),ListBuffer(1)),
                                schStartAddr = ListBuffer(0,0),
                                mode=0)

    val gr2l_out_Config: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                6, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports = num_ports, 
                                mp.ndim, rd_wr_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(0,2), ListBuffer(0,2)),
                                addrStartAddr = ListBuffer(0,0),
                                forRange = ListBuffer(ListBuffer(0,2),ListBuffer(0,2)),
                                forDimensionality = ListBuffer(2,2),                        
                                schStrides = ListBuffer(ListBuffer(1,1),ListBuffer(1,1)),
                                schStartAddr = ListBuffer(1,1),
                                mode=0)

    val gr2l_sel_Config: IndexedSeq[BigInt] = affCfgGen(id, 
                                num_node, 
                                7, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports = 1, 
                                mp.ndim, port_sel_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(1,255)),
                                addrStartAddr = ListBuffer(0),
                                forRange = ListBuffer(ListBuffer(0,2)),
                                forDimensionality = ListBuffer(2),                           
                                schStrides = ListBuffer(ListBuffer(1,1)),
                                schStartAddr = ListBuffer(1),
                                mode=0)
    val gr2l_shifter_Config: IndexedSeq[BigInt] = affShifterCfgGen(id, 
                                num_node, 
                                8, 
                                mp.config_type,
                                c.p(CoreKey).maskBits,
                                num_ports = 1, 
                                mp.ndim, mask_addr_width, c.p(MemKey).configBits,
                                addrStrides = ListBuffer(ListBuffer(2,2),ListBuffer(2,2)),
                                addrStartAddr = ListBuffer(0,0),
                                decomposer = c.p(CompKey).data_width/c.p(CompKey).granularity,
                                offset = 2,
                                replica = 1)

    poke( c.io.gl2r_en, false.B)
    poke( c.io.gr2l_en, false.B)
    poke( c.io.flush, false.B)

    step(1)

    step(1)
    for(i <- 0 until gl2r_in_Config.distinct.length){
        poke( c.io.config.bits, gl2r_in_Config(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until gl2r_out_Config.distinct.length){
        poke( c.io.config.bits, gl2r_out_Config(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until gl2r_sel_Config.distinct.length){
        poke( c.io.config.bits, gl2r_sel_Config(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until gl2r_shifter_Config.distinct.length){
        poke( c.io.config.bits, gl2r_shifter_Config(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until gr2l_in_Config.distinct.length){
        poke( c.io.config.bits, gr2l_in_Config(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until gr2l_out_Config.distinct.length){
        poke( c.io.config.bits, gr2l_out_Config(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until gr2l_sel_Config.distinct.length){
        poke( c.io.config.bits, gr2l_sel_Config(i).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    for(i <- 0 until gr2l_shifter_Config.distinct.length){
        poke( c.io.config.bits, gr2l_shifter_Config(i).U)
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
    poke( c.io.gl2r_en, true.B)

    for(i <- 0 until num_ports){
        poke( c.io.gl2r_out_ports(i).ready, true.B)
    }

    for(i<-0 until 20){
        for(idx <- 0 until c.p(CoreKey).vectorSize){
            val r = scala.util.Random.nextInt(100000)
            poke( c.io.gl2r_in_ports.bits(idx), r.U)
        }
        poke( c.io.gl2r_in_ports.valid, true.B)
        step(1)
    }
    poke( c.io.gl2r_en, false.B)


    step(5)

    poke( c.io.gr2l_en, true.B)

    for(i<-0 until 20){
        for(idx <- 0 until num_ports){
            val r_1 = scala.util.Random.nextInt(1000000000) // 
            val r_2 = scala.util.Random.nextInt(1000000000) // 
            val r = (BigInt(r_1) << 32) + BigInt(r_2)
            poke( c.io.gr2l_in_ports(idx).bits, r.U)
            poke( c.io.gr2l_in_ports(idx).valid, true.B)
        }
      step(1)
    }

}

class UnifiedBufferTest_1 extends GenericTest( 
    "UnifiedBufferTest_1", (p:Parameters) => new UnifiedBuffer(
        Map("id"->5, "num_node"->10, "num_ports"->2),true)(p), (c:UnifiedBuffer) => new TestUnifiedBuffer(
            c, node=Map("id"->5, "num_node"->10, "num_ports"->2)))
