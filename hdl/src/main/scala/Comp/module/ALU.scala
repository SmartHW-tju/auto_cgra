package rsat.comp.module

import chisel3._
import chisel3.util._
import rsat.top.util.FullInst._


// This is an ALU with all possible operations
class ALU(data_width : Int,
          instructions : List[String]) extends Module{

  private val inst_list = instructions
  // private val inst_list = instructions
  private val max_num_operand = (inst_list).map(insts_prop(_).numOperands) max
  private val num_instruction = inst_list.distinct.length
  val max_inst_latency = inst_list.map(insts_prop(_).latency) max
  val inst2latency : Seq[(UInt, UInt)] =
    {for(inst <- inst_list)yield{
      (inst_list.indexOf(inst).U,insts_prop(inst).latency.U)
    }}

  val inst2operands : Seq[(UInt, Int)] =
    {for(inst <- inst_list)yield{
      (inst_list.indexOf(inst).U,insts_prop(inst).numOperands)
    }}

  // Create Hardware
  val io = IO(
    new Bundle{
      // Enable
      val en = Input(Bool())
      // Opcode
      val opcode = Input(UInt({log2Ceil(num_instruction) max 1}.W))
      // Operand
      val aluOperand = Flipped(Vec(max_num_operand, DecoupledIO(UInt(data_width.W))))
      // Result
      val aluResult = DecoupledIO(UInt(data_width.W))
    }
  )

  // Extract Control Signal
  // Input
  val operands = RegInit(VecInit(Seq.fill(max_num_operand)(0.U(data_width.W))))
  // val operands = io.aluOperand.map(_.bits)

  val opcode2valid = inst2operands.map(op2num => {
    val op = op2num._1
    val num_operand = op2num._2
    val valids : IndexedSeq[Bool] =
      for (valid_op_idx <- 0 until num_operand) yield {
        io.aluOperand(valid_op_idx).valid
      }
    // printf(p"op ${op},  num_operand : ${num_operand}, valids: ${valids}\n")
    op -> valids.reduce(_ && _)
  })
  // printf(p"---------------------------------------------\n")
  // for(idx <- 0 until num_instruction){
  //   printf(p"io.opcode ${io.opcode},  opcode : ${(opcode2valid(idx)._1)}, valids: ${(opcode2valid(idx)._2)}\n")
  // }

  private val opcode : UInt = RegEnable(io.opcode, 0.U, io.en)

  // val operands_valid : Bool = VecInit(io.aluOperand.map(_.valid)).asUInt().andR()
  val operands_valid : Bool = MuxLookup(opcode, false.B, opcode2valid)

  val result_ready : Bool = io.aluResult.ready && io.en

  // Output
  val operands_ready_for_next = WireInit(false.B)
  val result_valid : Bool = WireInit(false.B)
  val alu_result = WireInit(0.U(data_width.W))

  val opcodeLatch: UInt = RegInit(0.U)


  // Connect the Valid/Ready Signal
  for (ready <- io.aluOperand.map(_.ready)){
    ready := operands_ready_for_next && io.en
  }
  io.aluResult.valid := result_valid

  val computed = WireInit(false.B)

  // Latency Logic
  val latency_countdown = RegInit(max_inst_latency.U)
  result_valid := computed
  // operands_ready_for_next := latency_countdown === 0.U

  val cumputing = WireInit(false.B)
  
// -----------------------------FSM--------------------------
  when((latency_countdown =/= 0.U) && result_ready){
    latency_countdown := latency_countdown - 1.U
  }

  val idle :: compute :: done :: Nil = Enum(3)
  val stateReg = RegInit(idle)
  switch(stateReg){
    is(idle){
      // operands_ready_for_next := true.B
      when(operands_valid && io.en){
        opcodeLatch := io.opcode
        operands_ready_for_next := true.B
        cumputing := true.B
        stateReg := compute
      }
    }
    is(compute){
      when(latency_countdown === 0.U){
        stateReg := done
      }
    }
    is(done){
      computed := true.B
      when(result_ready){
        stateReg := idle
      }
    }
  }

  when(cumputing){
    latency_countdown := MuxLookup(opcodeLatch,max_inst_latency.U,inst2latency)
    for(opdIdx <- 0 until max_num_operand){
      operands(opdIdx) := io.aluOperand(opdIdx).bits
    }
  }.otherwise{
    latency_countdown := 0.U
  }
  
  for(inst <- inst_list){
    if(inst_operation.isDefinedAt(inst)){
      val inst_func = inst_operation(inst)
      when(opcodeLatch === inst_list.indexOf(inst).U){
        alu_result := inst_func(operands)
      }
    }
  }
  // Connect Arithmetic Result
  io.aluResult.bits := alu_result

  // for(insn <- inst_list){
  //   println(s"\n\n${insn} -> ${inst_list.indexOf(insn)}\n\n")
  // }
  

  // // When Upstream and Downstream are both ready for next result
  // when(operands_valid && result_ready){
  //   latency_countdown := latency_countdown - 1.U
  //   for(inst <- inst_list){
  //     if(inst_operation.isDefinedAt(inst)){
  //       val inst_func = inst_operation(inst)
  //       when(io.opcode === inst_list.indexOf(inst).U){
  //         alu_result := inst_func(operands)
  //       }
  //     }
  //   }
  // }.otherwise{
  //   latency_countdown := MuxLookup(io.opcode,max_inst_latency.U,inst2latency)
  // }
}

object GenComplexAlu extends App{
  (new chisel3.stage.ChiselStage).emitVerilog(new ALU(64,List("Add","Mul")))
}
