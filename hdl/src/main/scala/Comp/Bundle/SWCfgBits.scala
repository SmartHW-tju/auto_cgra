package rsat.comp.bundle

import chisel3.util._
import chisel3._

case class SwitchStoredConfigInfoWrapper(num_input: Int, num_output: Int,
                                               decomposer: Int, max_util: Int,
                                               curr_config_info: UInt){

    private val num_config_index_bit : Int = log2Ceil(max_util)                                            
    private var curr_high_bit : Int = curr_config_info.getWidth - 1
    private val high_bit : Int = curr_high_bit

    // Sources Info
    private val num_source_sel_bit : Int = log2Ceil(num_input + 1)
    // Add default ground input when select value is zero
    val sources_select : IndexedSeq[UInt] =
      for(_ <- 0 until num_output) yield{
        val info = curr_config_info(curr_high_bit, curr_high_bit - num_source_sel_bit + 1)
        curr_high_bit -= num_source_sel_bit
        info
      }

    // Offset Info
    val num_offset_bit : Int = log2Ceil(decomposer)
    val offset_select : IndexedSeq[UInt] =
      for(_ <- 0 until num_output) yield{
        if(decomposer > 1){
          val info = curr_config_info(curr_high_bit, curr_high_bit - num_offset_bit + 1)
          curr_high_bit -= num_offset_bit
          info
        }else{
          0.U
        }
      }

    val sources_mate_select : UInt =
      if(max_util > 1) {
        curr_high_bit -= num_config_index_bit
        curr_config_info(curr_high_bit+num_config_index_bit, curr_high_bit+1)
          .suggestName("sources_mate_select")
      }else{
        0.U(1.W)
      }

    val drain_mate_select : UInt =
      if(max_util > 1) {
        curr_high_bit -= num_config_index_bit
        curr_config_info(curr_high_bit+num_config_index_bit, curr_high_bit+1)
          .suggestName("drain_mate_select")
      }else{
        0.U(1.W)
      }
    
    val earliest_port = curr_config_info(curr_high_bit, curr_high_bit - num_source_sel_bit + 1)
    curr_high_bit -= num_source_sel_bit
    
    // Used Bit
    val num_conf_reg_bit : Int = high_bit - curr_high_bit
    val config_reg_info : UInt = curr_config_info(high_bit, curr_high_bit + 1)

    // println("wrapper num_source_sel_bit = " + num_source_sel_bit + ", num_offset_bit = " + num_offset_bit+"\n\n")

    require(num_conf_reg_bit <= curr_config_info.getWidth,
      s"You need $num_conf_reg_bit store the information of configuration, " +
        s"but the space in one data packet is just ${curr_config_info.getWidth}")

    implicit def toPrintable: Printable = {
      val out_off_sel_print = for(out_idx <- 0 until num_output) yield {
        p"Out $out_idx src = ${sources_select(out_idx)}, " +
          p"off = ${offset_select(out_idx)} "
      }
      out_off_sel_print.reduceLeft(_ + p"\n" + _) + p"\n"
    }
}


case class NxtSwitchConfigInfoWrapper(id: Int, num_node: Int,
                                            num_input: Int, num_output: Int,
                                            decomposer: Int,
                                            max_util: Int,
                                            data_width: Int,
                                            config_info: UInt, config_valid: Bool){
    private val num_config_index_bit : Int = log2Ceil(max_util)
    private var curr_high_bit : Int = data_width - 1
    // println(s"start curr_high_bit = ${curr_high_bit}")
    // ------ Identifier Information ------
    val data_valid: UInt = config_info(curr_high_bit)
    curr_high_bit -= 1

    // Node ID
    require(num_node > 1)
    private val num_id_bit : Int = log2Ceil(num_node)

    // println(s"num_id_bit curr_high_bit = ${curr_high_bit}, ${curr_high_bit - num_id_bit + 1}")
    val node_id : UInt = config_info(curr_high_bit, curr_high_bit - num_id_bit + 1)
    curr_high_bit -= num_id_bit


    // Configuration Index
    val config_idx : UInt =
      if(max_util > 1) {
        curr_high_bit -= num_config_index_bit
        // println(s"config_idx curr_high_bit = ${curr_high_bit+num_config_index_bit}, ${curr_high_bit + 1}")
        config_info(curr_high_bit + num_config_index_bit, curr_high_bit + 1)
          .suggestName("config_index")
      }else{
        0.U(1.W)
      }

      
    val curr_num_util : UInt =
      if (max_util > 1){
        curr_high_bit -= num_config_index_bit
        // println(s"curr_num_util curr_high_bit = ${curr_high_bit + num_config_index_bit}, ${curr_high_bit + 1}")
        config_info(curr_high_bit + num_config_index_bit, curr_high_bit + 1)
      }else{
        0.U(1.W)
      }

    val config_enable : Bool = config_valid & data_valid.asBool
    val config_this : Bool = config_enable && node_id === id.U
    // printf(p"node_id = ${node_id}\n")

    // ------ Stored Information ------
    private val stored_high_bit : Int = curr_high_bit

    private val stored_config_info = SwitchStoredConfigInfoWrapper(
      num_input,num_output,decomposer, max_util, config_info(stored_high_bit,0))

    // Total config bit info
    val num_conf_reg_bit : Int = stored_config_info.num_conf_reg_bit
    val config_reg_info : UInt = stored_config_info.config_reg_info
    // println("num conf reg bit = " + num_conf_reg_bit)
    // println("stored config info width = " + config_reg_info.getWidth)
    require(config_reg_info.getWidth == num_conf_reg_bit)

    // printf(p"config_info  = ${Hexadecimal(config_info)}\n\n")
    // printf(p"config_reg_info  = ${Binary(config_reg_info)}\n\n")
    // println(s"wrapper num_config_index_bit = ${num_config_index_bit}\n  " +
    //        s"                  num_id_bit = ${num_id_bit}\n")

    implicit def toPrintable : Printable ={
      p"switch $id: config type = $config_idx, curr_num_util = $curr_num_util, " +
        p"id_field = $node_id\n" + stored_config_info.toPrintable
    }
  }