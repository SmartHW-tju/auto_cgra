package rsat.mem

import chisel3._
import chisel3.util._
import rsat.mem.bundle.{UBCfgInfoWrapper, NxtUBCfgInfoWrapper,TransBundle, UBMaskCfgInfoWrapper}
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
class Transpose(prop:mutable.Map[String,Any], debug:Boolean=false)(implicit val p: Parameters) extends Module with IRPrintable{

    apply(prop)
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

    val valid: Vec[UInt] = WireInit(VecInit(Seq.fill(num_ports)(0.U(1.W))))

    // create IO
    val io = IO(new TransBundle(p(CoreKey).vectorSize, num_ports, data_width, data_width, config_width))

    // -----------------------------------------------------------------------
    // local parametare
    val cycleCount = RegInit(0.U(cycleCountBits.W))
    when(io.flush){
        cycleCount := 0.U
    }.elsewhen(io.en){
        cycleCount := cycleCount + 1.U
    }


    val configInfoRegs = RegInit(VecInit(Seq.fill(2)(
                VecInit(Seq.fill(cfg_index)(0.U(unit_cfg_bits.W))))))
    val configSelInfoRegs = RegInit(VecInit(Seq.fill(sel_cfg_index)(0.U(sel_unit_cfg_bits.W))))

    val nxt_config_info = NxtUBCfgInfoWrapper(id, num_node, mask_bits, config_width, config_type,
                                                io.config.valid,
                                                io.config.bits)

    
    // when(nxt_config_info.config_this){
    //     when(nxt_config_info.cfg_type === 2.U){
    //         configSelInfoRegs(nxt_config_info.mask) := nxt_config_info.stored_config_info
    //     }.otherwise{
    //         configInfoRegs(nxt_config_info.cfg_type)(nxt_config_info.mask) := nxt_config_info.stored_config_info
    //     }
    // }
    when(nxt_config_info.config_this){
        when(nxt_config_info.cfg_type === 1.U){
            configInfoRegs(0)(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }.elsewhen(nxt_config_info.cfg_type === 2.U){
            configInfoRegs(1)(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }.elsewhen(nxt_config_info.cfg_type === 3.U){
            configSelInfoRegs(nxt_config_info.mask) := nxt_config_info.stored_config_info
        }
    }
    // val trans_rd_wr_addr_width: Int = log2Ceil(trans_height).max(1) + log2Ceil(fetch_width).max(1)

    val trans_read = WireInit(VecInit(Seq.fill(num_ports)(false.B)))

    val write = Wire(Bool())
    val trans_write_addr = Wire(Vec(num_ports, UInt(trans_rd_wr_addr_width.W)))

    val trans_read_addr = Wire(Vec(num_ports, UInt(trans_rd_wr_addr_width.W)))

    // val output_port_sel_addr = Wire(UInt(max(log2Ceil(num_ports+1), log2Ceil(fetch_width+1)).W))
    
    //--------------------------------------------------------------------
    // transregator buffer [num_ports][trans_height][fetch_width]
    // val transBuffer = for(i <- 0 until (num_ports))yield{
    //     val buffer = RegInit(VecInit(Seq.fill(trans_height)(VecInit(Seq.fill(fetch_width)(0.U(data_width.W))))))
    //         buffer
    // }
    
    val transBuffer: Vec[Vec[Vec[UInt]]] = RegInit(
        VecInit(Seq.fill(num_ports)(
            VecInit(Seq.fill(trans_height)(
                VecInit(Seq.fill(fetch_width)(0.U(data_width.W)))
                ))
            ))
    )

    val in2transInfo = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, trans_rd_wr_addr_width, configInfoRegs(0).asUInt)
    val transr2outInfo = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, trans_rd_wr_addr_width, configInfoRegs(1).asUInt)
    val portSelInfo = UBCfgInfoWrapper(1, max_dim, cycleCountBits, cycInt, cycDecimal, output_port_sel_addr_width, configSelInfoRegs.asUInt)

    if(debug){
        printf(p"in2trans configure infomation\n ${in2transInfo.toPrintable}")
        printf(p"transr2out configure infomation\n ${transr2outInfo.toPrintable}")
        printf(p"portSel configure infomation\n ${portSelInfo.toPrintable}")        
    }

    val data_fifo = for(i <- 0 until num_ports)yield{
        val fifo = Module(new Queue(UInt(data_width.W), 8))
        fifo
    }
    //--------------------------------------------------------------------

    val transWriteLoops = Module(new ForLoop(max_dim, trans_rd_wr_addr_width))

    transWriteLoops.io.step := write && io.input_ports.valid
    transWriteLoops.io.range.zipWithIndex.foreach{case(range,idx)=>
        range := in2transInfo.forRange(0)(idx)
    }
    transWriteLoops.io.dimensionality := in2transInfo.forDimensionality(0)
    transWriteLoops.io.flush := io.flush

    val transWriteSchedGen = Module(new SchGen(max_dim, cycleCountBits))

    transWriteSchedGen.io.flush := io.flush
    transWriteSchedGen.io.enable := io.en

    val write_lat = ShiftRegister(transWriteSchedGen.io.valid_output, mp.mem_latency, resetData = false.B, en = true.B)
    write := Mux(in2transInfo.mode === 1.U, write_lat, transWriteSchedGen.io.valid_output) // transWriteSchedGen.io.valid_output
    transWriteSchedGen.io.mux_sel := transWriteLoops.io.mux_sel
    transWriteSchedGen.io.finished := transWriteLoops.io.restart
    transWriteSchedGen.io.cycle_count := cycleCount

    transWriteSchedGen.io.strides.zipWithIndex.foreach{case(stride,idx)=>
        stride := in2transInfo.schStrides(0)(idx)
        }
    transWriteSchedGen.io.start_addr := in2transInfo.schStartAddr(0)


    val transWriteAddrGen = for(i <- 0 until num_ports)yield{
        val addr = Module(new AddrGen(max_dim, trans_rd_wr_addr_width))
        addr
    }
    
    val transReadLoops = for(i <- 0 until num_ports)yield{
        val for_loop = Module(new ForLoop(max_dim, trans_rd_wr_addr_width))
        for_loop
    }
    val transReadAddrGen = for(i <- 0 until num_ports)yield{
        val addr = Module(new AddrGen(max_dim, trans_rd_wr_addr_width))
        addr
    }
    val transReadSchedGen = for(i <- 0 until num_ports)yield{
        val addr = Module(new SchGen(max_dim, cycleCountBits))
        addr
    }


    for(i <- 0 until num_ports){
        transWriteAddrGen(i).io.step := write && io.input_ports.valid && Mux(portSelInfo.mode === 0.U, output_port_sel_addr === (i.U((log2Ceil(num_ports).max(1)).W)), true.B)
        transWriteAddrGen(i).io.flush := io.flush
        transWriteAddrGen(i).io.restart := transWriteLoops.io.restart
        transWriteAddrGen(i).io.mux_sel := transWriteLoops.io.mux_sel
        trans_write_addr(i) := transWriteAddrGen(i).io.addr_out


        transReadLoops(i).io.step := trans_read(i) && data_fifo(i).io.enq.ready // io.output_ports(i).ready 
        transReadLoops(i).io.flush := io.flush

        transReadAddrGen(i).io.step := trans_read(i) && data_fifo(i).io.enq.ready // io.output_ports(i).ready
        transReadAddrGen(i).io.flush := io.flush
        transReadAddrGen(i).io.mux_sel := transReadLoops(i).io.mux_sel        
        transReadAddrGen(i).io.restart := transReadLoops(i).io.restart

        trans_read_addr(i) := transReadAddrGen(i).io.addr_out

        transReadSchedGen(i).io.flush := io.flush
        transReadSchedGen(i).io.enable := io.en
        trans_read(i) := transReadSchedGen(i).io.valid_output
        transReadSchedGen(i).io.mux_sel := transReadLoops(i).io.mux_sel
        transReadSchedGen(i).io.finished := transReadLoops(i).io.restart
        transReadSchedGen(i).io.cycle_count := cycleCount
    }

    for(i <- 0 until num_ports){
        transWriteAddrGen(i).io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := in2transInfo.addrStrides(i)(idx)
        }
        transWriteAddrGen(i).io.start_addr := in2transInfo.addrStartAddr(i)

        // read: transr to output
        transReadAddrGen(i).io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := transr2outInfo.addrStrides(i)(idx)
        }
        transReadAddrGen(i).io.start_addr := transr2outInfo.addrStartAddr(i)
        transReadLoops(i).io.range.zipWithIndex.foreach{case(range,idx)=>
            range := transr2outInfo.forRange(i)(idx)
        }
        transReadLoops(i).io.dimensionality := transr2outInfo.forDimensionality(i)
        transReadSchedGen(i).io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := transr2outInfo.schStrides(i)(idx)
        }
        transReadSchedGen(i).io.start_addr := transr2outInfo.schStartAddr(i)
    }

    /* Now we determine what data goes through to the sram...
        If we have more than one port, we can generate a selector to pick which input port should go through
        then we send the step signal to the appropriate input port
    */
    if(num_ports > 1){
        val portSelLoops = Module(new ForLoop(max_dim, output_port_sel_addr_width))
        val portSelSchedGen = Module(new SchGen(max_dim, cycleCountBits))

        val portSelWrite = Wire(Bool())

        portSelLoops.io.step := portSelWrite && io.input_ports.valid
        portSelLoops.io.range.zipWithIndex.foreach{case(range,idx)=>
            range := portSelInfo.forRange(0)(idx)
        }
        portSelLoops.io.dimensionality := portSelInfo.forDimensionality(0)
        portSelLoops.io.flush := io.flush

        portSelSchedGen.io.flush := io.flush
        portSelSchedGen.io.enable := io.en
        portSelWrite := portSelSchedGen.io.valid_output
        portSelSchedGen.io.mux_sel := portSelLoops.io.mux_sel
        portSelSchedGen.io.finished := portSelLoops.io.restart
        portSelSchedGen.io.cycle_count := cycleCount

        portSelSchedGen.io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := portSelInfo.schStrides(0)(idx)
            }
        portSelSchedGen.io.start_addr := portSelInfo.schStartAddr(0)

        val portSelAddr = Module(new AddrGen(max_dim, output_port_sel_addr_width))

        portSelAddr.io.step := write && io.input_ports.valid
        portSelAddr.io.flush := io.flush
        portSelAddr.io.mux_sel := portSelLoops.io.mux_sel
        portSelAddr.io.restart := portSelLoops.io.restart
        output_port_sel_addr := portSelAddr.io.addr_out((log2Ceil(num_ports).max(1))-1, 0)

        portSelAddr.io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := portSelInfo.addrStrides(0)(idx)
        }
        portSelAddr.io.start_addr := portSelInfo.addrStartAddr(0)

    }else{
        output_port_sel_addr := 0.U
    }

    // log2Ceil(fetch_width)-1, 0
    if(num_ports > 1){
        when(write){
            when(portSelInfo.mode === 0.U){
                // mode: port by port  === > mode = 0
                transBuffer(output_port_sel_addr)(trans_write_addr(output_port_sel_addr)(height_addr_width + fetch_addr_width-1, fetch_addr_width)) := io.input_ports.bits

            }.elsewhen(portSelInfo.mode === 1.U){
                // mode: all port === > mode = 1
                for(idx <- 0 until fetch_width){
                    transBuffer(idx)(trans_write_addr(idx)(height_addr_width + fetch_addr_width-1, fetch_addr_width))(output_port_sel_addr) := io.input_ports.bits(idx)
                }
            }
        }
    }else{
        when(write){
            transBuffer(0)(trans_write_addr(0)(height_addr_width + fetch_addr_width-1, fetch_addr_width)) := io.input_ports.bits
            // transBuffer(0)(trans_write_addr(0)(trans_rd_wr_addr_width-1, port_bits)) := vector_result
        }
    }

    // read 
    for(port <- 0 until num_ports){
        // val vecDataBuffer: Vec[UInt] = transBuffer(port.U)(trans_read_addr(port.U)(trans_rd_wr_addr_width-1, (log2Ceil(fetch_width).max(1))))
        val vecDataBuffer: Vec[UInt] = transBuffer(port.U)(trans_read_addr(port.U)(height_addr_width + fetch_addr_width-1, fetch_addr_width))
        // io.output_ports(port).bits := vecDataBuffer(trans_read_addr(port.U)((log2Ceil(fetch_width).max(1))-1, 0))
        data_fifo(port).io.enq.bits := vecDataBuffer(trans_read_addr(port.U)((log2Ceil(fetch_width).max(1))-1, 0))
        data_fifo(port).io.enq.valid := trans_read(port)

        io.output_ports(port).valid := data_fifo(port).io.deq.valid
        io.output_ports(port).bits := data_fifo(port).io.deq.bits
        data_fifo(port).io.deq.ready := io.output_ports(port).ready

    }

    // TODO: It is temporarily uncertain when the calculation will be done
    val writeState = RegInit((false.B))
    val readState = RegInit(VecInit(Seq.fill(num_ports)(false.B)))

    when(io.flush){
        writeState := false.B
    }.elsewhen(in2transInfo.forDimensionality(0) === 0.U){
        writeState := true.B
    }.elsewhen(transWriteLoops.io.restart){
        writeState := true.B
    }

    for(i <- 0 until num_ports){
        when(io.flush){
            readState(i) := false.B
        }.elsewhen(transr2outInfo.forDimensionality(i) === 0.U){
            readState(i) := true.B
        }.elsewhen(transReadLoops(i).io.restart){
            readState(i) := true.B
        }
    }

    io.done := writeState & readState.asUInt.andR & io.en

    // Post process
    def postprocess(): Unit = {
        addProp("max_dim", max_dim)
        addProp("mem_height", trans_height)
        addProp("height_addr_width", height_addr_width)
        addProp("fetch_addr_width", fetch_addr_width)
        addProp("config_type_width", log2Ceil(config_type))
        addProp("rd_wr_addr_width", trans_rd_wr_addr_width)
        addProp("port_sel_addr_width", output_port_sel_addr_width)
        addProp("config_width", config_width)
        addProp("mask_bits", mask_bits)
        addProp("cyc_int_bit", p(CoreKey).cycInt)
        addProp("cyc_decimal_bit", p(CoreKey).cycDecimal)
    }
    
}


object GenTranspose extends App{

    implicit val p: Parameters = new DefaultConfig

    val node = mutable.Map[String, Any]()
    val id: Int = 5
    val num_node: Int = 10
    val num_ports: Int = 4

    node("id") = id
    node("num_node") = num_node
    node("num_output") = num_ports

  (new chisel3.stage.ChiselStage).emitVerilog(new Transpose(node))
}