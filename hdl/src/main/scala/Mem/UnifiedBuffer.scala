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

class UnifiedBuffer(prop:mutable.Map[String,Any], debug:Boolean=false)(implicit val p: Parameters) extends Module with IRPrintable{

    apply(prop)
    val mp = p(MemKey).ubParams

    private val id = getValue(getPropByKey("id")).asInstanceOf[Int]
    private val num_node = getPropByKey("num_node").asInstanceOf[Int]
    private val num_ports = getPropByKey("num_ports").asInstanceOf[Int]

    // val memAddrBits = log2Ceil(p(CoreKey).spmMemDepth)

    private val data_width = p(CompKey).data_width
    private val mem_width = p(CoreKey).vectorSize * data_width    
    val fetch_width: Int = mem_width/data_width   
     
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

    private val sel_cfg_need_bits = (2*max_dim + 1)*port_sel_addr_width + log2Ceil(max_dim) + 2 + (max_dim + 1)*cycBit
    private val sel_unit_cfg_bits = (config_width - num_id_bit - mask_bits - config_type_bit)
    private val sel_cfg_index = (sel_cfg_need_bits / sel_unit_cfg_bits) + 1
    
    require(mask_bits >= log2Ceil(cfg_index), s"mask bits must larger than ${log2Ceil(cfg_index)}")

    val gl2r_wr_rd_cycleCount = RegInit(0.U(cycleCountBits.W))

    val gr2l_wr_cycleCount = RegInit(0.U(cycleCountBits.W))
    val gr2l_rd_cycleCount = RegInit(0.U(cycleCountBits.W))

    val gr2l_rd_start = RegInit(false.B)
    if(debug){
        println(s"fetch: ${fetch_width} ${fetch_addr_width}")

        println(s"cfg_need_bits: ${cfg_need_bits}")
        println(s"sel_cfg_need_bits: ${sel_cfg_need_bits}")
    }
    // create IO
    val io = IO(new UnifiedBufferBundle(p(CoreKey).vectorSize, num_ports, data_width, data_width, config_width, cycleCountBits))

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

    io.gr2l_cycleCount := gr2l_rd_cycleCount
    //--------------------------------------------------------------------
    //--------------------------------------------------------------------

    when(io.flush){
        gl2r_wr_rd_cycleCount := 0.U
    }.elsewhen(io.gl2r_en){
        gl2r_wr_rd_cycleCount := gl2r_wr_rd_cycleCount + 1.U
    }
    
    when(io.flush){
        gr2l_wr_cycleCount := 0.U
    }.elsewhen(gr2l_rd_start){ //io.gr2l_en){
        gr2l_wr_cycleCount := gr2l_wr_cycleCount + 1.U
    }

    when(io.flush){
        gr2l_rd_cycleCount := 0.U
    }.elsewhen(gr2l_rd_start){
        gr2l_rd_cycleCount := gr2l_rd_cycleCount + 1.U
    }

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

    val gl2r_read = WireInit(VecInit(Seq.fill(num_ports)(false.B)))
    val gl2r_write = Wire(Bool())
    val gl2r_wr_addr = Wire(Vec(num_ports, UInt(mem_rd_wr_addr_width.W)))
    val gl2r_rd_addr = Wire(Vec(num_ports, UInt(mem_rd_wr_addr_width.W)))

    val gr2l_write = WireInit(VecInit(Seq.fill(num_ports)(false.B)))
    val gr2l_read = WireInit(VecInit(Seq.fill(num_ports)(false.B)))
    val gr2l_read_bool = Wire(Bool())
    val gr2l_wr_addr = Wire(Vec(num_ports, UInt(mem_rd_wr_addr_width.W)))
    val gr2l_rd_addr = Wire(Vec(num_ports, UInt(mem_rd_wr_addr_width.W)))

    val UnifiedBufferRegs: Vec[Vec[Vec[UInt]]] = RegInit(
        VecInit(Seq.fill(num_ports)(
            VecInit(Seq.fill(mem_height)(
                VecInit(Seq.fill(fetch_width)(0.U(data_width.W)))
                ))
            ))
    )


    val gl2r_in_Info = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, mem_rd_wr_addr_width, gl2r_ConfigInfoRegs(0).asUInt)
    val gl2r_out_Info = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, mem_rd_wr_addr_width, gl2r_ConfigInfoRegs(1).asUInt)
    val gl2r_port_sel_Info = UBCfgInfoWrapper(1, max_dim, cycleCountBits, cycInt, cycDecimal, port_sel_addr_width, gl2r_sel_ConfigInfoRegs.asUInt)

    val gr2l_in_Info = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, mem_rd_wr_addr_width, gr2l_ConfigInfoRegs(0).asUInt)
    val gr2l_out_Info = UBCfgInfoWrapper(num_ports, max_dim, cycleCountBits, cycInt, cycDecimal, mem_rd_wr_addr_width, gr2l_ConfigInfoRegs(1).asUInt)
    val gr2l_port_sel_Info = UBCfgInfoWrapper(1, max_dim, cycleCountBits, cycInt, cycDecimal, port_sel_addr_width, gr2l_sel_ConfigInfoRegs.asUInt)



    if(debug){
        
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
    //--------------------------------------------------------------------
    //--------------------------------------------------------------------

    val gl2r_wr_Loops = Module(new ForLoop(max_dim, mem_rd_wr_addr_width))

    val gl2r_wr_SchedGen = Module(new SchGen(max_dim, cycleCountBits))

    val gl2r_wr_AddrGen = for(i <- 0 until num_ports)yield{
        val addr = Module(new AddrGen(max_dim, mem_rd_wr_addr_width))
        addr
    }
    
    val gl2r_rd_Loops = for(i <- 0 until num_ports)yield{
        val for_loop = Module(new ForLoop(max_dim, mem_rd_wr_addr_width))
        for_loop
    }
    val gl2r_rd_AddrGen = for(i <- 0 until num_ports)yield{
        val addr = Module(new AddrGen(max_dim, mem_rd_wr_addr_width))
        addr
    }
    val gl2r_rd_SchedGen = for(i <- 0 until num_ports)yield{
        val addr = Module(new SchGen(max_dim, cycleCountBits))
        addr
    }

    //--------------------------------------------------------------------
    //--------------------------------------------------------------------

    val gr2l_wr_Loops = for(i <- 0 until num_ports)yield{
        val for_loop = Module(new ForLoop(max_dim, mem_rd_wr_addr_width))
        for_loop
    }

    val gr2l_wr_AddrGen = for(i <- 0 until num_ports)yield{
        val addr = Module(new AddrGen(max_dim, mem_rd_wr_addr_width))
        addr
    }

    val gr2l_wr_SchedGen = for(i <- 0 until num_ports)yield{
        val sch = Module(new SchGen(max_dim, cycleCountBits))
        sch
    }

    val gr2l_rd_Loops = for(i <- 0 until num_ports)yield{
        val for_loop = Module(new ForLoop(max_dim, mem_rd_wr_addr_width))
        for_loop
    }

    val gr2l_rd_AddrGen = for(i <- 0 until num_ports)yield{
        val addr = Module(new AddrGen(max_dim, mem_rd_wr_addr_width))
        addr
    }

    val gr2l_rd_SchedGen = for(i <- 0 until num_ports)yield{
        val sch = Module(new SchGen(max_dim, cycleCountBits))
        sch
    }

    val gr2l_sel_SchedGen = Module(new SchGen(max_dim, cycleCountBits))
    
    val gr2l_data_fifo = for(i <- 0 until num_ports)yield{
        val fifo = Module(new Queue(UInt(data_width.W), 4))
        fifo
    }

    val gl2r_data_fifo = for(i <- 0 until num_ports)yield{
        val fifo = Module(new Queue(UInt(data_width.W), 4))
        fifo
    }

    //--------------------------------------------------------------------
    //--------------------------------------------------------------------

    gl2r_wr_Loops.io.step := gl2r_write && io.gl2r_in_ports.valid
    gl2r_wr_Loops.io.range.zipWithIndex.foreach{case(range,idx)=>
        range := gl2r_in_Info.forRange(0)(idx)
    }
    gl2r_wr_Loops.io.dimensionality := gl2r_in_Info.forDimensionality(0)
    gl2r_wr_Loops.io.flush := io.flush

    gl2r_wr_SchedGen.io.flush := io.flush
    gl2r_wr_SchedGen.io.enable := io.gl2r_en
    val gl2r_write_lat = ShiftRegister(gl2r_wr_SchedGen.io.valid_output, mp.mem_latency, resetData = false.B, en = true.B)
    gl2r_write := Mux(gl2r_in_Info.mode === 1.U, gl2r_write_lat, gl2r_wr_SchedGen.io.valid_output)
    // gl2r_write := gl2r_wr_SchedGen.io.valid_output
    gl2r_wr_SchedGen.io.mux_sel := gl2r_wr_Loops.io.mux_sel
    gl2r_wr_SchedGen.io.finished := gl2r_wr_Loops.io.restart
    gl2r_wr_SchedGen.io.cycle_count := gl2r_wr_rd_cycleCount

    gl2r_wr_SchedGen.io.strides.zipWithIndex.foreach{case(stride,idx)=>
        stride := gl2r_in_Info.schStrides(0)(idx)
    }
    
    gl2r_wr_SchedGen.io.start_addr := gl2r_in_Info.schStartAddr(0)

    for(i <- 0 until num_ports){

        gl2r_wr_AddrGen(i).io.step := gl2r_write && io.gl2r_in_ports.valid && Mux(gl2r_port_sel_Info.mode === 0.U, gl2r_port_sel_addr === (i.U((log2Ceil(num_ports).max(1)).W)), true.B)
        gl2r_wr_AddrGen(i).io.flush := io.flush
        gl2r_wr_AddrGen(i).io.restart := gl2r_wr_Loops.io.restart
        gl2r_wr_AddrGen(i).io.mux_sel := gl2r_wr_Loops.io.mux_sel
        gl2r_wr_addr(i) := gl2r_wr_AddrGen(i).io.addr_out


        gl2r_rd_Loops(i).io.step := gl2r_read(i) && gl2r_data_fifo(i).io.enq.ready // io.gl2r_out_ports(i).ready 
        gl2r_rd_Loops(i).io.flush := io.flush

        gl2r_rd_AddrGen(i).io.step := gl2r_read(i) && gl2r_data_fifo(i).io.enq.ready // io.gl2r_out_ports(i).ready
        gl2r_rd_AddrGen(i).io.flush := io.flush
        gl2r_rd_AddrGen(i).io.mux_sel := gl2r_rd_Loops(i).io.mux_sel        
        gl2r_rd_AddrGen(i).io.restart := gl2r_rd_Loops(i).io.restart

        gl2r_rd_addr(i) := gl2r_rd_AddrGen(i).io.addr_out

        gl2r_rd_SchedGen(i).io.flush := io.flush
        gl2r_rd_SchedGen(i).io.enable := io.gl2r_en
        gl2r_read(i) := gl2r_rd_SchedGen(i).io.valid_output
        gl2r_rd_SchedGen(i).io.mux_sel := gl2r_rd_Loops(i).io.mux_sel
        gl2r_rd_SchedGen(i).io.finished := gl2r_rd_Loops(i).io.restart
        gl2r_rd_SchedGen(i).io.cycle_count := gl2r_wr_rd_cycleCount
    }

    for(i <- 0 until num_ports){
        gl2r_wr_AddrGen(i).io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := gl2r_in_Info.addrStrides(i)(idx)
        }
        gl2r_wr_AddrGen(i).io.start_addr := gl2r_in_Info.addrStartAddr(i)

        gl2r_rd_AddrGen(i).io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := gl2r_out_Info.addrStrides(i)(idx)
        }
        gl2r_rd_AddrGen(i).io.start_addr := gl2r_out_Info.addrStartAddr(i)
        gl2r_rd_Loops(i).io.range.zipWithIndex.foreach{case(range,idx)=>
            range := gl2r_out_Info.forRange(i)(idx)
        }
        gl2r_rd_Loops(i).io.dimensionality := gl2r_out_Info.forDimensionality(i)
        gl2r_rd_SchedGen(i).io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := gl2r_out_Info.schStrides(i)(idx)
        }
        gl2r_rd_SchedGen(i).io.start_addr := gl2r_out_Info.schStartAddr(i)

    }

    /* Now we determine what data goes through to the sram...
        If we have more than one port, we can generate a selector to pick which input port should go through
        then we send the step signal to the appropriate input port
    */
    if(num_ports > 1){
        val gl2r_port_sel_Loops = Module(new ForLoop(max_dim, port_sel_addr_width))
        val gl2r_port_sel_SchedGen = Module(new SchGen(max_dim, cycleCountBits))
        val gl2r_port_sel_Addr = Module(new AddrGen(max_dim, port_sel_addr_width))

        val gl2r_port_sel_wr = Wire(Bool())

        gl2r_port_sel_Loops.io.step := gl2r_port_sel_wr && io.gl2r_in_ports.valid
        gl2r_port_sel_Loops.io.range.zipWithIndex.foreach{case(range,idx)=>
            range := gl2r_port_sel_Info.forRange(0)(idx)
        }
        gl2r_port_sel_Loops.io.dimensionality := gl2r_port_sel_Info.forDimensionality(0)
        gl2r_port_sel_Loops.io.flush := io.flush

        gl2r_port_sel_SchedGen.io.flush := io.flush
        gl2r_port_sel_SchedGen.io.enable := io.gl2r_en
        gl2r_port_sel_wr := gl2r_port_sel_SchedGen.io.valid_output
        gl2r_port_sel_SchedGen.io.mux_sel := gl2r_port_sel_Loops.io.mux_sel
        gl2r_port_sel_SchedGen.io.finished := gl2r_port_sel_Loops.io.restart
        gl2r_port_sel_SchedGen.io.cycle_count := gl2r_wr_rd_cycleCount

        gl2r_port_sel_SchedGen.io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := gl2r_port_sel_Info.schStrides(0)(idx)
            }
        gl2r_port_sel_SchedGen.io.start_addr := gl2r_port_sel_Info.schStartAddr(0)

        gl2r_port_sel_Addr.io.step := gl2r_write && io.gl2r_in_ports.valid
        gl2r_port_sel_Addr.io.flush := io.flush
        gl2r_port_sel_Addr.io.mux_sel := gl2r_port_sel_Loops.io.mux_sel
        gl2r_port_sel_Addr.io.restart := gl2r_port_sel_Loops.io.restart
        gl2r_port_sel_addr := gl2r_port_sel_Addr.io.addr_out((log2Ceil(num_ports).max(1))-1, 0)

        gl2r_port_sel_Addr.io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := gl2r_port_sel_Info.addrStrides(0)(idx)
        }
        gl2r_port_sel_Addr.io.start_addr := gl2r_port_sel_Info.addrStartAddr(0)

    }else{
        gl2r_port_sel_addr := 0.U
    }
    

    //--------------------------------------------------------------------
    //--------------------------------------------------------------------

    val gr2l_input_data_valid: Seq[Bool] = for(idx <- 0 until num_ports)yield{
        val valid = gr2l_data_fifo(idx).io.enq.fire()
        valid
    }
    
    val tmp_valid = VecInit(gr2l_input_data_valid).asUInt().orR()
    when(io.flush){
        gr2l_rd_start := false.B
    }.elsewhen(io.gr2l_en && tmp_valid){
        gr2l_rd_start := true.B
    }

    for(i <- 0 until num_ports){
        gr2l_data_fifo(i).io.enq.valid := io.gr2l_in_ports(i).valid
        gr2l_data_fifo(i).io.enq.bits := io.gr2l_in_ports(i).bits
        io.gr2l_in_ports(i).ready := gr2l_data_fifo(i).io.enq.ready
        // gr2l_data_fifo(i).io.deq.ready := true.B
    }


    for(i <- 0 until num_ports){
        gr2l_data_fifo(i).io.deq.ready := gr2l_write(i)

        gr2l_wr_Loops(i).io.step := gr2l_write(i) && gr2l_data_fifo(i).io.deq.valid
        gr2l_wr_Loops(i).io.flush := io.flush

        gr2l_wr_AddrGen(i).io.step := gr2l_write(i) && gr2l_data_fifo(i).io.deq.valid
        gr2l_wr_AddrGen(i).io.flush := io.flush
        gr2l_wr_AddrGen(i).io.restart := gr2l_wr_Loops(i).io.restart
        gr2l_wr_AddrGen(i).io.mux_sel := gr2l_wr_Loops(i).io.mux_sel
        gr2l_wr_addr(i) := gr2l_wr_AddrGen(i).io.addr_out

        gr2l_wr_SchedGen(i).io.flush := io.flush
        gr2l_wr_SchedGen(i).io.enable := io.gr2l_en
        gr2l_write(i) := gr2l_wr_SchedGen(i).io.valid_output
        gr2l_wr_SchedGen(i).io.mux_sel := gr2l_wr_Loops(i).io.mux_sel
        gr2l_wr_SchedGen(i).io.finished := gr2l_wr_Loops(i).io.restart
        gr2l_wr_SchedGen(i).io.cycle_count := gr2l_wr_cycleCount

        gr2l_rd_Loops(i).io.step := gr2l_read(i) 
        gr2l_rd_Loops(i).io.flush := io.flush

        gr2l_rd_AddrGen(i).io.step := gr2l_read(i) 

        gr2l_rd_AddrGen(i).io.flush := io.flush
        gr2l_rd_AddrGen(i).io.mux_sel := gr2l_rd_Loops(i).io.mux_sel        
        gr2l_rd_AddrGen(i).io.restart := gr2l_rd_Loops(i).io.restart

        gr2l_rd_SchedGen(i).io.flush := io.flush
        gr2l_rd_SchedGen(i).io.enable := io.gr2l_en & gr2l_rd_start
        // gr2l_read(i) := Mux(gr2l_port_sel_Info.mode === 0.U, gr2l_port_sel_addr === (i.U((log2Ceil(num_ports).max(1)).W)) && gr2l_read_bool, gr2l_rd_SchedGen(i).io.valid_output)
        gr2l_read(i) := gr2l_rd_SchedGen(i).io.valid_output 

        gr2l_rd_SchedGen(i).io.mux_sel := gr2l_rd_Loops(i).io.mux_sel
        gr2l_rd_SchedGen(i).io.finished := gr2l_rd_Loops(i).io.restart
        gr2l_rd_SchedGen(i).io.cycle_count := gr2l_rd_cycleCount

        gr2l_rd_addr(i) := gr2l_rd_AddrGen(i).io.addr_out

    }

    for(i <- 0 until num_ports){

        gr2l_wr_AddrGen(i).io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := gr2l_in_Info.addrStrides(i)(idx)
        }

        gr2l_wr_AddrGen(i).io.start_addr := gr2l_in_Info.addrStartAddr(i)

        gr2l_wr_Loops(i).io.range.zipWithIndex.foreach{case(range,idx)=>
            range := gr2l_in_Info.forRange(i)(idx)
        }
        gr2l_wr_Loops(i).io.dimensionality := gr2l_in_Info.forDimensionality(i)

        gr2l_wr_SchedGen(i).io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := gr2l_in_Info.schStrides(i)(idx)
        }

        gr2l_wr_SchedGen(i).io.start_addr := gr2l_in_Info.schStartAddr(i)


        gr2l_rd_SchedGen(i).io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := gr2l_out_Info.schStrides(i)(idx)
        }

        gr2l_rd_SchedGen(i).io.start_addr := gr2l_out_Info.schStartAddr(i)

        gr2l_rd_AddrGen(i).io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := gr2l_out_Info.addrStrides(i)(idx)
        }

        gr2l_rd_AddrGen(i).io.start_addr := gr2l_out_Info.addrStartAddr(i)

        gr2l_rd_Loops(i).io.range.zipWithIndex.foreach{case(range,idx)=>
            range := gr2l_out_Info.forRange(i)(idx)
        }

        gr2l_rd_Loops(i).io.dimensionality := gr2l_out_Info.forDimensionality(i)


    }

    gr2l_sel_SchedGen.io.flush := io.flush
    gr2l_sel_SchedGen.io.enable := io.gr2l_en & gr2l_rd_start
    gr2l_sel_SchedGen.io.cycle_count := gr2l_rd_cycleCount
    gr2l_sel_SchedGen.io.strides.zipWithIndex.foreach{case(stride,idx)=>
        stride := gr2l_port_sel_Info.schStrides(0)(idx)
        }
    gr2l_sel_SchedGen.io.start_addr := gr2l_port_sel_Info.schStartAddr(0)

    /* Now we determine what data goes through to the sram...
        If we have more than one port, we can generate a selector to pick which input port should go through
        then we send the step signal to the appropriate input port
    */
    val gr2l_sel_Loops_restart = WireInit(false.B)
    if(num_ports > 1){

        // Create for loop counters that can be shared across the input port selection and SRAM read
        val gr2l_sel_Loops = Module(new ForLoop(max_dim, port_sel_addr_width))
        gr2l_sel_Loops.io.step := gr2l_read_bool
        gr2l_sel_Loops_restart := gr2l_sel_Loops.io.restart
        gr2l_sel_Loops.io.flush := io.flush

        val gr2l_sel_Addr = Module(new AddrGen(max_dim, port_sel_addr_width))

        gr2l_sel_Addr.io.step := gr2l_read_bool
        gr2l_sel_Addr.io.flush := io.flush
        gr2l_sel_Addr.io.mux_sel := gr2l_sel_Loops.io.mux_sel
        gr2l_sel_Addr.io.restart := gr2l_sel_Loops.io.restart
        gr2l_port_sel_addr := gr2l_sel_Addr.io.addr_out

        gr2l_sel_SchedGen.io.mux_sel := gr2l_sel_Loops.io.mux_sel
        gr2l_sel_SchedGen.io.finished := gr2l_sel_Loops.io.restart
        gr2l_read_bool := gr2l_sel_SchedGen.io.valid_output

        gr2l_sel_Addr.io.strides.zipWithIndex.foreach{case(stride,idx)=>
            stride := gr2l_port_sel_Info.addrStrides(0)(idx)
        }
        gr2l_sel_Addr.io.start_addr := gr2l_port_sel_Info.addrStartAddr(0)
        gr2l_sel_Loops.io.range.zipWithIndex.foreach{case(range,idx)=>
            range := gr2l_port_sel_Info.forRange(0)(idx)
        }
        gr2l_sel_Loops.io.dimensionality := gr2l_port_sel_Info.forDimensionality(0)

    }else{
        gr2l_port_sel_addr := 0.U
        gr2l_sel_SchedGen.io.mux_sel := gr2l_rd_Loops(num_ports-1).io.mux_sel
        gr2l_sel_SchedGen.io.finished := gr2l_rd_Loops(num_ports-1).io.restart
        gr2l_read_bool := gr2l_sel_SchedGen.io.valid_output
    }
    

    //--------------------------------------------------------------------
    //--------------------------------------------------------------------
    if(num_ports > 1){
        when(gl2r_write){
            when(gl2r_port_sel_Info.mode === 0.U){
                    // mode: port by port  === > mode = 0
                UnifiedBufferRegs(gl2r_port_sel_addr)(gl2r_wr_addr(gl2r_port_sel_addr)(height_addr_width + fetch_addr_width-1, fetch_addr_width)) := io.gl2r_in_ports.bits
                // UnifiedBufferRegs(gl2r_port_sel_addr)(gl2r_wr_addr(gl2r_port_sel_addr)(mem_rd_wr_addr_width-1, num_port_width)) := gl2r_vector_result

            }.elsewhen(gl2r_port_sel_Info.mode === 1.U){
                    // mode: all port === > mode = 1
                for(idx <- 0 until fetch_width){
                    UnifiedBufferRegs(idx)(gl2r_wr_addr(idx)(height_addr_width + fetch_addr_width-1, fetch_addr_width))(gl2r_port_sel_addr) := io.gl2r_in_ports.bits(idx)
                        // UnifiedBufferRegs(idx)(gl2r_wr_addr(idx)(mem_rd_wr_addr_width-1, num_port_width))(gl2r_port_sel_addr) := gl2r_vector_result(0)

                }
            }
        }
    }else{
        when(gl2r_write){
            UnifiedBufferRegs(0)(gl2r_wr_addr(0)(height_addr_width + fetch_addr_width-1, fetch_addr_width)) := io.gl2r_in_ports.bits
            // UnifiedBufferRegs(0)(gl2r_wr_addr(0)(mem_rd_wr_addr_width-1, 0)) := gl2r_vector_result

        }
    }

    if(mem_height == 1){
        for(i <- 0 until num_ports){
            when(gr2l_write(i) && gr2l_data_fifo(i).io.deq.fire()){
                val fetch_addr: UInt = gr2l_wr_addr(i)(fetch_addr_width-1, 0)
                UnifiedBufferRegs(i.U)(0)(fetch_addr) := gr2l_data_fifo(i).io.deq.bits
            }
        }
    }else{
        for(i <- 0 until num_ports){
            when(gr2l_write(i) && gr2l_data_fifo(i).io.deq.fire()){
                val gr2l_height_addr: UInt = gr2l_wr_addr(i)(height_addr_width + fetch_addr_width-1, fetch_addr_width)
                val fetch_addr: UInt = gr2l_wr_addr(i)(0)
                UnifiedBufferRegs(i.U)(gr2l_height_addr)(fetch_addr) := gr2l_data_fifo(i).io.deq.bits
            }
        }
    }
    
    //--------------------------------------------------------------------
    //--------------------------------------------------------------------
    // read 
    for(port <- 0 until num_ports){
        val vecDataBuffer: Vec[UInt] = UnifiedBufferRegs(port.U)(gl2r_rd_addr(port.U)(height_addr_width + fetch_addr_width-1, fetch_addr_width))
        // io.gl2r_out_ports(port).bits := vecDataBuffer(gl2r_rd_addr(port.U)(fetch_addr_width-1, 0))
        gl2r_data_fifo(port).io.enq.bits := vecDataBuffer(gl2r_rd_addr(port.U)(fetch_addr_width-1, 0))
        gl2r_data_fifo(port).io.enq.valid := gl2r_read(port)

        io.gl2r_out_ports(port).valid := gl2r_data_fifo(port).io.deq.valid
        io.gl2r_out_ports(port).bits := gl2r_data_fifo(port).io.deq.bits
        gl2r_data_fifo(port).io.deq.ready := io.gl2r_out_ports(port).ready
    }

    // for(i <- 0 until num_ports){
    //     io.gl2r_out_ports(i).valid := gl2r_read(i) && io.gl2r_out_ports(i).ready 
    // }


    if(num_ports > 1){

        val mode_0_gr2l_height_read_addr: UInt = gr2l_rd_addr(gr2l_port_sel_addr)(height_addr_width + fetch_addr_width-1, fetch_addr_width)
        val mode_0_data: Vec[UInt] = UnifiedBufferRegs(gr2l_port_sel_addr)(mode_0_gr2l_height_read_addr)

        io.gr2l_out_ports.bits := mode_0_data
        io.gr2l_out_ports.valid := gr2l_read_bool

    }else{
        val gr2l_height_read_addr: UInt = gr2l_rd_addr(gr2l_port_sel_addr)
        val dataOut: Vec[UInt] = UnifiedBufferRegs(gr2l_port_sel_addr)(gr2l_height_read_addr)
        io.gr2l_out_ports.bits := dataOut
        io.gr2l_out_ports.valid := gr2l_read_bool
    }

    //--------------------------------------------------------------------
    //--------------------------------------------------------------------
    // TODO: It is temporarily uncertain when the calculation will be done
    val gl2r_writeState = RegInit((false.B))
    val gl2r_readState = RegInit(VecInit(Seq.fill(num_ports)(false.B)))

    when(io.flush){
        gl2r_writeState := false.B
    }.elsewhen(gl2r_in_Info.forDimensionality(0) === 0.U){
        gl2r_writeState := true.B
    }.elsewhen(gl2r_wr_Loops.io.restart){
        gl2r_writeState := true.B
    }

    for(i <- 0 until num_ports){
        when(io.flush){
            gl2r_readState(i) := false.B
        }.elsewhen(gl2r_out_Info.forDimensionality(i) === 0.U){
            gl2r_readState(i) := true.B
        }.elsewhen(gl2r_rd_Loops(i).io.restart){
            gl2r_readState(i) := true.B
        }
    }

    io.gl2r_done := gl2r_writeState & gl2r_readState.asUInt.andR & io.gl2r_en

    //--------------------------------------------------------------------
    //--------------------------------------------------------------------
    val gr2l_writeState = RegInit(VecInit(Seq.fill(num_ports)(false.B)))
    val gr2l_readState = RegInit(VecInit(Seq.fill(num_ports)(false.B)))

    val gr2l_selState = RegInit((false.B))

    for(i <- 0 until num_ports){
        when(io.flush){
            gr2l_writeState(i) := false.B
        }.elsewhen(gr2l_in_Info.forDimensionality(i) === 0.U){
            gr2l_writeState(i) := true.B
        }.elsewhen(gr2l_wr_Loops(i).io.restart){
            gr2l_writeState(i) := true.B
        }
    }   
    for(i <- 0 until num_ports){
        when(io.flush){
            gr2l_readState(i) := false.B
        }.elsewhen(gr2l_out_Info.forDimensionality(i) === 0.U){
            gr2l_writeState(i) := true.B
        }.elsewhen(gr2l_rd_Loops(i).io.restart){
            gr2l_readState(i) := true.B
        }
    }

    if(num_ports > 1){
        when(io.flush){
            gr2l_selState := false.B
        }.elsewhen(gr2l_port_sel_Info.forDimensionality(0) === 0.U){
            gr2l_selState := true.B
        }.elsewhen(gr2l_sel_Loops_restart){
            gr2l_selState := true.B
        }
    }else{
        gr2l_selState := true.B
    }


    io.gr2l_done := (gr2l_writeState.asUInt.andR) & (gr2l_readState.asUInt.andR || gr2l_selState) & io.gr2l_en

    // Post process
    def postprocess(): Unit = {
        addProp("max_dim", max_dim)
        addProp("mem_height", mem_height)
        addProp("height_addr_width", height_addr_width)
        addProp("fetch_addr_width", fetch_addr_width)
        addProp("config_type_width", log2Ceil(config_type))
        addProp("rd_wr_addr_width", mem_rd_wr_addr_width)
        addProp("port_sel_addr_width", port_sel_addr_width)
        addProp("config_width", config_width)
        addProp("mask_bits", mask_bits)
        addProp("cyc_int_bit", p(CoreKey).cycInt)
        addProp("cyc_decimal_bit", p(CoreKey).cycDecimal)
    }
    
}


object GenUnifiedBuffer extends App{

    implicit val p: Parameters = new DefaultConfig

    val node = mutable.Map[String, Any]()
    val id: Int = 5
    val num_node: Int = 300
    val num_ports: Int = 8

    node("id") = id
    node("num_node") = num_node
    node("num_ports") = num_ports

  (new chisel3.stage.ChiselStage).emitVerilog(new UnifiedBuffer(node))
}