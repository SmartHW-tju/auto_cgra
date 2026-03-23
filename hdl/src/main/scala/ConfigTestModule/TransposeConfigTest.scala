package rsat.mem

import chisel3._
import chisel3.util._
import rsat.mem.bundle.{UBCfgInfoWrapper, NxtUBCfgInfoWrapper, UBMaskCfgInfoWrapper,TransBundle}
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
class TransposeConfigTest(prop:mutable.Map[String,Any], debug:Boolean=false)(implicit val p: Parameters) extends Module with IRPrintable{

    val mp = p(MemKey).transParams

    private val id = getValue(getPropByKey("id")).asInstanceOf[Int]
    private val num_node = getPropByKey("num_node").asInstanceOf[Int]
    private val num_ports = getPropByKey("num_output").asInstanceOf[Int]

    private val data_width = p(CompKey).data_width
    private val mem_width = p(CoreKey).vectorSize * data_width
    private val fetch_width: Int = mem_width/data_width

    private val config_width = p(MemKey).configBits
    private val max_dim = mp.ndim
    private val addr_width =  log2Ceil(p(MemKey).ub_height) + log2Ceil(fetch_width).max(1)// p(CoreKey).ubAddrBits

    private val trans_height = p(MemKey).ub_height
    private val mask_bits = p(CoreKey).maskBits
    private val config_type = mp.config_type

    private val granularity = p(CompKey).granularity
    private val decomposer:Int = data_width / granularity
    val memAddrBits = log2Ceil(p(CoreKey).spmMemDepth) + decomposer

    private val cycleCountBits = p(CoreKey).cycleCountBits
    private val cycInt = p(CoreKey).cycInt
    private val cycDecimal = p(CoreKey).cycDecimal
    private val cycBit = 1 + cycInt + cycDecimal

    suggestName(s"Transpose_id_${id}_port_${num_ports}")

    val fetch_addr_width = if(fetch_width == 1){ 1 }else{ log2Ceil(fetch_width-1).max(1) }
    val height_addr_width = if(trans_height == 1){ 1 }else{ max(log2Ceil(trans_height-1),1) }

    val port_bits: Int = log2Ceil(num_ports)

    val trans_rd_wr_addr_width: Int = addr_width //max(log2Ceil(trans_height).max(1) + log2Ceil(fetch_width).max(1), addr_width)
    val output_port_sel_addr_width = addr_width //max(max(log2Ceil(num_ports+1), log2Ceil(fetch_width+1)), addr_width)

    val output_port_sel_addr = Wire(UInt(output_port_sel_addr_width.W))
    val num_port_width = max(log2Ceil(num_ports),1)
    require(num_node > 1)
    require(config_type >= 4)
    val dims_bit: Int = log2Ceil(max_dim)   
    private val num_id_bit : Int = log2Ceil(num_node)
    private val config_type_bit: Int = log2Ceil(config_type)
    private val cfg_need_bits = num_ports*(2*max_dim + 1)*trans_rd_wr_addr_width + log2Ceil(max_dim)*(num_ports) + 2 + num_ports*(max_dim + 1)*cycBit//mode
    private val unit_cfg_bits = (config_width - num_id_bit - mask_bits - config_type_bit)
    private val cfg_index = (cfg_need_bits / unit_cfg_bits) + 1

    private val sel_cfg_need_bits = (2*max_dim + 1)*output_port_sel_addr_width + log2Ceil(max_dim) + (max_dim + 1)*cycBit
    private val sel_unit_cfg_bits = (config_width - num_id_bit - mask_bits - config_type_bit)
    private val sel_cfg_index = (sel_cfg_need_bits / sel_unit_cfg_bits) + 1

    require(mask_bits >= log2Ceil(cfg_index), s"mask bits must larger than ${log2Ceil(cfg_index)}")


    val io = IO(new Bundle {val config = Flipped(ValidIO(UInt(config_width.W)))})  


    val configInfoRegs = RegInit(VecInit(Seq.fill(2)(
                VecInit(Seq.fill(cfg_index)(0.U(unit_cfg_bits.W))))))
    val configSelInfoRegs = RegInit(VecInit(Seq.fill(sel_cfg_index)(0.U(sel_unit_cfg_bits.W))))

    val nxt_config_info = NxtUBCfgInfoWrapper(id, num_node, mask_bits, config_width, config_type,
                                                io.config.valid,
                                                io.config.bits)


    when(nxt_config_info.config_this){
        when(nxt_config_info.cfg_type === 1.U){
            configInfoRegs(0)(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }.elsewhen(nxt_config_info.cfg_type === 2.U){
            configInfoRegs(1)(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }.elsewhen(nxt_config_info.cfg_type === 3.U){
            configSelInfoRegs(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }
    }

    val in2transInfo = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, trans_rd_wr_addr_width, configInfoRegs(0).asUInt)
    val transr2outInfo = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, trans_rd_wr_addr_width, configInfoRegs(1).asUInt)
    val portSelInfo = UBCfgInfoWrapper(1, max_dim, cycleCountBits, cycInt, cycDecimal, output_port_sel_addr_width, configSelInfoRegs.asUInt)

    printf(p"in2trans configure infomation\n ${in2transInfo.toPrintable}")
    printf(p"transr2out configure infomation\n ${transr2outInfo.toPrintable}")
    printf(p"portSel configure infomation\n ${portSelInfo.toPrintable}")        



    // Post process
    def postprocess(): Unit = { }
    
}

