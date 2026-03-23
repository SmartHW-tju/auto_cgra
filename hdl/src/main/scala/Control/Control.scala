package rsat.ctrl

import rsat.top.dsl.IRPrintable
import rsat.util.config._
import rsat.ctrl.bundle.ctrl._
import rsat.axi.AXILiteClient
import rsat.util.RegUtil.RegNextN

import chisel3.util._
import chisel3._

import scala.collection.mutable
/** Control Registers.
 *
 * This unit provides control registers (32 and 64 bits) to be used by a control'
 * unit, typically a host processor. These registers are read-only by the core
 * at the moment but this will likely change once we add support to general purpose
 * registers that could be used as event counters by the Core unit.
 */
class Control(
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

  val allPtrs =  1 + 4 + 2 + 2 // 1 +  nInput + 2 + nOutput

  val cp = p(CoreKey).ctrlParams
  val mp = p(CoreKey).memParams
  val hp = p(CoreKey).hostParams

  val io = IO(new Bundle {
    val host = new AXILiteClient(p(CoreKey).hostParams)
    val Ctrl = new CtrlMaster(allPtrs)
  })

  val ap_start = RegInit(false.B)
  val auto_restart = RegInit(false.B)
  val ap_idle = RegInit(true.B)
  val ap_done = RegInit(false.B)
  val ap_ready = RegInit(false.B)
  val ap_start_r = RegNext(ap_start)
  val ap_start_pulse = ap_start & !ap_start_r

  val gie = RegInit(false.B)
  val ier = RegInit(VecInit(Seq.fill(2)(false.B)))
  val isr = RegInit(VecInit(Seq.fill(2)(false.B)))

  ap_done := io.Ctrl.finish
  // val ap_done_lat2 = RegNextN(ap_done, 1, List(ap_done)).last
  // ap_idle := io.Ctrl.idle
  io.Ctrl.start := ap_start
  ap_ready := io.Ctrl.idle

  when(ap_done){
    ap_idle := true.B
  }.elsewhen(ap_start_pulse){
    ap_idle := false.B
  }.otherwise{
    ap_idle := ap_idle
  }


  // Write control (AW, W, B)
  val waddr = RegInit("h_fff".U(hp.addrBits.W)) // init with invalid address
  val wdata = io.host.w.bits.data
  val sWriteAddress :: sWriteData :: sWriteResponse :: Nil = Enum(3)
  val wstate = RegInit(sWriteAddress)

  // read control (AR, R)
  val sReadAddress :: sReadData :: Nil = Enum(2)
  val rstate = RegInit(sReadAddress)
  val rdata = RegInit(0.U(cp.regBits.W)) // RegInit(VecInit(Seq.fill(cp.regBits)(false.B)))

  // registers
  val nPtrs = if (mp.addrBits == 32) allPtrs else 2 * allPtrs
  // val nSize = if (mp.addrBits == 32) cp.nSize else 2 * cp.nSize
  val nTotal = cp.nCtrl + cp.nECnt + cp.nVals + nPtrs + cp.nUCnt //+ nSize


//------------------------Address Info-------------------
/** the control requirements for XRT-Managed Kernels */
// 0x00 : Control signals
//        bit 0  - ap_start (Read/Write/COH)
//        bit 1  - ap_done (Read/COR)
//        bit 2  - ap_idle (Read)
//        bit 3  - ap_ready (Read)
//        bit 7  - auto_restart (Read/Write)
//        others - reserved
// 0x04 : Global Interrupt Enable Register
//        bit 0  - Global Interrupt Enable (Read/Write)
//        others - reserved
// 0x08 : IP Interrupt Enable Register (Read/Write)
//        bit 0  - Channel 0 (ap_done)
//        bit 1  - Channel 1 (ap_ready)
//        others - reserved
// 0x0c : IP Interrupt Status Register (Read/TOW)
//        bit 0  - Channel 0 (ap_done)
//        bit 1  - Channel 1 (ap_ready)
//        others - reserved
// (SC = Self Clear, COR = Clear on Read, TOW = Toggle on Write, COH = Clear on Handshake)

  val ADDR_AP_CTRL = RegInit(0.U(mp.addrBits.W))
  val ADDR_GIE     = RegInit("h04".U(mp.addrBits.W))
  val ADDR_IER     = RegInit("h08".U(mp.addrBits.W))
  val ADDR_ISR     = RegInit("h0c".U(mp.addrBits.W))

  val reg = Seq.fill(nTotal)(RegInit(0.U(cp.regBits.W)))  //(RegInit(VecInit(Seq.fill(cp.regBits)(false.B))))
  val addr = Seq.tabulate(nTotal)(_ * 4)
  val reg_map = (addr zip reg) map { case (a, r) => a.U -> r }

  val vo = cp.nCtrl 
  val eo = vo + cp.nVals
  val uo = eo + cp.nECnt
  val po = uo + cp.nUCnt

  // 0 - > 3 control register
  // eo -> eo + cp.nECnt = vo ecnt register
  // vo -> vo + cp.nVals = uo vals register
  // uo -> uo + cp.nUCnt = po ucnt register
  // po -> po + nPtrs + nval  ptrs register & size register

  switch(wstate) {
    is(sWriteAddress) {
      when(io.host.aw.valid) {
        wstate := sWriteData
      }
    }
    is(sWriteData) {
      when(io.host.w.valid) {
        wstate := sWriteResponse
      }
    }
    is(sWriteResponse) {
      when(io.host.b.ready) {
        wstate := sWriteAddress
      }
    }
  }

  when(io.host.aw.fire()) { waddr := io.host.aw.bits.addr }

  io.host.aw.ready := wstate === sWriteAddress
  io.host.w.ready := wstate === sWriteData
  io.host.b.valid := wstate === sWriteResponse
  io.host.b.bits.resp := 0.U
  

  switch(rstate) {
    is(sReadAddress) {
      when(io.host.ar.valid) {
        rstate := sReadData
      }
    }
    is(sReadData) {
      when(io.host.r.ready) {
        rstate := sReadAddress
      }
    }
  }

  io.host.ar.ready := rstate === sReadAddress
  io.host.r.valid := rstate === sReadData
  io.host.r.bits.data := rdata.asUInt
  io.host.r.bits.resp := 0.U

  val wstrb = io.host.w.bits.strb

  //ap_start
  when(io.host.w.fire() && waddr === ADDR_AP_CTRL && wstrb(0) && wdata(0)){
    ap_start := true.B
  }.elsewhen(ap_ready){
    ap_start := auto_restart
  }

  //ap_done
  when(io.host.w.fire() && io.host.ar.bits.addr === ADDR_AP_CTRL){
    ap_done := false.B
  }


  //autorestart
  when(io.host.w.fire() && waddr === ADDR_AP_CTRL && wstrb(0)){
    auto_restart := wdata(7)
  }

  val control_data = ((ap_start).asUInt() | (ap_done << 1).asUInt() | (ap_idle << 2).asUInt() | (ap_ready << 3).asUInt() | (auto_restart << 7).asUInt())
  reg(0) := control_data

  // Global Interrupt Enable
  when(io.host.w.fire() && waddr === ADDR_GIE && wstrb(0)) {
    gie := wdata(0)
  }
  reg(1) := gie

  // IP Interrupt Enable
  when(io.host.w.fire() && waddr === ADDR_IER && wstrb(0)) {
    ier(1) := wdata(1)
    ier(0) := wdata(0)
  }
  reg(2) := ier.asUInt

  // IP Interrupt Status
  when(io.Ctrl.finish){
    isr(0) := 1.U
  }.elsewhen(io.host.w.fire() && waddr === ADDR_ISR && wstrb(0)) {
    isr(0) := isr(0) ^ wdata(0)
  }
  when(ap_ready){
    isr(1) := 1.U
  }.elsewhen(io.host.w.fire() && waddr === ADDR_ISR && wstrb(0)) {
    isr(1) := isr(1) ^ wdata(1)
  }
  reg(3) := isr.asUInt

  io.host.interrupt := gie & (isr.asUInt.orR)

  for (i <- 0 until (cp.nVals)) {
    when(io.host.w.fire() && addr(vo + i).U === waddr) {
      reg(vo + i) := wdata
    }
  }

  for (i <- 0 until cp.nECnt) {
    when(io.Ctrl.ecnt(i).valid) {
      reg(eo + i) := io.Ctrl.ecnt(i).bits
    }.elsewhen(io.host.w.fire() && addr(eo + i).U === waddr) {
      reg(eo + i) := wdata
    }
  }

  for (i <- 0 until cp.nUCnt) {
    when(io.Ctrl.ucnt(i).valid) {
      reg(uo + i) := io.Ctrl.ucnt(i).bits
    }.elsewhen(io.host.w.fire() && addr(uo + i).U === waddr) {
      reg(uo + i) := wdata
    }
  }


  for (i <- 0 until (nPtrs)) {
    when(io.host.w.fire() && addr(po + i).U === waddr) {
      reg(po + i) := wdata
    }
  }

  when(io.host.ar.fire()) {
    rdata := MuxLookup(io.host.ar.bits.addr, 0.U, reg_map)
  }


  for (i <- 0 until cp.nVals) {
      io.Ctrl.vals(i) := reg(vo + i)
  }

  if (mp.addrBits == 32) { // 32-bit pointers
    for (i <- 0 until nPtrs) {
      io.Ctrl.ptrs(i) := reg(po + i)
    }
  } else { // 64-bits pointers
    for (i <- 0 until (nPtrs / 2)) {
      io.Ctrl.ptrs(i) := Cat(reg(po + 2 * i + 1), reg(po + 2 * i))
    }
  }

  // if (mp.addrBits == 32) { // 32-bit pointers
  //   for (i <- 0 until nSize) {
  //     io.Ctrl.size(i) := reg(so + i)
  //   }
  // } else { // 64-bits pointers
  //   for (i <- 0 until (nSize / 2)) {
  //     io.Ctrl.size(i) := Cat(reg(so + 2 * i + 1), reg(so + 2 * i))
  //   }
  // }

  // Post process
  def postprocess(): Unit = {
    print(this)
  }
}
