package unittest.comp

import chisel3._
import chisel3.iotesters.PeekPokeTester
import rsat.top._
import rsat.util.config._
import rsat.comp.module._
import rsat.top.util.FullInst._
import unittest.util._
import scala.math._

class ALUTester(c: ALU, data_width: Int = 64, instructions : List[String] = List("Add64", "Mul32")) extends PeekPokeTester(c) {

  val instructions_pass = List("Pass") ++ instructions
  val num_operand = (instructions_pass).map(insts_prop(_).numOperands) max
  val num_opcode = instructions_pass.distinct.length
  val max_latency = instructions_pass.map(insts_prop(_).latency) max

  poke( c.io.en, false.B)
  poke( c.io.aluOperand(0).valid, false.B )
  poke( c.io.aluOperand(1).valid, false.B )
  poke( c.io.aluResult.ready, true.B )
  poke( c.io.aluResult.ready, true.B )
  step(5)
  poke( c.io.en, true.B)
  step(5)
  poke( c.io.aluOperand(0).valid, true.B)
  poke( c.io.aluOperand(0).bits, 0x1f8923.U)
  poke( c.io.aluOperand(1).valid, true.B)
  poke( c.io.aluOperand(1).bits, 0x24.U)
  poke( c.io.opcode, 0x1.U)
  step(1)
  poke( c.io.aluOperand(0).valid, false.B)
  poke( c.io.aluOperand(1).valid, false.B)  
  step(5)

}

class AluTestAdd64 extends GenericTest( "ALU", (p:Parameters) => new ALU(64, List("Add64", "Mul32")), (c:ALU) => new ALUTester(c, 64, List("Add64", "Mul32")))