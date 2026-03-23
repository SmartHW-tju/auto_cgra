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

class TransposeAllTest(c: Transpose, node: Map[String, Any]) extends PeekPokeTester(c) with configGen{

    val mp = c.p(MemKey).transParams

    val id = node("id").asInstanceOf[Int]
    val num_node = node("num_node").asInstanceOf[Int]
    val num_ports = node("num_output").asInstanceOf[Int]

    val data_width = c.p(CompKey).data_width
    val mem_width = c.p(CoreKey).vectorSize * data_width
    val mem_height = c.p(MemKey).ub_height
    val mask_bits = c.p(CoreKey).maskBits
    val config_type = mp.config_type
    
    val fetch_width: Int = mem_width/data_width
    // val rd_wr_addr_width: Int = log2Ceil(mem_height).max(1) + log2Ceil(fetch_width).max(1)
    // val port_sel_addr_width = max(log2Ceil(num_ports+1), log2Ceil(fetch_width+1))

    val addr_width = mp.addr_width
    val rd_wr_addr_width: Int = max(log2Ceil(mem_height).max(1) + log2Ceil(fetch_width).max(1), addr_width)
    val port_sel_addr_width = max(max(log2Ceil(num_ports+1), log2Ceil(fetch_width+1)), addr_width)

    // val gl2r_in_Config: IndexedSeq[BigInt] = affCfgGen(id, 
    //                             num_node, 
    //                             1, 
    //                             mp.config_type,
    //                             c.p(CoreKey).maskBits,
    //                             num_ports = num_ports, 
    //                             mp.ndim, rd_wr_addr_width, c.p(MemKey).configBits,
    //                             addrStrides = ListBuffer(ListBuffer(2,2), ListBuffer(2,2)),
    //                             addrStartAddr = ListBuffer(0,0),
    //                             forRange = ListBuffer(ListBuffer(0,2),ListBuffer(0,2)),
    //                             forDimensionality = ListBuffer(2,2),                        
    //                             schStrides = ListBuffer(ListBuffer(1,1),ListBuffer(1,1)),
    //                             schStartAddr = ListBuffer(0,0),
    //                             mode=0)

    // val gl2r_out_Config: IndexedSeq[BigInt] = affCfgGen(id, 
    //                             num_node, 
    //                             2, 
    //                             mp.config_type,
    //                             c.p(CoreKey).maskBits,
    //                             num_ports = num_ports, 
    //                             mp.ndim, rd_wr_addr_width, c.p(MemKey).configBits,
    //                             addrStrides = ListBuffer(ListBuffer(2), ListBuffer(2)),
    //                             addrStartAddr = ListBuffer(0,0),
    //                             forRange = ListBuffer(ListBuffer(2),ListBuffer(2)),
    //                             forDimensionality = ListBuffer(1,1),                        
    //                             schStrides = ListBuffer(ListBuffer(1),ListBuffer(1)),
    //                             schStartAddr = ListBuffer(6,6),
    //                             mode=0)

    // val gl2r_sel_Config: IndexedSeq[BigInt] = affCfgGen(id, 
    //                             num_node, 
    //                             3, 
    //                             mp.config_type,
    //                             c.p(CoreKey).maskBits,
    //                             num_ports = 1, 
    //                             mp.ndim, port_sel_addr_width, c.p(MemKey).configBits,
    //                             addrStrides = ListBuffer(ListBuffer(1,255)),
    //                             addrStartAddr = ListBuffer(0),
    //                             forRange = ListBuffer(ListBuffer(0,2)),
    //                             forDimensionality = ListBuffer(2),
    //                             schStrides = ListBuffer(ListBuffer(1,1)),
    //                             schStartAddr = ListBuffer(0),
    //                             mode=0)
    
  val config_str = List(
        "8c000a0000000000",
        "8c10a0a000000000",
        "8c248a0a00000000",
        "8c30000000000000",
        "8c40000000000000",
        "8c50020000000000",
        "8c60002000000000",
        "8e00000000000000",
        "8e14040400000000",
        "8e20000000000000",
        "8e30100000000000",
        "8a00000000000000",
        "8a10080800000000",
        "8a24808080000000",
        "8a30000000000000",
        "8a40000000000000",
        "8a52020000000000",
        "8a60202000000000",
  )
    poke( c.io.en, false.B)
    poke( c.io.flush, false.B)

    for(i <- 0 until config_str.distinct.length){
        poke( c.io.config.bits, BigInt(config_str(i), 16).U)
        poke( c.io.config.valid, true.B)
        step(1)
    }
    // for(i <- 0 until gl2r_in_Config.distinct.length){
    //     poke( c.io.config.bits, gl2r_in_Config(i).U)
    //     poke( c.io.config.valid, true.B)
    //     step(1)
    // }
    // for(i <- 0 until gl2r_out_Config.distinct.length){
    //     poke( c.io.config.bits, gl2r_out_Config(i).U)
    //     poke( c.io.config.valid, true.B)
    //     step(1)
    // }
    // for(i <- 0 until gl2r_sel_Config.distinct.length){
    //     poke( c.io.config.bits, gl2r_sel_Config(i).U)
    //     poke( c.io.config.valid, true.B)
    //     step(1)
    // }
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
    for(idx <- 0 until 1){
        val r = scala.util.Random.nextInt(500)
        poke( c.io.input_ports.bits(idx), r.U)
        poke( c.io.input_ports.valid, true.B)
    }
    step(1)
    for(i<-0 until 500){
        for(idx <- 0 until 1){
            val r = scala.util.Random.nextInt(500)

            poke( c.io.input_ports.bits(idx), r.U)
            
        }
        poke( c.io.input_ports.valid, true.B)
        step(1)
    }
}

class Test_all extends GenericTest( "Transpose", (p:Parameters) => new Transpose(
    Map("id"->17, "num_node"->23, "num_output"->2),true)(p), (c:Transpose) => new TransposeAllTest(
        c, node=Map("id"->17, "num_node"->23, "num_output"->2)))
