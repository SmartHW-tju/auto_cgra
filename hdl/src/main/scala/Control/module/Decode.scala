package rsat.ctrl.decode

import chisel3._
import chisel3.util._

import rsat.ctrl.ISA._
import rsat.ctrl.ISAConstants._

/** MemDecode.
 *
 * Decode memory instructions with a Bundle. This is similar to an union,
 * therefore order matters when declaring fields. These are the instructions
 * decoded with this bundle:
 *   - LUOP
 *   - LWGT
 *   - LINP
 *   - LACC
 *   - SOUT
 */
class MemDecode extends Bundle {
  val xpad_1 = UInt(M_PAD_BITS.W)
  val xpad_0 = UInt(M_PAD_BITS.W)
  val ypad_1 = UInt(M_PAD_BITS.W)
  val ypad_0 = UInt(M_PAD_BITS.W)
  val xstride = UInt(M_STRIDE_BITS.W)
  val xsize = UInt(M_SIZE_BITS.W)
  val ysize = UInt(M_SIZE_BITS.W)
  val empty_0 = UInt(4.W) // derive this
  val is_init = Bool()
  val dram_offset = UInt(M_DRAM_OFFSET_BITS.W)
  val sram_offset = UInt(M_SRAM_OFFSET_BITS.W)
  val id = UInt(M_ID_BITS.W)
  val push_next = Bool()
  val push_prev = Bool()
  val pop_next = Bool()
  val pop_prev = Bool()
  val op = UInt(OP_BITS.W)
}

class CMPDecode extends Bundle {
  val empty_1 = UInt(29.W) // derive this
  val cfg_size = UInt(M_SIZE_BITS.W)
  val cfg_sram_offset = UInt(M_SRAM_OFFSET_BITS.W)
  val loadOut2 = UInt(1.W)
  val loadOut1 = UInt(1.W)
  val loadInp4 = UInt(1.W)
  val loadInp3 = UInt(1.W)
  val loadInp2 = UInt(1.W)
  val loadInp1 = UInt(1.W)
  val sinkMem = UInt(3.W)
  val empty_0 = UInt(15.W) // derive this
  val aff_size = UInt(M_SIZE_BITS.W)
  val aff_sram_offset = UInt(M_SRAM_OFFSET_BITS.W)
  val id = UInt(M_ID_BITS.W)
  val push_next = Bool()
  val push_prev = Bool()
  val pop_next = Bool()
  val pop_prev = Bool()
  val op = UInt(OP_BITS.W)
}

/** FetchInstructionDecode.
 *
 * Partial decoding for dispatching instructions to Load, Compute, and Store.
 */
class FetchDecode extends Module {
  val io = IO(new Bundle {
    val inst = Input(UInt(INST_BITS.W))
    val isLoad = Output(Bool())
    val isCompute = Output(Bool())
    val isStore = Output(Bool())
  })
  val csignals =
    ListLookup(
      io.inst,
      List(N, OP_X),
      Array(
        LINP1 -> List(Y, OP_L),
        LINP2 -> List(Y, OP_L),
        LINP3 -> List(Y, OP_L),
        LINP4 -> List(Y, OP_L),
        LOUT1 -> List(Y, OP_L),
        LOUT2 -> List(Y, OP_L),
        LAFF  -> List(Y, OP_L),
        LCFG  -> List(Y, OP_L),
        COMP  -> List(Y, OP_C),
        SOUT1 -> List(Y, OP_S),
        SOUT2 -> List(Y, OP_S),
        FNSH  -> List(Y, OP_C),
      )
    )

  val (cs_val_inst: Bool) :: cs_op_type :: Nil = csignals

  io.isLoad := cs_val_inst & cs_op_type === OP_L
  io.isCompute := cs_val_inst & cs_op_type === OP_C
  io.isStore := cs_val_inst & cs_op_type === OP_S
}

/** LoadDecode.
 *
 * Decode dependencies, type and sync for Load module.
 */
class LoadDecode extends Module {
  val io = IO(new Bundle {
    val inst = Input(UInt(INST_BITS.W))
    val push_next = Output(Bool())
    val pop_next = Output(Bool())
    val isLoadInp1 = Output(Bool())
    val isLoadInp2 = Output(Bool())
    val isLoadInp3 = Output(Bool())
    val isLoadInp4 = Output(Bool())
    val isLoadAff = Output(Bool())
    val isLoadCfg = Output(Bool())
    val isSync = Output(Bool())
  })
  val dec = io.inst.asTypeOf(new MemDecode)
  io.push_next := dec.push_next
  io.pop_next := dec.pop_next
  io.isLoadInp1 := io.inst === LINP1 & dec.xsize =/= 0.U
  io.isLoadInp2 := io.inst === LINP2 & dec.xsize =/= 0.U
  io.isLoadInp3 := io.inst === LINP3 & dec.xsize =/= 0.U
  io.isLoadInp4 := io.inst === LINP4 & dec.xsize =/= 0.U
  io.isLoadAff := io.inst === LAFF & dec.xsize =/= 0.U
  io.isLoadCfg := io.inst === LCFG & dec.xsize =/= 0.U
  io.isSync := (io.inst === LINP1 | io.inst === LINP2 | io.inst === LINP3 | io.inst === LINP4 | io.inst === LCFG | io.inst === LAFF) & dec.xsize === 0.U
}

/** ComputeDecode.
 *
 * Decode dependencies, type and sync for Compute module.
 */
class ComputeDecode extends Module {
  val io = IO(new Bundle {
    val inst = Input(UInt(INST_BITS.W))
    val push_next = Output(Bool())
    val push_prev = Output(Bool())
    val pop_next = Output(Bool())
    val pop_prev = Output(Bool())
    val isLoadInp1 = Output(Bool())
    val isLoadInp2 = Output(Bool())
    val isLoadInp3 = Output(Bool())
    val isLoadInp4 = Output(Bool())
    val isLoadOut1 = Output(Bool())
    val isLoadOut2 = Output(Bool())
    val isOut1ToInp1 = Output(Bool())
    val isOut1ToOut1 = Output(Bool())
    val isOut2ToInp2 = Output(Bool())
    val isOut2ToOut2 = Output(Bool())
    val isLoadAff = Output(Bool())
    val isLoadCfg = Output(Bool())
    val isFinish = Output(Bool())
  })
  /**  sinkMem
    *  001 out1 -> inp1
    *  010 out1 -> inp2
    *  011 out1 -> dram
    *  100 out2 -> inp1
    *  101 out2 -> inp2
    *  110 out2 -> dram
    */ 
  val dec = io.inst.asTypeOf(new CMPDecode)
  io.push_next := dec.push_next
  io.push_prev := dec.push_prev
  io.pop_next := dec.pop_next
  io.pop_prev := dec.pop_prev
  io.isLoadInp1 := dec.loadInp1 === 1.U
  io.isLoadInp2 := dec.loadInp2 === 1.U
  io.isLoadInp3 := dec.loadInp3 === 1.U
  io.isLoadInp4 := dec.loadInp4 === 1.U
  io.isLoadOut1 := dec.loadOut1 === 1.U
  io.isLoadOut2 := dec.loadOut2 === 1.U
  io.isOut1ToInp1 := dec.sinkMem === 1.U(3.W) // out1 data store to Inp1 memory
  io.isOut2ToInp2 := dec.sinkMem === 2.U(3.W) // out1 data store to Out1 memory
  io.isOut1ToOut1 := dec.sinkMem === 3.U(3.W) 
  io.isOut2ToOut2 := dec.sinkMem === 4.U(3.W)
  io.isLoadAff := dec.aff_size =/= 0.U
  io.isLoadCfg := dec.cfg_size =/= 0.U
  io.isFinish := io.inst === FNSH
}

/** StoreDecode.
 *
 * Decode dependencies, type and sync for Store module.
 */
class StoreDecode extends Module {
  val io = IO(new Bundle {
    val inst = Input(UInt(INST_BITS.W))
    val push_prev = Output(Bool())
    val pop_prev = Output(Bool())
    val isStoreOut1 = Output(Bool())
    val isStoreOut2 = Output(Bool())
    val isSync = Output(Bool())
  })
  val dec = io.inst.asTypeOf(new MemDecode)
  io.push_prev := dec.push_prev
  io.pop_prev := dec.pop_prev
  io.isStoreOut1 := io.inst === SOUT1 & (dec.xsize =/= 0.U | dec.is_init)
  io.isStoreOut2 := io.inst === SOUT2 & (dec.xsize =/= 0.U | dec.is_init)
  io.isSync := (io.inst === SOUT1 | io.inst === SOUT2) & dec.xsize === 0.U
}
