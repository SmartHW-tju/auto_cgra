package rsat.ctrl

import rsat.top.dsl.IRPrintable
import rsat.util.config._
import rsat.comp.CompKey
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}
import rsat.top.bundle.tensor.TensorClient
import rsat.util.SyncQueue.SyncQueue
import rsat.ctrl.ISAConstants._
import rsat.ctrl.decode.LoadDecode 
import rsat.mem.TensorLoad
import rsat.ctrl.bundle.me._
import chisel3.util._
import chisel3._
import scala.collection.mutable
import rsat.mem.MemKey

/** Load.
 *
 * Load inp1uts and weights from memory (DRAM) into scratchpads (SRAMs).
 * This module instantiate the TensorLoad unit which is in charge of
 * loading 1D and 2D tensors to scratchpads, so it can be used by
 * other modules such as Compute.
 */
class Load(    
  prop:mutable.Map[String,Any], 
  debug: Boolean = false
  )(implicit p: Parameters) extends Module with IRPrintable{

  apply(prop)

  val hasIn1 = if(getPropByKey("hasIn1") != None){ getPropByKey("hasIn1").asInstanceOf[Boolean] }else{ false }
  val hasIn2 = if(getPropByKey("hasIn2") != None){ getPropByKey("hasIn2").asInstanceOf[Boolean] }else{ false }
  val hasIn3 = if(getPropByKey("hasIn3") != None){ getPropByKey("hasIn3").asInstanceOf[Boolean] }else{ false }
  val hasIn4 = if(getPropByKey("hasIn4") != None){ getPropByKey("hasIn4").asInstanceOf[Boolean] }else{ false }

  val nRME: Int = Seq(hasIn1, hasIn2, hasIn3, hasIn4).count(_ == true)
  require(nRME > 0, "Accelerate must have at least one Input module")

  val In1Port = if(hasIn1) p(CoreKey).vectorSize else 0
  val In2Port = if(hasIn2) p(CoreKey).vectorSize else 0
  val In3Port = if(hasIn3) p(CoreKey).vectorSize else 0
  val In4Port = if(hasIn4) p(CoreKey).vectorSize else 0


  val mp = p(CoreKey).memParams
  val ap = p(CoreKey).accessParams
  val cfgBits = p(CompKey).configBits
  val affCfgBits = p(MemKey).configBits
  val memDepth = p(CoreKey).spmMemDepth
  val memAddrBits = log2Ceil(p(CoreKey).spmMemDepth)
  val tensorElemBits = p(CompKey).data_width

  val io = IO(new Bundle {
    val i_post = Input(Bool())
    val o_post = Output(Bool())
    val inst = Flipped(Decoupled(UInt(INST_BITS.W)))
    val inp1_baddr = if(hasIn1) Some(Input(UInt(mp.addrBits.W))) else None
    val inp2_baddr = if(hasIn2) Some(Input(UInt(mp.addrBits.W))) else None
    val inp3_baddr = if(hasIn3) Some(Input(UInt(mp.addrBits.W))) else None
    val inp4_baddr = if(hasIn4) Some(Input(UInt(mp.addrBits.W))) else None
    val aff_baddr = Input(UInt(mp.addrBits.W))
    val cfg_baddr = Input(UInt(mp.addrBits.W))
    val aff_rme_rd = new RMEReadMaster
    val cfg_rme_rd = new RMEReadMaster
    val rme_rd = Vec(nRME, new RMEReadMaster)
    val aff = new TensorClient(1, memAddrBits, affCfgBits)
    val cfg = new TensorClient(1, memAddrBits, cfgBits)
    val inp1 = if(hasIn1) Some(new TensorClient(In1Port, memAddrBits, tensorElemBits)) else None
    val inp2 = if(hasIn2) Some(new TensorClient(In2Port, memAddrBits, tensorElemBits)) else None
    val inp3 = if(hasIn3) Some(new TensorClient(In1Port, memAddrBits, tensorElemBits)) else None
    val inp4 = if(hasIn4) Some(new TensorClient(In2Port, memAddrBits, tensorElemBits)) else None
    // val inp1_ld_event = if(hasIn1) Some(Output(Bool())) else None
    // val inp2_ld_event = if(hasIn2) Some(Output(Bool())) else None
    // val inp1_stall_event = if(hasIn1) Some(Output(Bool())) else None
    // val inp2_stall_event = if(hasIn1) Some(Output(Bool())) else None
    // val idle_ld_event = if(hasIn1) Some(Output(Bool())) else None
  })
  val sIdle :: sSync :: sExe :: Nil = Enum(3)
  val state = RegInit(sIdle)

  val s = Module(new Semaphore(counterBits = 8, counterInitValue = 0))
  val inst_q = Module(new SyncQueue(UInt(INST_BITS.W), p(CoreKey).instQueueEntries))

  val dec = Module(new LoadDecode)
  dec.io.inst := inst_q.io.deq.bits

  // val tensorPort:List[Int] = (hasIn1, hasIn2) match{
  //   case (true, true) => List(In1Port, In2Port)
  //   case (true, false) => List(In1Port)
  //   case (false, true) => List(In2Port)
  //   case _ => List()
  // }
  val tensorPort: List[Int] = List(
    Option(In1Port).filter(_ => hasIn1),
    Option(In2Port).filter(_ => hasIn2),
    Option(In3Port).filter(_ => hasIn3),
    Option(In4Port).filter(_ => hasIn4)
  ).flatten

  // val tensorDec:List[Bool] = (hasIn1, hasIn2) match{
  //   case (true, true) => List(dec.io.isLoadInp1, dec.io.isLoadInp2)
  //   case (true, false) => List(dec.io.isLoadInp1)
  //   case (false, true) => List(dec.io.isLoadInp2)
  //   case _ => List()
  // }

  val tensorDec:List[Bool] = List(
    Option(dec.io.isLoadInp1).filter(_ => hasIn1),
    Option(dec.io.isLoadInp2).filter(_ => hasIn2),
    Option(dec.io.isLoadInp3).filter(_ => hasIn3),
    Option(dec.io.isLoadInp4).filter(_ => hasIn4)
  ).flatten


  val aff_load = Module(new TensorLoad(vectorSize = 1,
                                     tensorElemBits = affCfgBits,
                                     memDepth = memDepth,
                                     writeDelay = ap.writeDelay,
                                     readIdxDelay = ap.readIdxDelay,
                                     rmeDataDeleay = ap.rmeDataDeleay,
                                     isFPGA =  p(MemKey).isFPGA,
                                     debug = debug))

  val cfg_load = Module(new TensorLoad(vectorSize = 1,
                                     tensorElemBits = cfgBits,
                                     memDepth = memDepth,
                                     writeDelay = ap.writeDelay,
                                     readIdxDelay = ap.readIdxDelay,
                                     rmeDataDeleay = ap.rmeDataDeleay,
                                     isFPGA = p(MemKey).isFPGA,
                                     debug = debug))

  val tensorLoad = for(i <- 0 until nRME)yield{
    val load = Module(new TensorLoad(vectorSize = tensorPort(i),
                                     tensorElemBits = tensorElemBits,
                                     memDepth = memDepth,
                                     writeDelay = ap.writeDelay,
                                     readIdxDelay = ap.readIdxDelay,
                                     rmeDataDeleay = ap.rmeDataDeleay,
                                     isFPGA = p(MemKey).isFPGA,
                                     debug = debug))
    load                                              
  }

  val start = inst_q.io.deq.valid & Mux(dec.io.pop_next, s.io.sready, true.B)

  // val tensor_done: Bool = nRME match{
  //   case 4 => Mux(dec.io.isLoadInp1, tensorLoad(0).io.done, tensorLoad(2).io.done)
  //   case 3 => Mux(dec.io.isLoadInp1, tensorLoad(0).io.done, tensorLoad(2).io.done)
  //   case 2 => Mux(dec.io.isLoadInp1, tensorLoad(0).io.done, tensorLoad(1).io.done)
  //   case 1 => tensorLoad(0).io.done
  // }

  val tensor_done: Bool = (hasIn1, hasIn2, hasIn3, hasIn4) match{
      case (true, true, true, true) => Mux(dec.io.isLoadInp1, tensorLoad(0).io.done, 
                                            Mux(dec.io.isLoadInp2, tensorLoad(1).io.done, 
                                                Mux(dec.io.isLoadInp3, tensorLoad(2).io.done, tensorLoad(3).io.done)))
      case (true, true, true, false) => Mux(dec.io.isLoadInp1, tensorLoad(0).io.done, 
                                            Mux(dec.io.isLoadInp2, tensorLoad(1).io.done, tensorLoad(2).io.done))
      case (true, true, false, true) => Mux(dec.io.isLoadInp1, tensorLoad(0).io.done, 
                                            Mux(dec.io.isLoadInp2, tensorLoad(1).io.done, tensorLoad(2).io.done))  
      case (true, false, true, true) => Mux(dec.io.isLoadInp1, tensorLoad(0).io.done, 
                                            Mux(dec.io.isLoadInp3, tensorLoad(1).io.done, tensorLoad(2).io.done))
      case (true, true, false, false) => Mux(dec.io.isLoadInp1, tensorLoad(0).io.done, tensorLoad(1).io.done)       
      case (true, false, false, true) => Mux(dec.io.isLoadInp1, tensorLoad(0).io.done, tensorLoad(1).io.done)
      case (true, false, true, false) => Mux(dec.io.isLoadInp1, tensorLoad(0).io.done, tensorLoad(1).io.done)
      case (true, false, false, false) => tensorLoad(0).io.done
      case (false, true, true, true) => Mux(dec.io.isLoadInp2, tensorLoad(0).io.done, 
                                            Mux(dec.io.isLoadInp3, tensorLoad(1).io.done, tensorLoad(2).io.done))
      case (false, true, true, false) => Mux(dec.io.isLoadInp2, tensorLoad(0).io.done, tensorLoad(1).io.done)
      case (false, true, false, true) => Mux(dec.io.isLoadInp2, tensorLoad(0).io.done, tensorLoad(1).io.done)
      case (false, true, false, false) => tensorLoad(0).io.done      
      case (false, false, true, true) => Mux(dec.io.isLoadInp3, tensorLoad(0).io.done, tensorLoad(1).io.done)
      case (false, false, false, true) => tensorLoad(0).io.done
      case (false, false, true, false) => tensorLoad(0).io.done
      case _ => false.B
    }

  val done = Mux(dec.io.isLoadAff, aff_load.io.done, 
                    Mux(dec.io.isLoadCfg, cfg_load.io.done,
                    tensor_done))

  // control
  switch(state) {
    is(sIdle) {
      when(start) {
        when(dec.io.isSync) {
          state := sSync
        }.elsewhen(dec.io.isLoadInp1 || dec.io.isLoadInp2 || dec.io.isLoadInp3 || dec.io.isLoadInp4 || dec.io.isLoadAff || dec.io.isLoadCfg) {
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

  // load tensor
  // [0] inp1
  // [1] inp2
  // val ptr:List[UInt] = (hasIn1, hasIn2) match{
  //   case (true, true) => List(io.inp1_baddr.get, io.inp2_baddr.get)
  //   case (true, false) => List(io.inp1_baddr.get)
  //   case (false, true) => List(io.inp2_baddr.get)
  //   case _ => List()
  // }

  val ptr:List[UInt] = List(
    Option(io.inp1_baddr).filter(_ => hasIn1).map(_.get),
    Option(io.inp2_baddr).filter(_ => hasIn2).map(_.get),
    Option(io.inp3_baddr).filter(_ => hasIn3).map(_.get),
    Option(io.inp4_baddr).filter(_ => hasIn4).map(_.get)
  ).flatten

  // val tsor:List[TensorClient] = (hasIn1, hasIn2) match{
  //   case (true, true) => List(io.inp1.get, io.inp2.get)
  //   case (true, false) => List(io.inp1.get)
  //   case (false, true) => List(io.inp2.get)
  //   case _ => List()
  // }

  val tsor:List[TensorClient] = List(
    Option(io.inp1).filter(_ => hasIn1).map(_.get),
    Option(io.inp2).filter(_ => hasIn2).map(_.get),
    Option(io.inp3).filter(_ => hasIn3).map(_.get),
    Option(io.inp4).filter(_ => hasIn4).map(_.get)
  ).flatten


  aff_load.io.start := state === sIdle & start & dec.io.isLoadAff
  aff_load.io.inst := inst_q.io.deq.bits // Mux(dec.io.isLoadAff, inst_q.io.deq.bits, 0.U)
  aff_load.io.baddr := io.aff_baddr
  aff_load.io.tensor <> io.aff
  io.aff_rme_rd <> aff_load.io.rme_rd

  cfg_load.io.start := state === sIdle & start & dec.io.isLoadCfg
  cfg_load.io.inst := inst_q.io.deq.bits // Mux(dec.io.isLoadCfg, inst_q.io.deq.bits, 0.U)
  cfg_load.io.baddr := io.cfg_baddr
  cfg_load.io.tensor <> io.cfg
  io.cfg_rme_rd <> cfg_load.io.rme_rd

  for (i <- 0 until nRME) {
    tensorLoad(i).io.start := state === sIdle & start & tensorDec(i)
    tensorLoad(i).io.inst := inst_q.io.deq.bits
    tensorLoad(i).io.baddr := ptr(i)
    tensorLoad(i).io.tensor <> tsor(i)
    io.rme_rd(i) <> tensorLoad(i).io.rme_rd
  }
  // if(hasIn1 & hasIn2){
  //   tensorLoad(0).io.inst := Mux(dec.io.isLoadInp1, inst_q.io.deq.bits, 0.U)
  //   tensorLoad(1).io.inst := Mux(dec.io.isLoadInp2, inst_q.io.deq.bits, 0.U)    
  // }else{
  //   tensorLoad(0).io.inst := Mux(dec.io.isLoadInp1 || dec.io.isLoadInp2, inst_q.io.deq.bits, 0.U)
  // }

  // events
  // if(hasIn1){
  //   io.inp1_ld_event.get := io.rme_rd(0).data.fire()
  // }
  // if(hasIn1 & hasIn2){
  //   io.inp2_ld_event.get :=  io.rme_rd(1).data.fire()
  // }else if(hasIn2) {
  //   io.inp2_ld_event.get := io.rme_rd(0).data.fire()
  // }
  // if(hasIn1){
  //   io.inp1_stall_event.get := io.rme_rd(0).data.ready && !io.rme_rd(0).data.valid ||
  //     io.rme_rd(0).cmd.valid  && !io.rme_rd(0).cmd.ready 
  // }
  // if(hasIn1 & hasIn2){
  //   io.inp2_stall_event.get := io.rme_rd(1).data.ready && !io.rme_rd(1).data.valid || io.rme_rd(1).cmd.valid  && !io.rme_rd(1).cmd.ready 
  // }else if(hasIn2) {
  //    io.inp2_stall_event.get := io.rme_rd(0).data.ready && !io.rme_rd(0).data.valid || io.rme_rd(0).cmd.valid  && !io.rme_rd(0).cmd.ready
  // } 
  // io.idle_ld_event.get := state === sIdle

  // semaphore
  s.io.spost := io.i_post
  s.io.swait := dec.io.pop_next & (state === sIdle & start)
  io.o_post := dec.io.push_next & ((state === sExe & done) | (state === sSync))

  // trace
  if (p(VerifKey).trace) {
    when(state === sIdle && start) {
      when(dec.io.isSync) {
        trace_mgr.Event("EXE", "LNOP %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadInp1) {
        trace_mgr.Event("EXE", "Load Input1 %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadInp2) {
        trace_mgr.Event("EXE", "Load Input2 %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadInp3) {
        trace_mgr.Event("EXE", "Load Input3 %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadInp4) {
        trace_mgr.Event("EXE", "Load Input4 %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadAff) {
        trace_mgr.Event("EXE", "Load affine configuration %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadCfg) {
        trace_mgr.Event("EXE", "Load compute configuration %x\n", dec.io.inst)
      }
    }.elsewhen(state === sExe && done) {
      when(dec.io.isLoadInp1) {
        trace_mgr.Event("RET", "Load Input1 %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadInp2) {
        trace_mgr.Event("RET", "Load Input2 %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadInp3) {
        trace_mgr.Event("RET", "Load Input3 %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadInp4) {
        trace_mgr.Event("RET", "Load Input4 %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadAff) {
        trace_mgr.Event("RET", "Load affine configuration %x\n", dec.io.inst)
      }.elsewhen(dec.io.isLoadCfg) {
        trace_mgr.Event("RET", "Load compute configuration %x\n", dec.io.inst)
      }
    }.elsewhen(state === sSync) {
      trace_mgr.Event("RET", "LNOP %x\n", dec.io.inst)
    }
    // when(state === sExe) {
    //   when(dec.io.isLoadInp1) {
    //     when(io.inp1_stall_event.getOrElse(false.B)) {
    //       trace_mgr.Event("STALL", "Load Input1 %x\n", dec.io.inst)
    //     }
    //   }.elsewhen(dec.io.isLoadInp2) {
    //     when(io.inp2_stall_event.getOrElse(false.B)) {
    //       trace_mgr.Event("STALL", "Load Input2 %x\n", dec.io.inst)
    //     }
    //   }
    // }
  }

  // debug
  if (debug) {
    // start
    when(state === sIdle && start) {
      when(dec.io.isSync) {
        printf("[Load] start sync\n")
      }.elsewhen(dec.io.isLoadInp1) {
        printf("[Load] start inp1\n")
      }.elsewhen(dec.io.isLoadInp2) {
        printf("[Load] start inp2\n")
      }.elsewhen(dec.io.isLoadInp3) {
        printf("[Load] start inp4\n")
      }.elsewhen(dec.io.isLoadInp3) {
        printf("[Load] start inp4\n")
      }
    }
    // done
    when(state === sSync) {
      printf("[Load] done sync\n")
    }
    when(state === sExe) {
      when(done) {
        when(dec.io.isLoadInp1) {
          printf("[Load] done inp1\n")
        }.elsewhen(dec.io.isLoadInp2) {
          printf("[Load] done inp2\n")
        }.elsewhen(dec.io.isLoadInp3) {
          printf("[Load] done inp3\n")
        }.elsewhen(dec.io.isLoadInp4) {
          printf("[Load] done inp4\n")
        }.elsewhen(dec.io.isLoadAff) {
          printf("[Load] done aff\n")
        }.elsewhen(dec.io.isLoadCfg) {
          printf("[Load] done cfg\n")
        }
      }
    }
  }

  // Post process
  def postprocess(): Unit = {
    print(this)
  }
}
