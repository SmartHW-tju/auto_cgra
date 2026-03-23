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

class demoPETester(c: ProcessingElement, 
                  node: Map[String, Any], 
                  operand_source: List[Int],
                  operand_delay: List[Int],
                  offset_select: Int,
                  output_select: Int
                  ) extends PeekPokeTester(c) with configGen{

  val id = node("id").asInstanceOf[Int]
  val num_node = node("num_node").asInstanceOf[Int]
  val num_input = node("num_input").asInstanceOf[Int]
  val num_output = node("num_output").asInstanceOf[Int]
  val instructions : List[String] = node("instructions").asInstanceOf[List[String]]

  val data_width = c.p(CompKey).data_width

  // Calculate the internal parameter
  val cfg_info = peCfgGen(num_node = num_node,
                    max_util = c.p(CompKey).peParams.max_util,
                    num_inport = num_input,
                    num_outport = num_output,
                    decomposer = c.p(CompKey).data_width/c.p(CompKey).granularity,
                    max_delay = c.p(CompKey).peParams.max_util,
                    flow_control = c.p(CompKey).flow_control,  
                    config_width = c.p(CompKey).configBits,    
                    config_index = 0,
                    instructions = instructions,
                    numRegs = c.p(CompKey).peParams.reg_file_size,
                    curr_num_util = 0,
                    node_id = id,
                    operand_source = operand_source,
                    operand_delay = operand_delay,
                    opcode = 2,
                    offset_select = offset_select,
                    output_select = output_select,
                    output_broadcast = 0)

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
          poke( c.io.input_ports(input_idx).valid, input_valids_1(input_idx).B )
          poke( c.io.input_ports(input_idx).bits, input_values_1(input_idx).U )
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
      poke( c.io.config.valid, true.B )
      poke( c.io.config.bits, cfg_info.U )
      step(1)
      poke( c.io.config.valid , false.B )
      poke( c.io.config.bits , 0.U )
      feed_random_values
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(20)
}


class PEFuncTester(c: ProcessingElement, 
                  node: Map[String, Any], 
                  ) extends PeekPokeTester(c) with configGen{

  val id = node("id").asInstanceOf[Int]
  val num_node = node("num_node").asInstanceOf[Int]
  val num_input = node("num_input").asInstanceOf[Int]
  val num_output = node("num_output").asInstanceOf[Int]
  val instructions : List[String] = node("instructions").asInstanceOf[List[String]]

  val data_width = c.p(CompKey).data_width

  // Calculate the internal parameter
  val cfg_info_reg = peCfgGen(num_node = num_node,
                      max_util = c.p(CompKey).peParams.max_util,
                      num_inport = num_input,
                      num_outport = num_output,
                      decomposer = c.p(CompKey).data_width/c.p(CompKey).granularity,
                      max_delay = c.p(CompKey).peParams.max_util,
                      flow_control = c.p(CompKey).flow_control,  
                      config_width = c.p(CompKey).configBits,    
                      config_index = 0,
                      instructions = instructions,
                      numRegs = c.p(CompKey).peParams.reg_file_size,
                      curr_num_util = 0,
                      node_id = id,
                      operand_source = List(1,0),
                      operand_delay = List(0,0),
                      opcode = 0,
                      offset_select = 0,
                      output_select = 3,
                      output_broadcast = 0,
                      exe_mode = 0,
                      jump_pointer = 0)

  val cfg_info_mul = peCfgGen(num_node = num_node,
                      max_util = c.p(CompKey).peParams.max_util,
                      num_inport = num_input,
                      num_outport = num_output,
                      decomposer = c.p(CompKey).data_width/c.p(CompKey).granularity,
                      max_delay = c.p(CompKey).peParams.max_util,
                      flow_control = c.p(CompKey).flow_control,  
                      config_width = c.p(CompKey).configBits,    
                      config_index = 0,
                      instructions = instructions,
                      numRegs = c.p(CompKey).peParams.reg_file_size,
                      curr_num_util = 1,
                      node_id = id,
                      operand_source = List(1,3),
                      operand_delay = List(0,0),
                      opcode = 2,
                      offset_select = 0,
                      output_select = 4,
                      output_broadcast = 0,
                      exe_mode = 0,
                      jump_pointer = 0)

  val cfg_info_add = peCfgGen(num_node = num_node,
                      max_util = c.p(CompKey).peParams.max_util,
                      num_inport = num_input,
                      num_outport = num_output,
                      decomposer = c.p(CompKey).data_width/c.p(CompKey).granularity,
                      max_delay = c.p(CompKey).peParams.max_util,
                      flow_control = c.p(CompKey).flow_control,  
                      config_width = c.p(CompKey).configBits,    
                      config_index = 1,
                      instructions = instructions,
                      numRegs = c.p(CompKey).peParams.reg_file_size,
                      curr_num_util = 1,
                      node_id = id,
                      operand_source = List(2,4),
                      operand_delay = List(0,0),
                      opcode = 1,
                      offset_select = 0,
                      output_select = 3,
                      output_broadcast = 0,
                      exe_mode = 0,
                      jump_pointer = 0)

  val cfg_info_pass = peCfgGen(num_node = num_node,
                      max_util = c.p(CompKey).peParams.max_util,
                      num_inport = num_input,
                      num_outport = num_output,
                      decomposer = c.p(CompKey).data_width/c.p(CompKey).granularity,
                      max_delay = c.p(CompKey).peParams.max_util,
                      flow_control = c.p(CompKey).flow_control,  
                      config_width = c.p(CompKey).configBits,    
                      config_index = 2,
                      instructions = instructions,
                      numRegs = c.p(CompKey).peParams.reg_file_size,
                      curr_num_util = 2,
                      node_id = id,
                      operand_source = List(3,0),
                      operand_delay = List(0,0),
                      opcode = 0,
                      offset_select = 0,
                      output_select = 2,
                      output_broadcast = 0,
                      exe_mode = 0,
                      jump_pointer = 0)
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
          poke( c.io.input_ports(input_idx).valid, input_valids_1(input_idx).B )
          poke( c.io.input_ports(input_idx).bits, input_values_1(input_idx).U )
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
      poke( c.io.config.valid, true.B )
      poke( c.io.config.bits, cfg_info_reg.U )
      step(1)
      poke( c.io.config.valid , false.B )
      poke( c.io.config.bits , 0.U )
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(1)
      poke( c.io.config.valid , true.B  )
      poke( c.io.config.bits , cfg_info_mul.U )
      step(1)
      poke( c.io.config.valid , true.B  )
      poke( c.io.config.bits , cfg_info_add.U )
      step(1)
      poke( c.io.config.valid , true.B  )
      poke( c.io.config.bits , cfg_info_pass.U )
      step(1)
      poke( c.io.config.valid , false.B )
      poke( c.io.config.bits , 0.U )
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(20)
}


class PEModeTester(c: ProcessingElement, 
                  node: Map[String, Any], 
                  ) extends PeekPokeTester(c) with configGen{

  val id = node("id").asInstanceOf[Int]
  val num_node = node("num_node").asInstanceOf[Int]
  val num_input = node("num_input").asInstanceOf[Int]
  val num_output = node("num_output").asInstanceOf[Int]
  val instructions : List[String] = node("instructions").asInstanceOf[List[String]]

  val data_width = c.p(CompKey).data_width

  // Calculate the internal parameter
  val cfg_info_pass_1 = peCfgGen(num_node = num_node,
                      max_util = c.p(CompKey).peParams.max_util,
                      num_inport = num_input,
                      num_outport = num_output,
                      decomposer = c.p(CompKey).data_width/c.p(CompKey).granularity,
                      max_delay = c.p(CompKey).peParams.max_util,
                      flow_control = c.p(CompKey).flow_control,  
                      config_width = c.p(CompKey).configBits,    
                      config_index = 0,
                      instructions = instructions,
                      numRegs = c.p(CompKey).peParams.reg_file_size,
                      curr_num_util = 0,
                      node_id = id,
                      operand_source = List(2,0),
                      operand_delay = List(0,0),
                      opcode = 0,
                      offset_select = 0,
                      output_select = 1,
                      output_broadcast = 0,
                      exe_mode = 2,
                      jump_pointer = 1)

  val cfg_info_pass_2 = peCfgGen(num_node = num_node,
                      max_util = c.p(CompKey).peParams.max_util,
                      num_inport = num_input,
                      num_outport = num_output,
                      decomposer = c.p(CompKey).data_width/c.p(CompKey).granularity,
                      max_delay = c.p(CompKey).peParams.max_util,
                      flow_control = c.p(CompKey).flow_control,  
                      config_width = c.p(CompKey).configBits,    
                      config_index = 1,
                      instructions = instructions,
                      numRegs = c.p(CompKey).peParams.reg_file_size,
                      curr_num_util = 1,
                      node_id = id,
                      operand_source = List(2,0),
                      operand_delay = List(0,0),
                      opcode = 0,
                      offset_select = 0,
                      output_select = 2,
                      output_broadcast = 0,
                      exe_mode = 2,
                      jump_pointer = 2)

  val cfg_info_pass_3 = peCfgGen(num_node = num_node,
                      max_util = c.p(CompKey).peParams.max_util,
                      num_inport = num_input,
                      num_outport = num_output,
                      decomposer = c.p(CompKey).data_width/c.p(CompKey).granularity,
                      max_delay = c.p(CompKey).peParams.max_util,
                      flow_control = c.p(CompKey).flow_control,  
                      config_width = c.p(CompKey).configBits,    
                      config_index = 2,
                      instructions = instructions,
                      numRegs = c.p(CompKey).peParams.reg_file_size,
                      curr_num_util = 1,
                      node_id = id,
                      operand_source = List(2,0),
                      operand_delay = List(0,0),
                      opcode = 0,
                      offset_select = 0,
                      output_select = 3,
                      output_broadcast = 0,
                      exe_mode = 2,
                      jump_pointer = 1)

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
          poke( c.io.input_ports(input_idx).valid, input_valids_1(input_idx).B )
          poke( c.io.input_ports(input_idx).bits, input_values_1(input_idx).U )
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
      poke( c.io.config.valid, true.B )
      poke( c.io.config.bits, cfg_info_pass_1.U )
      step(1)
      poke( c.io.config.valid, true.B )
      poke( c.io.config.bits, cfg_info_pass_2.U )
      step(1)
      poke( c.io.config.valid, true.B )
      poke( c.io.config.bits, cfg_info_pass_3.U )
      step(1)
      poke( c.io.config.valid , false.B )
      poke( c.io.config.bits , 0.U )
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(1)
      feed_random_values
      step(20)
}


class PE1Test extends GenericTest( "PE1", (p:Parameters) => new ProcessingElement(Map("id"->1, "num_node"->13, "num_input"->2,"num_output"->1,"instructions"->List("Add", "Mul")))(p), (c:ProcessingElement) => new demoPETester(c, 
  node=Map("id"->1, "num_node"->13, "num_input"->2,"num_output"->1,"instructions"->List("FAdd32", "FMul32")),
  operand_source = List(1,2),
  operand_delay = List(0,0),
  offset_select = 0,
  output_select = 1))

class PE2Test extends GenericTest( "PE2", (p:Parameters) => new ProcessingElement(Map("id"->7, "num_node"->17, "num_input"->2,"num_output"->2,"instructions"->List("Add", "Mul")))(p), (c:ProcessingElement) => new demoPETester(c, 
  node=Map("id"->7, "num_node"->17, "num_input"->2,"num_output"->2,"instructions"->List("Add", "Mul")),
  operand_source = List(1,1),
  operand_delay = List(0,0),
  offset_select =  0,
  output_select = 1))

class PE3Test extends GenericTest( "PE3", (p:Parameters) => new ProcessingElement(Map("id"->1, "num_node"->31, "num_input"->2,"num_output"->1,"instructions"->List("Add", "Mul")))(p), (c:ProcessingElement) => new demoPETester(c, 
  node=Map("id"->1, "num_node"->31, "num_input"->2,"num_output"->1,"instructions"->List("Add", "Mul")),
  operand_source = List(1,1),
  operand_delay = List(0,0),
  offset_select =  0,
  output_select = 1))

class PE4Test extends GenericTest( "PE3", (p:Parameters) => new ProcessingElement(Map("id"->16, "num_node"->31, "num_input"->4,"num_output"->4,"instructions"->List("Add", "Mul")))(p), (c:ProcessingElement) => new demoPETester(c, 
  node=Map("id"->16, "num_node"->31, "num_input"->4,"num_output"->4,"instructions"->List("Add", "Mul")),
  operand_source = List(1,1),
  operand_delay = List(0,0),
  offset_select =  0,
  output_select = 3))


class PEMeshTest extends GenericTest( "PE3", (p:Parameters) => new ProcessingElement(Map("id"->4, "num_node"->31, "num_input"->2,"num_output"->2,"instructions"->List("Add", "Mul")))(p), (c:ProcessingElement) => new demoPETester(c, 
  node=Map("id"->4, "num_node"->31, "num_input"->2,"num_output"->2,"instructions"->List("Add", "Mul")),
  operand_source = List(1,2),
  operand_delay = List(0,0),
  offset_select =  0,
  output_select = 2))

class PEMACTest extends GenericTest( "static dymatic", (p:Parameters) => new ProcessingElement(Map("id"->11, "num_node"->31, "num_input"->2,"num_output"->2,"instructions"->List("FAdd32", "FMul32")))(p), (c:ProcessingElement) => new PEFuncTester(c, 
  node=Map("id"->11, "num_node"->31, "num_input"->2,"num_output"->2,"instructions"->List("FAdd32", "FMul32"))))


class PEPASSTest extends GenericTest( "static dymatic", (p:Parameters) => new ProcessingElement(Map("id"->4, "num_node"->25, "num_input"->2,"num_output"->2,"instructions"->List("Pass", "Add32x2", "Mul32x2", "Add32", "Mul32")))(p), (c:ProcessingElement) => new PEModeTester(c, 
  node=Map("id"->4, "num_node"->25, "num_input"->2,"num_output"->2,"instructions"->List("Pass", "Add32x2", "Mul32x2", "Add32", "Mul32"))))