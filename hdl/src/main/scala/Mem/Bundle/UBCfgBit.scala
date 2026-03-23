package rsat.mem.bundle

import chisel3.util._
import chisel3._

case class CycleDecode(cycBits: Int,
                        cycInt: Int,
                        cycDecimal:Int,
                        cyc:UInt){
  
  val integerPart = cyc(cycDecimal+cycInt-1, cycDecimal)
  val fractionalPart = (cyc(cycDecimal-1, 0) << (cycInt - cycDecimal)).asTypeOf(UInt(cycBits.W))
  val res: UInt = Mux(cyc(cycInt+cycDecimal), (integerPart<< (cycInt)).asTypeOf(UInt(cycBits.W)) + fractionalPart, 
                        integerPart.asTypeOf(UInt(cycBits.W))
                      )
}

case class UBCfgInfoWrapper (num_ports: Int, 
                              max_dim: Int,
                              cycleCountBits: Int, 
                              cycInt: Int, 
                              cycDecimal: Int,
                              addr_width: Int,
                              curr_config_info: UInt,
                              mask_decomposer_width: Int = 1){

  private val dims_bit: Int = log2Ceil(max_dim)
  private var curr_high_bit : Int = curr_config_info.getWidth - 1
  private val cycBit: Int = cycInt + cycDecimal + 1
  // println(s"num_ports: ${num_ports}, max_dim: ${max_dim}, addr_width: ${addr_width}, curr_config_info: ${curr_config_info.getWidth}")
  //=======================================================================================
  //=======================================================================================

  val addrStrides : IndexedSeq[IndexedSeq[UInt]] = for(_ <- 0 until num_ports) yield{
    val one_port:IndexedSeq[UInt] = for(_ <- 0 until max_dim)yield{
      val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
      curr_high_bit -= addr_width
        info
      }
    one_port
  }
  
  val addrStartAddr: IndexedSeq[UInt] = for(_ <- 0 until num_ports) yield{
    val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
      curr_high_bit -= addr_width
        info
  }

  val forRange: IndexedSeq[IndexedSeq[UInt]] = for(_ <- 0 until num_ports) yield{
    val one_port:IndexedSeq[UInt] = for(_ <- 0 until max_dim)yield{
      val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
      curr_high_bit -= addr_width
        info
      }
    one_port
  }
  
  val forDimensionality: IndexedSeq[UInt] = for(_ <- 0 until num_ports) yield{
    val info = curr_config_info(curr_high_bit, curr_high_bit - dims_bit + 1)
      curr_high_bit -= dims_bit
        info
  }

  val schStrides: IndexedSeq[IndexedSeq[UInt]] = for(_ <- 0 until num_ports) yield{
    val one_port:IndexedSeq[UInt] = for(_ <- 0 until max_dim)yield{
      val info = curr_config_info(curr_high_bit, curr_high_bit - cycBit + 1)
      val cyc_info = CycleDecode(cycBits = cycleCountBits, 
                                cycInt = cycInt, 
                                cycDecimal = cycDecimal, 
                                cyc = info).res
      curr_high_bit -= cycBit
      cyc_info
    }
    one_port
  }
  
  val schStartAddr: IndexedSeq[UInt] = for(_ <- 0 until num_ports) yield{
    val info = curr_config_info(curr_high_bit, curr_high_bit - cycBit + 1)
    val cyc_info = CycleDecode(cycBits = cycleCountBits, 
                              cycInt = cycInt, 
                              cycDecimal = cycDecimal, 
                              cyc = info).res
    curr_high_bit -= cycBit
    cyc_info
  }

  val mode: UInt = curr_config_info(curr_high_bit, curr_high_bit - 2 + 1)
  curr_high_bit -= 2

  val granularity: UInt = curr_config_info(curr_high_bit, curr_high_bit - mask_decomposer_width + 1)

    // Debug
    implicit def toPrintable : Printable ={
      val addr_strides = for(port <- 0 until num_ports) yield{
        val each_dim = for(dim <- 0 until max_dim)yield{
          p"${addrStrides(port)(dim)}"
      }
      val all = each_dim.reduceLeft(_ + p" " + _) + p"\n"
      all
    }
      val addr_start = for(port <- 0 until num_ports) yield{
          p"${addrStartAddr(port)}"
      }
      val for_range = for(port <- 0 until num_ports) yield{
        val each_dim = for(dim <- 0 until max_dim)yield{
          p"${forRange(port)(dim)}"
      }
      val all = each_dim.reduceLeft(_ + p"  " + _) + p"\n"
      all
    }
      val for_dimensionality = for(port <- 0 until num_ports) yield{
          p"${forDimensionality(port)}"
      }
      val sch_strides = for(port <- 0 until num_ports) yield{
        val each_dim = for(dim <- 0 until max_dim)yield{
          p"${schStrides(port)(dim)}"
      }
      val all = each_dim.reduceLeft(_ + p" " + _) + p"\n"
      all
    }
      val sch_start_addr = for(port <- 0 until num_ports) yield{
          p"${schStartAddr(port)}"
      }
      // p"---\nconfig reg info bits: \n" +
        p"--------------------------------\nconfig reg info bits: \n" +
        p"config info: \n" +
        p"${Hexadecimal(curr_config_info)}" + p"\n" +
        p"mode: ${Hexadecimal(mode)}" + p"\n" +
        p"addr_strides: \n" +
        addr_strides.reduceLeft(_ + _) + p"\n" +
        p"addr_start: \n" +
        addr_start.reduceLeft(_ + p" " + _) + p"\n" +
        p"for_range: \n" +
        for_range.reduceLeft(_ + _) + p"\n" +
        p"for_dimensionality: \n" +
        for_dimensionality.reduceLeft(_ + p" " + _) + p"\n" +
        p"sch_strides: \n" +
        sch_strides.reduceLeft(_ + _) + p"\n" +
        p"sch_start_addr: \n" +
        sch_start_addr.reduceLeft(_ + p" " + _) + p"\n" + 
        p"--------------------------------\n"
    }

}

case class UBMaskCfgInfoWrapper (num_ports: Int, 
                                max_dim: Int,
                                addr_width: Int,
                                replica_width: Int,
                                curr_config_info: UInt){

  private var curr_high_bit : Int = curr_config_info.getWidth - 1

  // println(s"num_ports: ${num_ports}, max_dim: ${max_dim}, addr_width: ${addr_width}, curr_config_info: ${curr_config_info.getWidth}")
  //=======================================================================================
  //=======================================================================================

  val addrStrides : IndexedSeq[IndexedSeq[UInt]] = for(_ <- 0 until num_ports) yield{
    val one_port:IndexedSeq[UInt] = for(_ <- 0 until max_dim)yield{
      val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
      curr_high_bit -= addr_width
        info
      }
    one_port
  }
  
  val addrStartAddr: IndexedSeq[UInt] = for(_ <- 0 until num_ports) yield{
    val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
      curr_high_bit -= addr_width
        info
  }

  val vecOffset: UInt = curr_config_info(curr_high_bit, curr_high_bit - replica_width + 1)
  curr_high_bit -= replica_width

  val vecReplica: UInt = curr_config_info(curr_high_bit, curr_high_bit - replica_width + 1)

    // Debug
    implicit def toPrintable : Printable ={
      val addr_strides = for(port <- 0 until num_ports) yield{
        val each_dim = for(dim <- 0 until max_dim)yield{
          p"${addrStrides(port)(dim)}"
        }
        val all = each_dim.reduceLeft(_ + p" " + _) + p"\n"
        all
      }
      val addr_start = for(port <- 0 until num_ports) yield{
          p"${addrStartAddr(port)}"
      }


      // p"---\nconfig reg info bits: \n" +
        p"--------------------------------\nconfig reg info bits: \n" +
        p"addr_strides: \n" +
        addr_strides.reduceLeft(_ + _) + p"\n" +
        p"addr_start: \n" +
        addr_start.reduceLeft(_ + p" " + _) + p"\n" +
        p"data_decomposer:  ${vecOffset}\n" + 
        p"data_broadCast: ${vecReplica}\n" +
        p"--------------------------------\n"
    }

}

case class NxtUBCfgInfoWrapper(id: Int, 
                               num_node: Int,
                               mask_bit: Int,
                               data_width: Int,
                               config_type: Int,
                               config_valid: Bool,
                               config_info: UInt){

    private var curr_high_bit : Int = data_width - 1
    private var config_type_bit: Int = log2Ceil(config_type)

    private val num_id_bit : Int = log2Ceil(num_node)
    val node_id : UInt = config_info(curr_high_bit, curr_high_bit - num_id_bit + 1)
    curr_high_bit -= num_id_bit

    val cfg_type : UInt = config_info(curr_high_bit, curr_high_bit - config_type_bit + 1)
    curr_high_bit -= config_type_bit

    val mask: UInt = config_info(curr_high_bit, curr_high_bit - mask_bit + 1) 
    curr_high_bit -= num_id_bit

    val config_this : Bool = config_valid && node_id === id.U

    // ------ Stored Information ------
    private val stored_high_bit : Int = curr_high_bit

    val stored_config_info = config_info(stored_high_bit+2,0)
    // println(s"stored_config_info: ${stored_config_info}")
    implicit def toPrintable : Printable ={
      // val stored_config_info_hex = BigInt(stored_config_info.litValue()).toString(16)
      p"UBCfgInfo $id: id_field = $node_id, config_type = $cfg_type, mask = $mask\n ${Hexadecimal(stored_config_info)}"
    }
  }