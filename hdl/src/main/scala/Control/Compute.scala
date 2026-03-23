package rsat.ctrl

import scala.collection.mutable

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.comp.CompKey
import rsat.mem.MemKey
import rsat.ctrl.ISAConstants._
import rsat.util.SyncQueue.SyncQueue
import rsat.top.dsl.IRPrintable
import rsat.top.config.DefaultConfig
import rsat.ctrl.bundle.me._
import rsat.top.bundle.tensor.TensorMaster
import rsat.ctrl.decode.{ComputeDecode, CMPDecode}
import rsat.mem.module.{AffineCtrl}

class Compute(
    prop:mutable.Map[String,Any], 
    debug: Boolean = false
    )(implicit val p: Parameters) extends Module with IRPrintable{
    apply(prop)
    val hasIn1 = if(getPropByKey("hasIn1") != None){ getPropByKey("hasIn1").asInstanceOf[Boolean] }else{ false }
    val hasIn2 = if(getPropByKey("hasIn2") != None){ getPropByKey("hasIn2").asInstanceOf[Boolean] }else{ false }
    val hasIn3 = if(getPropByKey("hasIn3") != None){ getPropByKey("hasIn3").asInstanceOf[Boolean] }else{ false }
    val hasIn4 = if(getPropByKey("hasIn4") != None){ getPropByKey("hasIn4").asInstanceOf[Boolean] }else{ false }

    val nInput: Int = Seq(hasIn1, hasIn2, hasIn3, hasIn4).count(_ == true)
    require(nInput > 0, "Accelerate must have at least one Input module")

    val hasOut1 = if(getPropByKey("hasOut1") != None){ getPropByKey("hasOut1").asInstanceOf[Boolean] }else{ false }
    val hasOut2 = if(getPropByKey("hasOut2") != None){ getPropByKey("hasOut2").asInstanceOf[Boolean] }else{ false }

    val nOutput: Int = Seq(hasIn1, hasIn2, hasIn3, hasIn4).count(_ == true)
    require(nOutput > 0, "Accelerate must have at least one Output module")

    val In1Port = if(hasIn1) p(CoreKey).vectorSize else 0
    val In2Port = if(hasIn2) p(CoreKey).vectorSize else 0
    val In3Port = if(hasIn3) p(CoreKey).vectorSize else 0
    val In4Port = if(hasIn4) p(CoreKey).vectorSize else 0
    val Out1Port = if(hasOut1) p(CoreKey).vectorSize else 0
    val Out2Port = if(hasOut2) p(CoreKey).vectorSize else 0
    
    // TODO: different port => different processing size
    // require((In1Port == Out1Port) == true, s"Accelerate must be have a Input module")
    // require((In2Port == Out2Port) == true, s"Accelerate must be have a Input module")

    val mp = p(CoreKey).memParams
    val cfgBits = p(CompKey).configBits
    val AffCfgBits = p(MemKey).configBits

    val memAddrBits = log2Ceil(p(CoreKey).spmMemDepth)
    val cycleCountBits = p(CoreKey).cycleCountBits
    val tensorElemBits = p(CompKey).data_width
    val cfgMemDepth =  p(CoreKey).cfgMemDepth

    val decomposer = p(CompKey).data_width / p(CompKey).granularity

    val supportOut_to_Inp = p(CoreKey).supportOut2Inp

    val io = IO(new Bundle {
        val i_post = Vec(2, Input(Bool()))
        val o_post = Vec(2, Output(Bool()))
        val inst = Flipped(Decoupled(UInt(INST_BITS.W)))
        val cycleCount = Output(UInt(cycleCountBits.W))
        val flush = Output(Bool())
        val in1En = if(hasIn1) Some(Output(Bool())) else None
        val in2En = if(hasIn2) Some(Output(Bool())) else None
        val in3En = if(hasIn3) Some(Output(Bool())) else None
        val in4En = if(hasIn4) Some(Output(Bool())) else None
        val out1RdEn = if(hasOut1) Some(Output(Bool())) else None
        val out1WrEn = if(hasOut1) Some(Output(Bool())) else None
        val out2RdEn = if(hasOut2) Some(Output(Bool())) else None
        val out2WrEn = if(hasOut2) Some(Output(Bool())) else None
        val inp1 = if(hasIn1) Some(new TensorMaster(In1Port, memAddrBits, tensorElemBits)) else None
        val inp2 = if(hasIn2) Some(new TensorMaster(In2Port, memAddrBits, tensorElemBits)) else None
        val inp3 = if(hasIn3) Some(new TensorMaster(In1Port, memAddrBits, tensorElemBits)) else None
        val inp4 = if(hasIn4) Some(new TensorMaster(In2Port, memAddrBits, tensorElemBits)) else None
        val out1 = if(hasOut1) Some(new TensorMaster(Out1Port, memAddrBits + decomposer, tensorElemBits)) else None
        val out2 = if(hasOut2) Some(new TensorMaster(Out2Port, memAddrBits + decomposer, tensorElemBits)) else None

        val aff = new TensorMaster(1, memAddrBits, AffCfgBits)
        val cfg = new TensorMaster(1, memAddrBits, cfgBits)

        val inp1Idx = if(hasIn1) Some(Flipped(ValidIO(UInt(memAddrBits.W)))) else None
        val inp2Idx = if(hasIn2) Some(Flipped(ValidIO(UInt(memAddrBits.W)))) else None
        val inp3Idx = if(hasIn3) Some(Flipped(ValidIO(UInt(memAddrBits.W)))) else None
        val inp4Idx = if(hasIn4) Some(Flipped(ValidIO(UInt(memAddrBits.W)))) else None

        val out1RdIdx = if(hasOut1) Some(Flipped(ValidIO(UInt((memAddrBits + decomposer).W)))) else None
        val out1WrIdx = if(hasOut1) Some(Flipped(ValidIO(UInt((memAddrBits + decomposer).W)))) else None
        val out2RdIdx = if(hasOut2) Some(Flipped(ValidIO(UInt((memAddrBits + decomposer).W)))) else None
        val out2WrIdx = if(hasOut2) Some(Flipped(ValidIO(UInt((memAddrBits + decomposer).W)))) else None

        val inp1data = if(hasIn1) Some(ValidIO(Vec(In1Port, UInt(tensorElemBits.W)))) else None
        val inp2data = if(hasIn2) Some(ValidIO(Vec(In2Port, UInt(tensorElemBits.W)))) else None
        val inp3data = if(hasIn3) Some(ValidIO(Vec(In3Port, UInt(tensorElemBits.W)))) else None
        val inp4data = if(hasIn4) Some(ValidIO(Vec(In4Port, UInt(tensorElemBits.W)))) else None

        val out1Wrdata = if(hasOut1) Some(Flipped(ValidIO(Vec(Out1Port, UInt(tensorElemBits.W))))) else None
        val out2Wrdata = if(hasOut2) Some(Flipped(ValidIO(Vec(Out2Port, UInt(tensorElemBits.W))))) else None
        
        val out1Rddata = if(hasOut1) Some(ValidIO(Vec(Out1Port, UInt(tensorElemBits.W)))) else None
        val out2Rddata = if(hasOut2) Some(ValidIO(Vec(Out2Port, UInt(tensorElemBits.W)))) else None

        val inp1AddrDone = if(hasIn1) Some(Input(Bool())) else None
        val inp2AddrDone = if(hasIn2) Some(Input(Bool())) else None
        val inp3AddrDone = if(hasIn3) Some(Input(Bool())) else None
        val inp4AddrDone = if(hasIn4) Some(Input(Bool())) else None

        val out1AddrWrDone = if(hasOut1) Some(Input(Bool())) else None
        val out1AddrRdDone = if(hasOut1) Some(Input(Bool())) else None
        val out2AddrWrDone = if(hasOut2) Some(Input(Bool())) else None
        val out2AddrRdDone = if(hasOut2) Some(Input(Bool())) else None

        val affCfg = DecoupledIO(UInt(AffCfgBits.W))
        val compCfg = DecoupledIO(UInt(cfgBits.W))
        val affEn = Output(Bool())
        val cfgEn = Output(Bool())
        val finish = Output(Bool())
        // val inp1_ld_event = Output(Bool())
        // val inp2_ld_event = Output(Bool())
        // val aff_ld_event = Output(Bool())
        // val cfg_ld_event = Output(Bool())
        val out1_wr_event = if(hasOut1) Some(Output(Bool())) else None
        val out2_wr_event = if(hasOut2) Some(Output(Bool())) else None
        // val alu_lp_event = Output(Bool())
        // val gem_lp_event = Output(Bool())
        // val idle_cp_event = Output(Bool())
    })

    io.aff.tieoffWrite()
    io.aff.tieoffRead()    

    io.cfg.tieoffWrite()
    io.cfg.tieoffRead()

    if(hasIn1){
        // io.inp1.get.tieoffRead()
        io.inp1.get.tieoffWrite()        
    }

    if(hasIn2){
        // io.inp2.get.tieoffRead()
        io.inp2.get.tieoffWrite()        
    }

    if(hasIn3){
        io.inp3.get.tieoffWrite()        
    }

    if(hasIn4){
        io.inp4.get.tieoffWrite()        
    }

    if(hasOut1){
        io.out1.get.tieoffWrite()
        // io.out1.get.tieoffRead()        
    }


    if(hasOut2){
        io.out2.get.tieoffWrite()
        // io.out2.get.tieoffRead()        
    }

    val sIdle :: sLoadAff :: sWaitLoadAff :: sLoadCfg :: sWaitLoadCfg :: sExe :: sWaitCompDone :: Nil = Enum(7)
    val state = RegInit(sIdle)

    val flush = WireInit(true.B)
    flush := state === sExe//ShiftRegister((state === sExe), p(CoreKey).accessParams.rmeDataDeleay, en = true.B) //state === sExe
    val cycleCount = RegInit(0.U(cycleCountBits.W))
    when(flush){
        cycleCount := 0.U
    }.elsewhen(state === sWaitCompDone){
        cycleCount := cycleCount + 1.U
    }


    val configureCycleCount = RegInit(0.U(log2Ceil(cfgMemDepth).W))
    when((state === sLoadAff) || (state === sLoadCfg)){
        configureCycleCount := 0.U
    }.elsewhen((state === sWaitLoadAff) || (state === sWaitLoadCfg)){
        configureCycleCount := configureCycleCount + 1.U
    }

    val dec = Module(new ComputeDecode)
    val inst_q = Module(new SyncQueue(UInt(INST_BITS.W), p(CoreKey).instQueueEntries))
    dec.io.inst := inst_q.io.deq.bits

    val affAddrGen = Module(new AffineCtrl(1, log2Ceil(cfgMemDepth), log2Ceil(cfgMemDepth)))
    val cfgAddrGen = Module(new AffineCtrl(1, log2Ceil(cfgMemDepth), log2Ceil(cfgMemDepth)))

    val cmpDec = inst_q.io.deq.bits.asTypeOf(new CMPDecode)

    val affZeroAddrValid = ShiftRegister((state === sLoadAff), 1, en = true.B)
    val cfgZeroAddrValid = ShiftRegister((state === sLoadCfg), 1, en = true.B)
    val affAddrSizeisOne = (cmpDec.aff_size < 2.U)
    val cfgAddrSizeisOne = (cmpDec.cfg_size < 2.U)
    val affZeroAddrDone = ShiftRegister((state === sLoadAff), p(CoreKey).accessParams.rmeDataDeleay, en = true.B)
    val cfgZeroAddrDone = ShiftRegister((state === sLoadCfg), p(CoreKey).accessParams.rmeDataDeleay, en = true.B)

    affAddrGen.io.valid := io.affCfg.ready
    affAddrGen.io.schEnable := (state === sWaitLoadAff) && (!affAddrSizeisOne) //|| io.affCfg.ready
    affAddrGen.io.flush := (state === sLoadAff)
    affAddrGen.io.cycleCount := configureCycleCount
    affAddrGen.config.addrStrides(0) := 1.U
    affAddrGen.config.addrStartAddr := cmpDec.aff_sram_offset
    affAddrGen.config.forRange(0) := cmpDec.aff_size - 2.U
    affAddrGen.config.forDimensionality := 1.U
    affAddrGen.config.schStrides(0) := (p(CoreKey).accessParams.rmeDataDeleay).U
    affAddrGen.config.schStartAddr := 1.U
    io.aff.rd.idx.bits := Mux(affAddrSizeisOne, cmpDec.aff_sram_offset, affAddrGen.io.addrOut)
    io.aff.rd.idx.valid := Mux(affAddrSizeisOne, affZeroAddrValid, affAddrGen.io.outValid)

    io.affCfg.valid := io.aff.rd.data.valid
    io.affCfg.bits := io.aff.rd.data.bits(0)

    io.affEn := (state === sWaitLoadAff)

    val loadAffDone = Mux(affAddrSizeisOne, affZeroAddrDone, affAddrGen.io.done)
    val loadAffDonePip = ShiftRegister(loadAffDone, 8+p(CoreKey).accessParams.rmeDataDeleay, en = true.B)

    cfgAddrGen.io.valid := io.compCfg.ready
    cfgAddrGen.io.schEnable := (state === sWaitLoadCfg) && (!cfgAddrSizeisOne)//|| io.affCfg.ready
    cfgAddrGen.io.flush := (state === sLoadCfg)
    cfgAddrGen.io.cycleCount := configureCycleCount
    cfgAddrGen.config.addrStrides(0) := 1.U
    cfgAddrGen.config.addrStartAddr := cmpDec.cfg_sram_offset
    cfgAddrGen.config.forRange(0) := cmpDec.cfg_size - 2.U
    cfgAddrGen.config.forDimensionality := 1.U
    cfgAddrGen.config.schStrides(0) := (p(CoreKey).accessParams.rmeDataDeleay).U
    cfgAddrGen.config.schStartAddr := 1.U

    io.cfg.rd.idx.bits := Mux(cfgAddrSizeisOne, cmpDec.cfg_sram_offset, cfgAddrGen.io.addrOut)
    io.cfg.rd.idx.valid := Mux(cfgAddrSizeisOne, cfgZeroAddrValid, cfgAddrGen.io.outValid)

    io.compCfg.valid := io.cfg.rd.data.valid
    io.compCfg.bits := io.cfg.rd.data.bits(0)
    io.cfgEn := (state === sWaitLoadCfg)
    val loadCfgDone = Mux(cfgAddrSizeisOne, cfgZeroAddrDone, cfgAddrGen.io.done)
    val loadCfgDonePip = ShiftRegister(loadCfgDone, 8+p(CoreKey).accessParams.rmeDataDeleay, en = true.B)
    val s = Seq.tabulate(2)(_ =>
        Module(new Semaphore(counterBits = 8, counterInitValue = 0)))

    val start = WireInit(false.B)
    val sprev = inst_q.io.deq.valid & Mux(dec.io.pop_prev, s(0).io.sready, true.B)
    val snext = inst_q.io.deq.valid & Mux(dec.io.pop_next, s(1).io.sready, true.B)
    start := snext & sprev

    val inp1AddrState = RegInit(false.B)
    val inp2AddrState = RegInit(false.B)
    val inp3AddrState = RegInit(false.B)
    val inp4AddrState = RegInit(false.B)
    val out1AddrRdState = RegInit(false.B)
    val out2AddrRdState = RegInit(false.B)
    val out1AddrWrState = RegInit(false.B)
    val out2AddrWrState = RegInit(false.B)
    // io.inp1AddrDone.zip(inp1AddrState).foreach { 
    //     case (done, state) =>
        
    // }

    when(io.inp1AddrDone.getOrElse(false.B)){
        inp1AddrState := true.B
    }.elsewhen(flush){
        inp1AddrState := false.B
    }
    when(io.inp2AddrDone.getOrElse(false.B)){
        inp2AddrState := true.B
    }.elsewhen(flush){
        inp2AddrState := false.B
    }    
    when(io.inp3AddrDone.getOrElse(false.B)){
        inp3AddrState := true.B
    }.elsewhen(flush){
        inp3AddrState := false.B
    }
    when(io.inp4AddrDone.getOrElse(false.B)){
        inp4AddrState := true.B
    }.elsewhen(flush){
        inp4AddrState := false.B
    }    



    when(io.out1AddrRdDone.getOrElse(false.B)){
        out1AddrRdState := true.B
    }.elsewhen(flush){
        out1AddrRdState := false.B
    }
    when(io.out1AddrWrDone.getOrElse(false.B)){
        out1AddrWrState := true.B
    }.elsewhen(flush){
        out1AddrWrState := false.B
    }
    when(io.out2AddrRdDone.getOrElse(false.B)){
        out2AddrRdState := true.B
    }.elsewhen(flush){
        out2AddrRdState := false.B
    }

    when(io.out2AddrWrDone.getOrElse(false.B)){
        out2AddrWrState := true.B
    }.elsewhen(flush){
        out2AddrWrState := false.B
    }

    val isOut1Data = dec.io.isOut1ToInp1 | dec.io.isOut1ToOut1
    val isOut2Data = dec.io.isOut2ToInp2 | dec.io.isOut2ToOut2
    val compDone = ((dec.io.isLoadInp1 & inp1AddrState) || (!dec.io.isLoadInp1 & !inp1AddrState))   &
                   ((dec.io.isLoadInp2 & inp2AddrState) || (!dec.io.isLoadInp2 & !inp2AddrState))    &
                   ((dec.io.isLoadInp1 & inp3AddrState) || (!dec.io.isLoadInp3 & !inp3AddrState))   &
                   ((dec.io.isLoadInp2 & inp4AddrState) || (!dec.io.isLoadInp4 & !inp4AddrState))    &
                   ((dec.io.isLoadOut1 & out1AddrRdState) || (!dec.io.isLoadOut1 & !out1AddrRdState))  &
                   ((dec.io.isLoadOut2 & out2AddrRdState) || (!dec.io.isLoadOut2 & !out2AddrRdState))  &
                          ((isOut1Data & out1AddrWrState) || (!isOut1Data & !out1AddrWrState))          &
                          ((isOut2Data & out2AddrWrState) || (!isOut2Data & !out2AddrWrState))


    // control
    switch(state) {
        is(sIdle) {
            when(start) {
                when(dec.io.isLoadAff) {
                state := sLoadAff
                }.otherwise {
                    state := sExe
                }
            }
        }
        is(sLoadAff) {
            state := sWaitLoadAff
        }
        is(sWaitLoadAff){
            when(loadAffDonePip) {
                when(dec.io.isLoadCfg) {
                    state := sLoadCfg
                }.otherwise {
                    state := sExe
                }
            }
        }
        is(sLoadCfg) {
            state := sWaitLoadCfg
        }
        is(sWaitLoadCfg){
            when(loadCfgDonePip) {
                state := sExe
            }
        }
        is(sExe) {
            state := sWaitCompDone
        }        
        is(sWaitCompDone){
            when(compDone) {
                state := sIdle
            }            
        }

    }

    // instructions
    inst_q.io.enq <> io.inst
    inst_q.io.deq.ready := (state === sWaitCompDone & compDone)

    hasIn1 match{
        case true => io.in1En.get := state === sWaitCompDone &  dec.io.isLoadInp1
        case _ => None
    }
    hasIn2 match{
        case true => io.in2En.get := state === sWaitCompDone &  dec.io.isLoadInp2
        case _ => None
    }

    hasIn3 match{
        case true => io.in3En.get := state === sWaitCompDone &  dec.io.isLoadInp3
        case _ => None
    }
    hasIn4 match{
        case true => io.in4En.get := state === sWaitCompDone &  dec.io.isLoadInp4
        case _ => None
    }

    hasOut1 match{
        case true => {
            io.out1WrEn.get := state === sWaitCompDone &  dec.io.isOut1ToOut1
            io.out1RdEn.get := state === sWaitCompDone &  dec.io.isLoadOut1
        }
        case _ => None
    }
    
    hasOut2 match{
        case true => { 
            io.out2WrEn.get := state === sWaitCompDone &  dec.io.isOut2ToOut2 
            io.out2RdEn.get := state === sWaitCompDone &  dec.io.isLoadOut2
        }
        case _ => None
    }

    io.flush := flush
    io.cycleCount := cycleCount
    // io.compEnable := (state === sWaitCompDone) || (state === sWaitLoadCfg)


    hasOut1 match{
        case true => io.out1_wr_event.get := io.out1WrIdx.get.valid & io.out1Wrdata.get.valid
        case _ => None
    }

    hasOut2 match{
        case true => io.out2_wr_event.get := io.out2WrIdx.get.valid & io.out2Wrdata.get.valid
        case _ => None
    }

    when(state === sWaitCompDone){
        if(supportOut_to_Inp & hasIn1 & hasOut1){
            when(dec.io.isOut1ToInp1){
                io.inp1.get.wr.valid := io.out1WrIdx.get.valid
                io.inp1.get.wr.bits.idx := io.out1WrIdx.get.bits
                io.inp1.get.wr.bits.data := io.out1Wrdata.get.bits

            }.elsewhen(dec.io.isOut1ToOut1){
                io.out1.get.wr.valid := io.out1WrIdx.get.valid
                io.out1.get.wr.bits.idx := io.out1WrIdx.get.bits
                io.out1.get.wr.bits.data := io.out1Wrdata.get.bits
            }
        }else if(hasOut1){
            io.out1.get.wr.valid := io.out1WrIdx.get.valid & io.out1Wrdata.get.valid
            io.out1.get.wr.bits.idx := io.out1WrIdx.get.bits
            io.out1.get.wr.bits.data := io.out1Wrdata.get.bits
        }
    }

    when(state === sWaitCompDone){
        if(supportOut_to_Inp & hasOut2 & hasIn2){
            when(dec.io.isOut2ToInp2){
                io.inp2.get.wr.valid := io.out2WrIdx.get.valid & io.out2Wrdata.get.valid
                io.inp2.get.wr.bits.idx := io.out2WrIdx.get.bits
                io.inp2.get.wr.bits.data := io.out2Wrdata.get.bits
            }.elsewhen(dec.io.isOut2ToOut2){
                io.out2.get.wr.valid := io.out2WrIdx.get.valid & io.out2Wrdata.get.valid
                io.out2.get.wr.bits.idx := io.out2WrIdx.get.bits
                io.out2.get.wr.bits.data := io.out2Wrdata.get.bits
            }
        }else if(hasOut2){
            io.out2.get.wr.valid := io.out2WrIdx.get.valid & io.out2Wrdata.get.valid
            io.out2.get.wr.bits.idx := io.out2WrIdx.get.bits
            io.out2.get.wr.bits.data := io.out2Wrdata.get.bits
        }
    }


    hasIn1 match{
        case true => {
            io.inp1data.get <> io.inp1.get.rd.data
            io.inp1.get.rd.idx <> io.inp1Idx.get
        }
        case _ => None
    }

    hasIn2 match{
        case true => {
            io.inp2data.get <> io.inp2.get.rd.data
            io.inp2.get.rd.idx <> io.inp2Idx.get
        }
        case _ => None
    }

    hasIn3 match{
        case true => {
            io.inp3data.get <> io.inp3.get.rd.data
            io.inp3.get.rd.idx <> io.inp3Idx.get
        }
        case _ => None
    }

    hasIn4 match{
        case true => {
            io.inp4data.get <> io.inp4.get.rd.data
            io.inp4.get.rd.idx <> io.inp4Idx.get
        }
        case _ => None
    }

    hasOut1 match{
        case true => {
            io.out1Rddata.get <> io.out1.get.rd.data
            io.out1.get.rd.idx <> io.out1RdIdx.get
            // dontTouch(io.out1Rddata.get)
        }
        case _ => None
    }

    hasOut2 match{
        case true => {
            io.out2Rddata.get <> io.out2.get.rd.data
            io.out2.get.rd.idx <> io.out2RdIdx.get
        }
        case _ => None
    }

    // semaphore
    s(0).io.spost := io.i_post(0)
    s(1).io.spost := io.i_post(1)
    s(0).io.swait := dec.io.pop_prev & (state === sIdle & start)
    s(1).io.swait := dec.io.pop_next & (state === sIdle & start)
    io.o_post(0) := dec.io.push_prev & (state === sWaitCompDone & compDone)
    io.o_post(1) := dec.io.push_next & (state === sWaitCompDone & compDone)

    // finish
    io.finish := state === sExe & dec.io.isFinish

    // Post process
    def postprocess(): Unit = {
        print(this)
    }
}

object GenComputerModule extends App{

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

  (new chisel3.stage.ChiselStage).emitVerilog(new Compute(node))
}