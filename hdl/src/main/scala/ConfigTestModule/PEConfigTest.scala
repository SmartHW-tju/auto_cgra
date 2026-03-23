package rsat.comp

import chisel3._
import chisel3.util._
import rsat.comp.bundle.{NxtFuConfigInfoWrapper,FuStoredConfigInfoWrapper}


import rsat.top.util.FullInst._
import rsat.top.dsl.IRPrintable
import rsat.top.util.FixedConfig._
import rsat.util._
import rsat.util.config._
import rsat.top.config.DefaultConfig
import rsat.ctrl.CoreKey
import rsat.top.util.FullInst._

import chisel3.util._
import chisel3._

import scala.collection.mutable

class PEConfigTest(prop:mutable.Map[String,Any])(implicit val p: Parameters) extends Module with IRPrintable{

  // Assign initial properties
  apply(prop)
  val mp = p(CompKey).peParams

  // Derived Parameters
  private val id = getValue(getPropByKey("id")).asInstanceOf[Int]
  private val num_node = getPropByKey("num_node").asInstanceOf[Int]
  private val num_input:Int = getPropByKey("num_input").asInstanceOf[Int]
  private val num_output:Int = getPropByKey("num_output").asInstanceOf[Int]  
  private val instructions : List[String] = {
    if(getPropByKey("instruction") != None){
      val instList = getPropByKey("instruction").asInstanceOf[List[String]] 
      if(instList.head != "Pass") "Pass" +: instList else instList
    }else if(getPropByKey("instructions") != None){
      val instList = getPropByKey("instructions").asInstanceOf[List[String]]
      if(instList.head != "Pass") "Pass" +: instList else instList
    }else{
      require(false, "insstructions not defined")
      List("Pass")
    }
  }
  private val config_width = p(CompKey).configBits 
  
  private val data_width:Int = p(CompKey).data_width
  private val granularity = p(CompKey).granularity
  private val flow_control = p(CompKey).flow_control
  private val max_delay = mp.max_delay
  private val max_util = mp.max_util
  private val register_file_size = mp.reg_file_size  
  private val readLatency = mp.RFReadLatency
  require(max_util > 0, "FU must have utility greater than zero")
  private val decomposer:Int = data_width / granularity

  this.suggestName(s"ProcessingElement_id${id}")

  // Internal Defined Parameter
  private val num_opcode : Int = instructions.distinct.length + 1  // defualt opcode = 0 is Pass
  private val num_operand : Int = instructions.map(insts_prop(_).numOperands) max
  private val num_config_bit : Int = log2Ceil(max_util) // + 1 means at
  // least one type is needed for non-config mode (dataflow mode)

  // ------ Create Hardware ------

  // Initialize the I/O port
  val io = IO(new Bundle {
    val config = Flipped(ValidIO(UInt(config_width.W)))
  })    
  // --- Internal Logic (Wire and Register) ---
  val conf_init :: dataflow :: last :: Nil = Enum(3)
  val config_pointer_stateReg = RegInit(conf_init)

  // Decode the next configuration information
  val nxt_config_info_bits : UInt = io.config.bits
  val nxt_config_info_valid : Bool= io.config.valid

  val nxt_config_info = NxtFuConfigInfoWrapper(
    id, num_node,
    num_input + register_file_size,
    num_output + register_file_size,
    decomposer,flow_control,
    max_util, max_delay, config_width,
    instructions,
    RegNext(nxt_config_info_bits).suggestName("nxt_config_info_bits"),
    RegNext(nxt_config_info_valid).suggestName("nxt_config_info_valid"))

  printf(nxt_config_info.toPrintable)

  def postprocess(): Unit = {}
}

