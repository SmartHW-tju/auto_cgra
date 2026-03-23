package rsat.comp

import rsat.comp.bundle.VecDecoupledConfBundle
import rsat.comp.bundle.{NxtSwitchConfigInfoWrapper,SwitchStoredConfigInfoWrapper}
import rsat.comp.module.{RegisterFile,DuplicatorN,Delay,SubnetShifter}
import rsat.top.dsl.IRPrintable
import rsat.util.config._
import rsat.top.config.{DefaultConfig, FPGADefaultConfig}

import chisel3.util._
import chisel3._
import scala.collection.mutable
import scala.util.Random
import rsat.ctrl.CoreKey


class Switch(prop:mutable.Map[String,Any])(implicit val p: Parameters) extends Module
  with IRPrintable{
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
  // Internal Defined Parameter
  // least one type is needed for non-config mode (dataflow mode)


  this.suggestName(s"switch_${id}")

  // ------ Create Hardware ------

  // Initialize the I/O port
  val io = IO(new VecDecoupledConfBundle(num_input, num_output, data_width, config_width))
  // one more for control bit

  // --- Internal Logic ---
  // Enable
  private val enable = io.en

  // Decode the next configuration information
  private val nxt_config_info_bits : UInt = io.config.bits
  private val nxt_config_info_valid : Bool= io.config.valid
  private val nxt_config_info = NxtSwitchConfigInfoWrapper(
    id, num_node,
    num_input, num_output, decomposer,
    max_util, config_width,
    RegNext(nxt_config_info_bits), RegNext(nxt_config_info_valid))

  // Update the configuration information when reconfigured
  val config_file = RegInit(VecInit(Seq.fill(max_util)(0.U(nxt_config_info.num_conf_reg_bit.W))))
  val reconfig_mode : Bool =  enable && nxt_config_info.config_enable
  val reconfig_this : Bool = reconfig_mode && nxt_config_info.config_this
  val dataflow_mode : Bool = enable && !reconfig_mode
  when(reconfig_this){
    // Use the config type to indicate which config to write
    config_file(nxt_config_info.config_idx) :=
      nxt_config_info.config_reg_info
  }
  // val curr_util : UInt =
  //   RegEnable(nxt_config_info.curr_num_util, 0.U, reconfig_this)
  // curr_util.suggestName("curr_util")

  val curr_util : UInt = RegInit(0.U(log2Ceil(max_util).W))
  when(reconfig_this){
    curr_util:= nxt_config_info.curr_num_util
  }


  // Select the configuration by Round-Robin
  val config_pointer : UInt = if(max_util > 1) {
    RegInit(0.U(log2Ceil(max_util).W))
  }else{
    0.U(1.W)
  }
  
  private val curr_config = SwitchStoredConfigInfoWrapper(
    num_input, num_output, decomposer, max_util,
    config_file(config_pointer))

  val firedLookup : Seq[(UInt, Bool)]= (0 until num_input).map(x=>{
      x.U -> io.input_ports(x).fire()
  })

  val last_port_valid = MuxLookup(curr_config.earliest_port,false.B, firedLookup)
  if (max_util > 1){
    when(dataflow_mode & last_port_valid){
    // when(dataflow_mode & VecInit(firedSignals).asUInt.orR){
      config_pointer :=
        Mux(config_pointer === curr_util,0.U,config_pointer + 1.U)
    }.elsewhen(reconfig_this){
      config_pointer := 0.U
    }
  }

  // Duplicate the Incoming data (for broadcast to downstream)
  private val sources_dup = for(input_idx <- 0 until num_input)yield{
    val dup = Module(new DuplicatorN(num_output, data_width)).io
    dup.en := dataflow_mode
    dup.input_port.bits := io.input_ports(input_idx).bits
    dup.input_port.valid := io.input_ports(input_idx).valid
    io.input_ports(input_idx).ready := {
      if(flow_control){
        dup.input_port.ready
        // RegNext((dup.input_port.ready))
      }else{
        true.B// if not flow control, then always ready
      }
    }
    dup
  }

  // Add buffer for output
  private val buffers = for(_ <- 0 until num_output) yield {
    val buff = Module(new Delay(data_width, max_delay, flow_control, mp.MemIsFPGA)).io
    buff.en := dataflow_mode
    if(flow_control){
      buff.delay := DontCare
    }else{
      buff.delay := 0.U
    }
    buff
  }

  // // Shift the output for subnet connection
  // private val subnet_shifter = for(output_idx <- 0 until num_output)yield{
  //   val sub_shift = Module(new SubnetShifter(decomposer, granularity)).io
  //   sub_shift.en := dataflow_mode
  //   sub_shift.offset := RegNext(curr_config.offset_select(output_idx))
  //   sub_shift
  // }

  // Route the Ready
  for(input_idx <- 0 until num_input;
      output_idx <- 0 until num_output){
    val source_select = curr_config.sources_select(output_idx)
    // If the output port do receive value from this input port,
    // then pass the ready otherwise, it is just ready (true)
    when(dataflow_mode){
      sources_dup(input_idx).output_ports(output_idx).ready :=
        Mux(source_select === (input_idx).U,
          RegNext(buffers(output_idx).in.ready),
          //io.output_ports(output_idx).ready,
          false.B)
    }otherwise{
      sources_dup(input_idx).output_ports(output_idx).ready := false.B
    }
  }
  // Ready
  for (output_idx <- 0 until num_output){
    buffers(output_idx).out.ready := io.output_ports(output_idx).ready//RegNext()
  }

  // Route the Valid, Data Bits and Config Bits
  for(output_idx <- 0 until num_output){
    // select -> (valid, data bits, config bits)
    val lookup : Seq[(UInt, (Bool, UInt))]= (0 until num_input).map(x=>{
        x.U -> (
          // valid bit
          // sources_dup(x).output_ports(output_idx).valid,
          sources_dup(x).input_port.fire(),

          // data info
          sources_dup(x).output_ports(output_idx).bits
        )
    })
    
    // buffer
    buffers(output_idx).in.valid :=
      MuxLookup(curr_config.sources_select(output_idx),false.B,
        lookup.map(x=>x._1 -> x._2._1))
    buffers(output_idx).in.bits :=
      MuxLookup(curr_config.sources_select(output_idx),0.U,
        lookup.map(x=>x._1 -> x._2._2))
    // // subnet shift
    // subnet_shifter(output_idx).input_data := buffers(output_idx).out.bits

    // State Machine
    when(dataflow_mode){
      // Valid
      io.output_ports(output_idx).valid :=
        RegNext(buffers(output_idx).out.valid && io.output_ports(output_idx).ready)
      // Bits
      io.output_ports(output_idx).bits :=
        RegNext(buffers(output_idx).out.bits)
    }.otherwise{
        io.output_ports(output_idx).valid := RegNext(false.B)
        io.output_ports(output_idx).bits := RegNext(0.U)
    }
  }

  // Post process
  def postprocess(): Unit = {
    addProp("flow_control", flow_control)
    addProp("granularity", granularity)
    addProp("config_width", config_width)
    addProp("data_width", data_width)
    addProp("max_util", mp.max_util)
    // print(this)
  }
  

  // //  ----- Debug -----
  // when(dataflow_mode){
  //   printf(nxt_config_info.toPrintable)
  //   print_config_file
  // }

  def print_config_file = {
    printf(" ---- config file ---- \n")
    for(idx <- 0 until max_util){
      printf(p"$idx : ${config_file(idx)}\n")}
      for(output_idx <- 0 until num_output){
        printf(p"  output ${output_idx} - source ${curr_config.sources_select(output_idx)}\n")
      }
      for(output_idx <- 0 until num_output){
        printf(p"  output ${output_idx} - offset ${curr_config.offset_select(output_idx)}\n")
      }

    }
  // println(prop)

}

object GenSwitch extends App{

  implicit val p: Parameters = new FPGADefaultConfig
  // Config switch
  val node = mutable.Map[String, Any]()
  val id : Int = 0
  val num_node : Int = 44
  val num_input : Int = 4
  val num_output : Int = 5


  node("id") = id
  node("num_node") = num_node
  node("num_input") = num_input
  node("num_output") = num_output


  (new chisel3.stage.ChiselStage).emitVerilog(new Switch(node))

}