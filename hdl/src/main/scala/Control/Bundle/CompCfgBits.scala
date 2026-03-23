package rsat.ctrl.bundle

import chisel3.util._
import chisel3._
import rsat.mem.bundle.CycleDecode


case class CompCfgInfoWrapper (max_dim: Int,
                              addr_width: Int,
                              cycleCountBits: Int, 
                              cycInt: Int, 
                              cycDecimal: Int,
                              shifter_width: Int,
                              curr_config_info: UInt){

  private val dims_bit: Int = log2Ceil(max_dim)
  private var curr_high_bit : Int = curr_config_info.getWidth - 1
  private val cycBit: Int = cycInt + cycDecimal + 1
  //=======================================================================================
  //=======================================================================================
  val addrStrides: IndexedSeq[UInt] = for(_ <- 0 until max_dim)yield{
      val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
      curr_high_bit -= addr_width
        info
  }

  val addrStartAddr: UInt = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
  curr_high_bit -= addr_width

  val forRange:IndexedSeq[UInt] = for(_ <- 0 until max_dim)yield{
    val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
    curr_high_bit -= addr_width
    info
  }

  val forDimensionality: UInt = curr_config_info(curr_high_bit, curr_high_bit - dims_bit + 1)
  curr_high_bit -= dims_bit

  val schStrides: IndexedSeq[UInt] = for(_ <- 0 until max_dim)yield{
    val info = curr_config_info(curr_high_bit, curr_high_bit - cycBit + 1)
    val cyc_info = CycleDecode(cycBits = cycleCountBits, 
                               cycInt = cycInt, 
                               cycDecimal = cycDecimal, 
                               cyc = info).res
    curr_high_bit -= cycBit
    cyc_info
  }

  val cycTmp: UInt  = curr_config_info(curr_high_bit, curr_high_bit - cycBit + 1)
  val schStartAddr: UInt = CycleDecode(cycleCountBits, cycInt, cycDecimal, cycTmp).res
  curr_high_bit -= cycBit

  val cacheLineSizeBits: UInt = curr_config_info(curr_high_bit, curr_high_bit - shifter_width + 1)
  curr_high_bit -= shifter_width

  val dataDecomposer: UInt = curr_config_info(curr_high_bit, curr_high_bit - shifter_width + 1)
  curr_high_bit -= shifter_width
  
  val vecReplica: UInt = curr_config_info(curr_high_bit, curr_high_bit - shifter_width + 1)

  // Debug
  implicit def toPrintable : Printable ={
    val add_strides = for(dim <- 0 until max_dim)yield{
          p"${addrStrides(dim)}"
    }

    val for_range = for(dim <- 0 until max_dim)yield{
          p"${forRange(dim)}"
      }

    val sch_strides = for(dim <- 0 until max_dim)yield{
          p"${schStrides(dim)}"
    }

      p"--------------------------------\n" +
      p"config reg info bits for compute ctrl: \n" +
      p"addr_strides: \n" +
      add_strides.reduceLeft(_ + p" " + _) + p"\n" +
      p"addr_start: \n" +
      p"${addrStartAddr}" + p"\n" +
      p"for_range: \n" +
      for_range.reduceLeft(_ + p" " + _) + p"\n" +
      p"for_dimensionality: \n" +
      p"${forDimensionality}" + p"\n" +
      p"sch_strides: \n" +
      sch_strides.reduceLeft(_ + p" " + _) + p"\n" +
      p"sch_start_addr: \n" +
      p"${schStartAddr}" + p"\n" +
      p"cacheLineSizeBits: \n" +
      p"${cacheLineSizeBits}" + p"\n" +
      p"dataDecomposer: \n" +
      p"${dataDecomposer}" + p"\n" +
      p"vecReplica: \n" +
      p"${vecReplica}" + p"\n" +
      p"--------------------------------\n"
    }

}

case class NxtCompCfgInfoWrapper(id: Int, 
                               num_node: Int,
                               mask_bit: Int,
                               data_width: Int,
                               config_valid: Bool,
                               config_info: UInt){

    private var curr_high_bit : Int = data_width - 1

    private val num_id_bit : Int = log2Ceil(num_node)
    val node_id : UInt = config_info(curr_high_bit, curr_high_bit - num_id_bit + 1)
    curr_high_bit -= num_id_bit

    val mask: UInt = config_info(curr_high_bit, curr_high_bit - mask_bit + 1) 
    curr_high_bit -= num_id_bit

    val config_this : Bool = config_valid && node_id === id.U

    // ------ Stored Information ------
    private val stored_high_bit : Int = curr_high_bit

    val stored_config_info = config_info(stored_high_bit,0)
    implicit def toPrintable : Printable ={
      p"CompCfgInfo $id: id_field = $node_id,\n"
    }
  }