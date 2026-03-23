package rsat.comp

import rsat.comp.bundle.VecDecoupledConfBundle
import rsat.comp.bundle.{NxtFuConfigInfoWrapper,FuStoredConfigInfoWrapper}
import rsat.comp.module.{RegisterFile,DuplicatorN,Delay,ALU,SubnetShifter}

import rsat.top.util.FullInst._
import rsat.top.dsl.IRPrintable
import rsat.top.util.FixedConfig._
import rsat.util._
import rsat.util.config._
import rsat.top.config.DefaultConfig
import rsat.ctrl.CoreKey
import rsat.top.util.FullInst._

import chisel3.util._
import chisel3._

import scala.collection.mutable

// Processing Element Implementation
/*
  * 
  * Inputs -> MUXs -> FIFOs -> ALU -> SubnetShifter -> Outputs
  *        ^             |      ^     ^    v
  *        |              -----ctrl----    |
  *        ----------Register File -------
  *
  * --X-->: means any to any connection
  * -->   : means one to one connection
  * 
*/
class ProcessingElement(prop:mutable.Map[String,Any])(implicit val p: Parameters) extends Module with IRPrintable{

  // Assign initial properties
  apply(prop)
  val mp = p(CompKey).peParams

  // Derived Parameters
  private val id = getValue(getPropByKey("id")).asInstanceOf[Int]
  private val num_node = getPropByKey("num_node").asInstanceOf[Int]
  private val num_input:Int = getPropByKey("num_input").asInstanceOf[Int]
  private val num_output:Int = getPropByKey("num_output").asInstanceOf[Int]  
  private val instructions : List[String] = {
    if(getPropByKey("instruction") != None){
      val instList = getPropByKey("instruction").asInstanceOf[List[String]] 
      if(instList.head != "Pass") "Pass" +: instList else instList
    }else if(getPropByKey("instructions") != None){
      val instList = getPropByKey("instructions").asInstanceOf[List[String]]
      if(instList.head != "Pass") "Pass" +: instList else instList
    }else{
      require(false, "insstructions not defined")
      List("Pass")
    }
  }
  private val config_width = p(CompKey).configBits 
  
  private val data_width:Int = p(CompKey).data_width
  private val granularity = p(CompKey).granularity
  private val flow_control = p(CompKey).flow_control
  private val max_delay = mp.max_delay
  private val max_util = mp.max_util
  private val register_file_size = mp.reg_file_size  
  private val readLatency = mp.RFReadLatency
  require(max_util > 0, "FU must have utility greater than zero")
  private val decomposer:Int = data_width / granularity

  this.suggestName(s"ProcessingElement_id${id}")

  // Internal Defined Parameter
  private val num_opcode : Int = instructions.distinct.length + 1  // defualt opcode = 0 is Pass
  private val num_operand : Int = instructions.map(insts_prop(_).numOperands) max
  private val num_config_bit : Int = log2Ceil(max_util) // + 1 means at
  // least one type is needed for non-config mode (dataflow mode)

  // ------ Create Hardware ------

  // Initialize the I/O port
  val io = IO(new VecDecoupledConfBundle(num_input, num_output, data_width, config_width))
  
  // --- Internal Logic (Wire and Register) ---
  // Enable
  private val enable = RegNext(io.en)

  val conf_init :: dataflow :: last :: Nil = Enum(3)
  val config_pointer_stateReg = RegInit(conf_init)

  // Decode the next configuration information
  val nxt_config_info_bits : UInt = io.config.bits
  val nxt_config_info_valid : Bool= io.config.valid

  val nxt_config_info = NxtFuConfigInfoWrapper(
    id, num_node,
    num_input + register_file_size,
    num_output + register_file_size,
    decomposer,flow_control,
    max_util, max_delay, config_width,
    instructions,
    RegNext(nxt_config_info_bits).suggestName("nxt_config_info_bits"),
    RegNext(nxt_config_info_valid).suggestName("nxt_config_info_valid"))

  // Bitstream Register for Holding the configuration
  val config_file = RegInit(VecInit(Seq.fill(max_util)(0.U(nxt_config_info.num_conf_reg_bit.W))))
  val reconfig_mode : Bool =  enable && nxt_config_info.config_enable
  val reconfig_this : Bool = reconfig_mode && nxt_config_info.config_this
  val dataflow_mode : Bool = enable && !reconfig_mode

  // Register to keep track of the current selected instruction
  // private val curr_config_util : UInt = RegEnable(nxt_config_info.curr_num_util, 0.U, reconfig_this).suggestName("curr_config_util")
  val curr_config_util : UInt = RegInit(0.U(log2Ceil(max_util).W))
  when(reconfig_this){
    curr_config_util:= nxt_config_info.curr_num_util
  }
  // configure file pointer the mode of execution
  // config_pointer.static_mode = 00 -> sequential execution
  // config_pointer.static_mode = 10 -> jump execution
  val config_pointer : UInt = if(max_util > 1) {
        RegInit(0.U(num_config_bit.W))
    }else{
        0.U(1.W)
    }

  // select and parse the current config
  val curr_config = FuStoredConfigInfoWrapper(
    num_input + register_file_size,
    num_output + register_file_size,
    decomposer, max_util,
    flow_control, max_delay,
    instructions,
    config_file(config_pointer))

  // Create Result Register and shift it
  val shifted_result: UInt = WireInit(0.U(data_width.W)).suggestName("shifted_result")
  val result_valid : Bool = WireInit(Bool(), false.B).suggestName("result_valid")
  val result_ready : Bool = WireInit(Bool(), true.B).suggestName("result_ready")

  // Create Operands Register (and its control protocol)
  // val aluResults : DecoupledIO[UInt] = Wire(DecoupledIO(UInt(data_width.W)))
  val aluOperands : Vec[UInt] = WireInit(VecInit(Seq.fill(num_operand)(0.U(data_width.W))))

  // Results selection for output ports
  // val resOutSel : UInt = curr_config.output_select
  private val num_output_bit : Int = log2Ceil(num_output + register_file_size + 1)
  val resOutSel : UInt = WireInit(0.U(num_output_bit.W))

  val operandsSel : Seq[UInt] = curr_config.operand_select

  // ---------- Module create and connection ----------
  
  // register file
  val register_file = if(register_file_size>0){
    Module(new RegisterFile(register_file_size, num_config_bit, data_width, readLatency, num_operand))
  }else{
    Module(new RegisterFile(1, num_config_bit, data_width, readLatency, num_operand))
  }
  // register_file.io.resetRF := RegNextN(!enable, register_file_size+2).last
  register_file.io.resetRF := !enable

  // Input Duplicator and Mux
  // Duplicate the Incoming data
  // (for broadcast to downstream and Mux back to ready)
  private val sources_dup = for(input_idx <- 0 until num_input)yield{
    val dup = Module(new DuplicatorN(num_operand, data_width)).io
    dup.en := dataflow_mode
    dup.input_port.bits := io.input_ports(input_idx).bits
    dup.input_port.valid := (io.input_ports(input_idx).valid)
    // if not flow control, then always ready
    io.input_ports(input_idx).ready :=
      (if(flow_control) RegNext(dup.input_port.ready) else true.B)
    dup
  }

  // delay buffer
  private val delayFifo = for(op_idx <- 0 until num_operand) yield {
    // such delay is an explicit delay
    val fifo = Module(new Delay(data_width, max_delay, flow_control, mp.MemIsFPGA)).io
    fifo.en := dataflow_mode
    fifo.delay := (if(!flow_control){
      curr_config.delay_select(op_idx)
    }else{
      DontCare
    })
    fifo
  }

  // ALU
  private val funcUnit = Module(new ALU(data_width, instructions))
  funcUnit.io.en := dataflow_mode
  funcUnit.io.opcode := curr_config.opcode
  funcUnit.io.aluResult.ready := result_ready
  result_valid := funcUnit.io.aluResult.valid

  val instLatencyInfo = funcUnit.inst2latency
  val instMaxLatency = funcUnit.max_inst_latency

  // Subnet Shifter
  private val subnet_shifter = Module(new SubnetShifter(decomposer, granularity))
  subnet_shifter.io.en := dataflow_mode
  subnet_shifter.io.input_data := funcUnit.io.aluResult.bits
  subnet_shifter.io.offset := curr_config.offset_select
  // Shifted Result
  shifted_result := subnet_shifter.io.output_data

  // output buffer
  // Add buffer for output
  private val outBuffers = for(_ <- 0 until num_output) yield {
    val buff = Module(new Delay(data_width, max_delay, flow_control, p(CompKey).isFPGA)).io
    buff.en := dataflow_mode
    if(flow_control){
      buff.delay := DontCare
    }else{
      buff.delay := 0.U
    }
    buff
  }

  val resSelReg = Module(new RegNextN(num_output_bit, instMaxLatency+2, instMaxLatency+2))
  val instLatency = RegInit(0.U((instMaxLatency+2).W))
  instLatency := MuxLookup(curr_config.opcode, 0.U, instLatencyInfo)
  resSelReg.io.latency := instLatency + 5.U((instMaxLatency+2).W)
  resSelReg.io.input := curr_config.output_select
  resOutSel := resSelReg.io.out

  // ALU fired based on opcode
  val aluFired : Bool = {
      val opcode2fired: Seq[(UInt, Bool)] = {
        for(inst <- instructions)yield{
          val firedSignals : Seq[UInt] = {
            for(operIdx <- 0 until insts_prop(inst).numOperands) yield{
              delayFifo(operIdx).out.valid && funcUnit.io.aluOperand(operIdx).ready
            }
          }
          instructions.indexOf(inst).U -> VecInit(firedSignals).asUInt.andR()
        } 
      }.toSeq
      MuxLookup(curr_config.opcode, false.B, opcode2fired)
    }
  
  val aluResultFired: Bool = funcUnit.io.aluResult.ready && funcUnit.io.aluResult.valid

  // Connect Dup --> Mux --> Delay Pipe
  // Connect Bits and Valid
  for(operIdx <- 0 until num_operand){
    val op_select = operandsSel(operIdx)
    // Generate Bits Lookup
    val operandBitsLUT = (0 to (num_input+register_file_size)).map(selIdx => {
      val bits =
        if(selIdx == 0){
          0.U(data_width.W)
        }else if(selIdx > 0 && selIdx < 1 + num_input){
          sources_dup(selIdx - 1).output_ports(operIdx).bits
        } else {
          register_file.io.regReadsData(operIdx).bits
        }
      selIdx.U -> bits
    })

    // Generate Valid Lookup
    val operandValidLookup = (0 to (num_input+register_file_size)).map(selIdx => {
      val valid = 
        if (selIdx == 0) {
          false.B
        } else if (selIdx > 0 && selIdx < 1 + num_input) {
          sources_dup(selIdx - 1).output_ports(operIdx).fire()
        } else {
          register_file.io.regReadsData(operIdx).valid
        }
      selIdx.U -> (valid && dataflow_mode)
    })

    val fifo = delayFifo(operIdx) 
    fifo.in.bits := MuxLookup(op_select, 0.U, operandBitsLUT)
    fifo.in.valid := MuxLookup(op_select, false.B, operandValidLookup)
    // Route Ready
    for (selIdx <- 0 until num_input){
      sources_dup(selIdx).output_ports(operIdx).ready := Mux((op_select === (selIdx+1).U), fifo.in.ready, false.B)
    }
  }

  // Connect Delay output to ALU
  for(operIdx <- 0 until num_operand){
    funcUnit.io.aluOperand(operIdx).bits := delayFifo(operIdx).out.bits
    funcUnit.io.aluOperand(operIdx).valid := delayFifo(operIdx).out.valid
    delayFifo(operIdx).out.ready := funcUnit.io.aluOperand(operIdx).ready // && (sFifoState===sFifoReadOnce)
  }


  val opcode2numOpds:Seq[(UInt, UInt)] = {for(inst <- instructions)yield{
      (instructions.indexOf(inst).U, (insts_prop(inst).numOperands).U)
    }}
  val numOpds = MuxLookup(curr_config.opcode, 0.U, opcode2numOpds)

  val operAllFromReg: Seq[Bool] = {
    for(operIdx <- 0 until num_operand)yield{
      val sel: UInt = operandsSel(operIdx)
      val isNotFromReg = (sel < (1+num_input).U)
      (!isNotFromReg & ((operIdx+1).U <= numOpds)) || ((operIdx+1).U > numOpds)
    }
  }
  val operFromRegAndExtra: Seq[Bool] = {
    for(operIdx <- 0 until num_operand)yield{
      val sel: UInt = operandsSel(operIdx)
      val isFromReg = Mux(sel===0.U, false.B, (sel >= (1+num_input).U))
      isFromReg
    }
  }

  val operandAllFromReg = VecInit(operAllFromReg).asUInt().andR()
  val operandFromRegAndExtra = (VecInit(operFromRegAndExtra).asUInt().orR())

  // Connect [[operandsSel]] to [[regReadsValid]] and [[regReadsIdx]]
  val otherAluOperInValids: Seq[Bool] = {
    for(operIdx <- 0 until num_operand)yield{
      val sel: UInt = operandsSel(operIdx)
      Mux(sel < (1 + num_input).U, delayFifo(operIdx).in.valid && delayFifo(operIdx).in.ready, false.B)
    }
  }

  val otherAluOperOutValids: Seq[Bool] = {
    for(operIdx <- 0 until num_operand)yield{
      val sel: UInt = operandsSel(operIdx)
      Mux(sel < (1 + num_input).U, delayFifo(operIdx).out.valid, false.B)
    }
  }

  val sOtherRegIdle :: sOtherRegReadOnce :: sOtherRegWait :: Nil = Enum(3)
  val sOtherRegState = RegInit(sOtherRegIdle)

  val otherAluOperInValids_bit = VecInit(otherAluOperInValids).asUInt().orR()
  val otherAluOperOutValids_bit = VecInit(otherAluOperOutValids).asUInt().orR()


  switch(sOtherRegState){
    is(sOtherRegIdle){
      when(operandFromRegAndExtra){
        when(otherAluOperInValids_bit || otherAluOperOutValids_bit){
            sOtherRegState := sOtherRegReadOnce
        }        
      }
    }
    is(sOtherRegReadOnce){
        sOtherRegState := sOtherRegWait
    }
    is(sOtherRegWait){
      when(dataflow_mode & aluFired){
          sOtherRegState := sOtherRegIdle
      }
    }
  }
  // all operands are from register

  // val opcode2numOpds:Seq[(UInt, UInt)] = {for(inst <- instructions)yield{
  //     (instructions.indexOf(inst).U, (insts_prop(inst).numOperands).U)
  //   }}
  // val numOpds = MuxLookup(curr_config.opcode, 0.U, opcode2numOpds)
  // val operFromReg: Seq[Bool] = {
  //   for(operIdx <- 0 until num_operand)yield{
  //     val sel: UInt = operandsSel(operIdx)
  //     val isNotFromReg = (sel < (1+num_input).U)
  //     (!isNotFromReg & ((operIdx+1).U <= numOpds)) || ((operIdx+1).U > numOpds)
  //   }
  // }
  // val operandFromReg = VecInit(operFromReg).asUInt().andR()  
  // val allFromReg = (0 until num_operand).foldLeft(true.B)((p, index) =>
  // p & (((operandsSel(index)<(1+num_input).U) && ((index+1).U <= numOpds))||(((index+1).U > numOpds))))


  val sRegIdle :: sRegReadOnce :: sRegWait :: Nil = Enum(3)
  val sRegState = RegInit(sRegIdle)
  switch(sRegState){
    is(sRegIdle){
      when(operandAllFromReg){
          sRegState := sRegReadOnce
        }
    }
    is(sRegReadOnce){
        sRegState := sRegWait
    }
    is(sRegWait){
      when(dataflow_mode & aluFired){
          sRegState := sRegIdle
        }
    }
  }

  for(operIdx <- 0 until num_operand){
    val sel: UInt = operandsSel(operIdx)
  // Since read from the register as small latency (up to 1), we read register file when other operands are valid
  // register_file.io.regReadsValid(operIdx) := Mux(operandFromReg, sRegState===sRegReadOnce, VecInit(otherAluOperInValids).asUInt().orR() && sel >= (1 + num_input).U)
  register_file.io.regReadsValid(operIdx) := Mux(operandAllFromReg, sRegState===sRegReadOnce, (sOtherRegState===sOtherRegReadOnce) && (sel >= (1 + num_input).U))

  register_file.io.regReadsIdx(operIdx) := Mux(sel >= (1 + num_input).U, (sel - (1 + num_input).U), 0.U)
  }


  // Connect [[subnetshifter]] to [[outBuffer]]  
  for (output_idx <- 0 until num_output){
    outBuffers(output_idx).out.ready := io.output_ports(output_idx).ready
  }

  // ----------- FSM ----------
  // Write to config file
  when(reconfig_this){
    config_file(nxt_config_info.config_idx) := nxt_config_info.config_reg_info
  }

  when(dataflow_mode){
    // ----------- Output -------------
    // Output Ready -> Result Ready
    val is_broadcast = curr_config.output_broadcast === 1.U // Broadcast to all output
    val temp_result_ready : Bool = (for(out_idx <- 0 until num_output)yield{
      val is_this = resOutSel === (out_idx + 1).U
      val this_output_port_used : Bool = is_broadcast || is_this
      // Result bits -> Output bits
      outBuffers(out_idx).in.bits := RegNext(Mux(this_output_port_used, shifted_result, 0.U))
      // Result valid -> Output valid
      outBuffers(out_idx).in.valid := RegNext(Mux(this_output_port_used, result_valid, false.B))
      Mux(this_output_port_used, outBuffers(out_idx).in.ready, false.B)

    }).reduce(_||_).suggestName("temp_result_ready")
    result_ready := Mux(resOutSel >= num_output.U, true.B, temp_result_ready)
  }.otherwise{
    for(out_idx <- 0 until num_output){
      outBuffers(out_idx).in.bits :=  0.U
      outBuffers(out_idx).in.valid := false.B
    }
  }

  for(out_idx <- 0 until num_output){
    when(dataflow_mode){
        io.output_ports(out_idx).bits := outBuffers(out_idx).out.bits
        io.output_ports(out_idx).valid := outBuffers(out_idx).out.valid
    }.elsewhen(reconfig_mode){
      // pass config info to downstream
        io.output_ports(out_idx).valid := RegNext(false.B)
        io.output_ports(out_idx).bits := RegNext(0.U)
    }.otherwise{
        io.output_ports(out_idx).valid := RegNext(false.B)
        io.output_ports(out_idx).bits := RegNext(0.U)
    }
  }


  when(dataflow_mode){
    // Write to Register
    if(register_file_size > 0){
      val is_write_reg : Bool = (resOutSel > num_output.U).suggestName("is_write_reg")
      val write_reg_idx : UInt = Mux(is_write_reg, (resOutSel - (num_output + 1).U), 0.U).suggestName("write_reg_idx")
      register_file.io.regWritesValid := result_valid && is_write_reg
      register_file.io.regWritesIdx := Mux(is_write_reg, write_reg_idx, 0.U)
      register_file.io.regWritesData := Mux(is_write_reg, shifted_result, 0.U)
    }
  }.otherwise{
      register_file.io.regWritesValid := false.B
      register_file.io.regWritesIdx :=  0.U
      register_file.io.regWritesData := 0.U
  }

  //TODO: Static instruction execution times can be set
  when(dataflow_mode & aluFired){
    switch(curr_config.exe_mode) {
      is(0.U){
        config_pointer := Mux(config_pointer === curr_config_util, 0.U, config_pointer + 1.U)  
      }
      is(2.U){
        config_pointer := curr_config.jump_config
      }
    }
  }.elsewhen(reconfig_this){
    config_pointer := 0.U
  }

  //  ----- Debug -----
  // when(reconfig_this){
  //   print_config_file
  //   printf(curr_config.toPrintable)
  // }

  def print_config_file = {
    printf(" ---- config file ---- \n")
    for(idx <- 0 until max_util){
      printf(p"$idx : ${(config_file(idx))}\n")
    }
  }

  // Post process
  def postprocess(): Unit = {
    // val inst2latency : Seq[(Int, Int)] =
    // {for(inst <- instructions)yield{
    //   (instructions.indexOf(inst),insts_prop(inst).latency)
    // }}

    // val inst2operands : Seq[(Int, Int)] =
    // {for(inst <- instructions)yield{
    //   (instructions.indexOf(inst), insts_prop(inst).numOperands)
    // }}

    val new_insn = instructions//.+:("Pass")

    val inst2latency : Seq[Int] =
    {for(inst <- new_insn)yield{
      insts_prop(inst).latency
    }}

    val inst2operands : Seq[Int] =
    {for(inst <- new_insn)yield{
      insts_prop(inst).numOperands
    }}

    addProp("flow_control", flow_control)
    addProp("operations", new_insn)
    addProp("granularity", granularity)
    addProp("config_width", config_width)
    addProp("data_width", data_width)
    addProp("max_util", mp.max_util)
    addProp("register_file_size", mp.reg_file_size)
    addProp("instructions", instructions)
    addProp("register_read_latency", mp.RFReadLatency)
    addProp("operation_latency", inst2latency.toList)
    addProp("operation_operands", inst2operands.toList)
    // print(this)
  }
}

object GenPE extends App{
  implicit val p: Parameters = new DefaultConfig
  // Config switch
  val node = mutable.Map[String, Any]()
  val id : Int = 13
  val num_node : Int = 59
  val num_input : Int = 3
  val num_output : Int = 2

  node("id") = id
  node("num_node") = num_node
  node("num_input") = num_input
  node("num_output") = num_output
  node("instructions") = List("Add", "Mul")

  (new chisel3.stage.ChiselStage).emitVerilog(new ProcessingElement(node))
}