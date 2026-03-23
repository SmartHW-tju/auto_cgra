package rsat.ctrl

import rsat.top.dsl.IRPrintable
import rsat.util.config._
import rsat.comp.CompKey
import rsat.top.bundle.tensor.TensorClient
import rsat.util.SyncQueue.SyncQueue
import rsat.ctrl.decode.StoreDecode
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}
import rsat.mem.TensorStore
import rsat.ctrl.ISAConstants._
import chisel3.util._
import chisel3._
import scala.collection.mutable
import rsat.ctrl.bundle.me._
import rsat.top.config.DefaultConfig
import rsat.mem.MemKey

/** Store.
 *
 * Store results back to memory (DRAM) from scratchpads (SRAMs).
 * This module instantiate the TensorStore unit which is in charge
 * of storing 1D and 2D tensors to main memory.
 */
class Store(  prop:mutable.Map[String,Any], 
  debug: Boolean = false
  )(implicit p: Parameters) extends Module with IRPrintable{

  apply(prop)

  val hasOut1 = if(getPropByKey("hasOut1") != None){ getPropByKey("hasOut1").asInstanceOf[Boolean] }else{ false }
  val hasOut2 = if(getPropByKey("hasOut2") != None){ getPropByKey("hasOut2").asInstanceOf[Boolean] }else{ false }

  require((hasOut1 | hasOut2) == true, s"Accelerate must be have a Output module")
  val Out1Port = if(hasOut1) p(CoreKey).vectorSize else 0
  val Out2Port = if(hasOut2) p(CoreKey).vectorSize else 0

  val nRME:Int = (hasOut1 & hasOut2) match {
    case true => 2
    case false => 1
    case _ => 1
  }

  val mp = p(CoreKey).memParams
  val ap = p(CoreKey).accessParams
  val memDepth = p(CoreKey).spmMemDepth
  val memAddrBits = log2Ceil(p(CoreKey).spmMemDepth)
  val tensorElemBits = p(CompKey).data_width

  val decomposer = p(CompKey).data_width / p(CompKey).granularity
  // val memAddrBits = log2Ceil(p(CoreKey).spmMemDepth) + log2Ceil(decomposer)


  val io = IO(new Bundle {
    val i_post = Input(Bool())
    val o_post = Output(Bool())
    val inst = Flipped(Decoupled(UInt(INST_BITS.W)))
    val out1_baddr = if(hasOut1) Some(Input(UInt(mp.addrBits.W))) else None
    val out2_baddr = if(hasOut2) Some(Input(UInt(mp.addrBits.W))) else None
    val rme_wr = Vec(nRME, new RMEWriteMaster)
    val out1 = if(hasOut1) Some(new TensorClient(Out1Port, memAddrBits + decomposer, tensorElemBits)) else None
    val out2 = if(hasOut2) Some(new TensorClient(Out2Port, memAddrBits + decomposer, tensorElemBits)) else None
    // val idle_st_event = Output(Bool())
    // val out1_stall_event = if(hasOut1) Some(Output(Bool())) else None
    // val out2_stall_event = if(hasOut2) Some(Output(Bool())) else None
  })

  val sIdle :: sSync :: sExe :: Nil = Enum(3)
  val state = RegInit(sIdle)

  val s = Module(new Semaphore(counterBits = 8, counterInitValue = 0))
  val inst_q = Module(new SyncQueue(UInt(INST_BITS.W), p(CoreKey).instQueueEntries))

  val dec = Module(new StoreDecode)
  dec.io.inst := inst_q.io.deq.bits

  val tensorPort:List[Int] = (hasOut1, hasOut2) match{
    case (true, true) => List(Out1Port, Out2Port)
    case (true, false) => List(Out1Port)
    case (false, true) => List(Out2Port)
    case _ => List()
  }

  val tensorDec:List[Bool] = (hasOut1, hasOut2) match{
    case (true, true) => List(dec.io.isStoreOut1, dec.io.isStoreOut2)
    case (true, false) => List(dec.io.isStoreOut1)
    case (false, true) => List(dec.io.isStoreOut2)
    case _ => List()
  }

  val tensorStore =for(i <- 0 until nRME)yield{
    val store = Module(new TensorStore(tensorPort(i), 
                                                  tensorElemBits,
                                                  memDepth,
                                                  ap.writeDelay,
                                                  ap.readIdxDelay,
                                                  ap.rmeDataDeleay,
                                                  p(MemKey).isFPGA,
                                                  debug))
    store                                              
  }

  val start = inst_q.io.deq.valid & Mux(dec.io.pop_prev, s.io.sready, true.B)
  val done:Bool = nRME match {
    case 2 => Mux(dec.io.isStoreOut1, tensorStore(0).io.done, tensorStore(1).io.done)
    case 1 => tensorStore(0).io.done
  }

  // control
  switch(state) {
    is(sIdle) {
      when(start) {
        when(dec.io.isSync) {
          state := sSync
        }.elsewhen(dec.io.isStoreOut1 || dec.io.isStoreOut2) {
          state := sExe
        }
      }
    }
    is(sSync) {
      state := sIdle
    }
    is(sExe) {
      when(done) {
        state := sIdle
      }
    }
  }

  // instructions
  inst_q.io.enq <> io.inst
  inst_q.io.deq.ready := (state === sExe & done) | (state === sSync)

  // store
  // load tensor
  // [0] inp1
  // [1] inp2
  val ptr:List[UInt] = (hasOut1, hasOut2) match{
    case (true, true) => List(io.out1_baddr.get, io.out2_baddr.get)
    case (true, false) => List(io.out1_baddr.get)
    case (false, true) => List(io.out2_baddr.get)
  }
  val tsor:List[TensorClient] = (hasOut1, hasOut2) match{
    case (true, true) => List(io.out1.get, io.out2.get)
    case (true, false) => List(io.out1.get)
    case (false, true) => List(io.out2.get)
  }

  for (i <- 0 until nRME) {
    tensorStore(i).io.start := state === sIdle & start & tensorDec(i)
    tensorStore(i).io.inst := inst_q.io.deq.bits
    tensorStore(i).io.baddr := ptr(i)
    tensorStore(i).io.tensor <> tsor(i)
    // tsor(i).rd := DontCare
    io.rme_wr(i) <> tensorStore(i).io.rme_wr
  }

  // if(hasOut1) io.out1.get.tieoffRead()
  // if(hasOut2) io.out2.get.tieoffRead()

  // semaphore
  s.io.spost := io.i_post
  s.io.swait := dec.io.pop_prev & (state === sIdle & start)
  io.o_post := dec.io.push_prev & ((state === sExe & done) | (state === sSync))

  // // events
  // if(hasOut1) {
  //   io.out1_stall_event.get := io.rme_wr(0).data.ready && !io.rme_wr(0).data.valid ||
  //       io.rme_wr(0).cmd.valid  && !io.rme_wr(0).cmd.ready 
  // }
  // if(hasOut1 & hasOut2) { 
  //   io.out2_stall_event.get := io.rme_wr(1).data.ready && !io.rme_wr(1).data.valid ||
  //     io.rme_wr(1).cmd.valid  && !io.rme_wr(1).cmd.ready
  // }else if(hasOut2) { 
  //   io.out2_stall_event.get := io.rme_wr(0).data.ready && !io.rme_wr(0).data.valid ||
  //     io.rme_wr(0).cmd.valid  && !io.rme_wr(0).cmd.ready
  // }
  // io.idle_st_event := state === sIdle


  // trace
  if (p(VerifKey).trace) {
    when(state === sIdle && start) {
      when(dec.io.isSync) {
        trace_mgr.Event("EXE", "LNOP %x\n", dec.io.inst)
      }.elsewhen(dec.io.isStoreOut1) {
        trace_mgr.Event("EXE", "Store Out1 %x\n", dec.io.inst)
      }.elsewhen(dec.io.isStoreOut2) {
        trace_mgr.Event("EXE", "Store Out2 %x\n", dec.io.inst)
      }
    }.elsewhen(state === sExe && done) {
      when(dec.io.isStoreOut1) {
        trace_mgr.Event("RET", "Store Out1 %x\n", dec.io.inst)
      }.elsewhen(dec.io.isStoreOut2) {
        trace_mgr.Event("RET", "Store Out2 %x\n", dec.io.inst)
      }
    }.elsewhen(state === sSync) {
      trace_mgr.Event("RET", "LNOP %x\n", dec.io.inst)
    }
    // when(state === sExe) {
    //   when(dec.io.isStoreOut1) {
    //     when(io.out1_stall_event.get) {
    //       trace_mgr.Event("STALL", "Store Out1 %x\n", dec.io.inst)
    //     }
    //   }.elsewhen(dec.io.isStoreOut2) {
    //     when(io.out2_stall_event.get) {
    //       trace_mgr.Event("STALL", "Store Out2 %x\n", dec.io.inst)
    //     }
    //   }
    // }
  }

  // debug
  // debug
  if (debug) {
    // start
    when(state === sIdle && start) {
      when(dec.io.isSync) {
        printf("[Store] start sync\n")
      }.elsewhen(dec.io.isStoreOut1) {
        printf("[Store] start out1\n")
      }.elsewhen(dec.io.isStoreOut2) {
        printf("[Store] start out2\n")
      }
    }
    // done
    when(state === sSync) {
      printf("[Store] done sync\n")
    }
    when(state === sExe) {
      when(done) {
        when(dec.io.isStoreOut1) {
          printf("[Store] done out1\n")
        }.elsewhen(dec.io.isStoreOut2) {
          printf("[Store] done out2\n")
        }
      }
    }
  }

  // Post process
  def postprocess(): Unit = {
    print(this)
  }

}

object GenStoreModule extends App{

    implicit val p: Parameters = new DefaultConfig
    val node = mutable.Map[String, Any]()

    // node("hasIn1") = true
    node("hasIn2") = true
    node("hasOut1") = true
    // node("hasOut2") = true
    node("In1Port") = 2
    node("In2Port") = 2
    node("Out1Port") = 2
    // node("Out2Port") = 2

  (new chisel3.stage.ChiselStage).emitVerilog(new Store(node))
}