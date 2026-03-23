package rsat.ctrl

import chisel3._
import chisel3.util._
import scala.collection.mutable.HashMap

/** ISAConstants.
 *
 * These constants are used for decoding (parsing) fields on instructions.
 */
object ISAConstants {
  val INST_BITS = 128

  val OP_BITS = 3

  val M_DEP_BITS = 4
  val M_ID_BITS = 4
  val M_SRAM_OFFSET_BITS = 16
  val M_DRAM_OFFSET_BITS = 32
  val M_SIZE_BITS = 16
  val M_STRIDE_BITS = 16
  val M_PAD_BITS = 4

  val C_ITER_BITS = 14
  val C_AIDX_BITS = 11
  val C_IIDX_BITS = 11
  val C_WIDX_BITS = 10

  val Y = true.B
  val N = false.B

  // opcode
  val OP_L = 1.asUInt(OP_BITS.W)    // load
  val OP_S = 2.asUInt(OP_BITS.W)    // store
  val OP_C = 3.asUInt(OP_BITS.W)    // compute
  val OP_F = 4.asUInt(OP_BITS.W)    // fetch
  val OP_X = 5.asUInt(OP_BITS.W)    // unknow

  // memory type
  val M_ID_INP1 = 0.asUInt(M_ID_BITS.W)    // input 1
  val M_ID_INP2 = 1.asUInt(M_ID_BITS.W)    // input 2 
  val M_ID_OUT1 = 2.asUInt(M_ID_BITS.W)    // output 1
  val M_ID_OUT2 = 3.asUInt(M_ID_BITS.W)    // output 2
  val M_ID_AFF = 4.asUInt(M_ID_BITS.W)    
  val M_ID_CFG = 5.asUInt(M_ID_BITS.W)    
  // val M_ID_INIT_OUT1 = 6.asUInt(M_ID_BITS.W)    // output 1
  // val M_ID_INIT_OUT2 = 3.asUInt(M_ID_BITS.W)    // output 2
  val M_ID_INP3 = 8.asUInt(M_ID_BITS.W)    // input 3
  val M_ID_INP4 = 9.asUInt(M_ID_BITS.W)    // input 4 
}

/** ISA.
 *
 * This is the RSAT task ISA
 *
 */
object ISA {
  private val xLen = 128
  private val depBits = 4
  private val flagsBits = 4

  private val idBits: HashMap[String, Int] =
    HashMap(("task", 3), ("mem", 3))

  private val taskId: HashMap[String, String] =
    HashMap(("load", "001"),
      ("store", "010"),
      ("comp", "011"),
      ("finish", "100"))

  private val memId: HashMap[String, String] =
    HashMap(("inp1", "0000"), ("inp2", "0001"), ("out1", "0010"), ("out2", "0011"), ("aff", "0100"), ("cfg", "0101"),("inp3", "1000"), ("inp4", "1001"))


  private def dontCare(bits: Int): String = "?" * bits

  private def instPat(bin: String): BitPat = BitPat("b" + bin)

  private def load(id: String): BitPat = {
    val rem = xLen - idBits("mem") - depBits - idBits("task")
    val inst = dontCare(rem) + memId(id) + dontCare(depBits) + taskId("load")
    instPat(inst)
  }

  private def store(id: String): BitPat = {
    val rem = xLen - idBits("mem") - depBits - idBits("task")
    val inst = dontCare(rem) + memId(id) + dontCare(depBits) + taskId("store")
    instPat(inst)
  }

  private def comp: BitPat = {
    val rem = xLen - idBits("task")
    val inst = dontCare(rem) + taskId("comp")
    instPat(inst)
  }

  private def finish: BitPat = {
    val rem = xLen - idBits("task")
    val inst = dontCare(rem) + taskId("finish")
    instPat(inst)
  }


  def LINP1 = load("inp1")
  def LINP2 = load("inp2")
  def LINP3 = load("inp3")
  def LINP4 = load("inp4")
  def LOUT1 = load("out1")
  def LOUT2 = load("out2")
  def LAFF = load("aff")
  def LCFG = load("cfg")
  def COMP = comp
  def SOUT1 = store("out1")
  def SOUT2 = store("out2")
  def FNSH = finish
}
