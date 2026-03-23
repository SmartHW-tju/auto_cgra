package unittest

import chisel3._
import chisel3.util._
import chiseltest._
import scala.math._
import scala.util.Random._
import unittest.util._
import unittest.util.CgraTestUtil._
import rsat.top.util.FullInst.insts_prop

import scala.collection.mutable.Map
import scala.collection.mutable.ListBuffer

trait configGen { 
    def affCfgGen(id: Int,
            num_node: Int,
            cfg_type: Int,
            num_cfg_type: Int,
            mask_bits: Int,
            num_ports: Int,
            max_dim: Int,
            addr_width: Int,
            config_width: Int,
            addrStrides: ListBuffer[ListBuffer[Int]],
            addrStartAddr: ListBuffer[Int],
            forRange: ListBuffer[ListBuffer[Int]],
            forDimensionality: ListBuffer[Int],
            schStrides: ListBuffer[ListBuffer[Int]],
            schStartAddr: ListBuffer[Int],
            mode: Int=0,
            mask_decomposer: Int=0,
            mask_decomposer_width: Int=0): IndexedSeq[BigInt] = {

    val num_id_bit : Int = log2Ceil(num_node)
    val config_type_bit: Int = log2Ceil(num_cfg_type)
    val cfg_need_bits: Int = num_ports*(3*max_dim + 2)*addr_width + log2Ceil(max_dim)*(num_ports) + 2 + mask_decomposer_width
    val unit_cfg_bits: Int = (config_width - num_id_bit - mask_bits - config_type_bit)
    val cfg_index: Int = (cfg_need_bits / unit_cfg_bits) + 1
    val total_cfg_bits: Int = cfg_index * unit_cfg_bits
    val num_tail_zero: Int = total_cfg_bits.max(config_width) - cfg_need_bits

    println(s"num_node: ${num_node}\n" + 
            s"addr_width: ${addr_width}\n" +
            s"num_ports: ${num_ports}\n" +
            s"config_width: ${config_width}\n\n"
    )

    println(s"cfg_need_bits: ${cfg_need_bits}\n" +
            s"unit_cfg_bits: ${unit_cfg_bits}\n" +
            s"num_id_bit: ${num_id_bit}" +
            s"mask_bits: ${mask_bits}" +
            s"config_type_bit: ${config_type_bit}" +
            s"(cfg_need_bits / unit_cfg_bits): ${(cfg_need_bits / unit_cfg_bits)}\n" +
            s"cfg_index: ${cfg_index}\n" +
            s"total_cfg_bits: ${total_cfg_bits}\n" +
            s"num_tail_zero: ${num_tail_zero}\n\n"
            )

    val head_id = BigInt(id).Bi(num_id_bit)
    val head_cfg_type = BigInt(cfg_type).Bi(config_type_bit)

    if(addrStrides.length < num_ports){
        for(i <- 0 until (num_ports - addrStrides.length)){
            addrStrides += ListBuffer[Int]()
        }
    }
    
    // for(i <- 0 until num_ports){
    //     if(addrStrides(i))
    // }
    addrStrides.foreach{a => {if(a.length < max_dim){for(i <- 0 until (max_dim - a.length)){ a += 0 }}}}
    
    if(addrStartAddr.length < num_ports){
        for(i <- 0 until (num_ports - addrStartAddr.length)){
            addrStartAddr += 0
        }
    }
    if(forRange.length < num_ports){
        for(i <- 0 until (num_ports - forRange.length)){
            forRange += ListBuffer[Int]()
        }
    }
    forRange.foreach{a => {if(a.length < max_dim){for(i <- 0 until (max_dim - a.length)){ a += 0 }}}}
    if(forDimensionality.length < num_ports){
        for(i <- 0 until (num_ports - forDimensionality.length)){
            forDimensionality += 0
        }
    }
    if(schStrides.length < num_ports){
        for(i <- 0 until (num_ports - schStrides.length)){
            schStrides += ListBuffer[Int]()
        }
    }
    schStrides.foreach{a => {if(a.length < max_dim){for(i <- 0 until (max_dim - a.length)){ a += 0 }}}}
    if(schStartAddr.length < num_ports){
        for(i <- 0 until (num_ports - schStartAddr.length)){
            schStartAddr += 0
        }
    }
    println(s"addrStrides: ${addrStrides}\n" +
            s"addrStartAddr: ${addrStartAddr}\n" +
            s"forRange: ${forRange}\n" +
            s"forDimensionality: ${forDimensionality}\n" +
            s"schStrides: ${schStrides}\n" +
            s"schStartAddr: ${schStartAddr}\n" +
            s"mode: $mode\n\n"
            )

    println(s"addrStrides.flatten.toList: ${addrStrides.flatten.toList}\n")

    val config_message: BigInt= {
        BigInt(0) |*| (addrStrides.flatten.toList, (num_ports*max_dim), addr_width) |*|
        (addrStartAddr.toList, num_ports, addr_width) |*|
        (forRange.flatten.toList, (num_ports*max_dim), addr_width) |*|
        (forDimensionality.toList, num_ports, log2Ceil(max_dim)) |*|
        (schStrides.flatten.toList, (num_ports*max_dim), addr_width) |*|
        (schStartAddr.toList, num_ports, addr_width) |||
        (mode, 2) |||
        (mask_decomposer, mask_decomposer_width) |||
        ("1111111111111111111111111111111", num_tail_zero)
    }
    val config_str = config_message.Bi(total_cfg_bits.max(config_width))
    println(s"config_str: \n $config_str")
    for(i <- 0 until cfg_index)yield{
        val head_mask = BigInt(i).Bi(mask_bits)
        val info = head_id + head_cfg_type + head_mask + config_str.substring((cfg_index-i-1)*unit_cfg_bits, (cfg_index-i)*unit_cfg_bits)
        // println(config_str.substring((cfg_index-i-1)*unit_cfg_bits, (cfg_index-i)*unit_cfg_bits))
        // println(info)
        BigInt(info,2)
    }
  }

    def affShifterCfgGen(id: Int,
            num_node: Int,
            cfg_type: Int,
            num_cfg_type: Int,
            mask_bits: Int,
            num_ports: Int,
            max_dim: Int,
            addr_width: Int,
            config_width: Int,
            addrStrides: ListBuffer[ListBuffer[Int]],
            addrStartAddr: ListBuffer[Int],
            decomposer: Int = 1,
            offset: Int = 1,
            replica: Int = 1): IndexedSeq[BigInt] = {

    val num_id_bit : Int = log2Ceil(num_node)
    val config_type_bit: Int = log2Ceil(num_cfg_type)
    val cfg_need_bits: Int = num_ports*(max_dim + 1)*addr_width + 2 * log2Ceil(decomposer+1)
    val unit_cfg_bits: Int = (config_width - num_id_bit - mask_bits - config_type_bit)
    val cfg_index: Int = (cfg_need_bits / unit_cfg_bits) + 1
    val total_cfg_bits: Int = cfg_index * unit_cfg_bits
    val num_tail_zero: Int = total_cfg_bits.max(config_width) - cfg_need_bits

    println(s"num_node: ${num_node}\n" + 
            s"addr_width: ${addr_width}\n" +
            s"num_ports: ${num_ports}\n" +
            s"config_width: ${config_width}\n\n"
    )

    println(s"cfg_need_bits: ${cfg_need_bits}\n" +
            s"unit_cfg_bits: ${unit_cfg_bits}\n" +
            s"num_id_bit: ${num_id_bit}" +
            s"mask_bits: ${mask_bits}" +
            s"config_type_bit: ${config_type_bit}" +
            s"(cfg_need_bits / unit_cfg_bits): ${(cfg_need_bits / unit_cfg_bits)}\n" +
            s"cfg_index: ${cfg_index}\n" +
            s"total_cfg_bits: ${total_cfg_bits}\n" +
            s"num_tail_zero: ${num_tail_zero}\n\n"
            )

    val head_id = BigInt(id).Bi(num_id_bit)
    val head_cfg_type = BigInt(cfg_type).Bi(config_type_bit)

    if(addrStrides.length < num_ports){
        for(i <- 0 until (num_ports - addrStrides.length)){
            addrStrides += ListBuffer[Int]()
        }
    }
    
    addrStrides.foreach{a => {if(a.length < max_dim){for(i <- 0 until (max_dim - a.length)){ a += 0 }}}}
    
    if(addrStartAddr.length < num_ports){
        for(i <- 0 until (num_ports - addrStartAddr.length)){
            addrStartAddr += 0
        }
    }
    println(s"addrStrides: ${addrStrides}\n" +
            s"addrStartAddr: ${addrStartAddr}\n" 
            )

    println(s"addrStrides.flatten.toList: ${addrStrides.flatten.toList}\n")

    val config_message: BigInt= {
        BigInt(0) |*| (addrStrides.flatten.toList, (num_ports*max_dim), addr_width) |*|
        (addrStartAddr.toList, num_ports, addr_width) |||
        (offset, log2Ceil(decomposer+1)) |||
        (replica, log2Ceil(decomposer+1)) |||
        ("1111111111111111111111111111111", num_tail_zero)
    }
    val config_str = config_message.Bi(total_cfg_bits.max(config_width))
    println(s"config_str: \n $config_str")
    for(i <- 0 until cfg_index)yield{
        val head_mask = BigInt(i).Bi(mask_bits)
        val info = head_id + head_cfg_type + head_mask + config_str.substring((cfg_index-i-1)*unit_cfg_bits, (cfg_index-i)*unit_cfg_bits)
        // println(config_str.substring((cfg_index-i-1)*unit_cfg_bits, (cfg_index-i)*unit_cfg_bits))
        // println(info)
        BigInt(info,2)
    }
  }

    def convertToFixedPoint(number: Int, totalBits: Int = 12, IntBits: Int = 8, DecimalBits: Int = 3): Int = {
        val range_ = math.pow(2, IntBits).toInt
        if (number < range_) {
            (number << DecimalBits) //.toShort & (1 >> totalBits -1) // Assuming the intended return is within 12 bits as per original totalBits
        } else {
            val result = number.toDouble / range_
            val integerPart = result.toInt // Truncate the decimal part
            val fractionalPart = result - integerPart.toDouble // Get the fractional part
            
            // Scale the fractional part to fit into DecimalBits (0-7 range)
            val fractionalPartScaled = java.lang.Math.round(fractionalPart * math.pow(2, DecimalBits).toInt)
            .toInt & ((1 << DecimalBits) - 1) // Mask to ensure it's within range
            
            // Combine the integer and fractional parts
            ((1 << (totalBits - 1)) | (integerPart << DecimalBits) | fractionalPartScaled)
        }
        }

    def addrGenAffCfgGen(num_node: Int,
                        mask_bits: Int,
                        max_dim: Int,
                        memAddrBits: Int,
                        config_width: Int,
                        id: Int,
                        addrStrides: ListBuffer[Int],
                        addrStartAddr: Int,
                        forRange: ListBuffer[Int],
                        forDimensionality: Int,
                        schStrides: ListBuffer[Int],
                        schStartAddr: Int,
                        shifter_width: Int = 0,
                        cacheLineSizeBits: Int = 0,
                        dataDecomposer: Int = 1,
                        replica: Int = 1,
                        cycInt:Int = 8,
                        cycDecimal: Int = 3): IndexedSeq[BigInt] = {

        val cycBit: Int = cycInt + cycDecimal + 1
        val num_id_bit : Int = log2Ceil(num_node)
        val cfg_need_bits: Int = (2*max_dim + 1)*memAddrBits + log2Ceil(max_dim) + 3*shifter_width + (max_dim + 1)*cycBit
        val unit_cfg_bits: Int = (config_width - num_id_bit - mask_bits)
        val cfg_index: Int = (cfg_need_bits / unit_cfg_bits) + 1
        val total_cfg_bits: Int = cfg_index * unit_cfg_bits
        val num_tail_zero: Int = total_cfg_bits - cfg_need_bits

        val head_id = BigInt(id).Bi(num_id_bit)

        println(s"num_node: ${num_node}\n" + 
                s"max_dim: ${max_dim}\n" +        
                s"mask_bits: ${mask_bits}\n" +
                s"num_id_bit: ${num_id_bit}\n" +
                s"addr_width: ${memAddrBits}\n" +
                s"config_width: ${config_width}\n" +
                s"cfg_need_bits: ${cfg_need_bits}\n" +
                s"unit_cfg_bits: ${unit_cfg_bits}\n" +
                s"cfg_index: ${cfg_index}\n" +
                s"total_cfg_bits: ${total_cfg_bits}\n" +
                s"num_tail_zero: ${num_tail_zero}\n\n"
                )

        println(s"schStrides: ${schStrides}\n" + 
                s"schStartAddr: ${schStartAddr}\n"
                )
        require(addrStrides.length <= max_dim, s"the length of addrStrides must less than ${max_dim}")
        require(forRange.length <= max_dim, s"the length of forRange must less than ${max_dim}")
        require(schStrides.length <= max_dim, s"the length of schStrides must less than ${max_dim}")
        
        val schStrides_tr = scala.collection.mutable.ListBuffer[Int]() ++= (0 until forRange.length).map { i =>
        convertToFixedPoint(schStrides(i), cycBit, cycInt, cycDecimal)
        }
        val schStartAddr_tr = convertToFixedPoint(schStartAddr, cycBit, cycInt, cycDecimal)
        println(s"schStrides_tr: ${schStrides_tr}\n" + 
                s"schStartAddr_tr: ${schStartAddr_tr}\n"
                )
        if(addrStrides.length < max_dim){
            for(i <- 0 until (max_dim - addrStrides.length)){
                addrStrides += 0
            }
        }

        if(forRange.length < max_dim){
            for(i <- 0 until (max_dim - forRange.length)){
                forRange += 0
            }
        }
        if(schStrides.length < max_dim){
            for(i <- 0 until (max_dim - schStrides_tr.length)){
                schStrides_tr += 0
            }
        }

        val config_message: BigInt= {
            BigInt(0) |*| (addrStrides.toList, max_dim, memAddrBits) |||
            (addrStartAddr, memAddrBits) |*|
            (forRange.toList, max_dim, memAddrBits) |||
            (forDimensionality, log2Ceil(max_dim)) |*|
            (schStrides_tr.toList, max_dim, cycBit) |||
            (schStartAddr_tr, cycBit) |||
            (cacheLineSizeBits, shifter_width) |||
            (dataDecomposer, shifter_width) |||
            (replica, shifter_width) |||
            ("1111111111111111111111111111111", num_tail_zero)
        }
        val config_str = config_message.Bi(total_cfg_bits)
        // println(s"config_str: \n $config_str")
        for(i <- 0 until cfg_index)yield{
            val head_mask = BigInt(i).Bi(mask_bits)
            val info = head_id + head_mask + config_str.substring((cfg_index-i-1)*unit_cfg_bits, (cfg_index-i)*unit_cfg_bits)
            println(info)
            BigInt(info,2)
        }
    }

    def swCfgGen(num_node: Int,
                    max_util: Int,
                    num_inport: Int,
                    num_outport: Int,
                    decomposer: Int,
                    max_delay: Int,
                    flow_control: Boolean,  
                    config_width: Int,  
                    node_id: Int,
                    config_idx: Int,
                    curr_num_util: Int,
                    sources_select: List[Int],
                    offset_select: List[Int],
                    sources_mate_select: Int,
                    drain_mate_select: Int,
                    earliest_port: Int = -1
                    ) = {
        val config_index_bit = log2Ceil(max_util)
        val id_bit = log2Ceil(num_node)
        val source_sel_bit = log2Ceil(num_inport + 1)
        val offset_bit = log2Ceil(decomposer)
        val num_tail_zero = if(max_util > 1){
            config_width - 1/** data valid */ - 2 * config_index_bit - id_bit - num_outport * (source_sel_bit + offset_bit) - 2 *config_index_bit - source_sel_bit
        }else{
            config_width - 1/** data valid */ - id_bit - num_outport * (source_sel_bit + offset_bit) - 2 *config_index_bit
        }
        require(sources_select.length == num_outport, s"the length sources_select must be equal to the number of output port, the number of output port is ${num_outport}")
        require(offset_select.length == num_outport, s"the length offset_select must be equal to the number of output port, the number of output port is ${num_outport}")

        println(s"id = ${node_id}")
        println(s" sources_select = ${sources_select.mkString(" , ")}")
        println(s" offset_select  = ${offset_select.mkString(" , ")}")
        val config_message = {
        if(max_util > 1) {
            BigInt(1) ||| 
            (node_id, id_bit) |||
            (config_idx, config_index_bit) ||| 
            (curr_num_util, config_index_bit) |*|
            (sources_select, num_outport, source_sel_bit) |*|
            (offset_select, num_outport, offset_bit) |||
            (sources_mate_select, config_index_bit) |||
            (drain_mate_select, config_index_bit) ||| 
            (earliest_port, source_sel_bit) |||
            ("1111111111111111111111111111111111111111", num_tail_zero)
        }else{
            BigInt(1) |||
            (node_id, id_bit) |*|
            (sources_select, num_outport, source_sel_bit) |*|
            (offset_select, num_outport, offset_bit) |||
            (sources_mate_select, config_index_bit) |||
            (drain_mate_select, config_index_bit) |||
            ("1111111111111111111111111111111111111111", num_tail_zero)
        }
    }
    println(s"config message: ${config_message.toString(2)}")
        // val config_str = config_message.Bi(config_width)
        // BigInt(config_str,2)
        config_message
    }

    // compute module configure
    def peCfgGen(num_node: Int,
                    max_util: Int,
                    num_inport: Int,
                    num_outport: Int,
                    decomposer: Int,
                    max_delay: Int,
                    flow_control: Boolean,  
                    config_width: Int,      
                    config_index: Int,
                    instructions: List[String],
                    numRegs: Int,
                    curr_num_util: Int,
                    node_id: Int,
                    operand_source: List[Int],
                    operand_delay: List[Int],
                    opcode: Int,
                    offset_select: Int,
                    output_select: Int,
                    output_broadcast: Int,
                    exe_mode: Int=0,
                    jump_pointer: Int=0,
                    ): BigInt = {
        val num_opcode : Int = instructions.distinct.length
        val max_num_operand : Int = instructions.map(insts_prop(_).numOperands) max
        val num_config_index_bit = log2Ceil(max_util)
        val num_id_bit = log2Ceil(num_node)
        val num_operand_sel_bit = log2Ceil(num_inport + numRegs)
        val num_delay_sel_bit = log2Ceil(max_delay + 1)
        val num_opcode_bit = log2Ceil(num_opcode + 1)
        val num_offset_bit = log2Ceil(decomposer)
        val num_output_bit = log2Ceil(num_outport + numRegs)

        require(operand_source.length == max_num_operand, s"the length operand_source must be equal to max_num_operand, max_num_operand is ${max_num_operand}")
        require(operand_delay.length == max_num_operand, s"the length operand_delay must be equal to max_num_operand, max_num_operand is ${max_num_operand}")

        val num_tail_zero = if(!flow_control){
            if(max_util > 1){
                config_width - 
                /** data valid                          */ 1- 
                /** configure register index            */ num_config_index_bit - 
                /** Number of registers polled          */ num_config_index_bit - 
                /** node id                             */ num_id_bit - 
                /** select source port for each operand */ max_num_operand * num_operand_sel_bit - 
                /** Set delay in non-flow control mode  */ max_num_operand * num_delay_sel_bit - 
                /** select operator                     */ num_opcode_bit - 
                /** the offset of output                */ num_offset_bit - 
                /** select sink port                    */ num_output_bit - 
                /** output_broadcast                    */ 1 -
                /** execute mode                        */ 2 - 
                /** jump pointer index                  */ num_config_index_bit
            }else{
                config_width - 
                /** data valid                          */ 1- 
                /** node id                             */ num_id_bit - 
                /** select source port for each operand */ max_num_operand * num_operand_sel_bit - 
                /** Set delay in non-flow control mode  */ max_num_operand * num_delay_sel_bit - 
                /** select operator                     */ num_opcode_bit - 
                /** the offset of output                */ num_offset_bit - 
                /** select sink port                    */ num_output_bit - 
                /** output_broadcast                    */ 1
            }
        }else{
            if(max_util > 1){
                config_width - 
                /** data valid                          */ 1- 
                /** configure register index            */ num_config_index_bit - 
                /** Number of registers polled          */ num_config_index_bit - 
                /** node id                             */ num_id_bit - 
                /** select source port for each operand */ max_num_operand * num_operand_sel_bit - 
                /** select operator                     */ num_opcode_bit - 
                /** the offset of output                */ num_offset_bit - 
                /** select sink port                    */ num_output_bit - 
                /** output_broadcast                    */ 1 -
                /** execute mode                        */ 2 - 
                /** jump pointer index                  */ num_config_index_bit
                
            }else{
                config_width - 
                /** data valid                          */ 1- 
                /** node id                             */ num_id_bit - 
                /** select source port for each operand */ max_num_operand * num_operand_sel_bit - 
                /** select operator                     */ num_opcode_bit - 
                /** the offset of output                */ num_offset_bit - 
                /** select sink port                    */ num_output_bit - 
                /** output_broadcast                    */ 1
            }
            
        }
        // Construct config message
        val config_message = {
        
        val valid_and_id = { BigInt(1) ||| (node_id, num_id_bit) }
        val multi_util = {
            if(max_util > 0){
                valid_and_id |||
                (config_index,num_config_index_bit) |||
                (curr_num_util,num_config_index_bit)
            }else{
                valid_and_id
            }
        }

        val is_flow = {
            if(!flow_control){
                multi_util |*|
                (operand_source, max_num_operand, num_operand_sel_bit) |*| 
                (operand_delay, max_num_operand, num_delay_sel_bit) ||| 
                (opcode, num_opcode_bit) ||| 
                (offset_select, num_offset_bit) |||
                (output_select, num_output_bit) |||
                (output_broadcast, 1) |||
                (exe_mode, 2) |||
                (jump_pointer, num_config_index_bit)|||
                ("11111111111111111111111111111111111111111", num_tail_zero)
            }else{
                multi_util |*|
                (operand_source, max_num_operand, num_operand_sel_bit) |||
                (opcode, num_opcode_bit) |||
                (offset_select, num_offset_bit) |||
                (output_select, num_output_bit) |||
                (output_broadcast, 1) |||
                (exe_mode, 2) |||
                (jump_pointer, num_config_index_bit)|||
                ("11111111111111111111111111111111111111111", num_tail_zero)
            }
            
        }
        is_flow
        }
        println(s"peCfgGen \n" +
        s"num_config_index_bit = ${num_config_index_bit}, \n" +
        s"          num_id_bit = ${num_id_bit}, \n" +
        s" num_operand_sel_bit = ${num_operand_sel_bit}, \n" +
        s"   num_delay_sel_bit = ${num_delay_sel_bit}, \n" +
        s"      num_opcode_bit = ${num_opcode_bit}, \n" +
        s"      num_offset_bit = ${num_offset_bit}, \n" +
        s"      num_output_bit = ${num_output_bit }, \n" +
        s"            exe_mode = ${exe_mode }")
        println(s"peCfgGen config_message = ${config_message.toString(16)}")

        // val config_str = config_message.Bi(config_width)
        // println(s"peCfgGen config str = ${config_str}\n")
        // BigInt(config_str,2)
        config_message
    }
}