package rsat.ctrl

import scala.math.pow

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}
import rsat.ctrl.decode.FetchDecode
import rsat.ctrl.bundle.FetchInstBundle
import rsat.mem.module.SinglePortSyncReadRAM
import rsat.ctrl.ISAConstants._
import rsat.ctrl.bundle.me._
import rsat.ctrl.decode.MemDecode
import rsat.util.SyncQueue._
import rsat.mem.MemKey

/** Fetch.
 *
 * The fetch unit reads instructions (tasks) from memory (i.e. DRAM), using the
 * RSAT Memory Engine (RME), and push them into an instruction queue called
 * inst_q. Once the instruction queue is full, instructions are dispatched to
 * the Load, Compute and Store module queues based on the instruction opcode.
 * After draining the queue, the fetch unit checks if there are more instructions
 * via the ins_count register which is written by the host.
 *
 * Additionally, instructions are read into two chunks (see sReadLSB and sReadMSB)
 * because we are using a DRAM payload of 8-bytes or half of a RSAT instruction.
 * This should be configurable for larger payloads, i.e. 64-bytes, which can load
 * more than one instruction at the time. Finally, the instruction queue is
 * sized (entries_q), depending on the maximum burst allowed in the memory.
 */
class FetchInstWide(debug: Boolean = false)(implicit p: Parameters) extends Module{
  val vp = p(CoreKey).ctrlParams
  val mp = p(CoreKey).memParams
  val io = IO(new FetchInstBundle(mp, vp))

  val clSizeRatio = mp.dataBits/p(CoreKey).instBits
  val memAddrBits = log2Ceil(p(CoreKey).instMemDepth)

  val tensorsInClNb = clSizeRatio
  val tensorsInClNbWidth = log2Ceil(tensorsInClNb)

  val inst_q = Seq.fill(tensorsInClNb) {
    require((p(CoreKey).instMemDepth/tensorsInClNb) * tensorsInClNb == p(CoreKey).instMemDepth,
      "-F- Unexpected queue depth to instructions in cacheline ratio")
    Module(new SinglePortSyncReadRAM(p(CoreKey).instBits, p(CoreKey).instBits, p(CoreKey).instMemDepth/tensorsInClNb, false, p(CoreKey).accessParams.readIdxDelay, p(MemKey).isFPGA))
  }

  //sample start
  val s1_launch = RegNext(io.launch, init = false.B)
  val start = io.launch & ~s1_launch

  val xrem = Reg(chiselTypeOf(io.ins_count))
  // fit instruction into 64bit chunks
  val elemsInInstr = INST_BITS/128
  val xsize = io.ins_count << log2Ceil(elemsInInstr)
  // max size of transfer is limited by a buffer size
  val xmax = (((1 << mp.lenBits) << log2Ceil(clSizeRatio)).min(p(CoreKey).instMemDepth)).U
  val elemNb = Reg(xsize.cloneType)

  val sIdle :: sRead :: sDrain :: Nil = Enum(3)
  val state = RegInit(sIdle)
  val isBusy = state === sRead

  val dec_mem = io.inst.asTypeOf(new MemDecode)

  val rmeStart = start || (state === sRead && RegNext(state, init = sIdle) === sDrain)
  val dramOffset  = RegInit(UInt(mp.addrBits.W), init = 0.U)
  val rmeCmd = Module (new CFGGenRMECmdWideFetch(p(CoreKey).instBits, p(CoreKey).instMemDepth, debug))
  rmeCmd.io.start := rmeStart
  rmeCmd.io.isBusy := isBusy & ~rmeStart
  rmeCmd.io.ins_baddr := Mux(start, io.ins_baddr, io.ins_baddr + (dramOffset << log2Ceil(p(CoreKey).instBits / 8)))
  rmeCmd.io.rmeCmd <> io.rme_rd.cmd
  val readLen = rmeCmd.io.readLen
  val rmeCmdDone = rmeCmd.io.done & ~rmeStart

  rmeCmd.io.xsize := elemNb
  rmeCmd.io.sram_offset := 0.U // this is a queue we reload

  io.rme_rd.data.ready := RegInit(true.B) 
  val pipeDelayQueueDeqV = RegNext(io.rme_rd.data.valid, init = false.B)
  val pipeDelayQueueDeqF = pipeDelayQueueDeqV // fire()
  val pipeDelayQueueDeqB = RegNext(io.rme_rd.data.bits)

  // Nb of CLs requestd, not received.
  val clCntIdxWdth = log2Ceil(p(CoreKey).instMemDepth/tensorsInClNb) + 1
  val clInFlight = Reg(UInt(clCntIdxWdth.W))
  when(start) {
    clInFlight := 0.U
  }.elsewhen(isBusy && io.rme_rd.cmd.fire() && !pipeDelayQueueDeqF) {
    clInFlight := clInFlight + readLen
  }.elsewhen(isBusy && io.rme_rd.cmd.fire() && pipeDelayQueueDeqF) {
    clInFlight := clInFlight + readLen - 1.U
  }.elsewhen(isBusy && !io.rme_rd.cmd.fire() && pipeDelayQueueDeqF) {
    assert(clInFlight > 0.U)
    clInFlight := clInFlight - 1.U
  }.otherwise {
    clInFlight := clInFlight
  }

  // number of entries in a queue
  val queueCount = Reg(UInt((memAddrBits + 1).W))
  val queueHead  = Wire(UInt(memAddrBits.W))
  val queueHeadNext  = Reg(UInt(memAddrBits.W))
  val forceRead  = Wire(Bool())
  forceRead := false.B
  // control
  switch(state) {
    is(sIdle) {
      when(start) {
        state := sRead
        dramOffset := 0.U
        when(xsize < xmax) {
          elemNb := xsize
          xrem := 0.U
        }.otherwise {
          elemNb := xmax
          xrem := xsize - xmax
        }
      }
    }
    is(sRead) {
      when(rmeCmdDone && clInFlight === 0.U) {
        forceRead := true.B
        state := sDrain
      }
    }
    is(sDrain) {
      when(queueCount === 0.U) {
        dramOffset := dramOffset + elemNb
        when(xrem === 0.U) {
          state := sIdle
        }.elsewhen(xrem < xmax) {
          state := sRead
          elemNb := xrem
          xrem := 0.U
        }.otherwise {
          state := sRead
          elemNb := xmax
          xrem := xrem - xmax
        }
      }
    }
  }


  //---------------------
  //--- Read RME data ---
  //---------------------

  val readData = Module( new ReadRMEDataWide(1, p(CoreKey).instBits, p(CoreKey).instMemDepth, debug))
  readData.io.start := rmeStart
  //io.rme_rd.data <> readData.io.rmeData
  //pipeDelayQueueDeq <> readData.io.rmeData
  readData.io.rmeData.valid := pipeDelayQueueDeqV
  readData.io.rmeData.bits := pipeDelayQueueDeqB
  assert(readData.io.rmeData.ready === true.B)

  //--------------------
  //--- Write memory ---
  //--------------------

  val wmask = readData.io.destMask
  val wdata = readData.io.destData
  val widx  = readData.io.destIdx
  val writeEnable  = Wire(Vec(tensorsInClNb, Bool()))


  for (i <- 0 until tensorsInClNb) {
    if (p(VerifKey).trace) {
      when(state =/= sIdle) {
        when (wmask(i) && io.rme_rd.data.valid) {
          trace_mgr.Event("+LD_SRAM", " TODO: Reimplement")
        }
      }
    }
    inst_q(i).writeData := wdata(i)
    writeEnable(i) := wmask(i) && pipeDelayQueueDeqF
  }
  if (debug) {
    when (io.rme_rd.data.fire()) {
      printf(s"[TensorLoad] fetch data rdDataDestIdx:%x rdDataDestMask:%b\n",
        widx.asUInt,
        wmask.asUInt)
    }
  }

  // read-from-sram
  // queue head points to the first elem of instruction
  val rIdx = queueHead >> tensorsInClNbWidth // SP idx
  // rMask selects the first elem of instruction
  val rMask = if (tensorsInClNbWidth > 0) {
    UIntToOH(queueHead(tensorsInClNbWidth - 1, 0))
    } else {
      1.U
    }

  val deqElem = Wire(Bool())
  val readEnable = Wire(Vec(tensorsInClNb, Bool()))

  val rdataVec =   for (i <- 0 until tensorsInClNb) yield {
    // expand mask to select all elems of instruction
    val maskShift = i%elemsInInstr
    readEnable(i) := VecInit((rMask<<maskShift).asTypeOf(rMask).asBools)(i) && (deqElem || forceRead)
    inst_q(i).readData
  }

  for (i <- 0 until tensorsInClNb){
    inst_q(i).enable := readEnable(i) | writeEnable(i)
    inst_q(i).writeEnable := writeEnable(i)
    inst_q(i).address := Mux(writeEnable(i).asBool, widx(i), rIdx)
  }

  // instruction is a elemsInInstr number of elements
  // combine them into one instruction
  val rdata = Wire(Vec(elemsInInstr, UInt((p(CoreKey).instBits).W)))
  for (i <- 0 until elemsInInstr) {
    // expand mask to select all elems of instruction
    rdata(i) := Mux1H(ShiftRegister((rMask << i).asTypeOf(rMask), p(CoreKey).accessParams.readIdxDelay+1), rdataVec)
  }

  val canRead = queueCount >= elemsInInstr.U && state === sDrain
  // instruction queues

  //use 2-enty queue to create one pipe stage for valid-ready interface
  val readInstrPipe = Module(new SyncQueue2PortMem(UInt(INST_BITS.W), 6))

  // decode
  val dec = Module(new FetchDecode)
  dec.io.inst := readInstrPipe.io.deq.bits
  readInstrPipe.io.enq.valid := ShiftRegister(canRead, p(CoreKey).accessParams.readIdxDelay)
  readInstrPipe.io.enq.bits := rdata.asTypeOf(UInt(INST_BITS.W))
  deqElem := canRead  //readInstrPipe.io.enq.fire()
  readInstrPipe.io.deq.ready := (
    (dec.io.isLoad & io.inst.ld.ready) ||
    (dec.io.isCompute & io.inst.co.ready) ||
    (dec.io.isStore & io.inst.st.ready))
  io.inst.ld.valid := dec.io.isLoad & readInstrPipe.io.deq.valid
  io.inst.co.valid := dec.io.isCompute & readInstrPipe.io.deq.valid
  io.inst.st.valid := dec.io.isStore & readInstrPipe.io.deq.valid

  io.inst.ld.bits := readInstrPipe.io.deq.bits
  io.inst.co.bits := readInstrPipe.io.deq.bits
  io.inst.st.bits := readInstrPipe.io.deq.bits

  when(start) {
    queueCount := 0.U
  }.elsewhen(deqElem && pipeDelayQueueDeqF) {
    assert(queueCount > 0.U, "-F- Decrement zero counter")
    val readCount = PopCount(wmask)
    assert(readCount > 0.U, "-F- Must push something")
    queueCount := queueCount + readCount - elemsInInstr.U
  }.elsewhen(deqElem) {
    assert(queueCount > 0.U, "-F- Decrement zero counter")
    queueCount := queueCount - elemsInInstr.U
  }.elsewhen (pipeDelayQueueDeqF) {
    val numLoaded = PopCount(wmask)
    assert(p(CoreKey).instMemDepth.U - numLoaded >= queueCount, "-F- Counter overflow")
    queueCount := queueCount + PopCount(wmask)
  }.otherwise {
    queueCount := queueCount
  }
  when(start) {
    queueHead := 0.U
    queueHeadNext := 0.U
  }.elsewhen(deqElem) {
    queueHead := queueHeadNext + elemsInInstr.U // read ahead
    when (queueCount - elemsInInstr.U === 0.U) {
      queueHeadNext := 0.U
    }.otherwise {
      queueHeadNext := queueHeadNext + elemsInInstr.U
    }
  }.otherwise {
    // check if queueCount === 0.U -> queueHeadNext === 0.U
    assert(reset.asBool() || state === sIdle || queueCount =/= 0.U ||
      (queueCount === 0.U && queueHeadNext === 0.U))
    queueHead := queueHeadNext
    queueHeadNext := queueHeadNext
  }

  // check if selected queue is ready
  val deq_sel = Cat(dec.io.isCompute, dec.io.isStore, dec.io.isLoad).asUInt
  val deq_ready =
    MuxLookup(deq_sel,
      false.B, // default
      Array(
        "h_01".U -> io.inst.ld.ready,
        "h_02".U -> io.inst.st.ready,
        "h_04".U -> io.inst.co.ready
      ))


  // trace
  if (p(VerifKey).trace) {
    when(io.inst.ld.fire()) {
      trace_mgr.Event("FETCH", "LD   %x\n", dec.io.inst)
    }
    when(io.inst.co.fire()) {
      trace_mgr.Event("FETCH", "CP   %x\n", dec.io.inst)
    }
    when(io.inst.st.fire()) {
      trace_mgr.Event("FETCH", "ST   %x\n", dec.io.inst)
    }
  }

  // debug
  if (debug) {
    when(start) {
      printf("[Fetch] Launch\n")
    }
    when(io.inst.ld.fire()) {
      printf("[Fetch] [instruction decode] [L] %x\n", dec.io.inst)
    }
    when(io.inst.co.fire()) {
      printf("[Fetch] [instruction decode] [C] %x\n", dec.io.inst)
    }
    when(io.inst.st.fire()) {
      printf("[Fetch] [instruction decode] [S] %x\n", dec.io.inst)
    }
  }
}

class CFGGenRMECmdWideFetch(
  instBits: Int,
  instMemDepth: Int,
  debug: Boolean = false
  )(implicit p: Parameters)
    extends Module {
  val mp = p(CoreKey).memParams
  val io = IO(new Bundle {
    val start = Input(Bool())
    val isBusy = Input(Bool())
    val ins_baddr = Input(UInt(mp.addrBits.W))
    val rmeCmd = Decoupled(new RMECmd)
    val readLen = Output(UInt((mp.lenBits + 1).W))
    val done = Output(Bool())

    val xsize = Input(UInt(M_SIZE_BITS.W))
    val sram_offset = Input(UInt(M_SRAM_OFFSET_BITS.W))

  })


  val cmdGen = Module (new GenRMECmdWide(1, instBits, instMemDepth, debug))

  cmdGen.io.start := io.start
  cmdGen.io.isBusy := io.isBusy
  cmdGen.io.baddr := io.ins_baddr
  io.rmeCmd <> cmdGen.io.rmeCmd
  io.readLen :=  cmdGen.io.readLen
  io.done :=  cmdGen.io.done

  cmdGen.io.ysize := 1.U
  cmdGen.io.xsize := io.xsize
  cmdGen.io.xstride := io.xsize
  cmdGen.io.dram_offset := 0.U
  cmdGen.io.sram_offset := io.sram_offset
  cmdGen.io.xpad_0 := 0.U
  cmdGen.io.xpad_1 := 0.U
  cmdGen.io.ypad_0 := 0.U
  cmdGen.io.updateState := io.rmeCmd.fire()
  cmdGen.io.canSendCmd := true.B

  // when(io.start) {
  //   assert(io.ins_baddr%(p(CoreKey).instBits/8).U === 0.U, "-F- Fetch DRAM address expected to be tensor size aligned.")
  // }

}

