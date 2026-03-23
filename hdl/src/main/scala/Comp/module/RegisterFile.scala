package rsat.comp.module

import chisel3.SyncReadMem.WriteFirst
import chisel3._
import chisel3.util._
import rsat.util.RegUtil.RegNextN

/** Register File
 * 
 * @param regIdxBits  register idx data width
 * @param numReg      number of registers, >= 1
 * @param regBits     register data width
 */
class RegisterFile(
    numReg: Int,
    regIdxBits: Int,
    regBits: Int,
    readLatency: Int,
    numRegRead: Int) extends Module{

  require(numReg > 0, s"Number of register should not be less than 1, but $numReg")

  // Create state to reset the whole resgister file
  val resetting:   Bool = RegInit(false.B)
  val resetRegIdx: Counter = Counter(numReg)

  val io = IO(
    new Bundle{
        // Read the register file, inward direction, valid is read enable
        val regReadsValid = Input(Vec(numRegRead, Bool()))
        val regReadsIdx = Input(Vec(numRegRead, UInt(regIdxBits.W)))
        val regReadsData = Vec(numRegRead, ValidIO(UInt(regBits.W)))

        // Write to the register file, inward direction, valid is write enable, bits is register number
        val regWritesValid = Input(Bool())
        val regWritesIdx = Input(UInt(regIdxBits.W))
        val regWritesData = Input(UInt(regBits.W))

        val resetRF = Input(Bool())
    }    
  )

  val rf: MemBase[UInt] = SyncReadMem(numReg, UInt(regBits.W), WriteFirst)

  // read
  for(opIdx <- 0 until numRegRead){
    io.regReadsData(opIdx).valid := RegNextN(io.regReadsValid(opIdx), readLatency, List(io.regReadsValid(opIdx))).last
    // io.regReadsData(opIdx).valid := RegNext(io.regReadsValid(opIdx))
    io.regReadsData(opIdx).bits := rf.read(io.regReadsIdx(opIdx))
   }

  // Write
  when(io.regWritesValid | resetting) {
    rf.write(Mux(resetting, resetRegIdx.value, io.regWritesIdx), Mux(resetting, 0.U, io.regWritesData))
  }

  // Reset FSM
  when(io.resetRF) {
    resetting := true.B
  } // Kick start the FSM

  when(resetting) {
    when(resetRegIdx.inc()) {
      resetting := false.B
    }
  } // Turn off reset register

}

object GenRF extends App{

  // Config switch
  val numReg: Int = 4
  val regIdxBits: Int = log2Ceil(numReg)
  val regBits: Int = 64
  val numRegRead: Int = 2
  val readLatency: Int = 3
  
  (new chisel3.stage.ChiselStage).emitVerilog(new RegisterFile(numReg,regIdxBits,regBits, readLatency, numReg))
}
