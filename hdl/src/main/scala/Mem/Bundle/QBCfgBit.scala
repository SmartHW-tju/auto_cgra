package rsat.mem.bundle

import chisel3.util._
import chisel3._

case class QBCfgInfoWrapper (num_ports: Int, 
                                ndim: Int,
                                addr_width: Int,
                                curr_config_info: UInt){

  private val dims_bit: Int = log2Ceil(ndim)
  private var curr_high_bit : Int = curr_config_info.getWidth - 1
  //=======================================================================================
  //=======================================================================================
  val affAddrStrides: IndexedSeq[UInt] = for(_ <- 0 until ndim)yield{
      val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
      curr_high_bit -= addr_width
        info
  }

  val affAddrStartAddr: UInt = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
  curr_high_bit -= addr_width

  val affForRange:IndexedSeq[UInt] = for(_ <- 0 until ndim)yield{
    val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
    curr_high_bit -= addr_width
    info
  }

  val affForDimensionality: UInt = curr_config_info(curr_high_bit, curr_high_bit - dims_bit + 1)
  curr_high_bit -= dims_bit

  val affSchStrides: IndexedSeq[UInt] = for(_ <- 0 until ndim)yield{
    val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
    curr_high_bit -= addr_width
    info
  }

  val affSchStartAddr: UInt = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
  curr_high_bit -= addr_width

  val addrStrides : IndexedSeq[IndexedSeq[UInt]] = for(_ <- 0 until num_ports) yield{
    val one_port:IndexedSeq[UInt] = for(_ <- 0 until ndim)yield{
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
    val one_port:IndexedSeq[UInt] = for(_ <- 0 until ndim)yield{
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
    val one_port:IndexedSeq[UInt] = for(_ <- 0 until ndim)yield{
      val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
      curr_high_bit -= addr_width
        info
      }
    one_port
  }
  val schStartAddr: IndexedSeq[UInt] = for(_ <- 0 until num_ports) yield{
    val info = curr_config_info(curr_high_bit, curr_high_bit - addr_width + 1)
      curr_high_bit -= addr_width
        info
  }
  
  // Debug
  implicit def toPrintable : Printable ={
    val aff_add_strides = for(dim <- 0 until ndim)yield{
          p"${affAddrStrides(dim)}"
    }

    val aff_for_range = for(dim <- 0 until ndim)yield{
          p"${affForRange(dim)}"
      }

    val aff_sch_strides = for(dim <- 0 until ndim)yield{
          p"${affSchStrides(dim)}"
    }

    val addr_strides = for(port <- 0 until num_ports) yield{
        val each_dim = for(dim <- 0 until ndim)yield{
          p"${addrStrides(port)(dim)}"
      }
      val all = each_dim.reduceLeft(_ + p" " + _) + p"\n"
      all
    }

    val addr_start = for(port <- 0 until num_ports) yield{
          p"${addrStartAddr(port)}"
    }
      
    val for_range = for(port <- 0 until num_ports) yield{
        val each_dim = for(dim <- 0 until ndim)yield{
          p"${forRange(port)(dim)}"
      }
      val all = each_dim.reduceLeft(_ + p"  " + _) + p"\n"
      all
    }

    val for_dimensionality = for(port <- 0 until num_ports) yield{
          p"${forDimensionality(port)}"
    }

    val sch_strides = for(port <- 0 until num_ports) yield{
        val each_dim = for(dim <- 0 until ndim)yield{
          p"${schStrides(port)(dim)}"
      }
      val all = each_dim.reduceLeft(_ + p" " + _) + p"\n"
      all
    }

    val sch_start_addr = for(port <- 0 until num_ports) yield{
          p"${schStartAddr(port)}"
    }

      p"--------------------------------\n" +
      p"config reg info bits for affine ctrl: \n" +
      p"addr_strides: \n" +
      aff_add_strides.reduceLeft(_ + p" " + _) + p"\n" +
      p"addr_start: \n" +
      p"${affAddrStartAddr}" + p"\n" +
      p"for_range: \n" +
      aff_for_range.reduceLeft(_ + p" " + _) + p"\n" +
      p"for_dimensionality: \n" +
      p"${affForDimensionality}" + p"\n" +
      p"sch_strides: \n" +
      aff_sch_strides.reduceLeft(_ + p" " + _) + p"\n" +
      p"sch_start_addr: \n" +
      p"${affSchStartAddr}" + p"\n" +
      p"config reg info bits for multiport: \n" +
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

case class NxtQBCfgInfoWrapper(id: Int, 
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
      p"QBCfgInfo $id: id_field = $node_id, mask = $mask\n"
    }
  }