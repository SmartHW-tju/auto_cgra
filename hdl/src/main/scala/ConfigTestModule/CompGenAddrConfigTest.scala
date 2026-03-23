package rsat.ctrl

import rsat.top.dsl.IRPrintable
import rsat.util.config._
import rsat.comp.CompKey
import rsat.ctrl.bundle.{CompCfgInfoWrapper, NxtCompCfgInfoWrapper,CompGenAddrBundle}

import rsat.mem.module.{AffineCtrl}
import rsat.mem.MemKey
import chisel3.util._
import chisel3._
import scala.collection.mutable
import scala.math.max

class CompGenAddrConfigTest(prop:mutable.Map[String,Any], debug: Boolean = false
    )(implicit val p: Parameters) extends Module with IRPrintable{

    apply(prop)
    private val id = getValue(getPropByKey("id")).asInstanceOf[Int]
    private val num_node = getPropByKey("num_node").asInstanceOf[Int]
    // private val num_ports = getPropByKey("num_ports").asInstanceOf[Int]
    // private val dataDeleay = getPropByKey("dataDeleay").asInstanceOf[Int]

    val granularity = p(CompKey).granularity
    val data_width = p(CompKey).data_width
    val decomposer:Int = data_width / granularity
    val shifter_width = max(log2Ceil(decomposer),1)   

    private val configBits = p(MemKey).configBits
    private val nDim = p(CoreKey).compDim
    private val memAddrBits = log2Ceil(p(CoreKey).spmMemDepth) + decomposer
    private val mask_bits = p(CoreKey).maskBits
    val cycleCountBits = p(CoreKey).cycleCountBits
    val cycInt = p(CoreKey).cycInt
    val cycDecimal = p(CoreKey).cycDecimal
    val cycBit = 1 + cycInt + cycDecimal
    require(num_node > 1)



    val dims_bit: Int = log2Ceil(nDim)   
    private val num_id_bit : Int = log2Ceil(num_node)
    private val cfg_need_bits = (2*nDim + 1)*memAddrBits + dims_bit + 3*shifter_width + (nDim+1)*cycBit
    private val unit_cfg_bits = (configBits - num_id_bit - mask_bits)
    private val cfg_index = (cfg_need_bits / unit_cfg_bits) + 1
    require(mask_bits >= log2Ceil(cfg_index), s"mask bits must larger than ${log2Ceil(cfg_index)}")

    val tensorElemBits = p(CompKey).data_width

  val io = IO(new Bundle {val config = Flipped(ValidIO(UInt(configBits.W)))})  

    println(s"memAddrBits: ${memAddrBits}")

    println(s"cfg_need_bits: ${cfg_need_bits}")

    println(s"unit_cfg_bits: ${unit_cfg_bits}")
    println(s"cfg_index: ${cfg_index}")
    
    // configure
    val configInfoRegs = RegInit(VecInit(Seq.fill(cfg_index)(0.U(unit_cfg_bits.W))))

    val nxt_config_info = NxtCompCfgInfoWrapper(id, 
                                                num_node, 
                                                mask_bits, 
                                                configBits,
                                                io.config.valid,
                                                io.config.bits)

    when(nxt_config_info.config_this){
        configInfoRegs(nxt_config_info.mask) := nxt_config_info.stored_config_info
    }
    val cfgInfo = CompCfgInfoWrapper(nDim, memAddrBits, cycleCountBits, cycInt, cycDecimal, shifter_width, configInfoRegs.asUInt)

    printf(p"configure infomation\n ${nxt_config_info.toPrintable}")
    printf(p"${cfgInfo.toPrintable}")

    // Post process
    def postprocess(): Unit = {}
}