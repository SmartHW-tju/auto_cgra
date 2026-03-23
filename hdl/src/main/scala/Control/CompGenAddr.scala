package rsat.ctrl

import rsat.top.dsl.IRPrintable
import rsat.util.config._
import rsat.comp.CompKey
import rsat.mem.MemKey
import rsat.ctrl.CoreKey
import rsat.comp.module.Replicator
import rsat.mem.module.{SubShifter, AffineCtrl}
import rsat.ctrl.bundle.{CompCfgInfoWrapper, NxtCompCfgInfoWrapper,CompGenAddrBundle}
import rsat.top.config.DefaultConfig
import chisel3.util._
import chisel3._
import scala.collection.mutable
import scala.math.max

class CompGenAddr(prop:mutable.Map[String,Any], is_input: Boolean = true, debug: Boolean = false,
    )(implicit val p: Parameters) extends Module with IRPrintable{

    apply(prop)
    private val id = getValue(getPropByKey("id")).asInstanceOf[Int]
    private val num_node = getPropByKey("num_node").asInstanceOf[Int]

    private val configBits = p(MemKey).configBits
    private val nDim = p(CoreKey).compDim
    private val mask_bits = p(CoreKey).maskBits
    
    require(num_node > 1)

    val granularity = p(CompKey).granularity
    val data_width = p(CompKey).data_width
    val decomposer:Int = data_width / granularity
    val decomposerBits: Int = log2Ceil(decomposer)
    val shifter_width = log2Ceil(decomposer+1)
    val memAddrBits = log2Ceil(p(CoreKey).spmMemDepth) + decomposer
    val cycleCountBits = p(CoreKey).cycleCountBits
    val cycInt = p(CoreKey).cycInt
    val cycDecimal = p(CoreKey).cycDecimal
    val cycBit = 1 + cycInt + cycDecimal
    // suggestName(s"CompGenAddr_id_${id}")

    val dims_bit: Int = log2Ceil(nDim)   
    private val num_id_bit : Int = log2Ceil(num_node)
    private val cfg_need_bits = (2*nDim + 1)*memAddrBits + dims_bit + 3*shifter_width + (nDim+1)*cycBit
    private val unit_cfg_bits = (configBits - num_id_bit - mask_bits)
    private val cfg_index = (cfg_need_bits / unit_cfg_bits) + 1
    require(mask_bits >= log2Ceil(cfg_index), s"mask bits must larger than ${log2Ceil(cfg_index)}")

    val tensorElemBits = p(CompKey).data_width

    // println(s"memAddrBits: ${memAddrBits}")
    // println(s"cfg_need_bits: ${cfg_need_bits}")
    // println(s"unit_cfg_bits: ${unit_cfg_bits}")
    // println(s"cfg_index: ${cfg_index}")

    val io = IO(new CompGenAddrBundle(memAddrBits + decomposer, cycleCountBits, configBits, p(CoreKey).vectorSize, data_width))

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

    val aff =  Module(new AffineCtrl(nDim, memAddrBits, cycleCountBits))

    for(idx <- 0 until nDim){
         aff.config.addrStrides(idx) := cfgInfo.addrStrides(idx)
    }    
    for(idx <- 0 until nDim){
         aff.config.forRange(idx) := cfgInfo.forRange(idx)
    } 
    for(idx <- 0 until nDim){
         aff.config.schStrides(idx) := cfgInfo.schStrides(idx)
    } 
    aff.config.addrStartAddr := cfgInfo.addrStartAddr
    aff.config.forDimensionality := cfgInfo.forDimensionality
    aff.config.schStartAddr :=  cfgInfo.schStartAddr

    aff.io.valid := io.dataValid
    aff.io.schEnable := io.en
    aff.io.flush := io.flush
    aff.io.cycleCount := io.cycleCount


    val data_valid: Bool = Wire(Bool())
    val data_bits: Vec[UInt] = Wire(Vec(p(CoreKey).vectorSize, UInt(data_width.W)))

    val aff_addrOut: UInt = {is_input match {
        case true => ShiftRegister(aff.io.addrOut, p(CoreKey).accessParams.rmeDataDeleay)
        case false => aff.io.addrOut
        }
        }

    val cacheLineSize_LookUpTable : Seq[(UInt, UInt)]= (1 to decomposer).map(x=>{
        x.U(shifter_width.W) -> (aff_addrOut(x - 1, 0))
    })

    val cacaheLineIndex = MuxLookup(cfgInfo.cacheLineSizeBits, 0.U, cacheLineSize_LookUpTable)

    val shifter_result = Wire(Vec(p(CoreKey).vectorSize, UInt(data_width.W)))

    val shifter = Module(new SubShifter(p(CoreKey).vectorSize, decomposer, granularity))

    val shifter_offset: UInt = decomposer.U - (cacaheLineIndex * cfgInfo.dataDecomposer)

    shifter.io.en := io.input_ports.valid
    shifter.io.input_data := (io.input_ports.bits)
    shifter.io.offset := shifter_offset
    shifter_result := shifter.io.output_data

    if(is_input){
        if(decomposer > 1){

            val broadCast_result = Wire(Vec(p(CoreKey).vectorSize, UInt(data_width.W)))

            val broadCast = for(i <- 0 until (p(CoreKey).vectorSize))yield{
                val replicator = Module(new Replicator(decomposer, granularity))
                replicator
            }


            for(idx <- 0 until (p(CoreKey).vectorSize))yield{
                broadCast(idx).io.en := io.input_ports.valid
                broadCast(idx).io.offset := cfgInfo.dataDecomposer
                broadCast(idx).io.replica := cfgInfo.vecReplica
                broadCast(idx).io.input_data := shifter_result(idx)
                broadCast_result(idx) := broadCast(idx).io.output_data
            }

            data_bits := broadCast_result
            data_valid := (io.input_ports.valid)
            // data_valid := io.input_ports.valid

        }else{
            data_bits := (io.input_ports.bits)
            data_valid := (io.input_ports.valid)
        }
        io.output_ports.valid := (data_valid)
        io.output_ports.bits := data_bits

        io.idx.valid := (aff.io.outValid && io.dataValid)
        io.idx.bits := (aff.io.addrOut >> cfgInfo.cacheLineSizeBits)
        aff.io.done := DontCare

    }else{

        val offset = ((1.U << cfgInfo.dataDecomposer)- 1.U) .asTypeOf(UInt(decomposer.W))

        val mask = WireInit(0.U(decomposer.W))

        val addr = WireInit(0.U((memAddrBits + decomposerBits).W))
        
        if (decomposer > 1){

            // get the address of output
            val virual_addr_LookUpTable : Seq[(UInt, UInt)]= (1 to decomposer).map(x=>{
                x.U(shifter_width.W) -> (aff.io.addrOut(memAddrBits-1, x))
            })

            val virual_addr = MuxLookup(cfgInfo.cacheLineSizeBits, aff.io.addrOut, virual_addr_LookUpTable)

            data_bits := shifter_result
            data_valid := (aff.io.outValid && io.input_ports.valid)

            mask := (offset << (cacaheLineIndex * cfgInfo.dataDecomposer)).asTypeOf(UInt(decomposer.W))

            addr := Cat(virual_addr, mask).asUInt        
        }else{
            addr := aff.io.addrOut
            data_bits := (io.input_ports.bits)
            data_valid := (io.input_ports.valid)
        }

        io.output_ports.valid := data_valid
        io.output_ports.bits := data_bits

        io.idx.valid := (aff.io.outValid && io.dataValid)
        io.idx.bits := (addr)
        aff.io.done := DontCare
    }


    if(debug){
        printf(p"configure infomation\n ${cfgInfo.toPrintable}")
    }

    // Post process
    def postprocess(): Unit = {
        addProp("config_width", configBits)
        addProp("max_dim", p(CoreKey).compDim)
        addProp("addr_width", memAddrBits)
        addProp("mask_bits", mask_bits)
        addProp("cyc_int_bit", p(CoreKey).cycInt)
        addProp("cyc_decimal_bit", p(CoreKey).cycDecimal)
        // print(this)
    }
}

object GenCompGenAddr extends App{

    implicit val p: Parameters = new DefaultConfig
    val node = mutable.Map[String, Any]()

    node("id") = 22
    node("num_node") = 25

  (new chisel3.stage.ChiselStage).emitVerilog(new CompGenAddr(node))
}