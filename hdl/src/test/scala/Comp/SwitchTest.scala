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
import unittest.configGen
import scala.collection.mutable.ArrayBuffer

class SwitchTester(c: Switch, node: Map[String, Any], sources_select: List[List[Int]], offset_select: List[List[Int]], earliest_port:List[Int]=List()) extends PeekPokeTester(c) with configGen{

  val mp = c.p(CompKey).swParams
  val data_width:Int = c.p(CompKey).data_width
  val config_width = c.p(CompKey).configBits 
  val granularity = c.p(CompKey).granularity
  val flow_control = c.p(CompKey).flow_control
  val max_delay = mp.max_delay
  val max_util = mp.max_util

  val decomposer = data_width / granularity

  val id = node("id").asInstanceOf[Int]
  val num_node = node("num_node").asInstanceOf[Int]
  val num_output = node("num_output").asInstanceOf[Int]
  val num_input = node("num_input").asInstanceOf[Int]

  val swp = c.p(CompKey).swParams

  require(sources_select.length == offset_select.length)
  val cfg_info = ArrayBuffer[BigInt]()
  for(cfg_idx <- 0 until sources_select.length){
    val cfg_info_single = swCfgGen(num_node,
                          swp.max_util,
                          num_inport = num_input,
                          num_outport = num_output,
                          c.p(CompKey).data_width/c.p(CompKey).granularity,
                          swp.max_delay,
                          c.p(CompKey).flow_control,  
                          c.p(CompKey).configBits,  
                          node_id = id,
                          config_idx = cfg_idx,
                          curr_num_util = sources_select.length - 1,
                          sources_select = sources_select(cfg_idx),
                          offset_select = offset_select(cfg_idx),
                          sources_mate_select = 0,
                          drain_mate_select = 0,
                          earliest_port = earliest_port(cfg_idx)) 
    cfg_info += cfg_info_single
  }
  for(cfg_idx <- 0 until sources_select.length){
    println(s" sw - id = ${id},  \n\t\tconfig_idx = ${cfg_idx} curr_num_util = ${sources_select.length-1} \n\t\tcfgInfo = 0x${cfg_info(cfg_idx).toString(16)}")
  }


  def feed_random_values : Boolean = {
    val input_values = for(input_idx <- 0 until num_input) yield {
      BigInt(0) ||| (BigInt(data_width, scala.util.Random),data_width)
      }
    val input_valids = for(input_idx <- 0 until num_input) yield {true}
      val output_readys = for(_ <- 0 until num_output) yield {true}
        for (input_idx <- 0 until num_input){
          poke( c.io.input_ports(input_idx).valid, input_valids(input_idx).B )
          poke( c.io.input_ports(input_idx).bits, input_values(input_idx).U )
        }
        for (output_idx <- 0 until num_output){
          poke( c.io.output_ports(output_idx).ready, output_readys(output_idx).B )        
        }
        step(1)
        val input_values_1 = for(input_idx <- 0 until num_input) yield {0}
        val input_valids_1 = for(input_idx <- 0 until num_input) yield {false}
        for (input_idx <- 0 until num_input){
          if(peek(c.io.input_ports(input_idx).ready).toInt>0){
            poke( c.io.input_ports(input_idx).valid, input_valids_1(input_idx).B )
            poke( c.io.input_ports(input_idx).bits, input_values_1(input_idx).U )            
          }
        }
        true
    }

      // Test config switch
      poke( c.io.en, true.B )
      poke( c.io.config.valid, false.B )
      step(10)
      poke( c.io.config.valid, false.B)
      poke( c.io.config.bits, 0.U)
      step(1)
      for(i <- 0 until sources_select.length){
        poke( c.io.config.valid, true.B )
        poke( c.io.config.bits, cfg_info(i).U )
        step(1)
      }
      poke( c.io.config.valid , false.B )
      poke( c.io.config.bits , 0.U )
      step(1)
      feed_random_values
      step(2)
      feed_random_values
      step(2)
      feed_random_values
      step(2)
      feed_random_values
      step(2)
      feed_random_values
      step(20)
}

// class SW1Test extends GenericTest( "Switch", (p:Parameters) => new Switch(Map("id"->0, "num_node"->17, "num_input"->2,"num_output"->2))(p), (c:Switch) => new SwitchTester(c, 
//   node=Map("id"->0, "num_node"->17, "num_input"->2,"num_output"->2), 
//   sources_select=List(List(0, 0)), 
//   offset_select=List(List(0, 0))))

// class SW2Test extends GenericTest( "Switch", (p:Parameters) => new Switch(Map("id"->2, "num_node"->17, "num_input"->2,"num_output"->2))(p), (c:Switch) => new SwitchTester(c, 
//   node=Map("id"->2, "num_node"->17, "num_input"->2,"num_output"->2), 
//   sources_select=List(List(0, 0)), 
//   offset_select=List(List(0, 0))))

// class SW3Test extends GenericTest( "Switch", (p:Parameters) => new Switch(Map("id"->3, "num_node"->17, "num_input"->2,"num_output"->2))(p), (c:Switch) => new SwitchTester(c, 
//   node=Map("id"->3, "num_node"->17, "num_input"->2,"num_output"->2), 
//   sources_select=List(List(0, 0)), 
//   offset_select=List(List(0, 0))))

// class SW4Test extends GenericTest( "Switch", (p:Parameters) => new Switch(Map("id"->5, "num_node"->17, "num_input"->2,"num_output"->2))(p), (c:Switch) => new SwitchTester(c, 
//   node=Map("id"->5, "num_node"->17, "num_input"->2,"num_output"->2), 
//   sources_select=List(List(0, 0)), 
//   offset_select=List(List(0, 0))))

// class SW5Test extends GenericTest( "Switch", (p:Parameters) => new Switch(Map("id"->11, "num_node"->17, "num_input"->3,"num_output"->4))(p), (c:Switch) => new SwitchTester(c, 
//   node=Map("id"->11, "num_node"->17, "num_input"->3,"num_output"->4), 
//   sources_select=List(List(0,0,1,1)), 
//   offset_select=List(List(0,0,0,0))))

// class SW6Test extends GenericTest( "Switch", (p:Parameters) => new Switch(Map("id"->5, "num_node"->31, "num_input"->4,"num_output"->3))(p), (c:Switch) => new SwitchTester(c, 
//   node=Map("id"->5, "num_node"->31, "num_input"->4,"num_output"->3), 
//   sources_select=List(List(0,0,1)), 
//   offset_select=List(List(0,0,0))))

// class SW7Test extends GenericTest( "Switch", (p:Parameters) => new Switch(Map("id"->6, "num_node"->31, "num_input"->4,"num_output"->3))(p), (c:Switch) => new SwitchTester(c, 
//   node=Map("id"->6, "num_node"->31, "num_input"->4,"num_output"->3), 
//   sources_select=List(List(1,1,1)), 
//   offset_select=List(List(0,0,0))))

// class SWMiniTest extends GenericTest( "Switch", (p:Parameters) => new Switch(Map("id"->3, "num_node"->13, "num_input"->3,"num_output"->4))(p), (c:Switch) => new SwitchTester(c, 
//   node=Map("id"->3, "num_node"->13, "num_input"->3,"num_output"->4), 
//   sources_select=List(List(0, 0, 1, 1)), 
//   offset_select=List(List(0, 0, 0, 0))))

// class SWMeshTest extends GenericTest( "Switch", (p:Parameters) => new Switch(Map("id"->1, "num_node"->22, "num_input"->4,"num_output"->3))(p), (c:Switch) => new SwitchTester(c, 
//   node=Map("id"->1, "num_node"->22, "num_input"->4,"num_output"->3), 
//   sources_select=List(List(7,3,7)), 
//   offset_select=List(List(0, 0, 0)),
//   earliest_port=List(3)))

class SWMultiCfgTest extends GenericTest( "Switch", (p:Parameters) => new Switch(Map("id"->1, "num_node"->22, "num_input"->3,"num_output"->3))(p), (c:Switch) => new SwitchTester(c, 
  node=Map("id"->1, "num_node"->22, "num_input"->3,"num_output"->3), 
  sources_select=List(List(3, 3, 2), List(3, 1, 2), List(0, 2, 3)), 
  offset_select=List(List(0, 0, 0), List(0, 0, 0), List(0, 0, 0)),
  earliest_port=List(2,2,0)))