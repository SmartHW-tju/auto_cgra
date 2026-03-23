package rsat.mem

import chisel3._
import chisel3.util._
import rsat.mem.bundle.{UBCfgInfoWrapper, NxtUBCfgInfoWrapper, UnifiedBufferBundle, UBMaskCfgInfoWrapper}
import rsat.mem.module.{AddrGen,ForLoop,SchGen}
import rsat.util.config._
import rsat.top.config.DefaultConfig
import rsat.top.dsl.IRPrintable
import scala.collection.mutable
import rsat.ctrl.CoreKey
import rsat.comp.CompKey
import scala.math.max
/**
* @param num_ports
* @param max_dim
* @param addr_width
* @param data_width
* @param mem_width number of bits in a word
* @param capacity number of words that can be sotred at an address in SRAM
*/

// left side is mem engine, right side is PE array
// gl2r : globle left side to right side
// gr2l : global right side to left side

class UnifiedBufferConfigTest(prop:mutable.Map[String,Any], debug:Boolean=false)(implicit val p: Parameters) extends Module with IRPrintable{

    apply(prop)
    val mp = p(MemKey).ubParams

    private val id = getValue(getPropByKey("id")).asInstanceOf[Int]
    private val num_node = getPropByKey("num_node").asInstanceOf[Int]
    private val num_ports = getPropByKey("num_ports").asInstanceOf[Int]

    // val memAddrBits = log2Ceil(p(CoreKey).spmMemDepth)

    private val data_width = p(CompKey).data_width
    private val mem_width = p(CoreKey).vectorSize * data_width    
    private val fetch_width: Int = mem_width/data_width   
    private val config_width = p(MemKey).configBits
    private val max_dim = mp.ndim
    private val addr_width = log2Ceil(p(MemKey).ub_height) + log2Ceil(fetch_width).max(1)
    private val mem_height = p(MemKey).ub_height
    private val mask_bits = p(CoreKey).maskBits
    private val config_type = mp.config_type
    private val cycleCountBits = p(CoreKey).cycleCountBits
    private val cycInt = p(CoreKey).cycInt
    private val cycDecimal = p(CoreKey).cycDecimal
    private val cycBit = 1 + cycInt + cycDecimal

    val granularity = p(CompKey).granularity
    val decomposer:Int = data_width / granularity
    val memAddrBits = log2Ceil(p(CoreKey).spmMemDepth) + decomposer

    val fetch_addr_width = log2Ceil(fetch_width).max(1)
    val height_addr_width = max(log2Ceil(mem_height),1)

    suggestName(s"UnifiedBuffer_id_${id}_port_${num_ports}")
    // val mem_rd_wr_addr_width: Int = log2Ceil(mem_height).max(1) + log2Ceil(fetch_width).max(1)
    // val port_sel_addr_width = max(log2Ceil(num_ports+1), log2Ceil(fetch_width+1))
    val mem_rd_wr_addr_width: Int = addr_width // max(log2Ceil(mem_height).max(1) + log2Ceil(fetch_width).max(1), addr_width)
    val port_sel_addr_width = addr_width //max(max(log2Ceil(num_ports+1), log2Ceil(fetch_width+1)), addr_width)

    val gr2l_port_sel_addr = WireInit(0.U(port_sel_addr_width.W)) 
    val gl2r_port_sel_addr = WireInit(0.U(port_sel_addr_width.W)) 

    val replica_width = log2Ceil(decomposer+1)

    require(num_node > 1)
    require(p(CoreKey).vectorSize == 1, s"Currently only the left port supports reading and writing one by one, " +
      s"so the vectorseze must is 1")
    require(config_type >= 7)
    val dims_bit: Int = log2Ceil(max_dim)  
    val num_port_width = log2Ceil(num_ports)
    private val num_id_bit : Int = log2Ceil(num_node)
    private val config_type_bit: Int = log2Ceil(config_type)

    private val cfg_need_bits = num_ports*(2*max_dim + 1)*mem_rd_wr_addr_width + log2Ceil(max_dim)*(num_ports) + 2 /*mode*/ + num_ports*(max_dim + 1)*cycBit
    private val unit_cfg_bits = (config_width - num_id_bit - mask_bits - config_type_bit)
    private val cfg_index = (cfg_need_bits / unit_cfg_bits) + 1

    private val sel_cfg_need_bits = (2*max_dim + 1)*port_sel_addr_width + log2Ceil(max_dim) + 2 + num_ports*(max_dim + 1)*cycBit
    private val sel_unit_cfg_bits = (config_width - num_id_bit - mask_bits - config_type_bit)
    private val sel_cfg_index = (sel_cfg_need_bits / sel_unit_cfg_bits) + 1
    
    require(mask_bits >= log2Ceil(cfg_index), s"mask bits must larger than ${log2Ceil(cfg_index)}")

    val gl2r_wr_rd_cycleCount = RegInit(0.U(memAddrBits.W))

    val gr2l_wr_cycleCount = RegInit(0.U(memAddrBits.W))
    val gr2l_rd_cycleCount = RegInit(0.U(memAddrBits.W))

    val gr2l_rd_start = RegInit(false.B)
    if(debug){
        println(s"fetch: ${fetch_width} ${fetch_addr_width}")
        println(s"log2Ceil(max_dim): ${log2Ceil(max_dim)}")
        println(s"num_id_bit: ${num_id_bit}")
        println(s"mask_bits:  ${mask_bits}")
        println(s"config_type_bit: ${config_type_bit}")
        
        println(s"cfg_need_bits: ${cfg_need_bits}")
        println(s"unit_cfg_bits: ${unit_cfg_bits}")
        println(s"sel_cfg_need_bits: ${sel_cfg_need_bits}")
    }

    // create IO
    val io = IO(new Bundle {val config = Flipped(ValidIO(UInt(config_width.W)))})  

    //--------------------------------------------------------------------
    // -----------------------------------------------------------------------
 
    val gl2r_ConfigInfoRegs = RegInit(VecInit(Seq.fill(2)(
                VecInit(Seq.fill(cfg_index)(0.U(unit_cfg_bits.W))))))
    val gl2r_sel_ConfigInfoRegs = RegInit(VecInit(Seq.fill(sel_cfg_index)(0.U(sel_unit_cfg_bits.W))))

    val gr2l_ConfigInfoRegs = RegInit(VecInit(Seq.fill(2)(
                VecInit(Seq.fill(cfg_index)(0.U(unit_cfg_bits.W))))))
    val gr2l_sel_ConfigInfoRegs = RegInit(VecInit(Seq.fill(sel_cfg_index)(0.U(sel_unit_cfg_bits.W))))

    val nxt_config_info = NxtUBCfgInfoWrapper(id, num_node, mask_bits, config_width, config_type,
                                                io.config.valid,
                                                io.config.bits)

    // printf(p"Print nxt_config_info during simulation: \n\t                id = 0x${Binary(nxt_config_info.node_id)}\n\t          cfg_type = 0x${Binary(nxt_config_info.cfg_type)}\n\t              mask = 0x${Binary(nxt_config_info.mask)}\n\tstored_config_info = 0x${Hexadecimal(nxt_config_info.stored_config_info)}\n")
    
    //--------------------------------------------------------------------
    //--------------------------------------------------------------------


    when(nxt_config_info.config_this){
        when(nxt_config_info.cfg_type === 1.U){
            gl2r_ConfigInfoRegs(0)(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }.elsewhen(nxt_config_info.cfg_type === 2.U){
            gl2r_ConfigInfoRegs(1)(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }.elsewhen(nxt_config_info.cfg_type === 3.U){
            gl2r_sel_ConfigInfoRegs(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }.elsewhen(nxt_config_info.cfg_type === 5.U){
            gr2l_ConfigInfoRegs(0)(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }.elsewhen(nxt_config_info.cfg_type === 6.U){
            gr2l_ConfigInfoRegs(1)(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }.elsewhen(nxt_config_info.cfg_type === 7.U){
            gr2l_sel_ConfigInfoRegs(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }
    }


    val gl2r_in_Info = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, mem_rd_wr_addr_width, gl2r_ConfigInfoRegs(0).asUInt)
    val gl2r_out_Info = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, mem_rd_wr_addr_width, gl2r_ConfigInfoRegs(1).asUInt)
    val gl2r_port_sel_Info = UBCfgInfoWrapper(1, max_dim, cycleCountBits, cycInt, cycDecimal, port_sel_addr_width, gl2r_sel_ConfigInfoRegs.asUInt)

    val gr2l_in_Info = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, mem_rd_wr_addr_width, gr2l_ConfigInfoRegs(0).asUInt)
    val gr2l_out_Info = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, mem_rd_wr_addr_width, gr2l_ConfigInfoRegs(1).asUInt)
    val gr2l_port_sel_Info = UBCfgInfoWrapper(1, max_dim, cycleCountBits, cycInt, cycDecimal, port_sel_addr_width, gr2l_sel_ConfigInfoRegs.asUInt)

    if(debug){
        // println(p"NxtUBCfgInfoWrapper: ${nxt_config_info.toPrintable}")
        println(s"gl2r_in_Info: ${gl2r_ConfigInfoRegs(0).getWidth}")
        println(s"gl2r_out_Info: ${gl2r_ConfigInfoRegs(1).getWidth}")
        println(s"gl2r_port_sel_Info: ${gl2r_sel_ConfigInfoRegs.getWidth}")
        println(s"gr2l_in_Info: ${gr2l_ConfigInfoRegs(0).getWidth}")
        println(s"gr2l_out_Info: ${gr2l_ConfigInfoRegs(1).getWidth}")
        println(s"gr2l_port_sel_Info: ${gr2l_sel_ConfigInfoRegs.getWidth}")
        println(s"granularity: ${granularity}, decomposer: ${decomposer}")

        printf(p"gl2r_in_Info configure infomation\n ${gl2r_in_Info.toPrintable}")
        printf(p"gl2r_out_Info configure infomation\n ${gl2r_out_Info.toPrintable}")
        printf(p"gl2r_port_sel_Info configure infomation\n ${gl2r_port_sel_Info.toPrintable}")   
        printf(p"gr2l_in_Info configure infomation\n ${gr2l_in_Info.toPrintable}")
        printf(p"gr2l_out_Info configure infomation\n ${gr2l_out_Info.toPrintable}")
        printf(p"gr2l_port_sel_Info configure infomation\n ${gr2l_port_sel_Info.toPrintable}")   
    }

    // Post process
    def postprocess(): Unit = {}
    
}


