package rsat.comp.bundle

import rsat.top.util.FullInst.insts_prop
import chisel3.util._
import chisel3._


case class FuStoredConfigInfoWrapper (num_input: Int, 
                                      num_output: Int,
                                      decomposer: Int,
                                      max_util: Int,
                                      flow_control : Boolean,
                                      max_delay: Int,
                                      instructions : List[String],
                                      curr_config_info: UInt){
    private val num_config_index_bit : Int = log2Ceil(max_util)
    private var curr_high_bit : Int = curr_config_info.getWidth - 1
    private val num_opcode : Int = instructions.distinct.length
    private val high_bit : Int = curr_high_bit
    private val max_num_operand : Int =
      instructions.map(insts_prop(_).numOperands) max
                                    
    // printf(p"FuStoredConfigInfoWrapper curr_config_info = ${Binary(curr_config_info)}\n")
    // Operands select
    private val num_operand_sel_bit : Int = log2Ceil(num_input + 1)
    // Add default ground input when select value is zero
    val operand_select : Seq[UInt] =
      for(op_idx <- 0 until max_num_operand) yield {
        val info = curr_config_info(curr_high_bit, curr_high_bit - num_operand_sel_bit + 1)
        curr_high_bit -= num_operand_sel_bit
        info.suggestName(s"operand${op_idx}_source")
      }
    // for(oper_idx <- 0 until max_num_operand){
    //   printf(p"operand${oper_idx}_source = ${Binary(operand_select(oper_idx))}\n")
    // }
    

    // Delay per operands select
    // printf("max_delay: " + max_delay + "\n")
    private val num_delay_sel_bit : Int = log2Ceil(max_delay + 1)
    // support zero delay
    val delay_select : Seq[UInt] =
      if(!flow_control){
        for(op_idx <- 0 until max_num_operand) yield {
          val info = curr_config_info(curr_high_bit,
            curr_high_bit - num_delay_sel_bit + 1)
          curr_high_bit -= num_delay_sel_bit
          info.suggestName(s"operand${op_idx}_delay")
        }
      }else{
        for(_ <- 0 until 1) yield {0.U}
        // curr_high_bit -= num_delay_sel_bit * max_num_operand
      }


    // Opcode select
    private val num_opcode_bit : Int = log2Ceil(num_opcode + 1)
    // One more operation added for doing nothing
    val opcode : UInt = curr_config_info(curr_high_bit,
      curr_high_bit - num_opcode_bit + 1)
      .suggestName("opcode")
    curr_high_bit -= num_opcode_bit

    // Offset select
    private val num_offset_bit : Int = log2Ceil(decomposer)
    val offset_select : UInt =
      if(decomposer > 1){
        curr_config_info(curr_high_bit, curr_high_bit - num_offset_bit + 1)
          .suggestName("output_offset")
      }else{
        0.U(1.W)
      }
    curr_high_bit -= num_offset_bit

    // Output select
    private val num_output_bit : Int = log2Ceil(num_output + 1)
    // One more output direction (broadcast to all output port)
    val output_select : UInt = curr_config_info(
      curr_high_bit,curr_high_bit - num_output_bit + 1)
        .suggestName("output_select")
    curr_high_bit -= num_output_bit
    
    // Broadcast to all output
    // private val num_output_bit : Int = log2Ceil(num_output + 1)
    // One more output direction (broadcast to all output port)
    val output_broadcast : UInt = curr_config_info(curr_high_bit, curr_high_bit - 1 + 1)
        .suggestName("output_Broadcast")
    curr_high_bit -= 1

    // val output2_select : UInt = curr_config_info(
    //   curr_high_bit,curr_high_bit - num_output_bit + 1)
    //     .suggestName("output_select")
    // curr_high_bit -= num_output_bit

    // exe mode
    // val exe_mode: UInt = if(max_util > 1) { 
    //     curr_high_bit -= 2
    //     curr_config_info(curr_high_bit + 2, curr_high_bit+1)
    //   } else {
    //     0.U(2.W)
    //   }
    val exe_mode: UInt = curr_config_info(curr_high_bit, curr_high_bit - 2 + 1)
    curr_high_bit -= 2

    val jump_config: UInt = if(max_util > 1) { 
        curr_high_bit -= num_config_index_bit
        curr_config_info(curr_high_bit + num_config_index_bit, curr_high_bit+1)
      } else {
          0.U
      }

    // Used Bit
    val num_conf_reg_bit : Int = high_bit - curr_high_bit
    val config_reg_info : UInt = curr_config_info(high_bit, curr_high_bit + 1)
    // println("num conf reg bit = " + num_conf_reg_bit)
    // println("stored config info width = " + config_reg_info.getWidth)
    // printf(p"config_reg_info  = ${Binary(config_reg_info)}\n\n")
    // printf("wrapper num_operand_sel_bit = " + num_operand_sel_bit + ", num_delay_sel_bit = " + num_delay_sel_bit +
    //       ", num_opcode_bit = " + num_opcode_bit + ", num_offset_bit = " + num_offset_bit + ", num_output_bit = " +num_output_bit +"\n\n")
    require(num_conf_reg_bit <= curr_config_info.getWidth,
      s"You need $num_conf_reg_bit store the information of configuration, " +
        s"but the space in one data packet is just ${curr_config_info.getWidth}")

    implicit def toPrintable: Printable = {
      val opcode2instruction = for(opcode_idx <- 0 until num_opcode) yield {
        p"${instructions(opcode_idx)}\'opcode = ${opcode_idx + 1}"
      }
      val operand_sel_del_print = for(oper_idx <- 0 until max_num_operand) yield {
        p"opds$oper_idx : src = ${operand_select(oper_idx)}, " +
        (if(!flow_control){p"delay = ${delay_select(oper_idx)}"}
        else{p"dynamic (no delay)"})
      }
      p"\n-----------------------------------------\nconfig reg info bits = ${config_reg_info}\n" +
      operand_sel_del_print.reduceLeft(_ + p", \n" + _) +
        // "Pass\'opcode = 0, " +
        // opcode2instruction.reduceLeft(_ + p", " + _) + p"\n" +
      p"\nopcode = $opcode, output = $output_select, offset = $offset_select , output_broadcast = $output_broadcast, exe_mode = $exe_mode , jump_config = $jump_config \n-----------------------------------------\n" 

    }
  }

  case class NxtFuConfigInfoWrapper(id: Int, num_node: Int,
                                        num_input: Int, num_output: Int,
                                        decomposer: Int,
                                        flow_control : Boolean,
                                        max_util: Int,
                                        max_delay: Int,
                                        data_width: Int,
                                        instructions : List[String],
                                        config_info: UInt, config_valid: Bool){
    private val num_config_index_bit : Int = log2Ceil(max_util)
    private var curr_high_bit : Int = data_width - 1

    // ------ Identifier Information ------
    val data_valid: UInt = config_info(curr_high_bit)
    curr_high_bit -= 1
    // Node ID
    require(num_node > 1)
    private val num_id_bit : Int = log2Ceil(num_node)
    val node_id : UInt = config_info(curr_high_bit, curr_high_bit - num_id_bit + 1).suggestName("node_id")
    curr_high_bit -= num_id_bit
    // Configuration Index
    val config_idx : UInt =
      if(max_util > 1) {
        curr_high_bit -= num_config_index_bit
        // printf(p"   Configuration Index curr_high_bit = ${curr_high_bit}\n")
        config_info(curr_high_bit + num_config_index_bit, curr_high_bit+1)
          .suggestName("config_index")
        // curr_high_bit -= num_config_index_bit.U
      }else{
        0.U(1.W)
      }

    // printf(p"Configuration Index config_idx = ${config_idx}\n")

    val curr_num_util : UInt =
      if (max_util > 1){
        curr_high_bit -= num_config_index_bit
        // println(p"   Configuration Index curr_high_bit = ${curr_high_bit}\n")
        config_info(curr_high_bit + num_config_index_bit, curr_high_bit+1)
          .suggestName("curr_util")
        // curr_high_bit -= num_config_index_bit.U
      }else{
        0.U(1.W)
      }

    // println(p"Configuration Index curr_num_util = ${curr_num_util}\n")
    val config_enable : Bool = data_valid.asBool & config_valid.suggestName("config_enable")
    val config_this : Bool = (config_enable && node_id === id.U).suggestName("config_this")

    // println(p"Configuration node_id = ${node_id}\n")
    // ------ Stored Information ------
    private val stored_high_bit : Int = curr_high_bit

    private val stored_config_info = FuStoredConfigInfoWrapper(
      num_input, num_output,
      decomposer, max_util, 
      flow_control, max_delay,
      instructions,
      config_info(stored_high_bit,0)
    )

    // Total config bit info
    val num_conf_reg_bit : Int = stored_config_info.num_conf_reg_bit
    val config_reg_info : UInt = stored_config_info.config_reg_info
    // println("num conf reg bit = " + num_conf_reg_bit)
    // println("stored config info width = " + config_reg_info.getWidth)
    require(config_reg_info.getWidth == num_conf_reg_bit)

    // Debug
    implicit def toPrintable : Printable ={
      
      p"fu $id: config idx = $config_idx, curr_num_util = $curr_num_util,  " +
        p"id_field = $node_id\n" +
        stored_config_info.toPrintable + "-----saved end----\n"
    }
  }

  // def bit_decode(data:UInt, num_bits : Int*) : List[UInt] = {
  //   val width : Int = data.getWidth
  //   require(width >= num_bits.sum)
  //   if(width > num_bits.sum)
  //     println(s"${width - num_bits.sum} bit not decoded")
  //   var curr_high_bit = width - 1
  //   (for(num_bit <- num_bits) yield {
  //     val dec = data(curr_high_bit, curr_high_bit - num_bit + 1)
  //     curr_high_bit -= num_bit
  //     dec
  //   }).toList
  // }
