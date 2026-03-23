package unittest.top

import chisel3._
import chisel3.util._
import chiseltest._
import chisel3.iotesters.PeekPokeTester
import scala.math._
import scala.util.Random._
import rsat.top._
import rsat.util.config._
import rsat.mem.module._
import rsat.mem._
import rsat.comp._
import rsat.ctrl._
import unittest.util._
import unittest.util.CgraTestUtil._
import unittest.configGen
import rsat.top._
import rsat.IR.IRreader.readIR
import rsat.ctrl.ISAConstants._
import scala.collection.mutable.ArrayBuffer
import scala.collection.mutable.Map



class TestTopSingInpAddTree(c: DefualtCGRAFabric) extends PeekPokeTester(c) {

  implicit val p = c.p 

  // Run computation

  val vp = c.p(CoreKey).ctrlParams
  val mp = c.p(CoreKey).memParams

  val bitSize = 8 // data bitwidth, just for smaller numbers to print
  val cmdNb = vp.nCtrl + vp.nECnt + vp.nVals + (if (mp.addrBits == 32 ) vp.nPtrs else 2 * vp.nPtrs)
  val cmdSizeByte = vp.regBits / 8
  val memManager = new GeneralMemRead (tester = this, s"MemTrace.json")
  def fieldToData(field: BigInt, mask:Int, offset: Int) = {
    val data = (field & ((BigInt(1) << mask) - 1))
    require(data == field, s"-F- Invalid inst field data range field=${field} width=${mask}")
    data << offset
  }
  def constructInst (data: Seq[(Int, Int)]) = {
    data.foldLeft((BigInt(0), 0)) {case (acc, item) => {
                   val data = fieldToData(item._1, item._2, acc._2)
                   (data + acc._1, item._2 + acc._2)
                 }
               }
  }

  def memInst_test(xpad_1: Int,      
                   xpad_0: Int,      
                   ypad_1: Int,      
                   ypad_0: Int,      
                   xstride: Int,     
                   xsize: Int,       
                   ysize: Int,       
                   empty_0: Int,
                   is_init: Int,
                   dram_offset: Int, 
                   sram_offset: Int, 
                   id: String,          
                   push_next: Int,   
                   push_prev: Int,   
                   pop_next: Int,    
                   pop_prev: Int,    
                   op: String          
                   ) : BigInt = {
    
    val inst = List(
     (Integer.parseInt(op,2), OP_BITS),
     (pop_prev, 1),
     (pop_next, 1),
     (push_prev, 1),
     (push_next, 1),
     (Integer.parseInt(id,2), M_ID_BITS),
     (sram_offset, M_SRAM_OFFSET_BITS),
     (dram_offset, M_DRAM_OFFSET_BITS),
     (is_init, 1),
     (empty_0, 5),
     (ysize, M_SIZE_BITS),
     (xsize, M_SIZE_BITS),
     (xstride, M_STRIDE_BITS),
     (ypad_0, M_PAD_BITS),
     (ypad_1, M_PAD_BITS),
     (xpad_0, M_PAD_BITS),
     (xpad_1, M_PAD_BITS)
    )
    
    val data =  constructInst(inst)._1
    data
  }

  def compInst_test(empty_1: Int,          
               cfg_size: Int,      
               cfg_sram_offset: Int, 
               loadOut2: Int,     
               loadOut1: Int, 
               loadInp2: Int,     
               loadInp1: Int, 
               sinkMem: Int, 
               empty_0: Int,
               aff_size: Int, 
               aff_sram_offset: Int, 
               id: Int,          
               push_next: Int,   
               push_prev: Int,   
               pop_next: Int,    
               pop_prev: Int,    
               op: String          
               ) : BigInt = {
    
    val inst = List(
     (Integer.parseInt(op,2), OP_BITS),
     (pop_prev, 1),
     (pop_next, 1),
     (push_prev, 1),
     (push_next, 1),
     (id, M_ID_BITS),
     (aff_sram_offset, M_SRAM_OFFSET_BITS),
     (aff_size, M_SIZE_BITS),
     (empty_0, 16),
     (sinkMem, 3),
     (loadInp1, 1),
     (loadInp2, 1),
     (loadOut1, 1),
     (loadOut2, 1),
     (cfg_sram_offset, M_SRAM_OFFSET_BITS),
     (cfg_size, M_SIZE_BITS),
     (empty_1, 31)
    )
    val data =  constructInst(inst)._1
    data
  }


  var mem_inst = memInst_test(
                   xpad_1 = 0,
                   xpad_0 = 0,
                   ypad_1 = 0,
                   ypad_0 = 0,
                   xstride = 0,
                   xsize = 0,
                   ysize = 0,
                   empty_0 = 0,
                   is_init = 0,
                   dram_offset = 0, 
                   sram_offset = 0, // scratchpad idx
                   id = memManager.memId("inp1"), 
                   push_next = 0,
                   push_prev = 0,
                   pop_next = 0,
                   pop_prev = 1,
                   op = memManager.taskId("load") // load
                   )

  val mem_insn_str = mem_inst.Bi(128)
  val mem_insn_hex: String = "%032x".format(mem_inst)
  println(s"mem_inst hex:  $mem_insn_hex")
  println(s"mem_inst: \n $mem_insn_str")
// println(s"${instCnt}")

val comp_insn = compInst_test(empty_1 = 0,          
               cfg_size = 14,      
               cfg_sram_offset = 0, 
               loadOut2 = 0,     
               loadOut1 = 1, 
               loadInp2 = 0,     
               loadInp1 = 0, 
               sinkMem = 0, 
               empty_0 = 0,
               aff_size = 22, 
               aff_sram_offset = 0, 
               id = 0,          
               push_next = 0,   
               push_prev = 0,   
               pop_next = 1,    
               pop_prev = 0,    
               op = memManager.taskId("comp")            
               )
  val comp_insn_str = comp_insn.Bi(128)
  val cmp_insn_hex: String = "%032x".format(comp_insn)
  println(s"comp_inst hex:  $cmp_insn_hex")
  println(s"comp_inst: \n$comp_insn_str")
// println(s"${instCnt}")
}
class TopSingInpAddTreeMesh extends GenericTest( "Top", (p:Parameters) => new DefualtCGRAFabric(readIR("/home/mprl/fpga/wzz/auto_cgra/IR/rsat_config.json"))(p), (c:DefualtCGRAFabric) => new TestTopSingInpAddTree(c))