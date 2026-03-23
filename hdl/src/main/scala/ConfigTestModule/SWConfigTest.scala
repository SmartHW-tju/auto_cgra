package rsat.comp

import chisel3._
import chisel3.util._
import rsat.comp.bundle.{NxtSwitchConfigInfoWrapper,SwitchStoredConfigInfoWrapper}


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

class SWConfigTest(prop:mutable.Map[String,Any])(implicit val p: Parameters) extends Module with IRPrintable{

  // Assign initial properties
  apply(prop)
  val mp = p(CompKey).swParams

  // Derived Parameters
  private val id = getValue(getPropByKey("id")).asInstanceOf[Int]
  private val num_node = getPropByKey("num_node").asInstanceOf[Int]
  private val num_input:Int = getPropByKey("num_input").asInstanceOf[Int]
  private val num_output:Int = getPropByKey("num_output").asInstanceOf[Int]

  private val config_width = p(CompKey).configBits 
  private val data_width:Int = p(CompKey).data_width
  private val granularity = p(CompKey).granularity
  private val flow_control = p(CompKey).flow_control
  private val max_util = mp.max_util
  require(max_util > 0, "Switch must have utility greater than zero")
  private val max_delay = mp.max_delay

  private val decomposer:Int = data_width / granularity


  // ------ Create Hardware ------

  // Initialize the I/O port
  val io = IO(new Bundle {
    val config = Flipped(ValidIO(UInt(config_width.W)))
  })  
  // --- Internal Logic (Wire and Register) ---

  private val nxt_config_info_bits : UInt = io.config.bits
  private val nxt_config_info_valid : Bool= io.config.valid
  private val nxt_config_info = NxtSwitchConfigInfoWrapper(
    id, num_node,
    num_input, num_output, decomposer,
    max_util, config_width,
    RegNext(nxt_config_info_bits), RegNext(nxt_config_info_valid))

  printf(nxt_config_info.toPrintable)

  def postprocess(): Unit = {}
}

