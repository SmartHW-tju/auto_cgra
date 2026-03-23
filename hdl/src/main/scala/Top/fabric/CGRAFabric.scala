package rsat.top

import chisel3._
import chisel3.util._
import scala.collection.mutable

import rsat.top.dsl.IRPrintable
import rsat.top.util.Encoding._
import rsat.util.config._
import rsat.axi._
import rsat.ctrl._
import rsat.mem._
import rsat.comp._
import rsat.comp.module._
import rsat.ctrl.bundle._
import rsat.mem.bundle._
import rsat.comp.bundle._
import rsat.ctrl.bundle.me._
import rsat.ctrl.bundle.ctrl._
import rsat.top.config.DefaultConfig
import rsat.IR.IRreader.readIR

class DefualtCGRAFabric(prop:mutable.Map[String, Any], debug: Boolean = false)(implicit val p: Parameters) extends Module
  with IRPrintable {
  // add the initial property
  apply(prop)
  val io = IO(new Bundle {
    val host = new AXILiteClient(p(CoreKey).hostParams)
    val mem = new AXIMaster(p(CoreKey).memParams)
  })

  val ctrl = Module(new Control(prop, debug))
  val rme = Module(new MemEngine(prop, debug))
  val core = Module(new Core(prop, debug))

  core.io.ctrl <> ctrl.io.Ctrl
  rme.io.rme <> core.io.rme
  ctrl.io.host <> io.host
  io.mem <> rme.io.mem

  override def postprocess(): Unit = {
    core.postprocess()
    apply(core.getProps)}
}

// class DefualtVitisCGRAFabric(prop:mutable.Map[String, Any], debug: Boolean = false)(implicit val p: Parameters) extends Module
//   with IRPrintable {
//   // add the initial property
//   apply(prop)

//   val vp = p(CoreKey).ctrlParams
//   val mp = p(CoreKey).memParams
//   val start = Input(Bool())
//   val finish = Output(Bool())
//   val idle = Output(Bool())

//   val io = IO(new Bundle {
//     val ap_start = IO(Input(Bool()))
//     val ap_idle  = IO(Output(Bool()))
//     val ap_done  = IO(Output(Bool()))
//     val ap_ready = IO(Output(Bool()))
    
//     val ins_count = Input(UInt(vp.regBits.W))
//     val ins_baddr = Input(UInt(mp.addrBits.W))
//     val aff_baddr = Input(UInt(mp.addrBits.W))
//     val cfg_baddr = Input(UInt(mp.addrBits.W))
//     val inp1_baddr = Input(UInt(mp.addrBits.W))
//     val inp2_baddr = Input(UInt(mp.addrBits.W))
//     val out1_baddr = Input(UInt(mp.addrBits.W))
//     val out2_baddr = Input(UInt(mp.addrBits.W))
//     // val event_nt = Output(UInt(vp.regBits.W))
//     // val EventCounters_e = Output(UInt(vp.regBits.W))
//     // val EventCounters_u = Output(UInt(vp.regBits.W))
//     val ecnt = Vec(vp.nECnt, Flipped(ValidIO(UInt(vp.regBits.W))))
//     val ucnt = Vec(vp.nUCnt, Flipped(ValidIO(UInt(vp.regBits.W))))
//     val mem = new AXIMaster(p(CoreKey).memParams)
//   })

//   val rme = Module(new MemEngine(prop, debug))
//   val core = Module(new Core(prop, debug))

//   val start = Input(Bool())
// core.io.ctrl.finish = Output(Bool())
// core.io.ctrl.idle = Output(Bool())
// core.io.ctrl.ecnt = Vec(vp.nECnt, ValidIO(UInt(vp.regBits.W)))
// core.io.ctrl.vals = Input(Vec(vp.nVals, UInt(vp.regBits.W)))
// core.io.ctrl.ptrs = Input(Vec(allPtrs, UInt(mp.addrBits.W)))
// core.io.ctrl.size = Input(Vec(vp.nSize, UInt(mp.addrBits.W)))
// core.io.ctrl.ucnt = Vec(vp.nUCnt, ValidIO(UInt(vp.regBits.W)))
//   core.io.ctrl.start := io.ap_start
//   core.io.ctrl.ecnt <> io.ecnt
//   core.io.ctrl.ucnt <> io.ucnt
//   core.io.ctrl <> ctrl.io.Ctrl
//   rme.io.rme <> core.io.rme
//   io.mem <> rme.io.mem

//   override def postprocess(): Unit = {}
// }


// XilinxCGRAFabric
class XilinxCGRAFabric(prop:mutable.Map[String, Any], debug: Boolean = false)(implicit val p: Parameters) extends RawModule
  with IRPrintable {
  // add the initial property
  apply(prop)

  val hp = p(CoreKey).hostParams
  val mp = p(CoreKey).memParams

  val ap_clk = IO(Input(Clock()))
  val ap_rst_n = IO(Input(Bool()))
  val m_axi_gmem = IO(new XilinxAXIMaster(mp))
  val s_axi_control = IO(new XilinxAXILiteClient(hp))
  val interrupt = IO(Output(Bool()))

  val cgra = withClockAndReset(clock = ap_clk, reset = ~ap_rst_n) {
    Module(new DefualtCGRAFabric(prop))
  }
  // memory
  m_axi_gmem.AWVALID := cgra.io.mem.aw.valid
  cgra.io.mem.aw.ready := m_axi_gmem.AWREADY
  m_axi_gmem.AWADDR := cgra.io.mem.aw.bits.addr
  m_axi_gmem.AWID := cgra.io.mem.aw.bits.id
  m_axi_gmem.AWUSER := cgra.io.mem.aw.bits.user
  m_axi_gmem.AWLEN := cgra.io.mem.aw.bits.len
  m_axi_gmem.AWSIZE := cgra.io.mem.aw.bits.size
  m_axi_gmem.AWBURST := cgra.io.mem.aw.bits.burst
  m_axi_gmem.AWLOCK := cgra.io.mem.aw.bits.lock
  m_axi_gmem.AWCACHE := cgra.io.mem.aw.bits.cache
  m_axi_gmem.AWPROT := cgra.io.mem.aw.bits.prot
  m_axi_gmem.AWQOS := cgra.io.mem.aw.bits.qos
  m_axi_gmem.AWREGION := cgra.io.mem.aw.bits.region

  m_axi_gmem.WVALID := cgra.io.mem.w.valid
  cgra.io.mem.w.ready := m_axi_gmem.WREADY
  m_axi_gmem.WDATA := cgra.io.mem.w.bits.data
  m_axi_gmem.WSTRB := cgra.io.mem.w.bits.strb
  m_axi_gmem.WLAST := cgra.io.mem.w.bits.last
  m_axi_gmem.WID := cgra.io.mem.w.bits.id
  m_axi_gmem.WUSER := cgra.io.mem.w.bits.user

  cgra.io.mem.b.valid := m_axi_gmem.BVALID
  m_axi_gmem.BREADY := cgra.io.mem.b.valid
  cgra.io.mem.b.bits.resp := m_axi_gmem.BRESP
  cgra.io.mem.b.bits.id := m_axi_gmem.BID
  cgra.io.mem.b.bits.user := m_axi_gmem.BUSER

  m_axi_gmem.ARVALID := cgra.io.mem.ar.valid
  cgra.io.mem.ar.ready := m_axi_gmem.ARREADY
  m_axi_gmem.ARADDR := cgra.io.mem.ar.bits.addr
  m_axi_gmem.ARID := cgra.io.mem.ar.bits.id
  m_axi_gmem.ARUSER := cgra.io.mem.ar.bits.user
  m_axi_gmem.ARLEN := cgra.io.mem.ar.bits.len
  m_axi_gmem.ARSIZE := cgra.io.mem.ar.bits.size
  m_axi_gmem.ARBURST := cgra.io.mem.ar.bits.burst
  m_axi_gmem.ARLOCK := cgra.io.mem.ar.bits.lock
  m_axi_gmem.ARCACHE := cgra.io.mem.ar.bits.cache
  m_axi_gmem.ARPROT := cgra.io.mem.ar.bits.prot
  m_axi_gmem.ARQOS := cgra.io.mem.ar.bits.qos
  m_axi_gmem.ARREGION := cgra.io.mem.ar.bits.region

  cgra.io.mem.r.valid := m_axi_gmem.RVALID
  m_axi_gmem.RREADY := cgra.io.mem.r.ready
  cgra.io.mem.r.bits.data := m_axi_gmem.RDATA
  cgra.io.mem.r.bits.resp := m_axi_gmem.RRESP
  cgra.io.mem.r.bits.last := m_axi_gmem.RLAST
  cgra.io.mem.r.bits.id := m_axi_gmem.RID
  cgra.io.mem.r.bits.user := m_axi_gmem.RUSER

  // host
  cgra.io.host.aw.valid := s_axi_control.AWVALID
  s_axi_control.AWREADY := cgra.io.host.aw.ready
  cgra.io.host.aw.bits.addr := s_axi_control.AWADDR

  cgra.io.host.w.valid := s_axi_control.WVALID
  s_axi_control.WREADY := cgra.io.host.w.ready
  cgra.io.host.w.bits.data := s_axi_control.WDATA
  cgra.io.host.w.bits.strb := s_axi_control.WSTRB

  s_axi_control.BVALID := cgra.io.host.b.valid
  cgra.io.host.b.ready := s_axi_control.BREADY
  s_axi_control.BRESP := cgra.io.host.b.bits.resp

  cgra.io.host.ar.valid := s_axi_control.ARVALID
  s_axi_control.ARREADY := cgra.io.host.ar.ready
  cgra.io.host.ar.bits.addr := s_axi_control.ARADDR

  s_axi_control.RVALID := cgra.io.host.r.valid
  cgra.io.host.r.ready := s_axi_control.RREADY
  s_axi_control.RDATA := cgra.io.host.r.bits.data
  s_axi_control.RRESP := cgra.io.host.r.bits.resp

  interrupt := cgra.io.host.interrupt

  override def desiredName = "cgra"
  override def postprocess(): Unit = {
    cgra.postprocess()
    apply(cgra.getProps)
  }

  printIR("IR/" + getPropByKey("name").toString, "json","yaml")

}
// class XilinxCGRAFabric(prop:mutable.Map[String, Any], debug: Boolean = false)(implicit val p: Parameters) extends RawModule
//   with IRPrintable {
//   // add the initial property
//   apply(prop)

//   val hp = p(CoreKey).hostParams
//   val mp = p(CoreKey).memParams

//   val ap_clk   = IO(Input(Clock()))
//   val reset_asyncReset = Wire(new AsyncReset)  
//   val m_axi_gmem = IO(new XilinxAXIMaster(mp))

//   val kernel = withClockAndReset(ap_clk, reset_asyncReset)(Module(new VecAdd))

//   val cgra = withClockAndReset(clock = ap_clk, reset = ~ap_rst_n) {
//     Module(new DefualtCGRAFabric(prop))
//   }
//   // memory
//   m_axi_gmem.AWVALID := cgra.io.mem.aw.valid
//   cgra.io.mem.aw.ready := m_axi_gmem.AWREADY
//   m_axi_gmem.AWADDR := cgra.io.mem.aw.bits.addr
//   m_axi_gmem.AWID := cgra.io.mem.aw.bits.id
//   m_axi_gmem.AWUSER := cgra.io.mem.aw.bits.user
//   m_axi_gmem.AWLEN := cgra.io.mem.aw.bits.len
//   m_axi_gmem.AWSIZE := cgra.io.mem.aw.bits.size
//   m_axi_gmem.AWBURST := cgra.io.mem.aw.bits.burst
//   m_axi_gmem.AWLOCK := cgra.io.mem.aw.bits.lock
//   m_axi_gmem.AWCACHE := cgra.io.mem.aw.bits.cache
//   m_axi_gmem.AWPROT := cgra.io.mem.aw.bits.prot
//   m_axi_gmem.AWQOS := cgra.io.mem.aw.bits.qos
//   m_axi_gmem.AWREGION := cgra.io.mem.aw.bits.region

//   m_axi_gmem.WVALID := cgra.io.mem.w.valid
//   cgra.io.mem.w.ready := m_axi_gmem.WREADY
//   m_axi_gmem.WDATA := cgra.io.mem.w.bits.data
//   m_axi_gmem.WSTRB := cgra.io.mem.w.bits.strb
//   m_axi_gmem.WLAST := cgra.io.mem.w.bits.last
//   m_axi_gmem.WID := cgra.io.mem.w.bits.id
//   m_axi_gmem.WUSER := cgra.io.mem.w.bits.user

//   cgra.io.mem.b.valid := m_axi_gmem.BVALID
//   m_axi_gmem.BREADY := cgra.io.mem.b.valid
//   cgra.io.mem.b.bits.resp := m_axi_gmem.BRESP
//   cgra.io.mem.b.bits.id := m_axi_gmem.BID
//   cgra.io.mem.b.bits.user := m_axi_gmem.BUSER

//   m_axi_gmem.ARVALID := cgra.io.mem.ar.valid
//   cgra.io.mem.ar.ready := m_axi_gmem.ARREADY
//   m_axi_gmem.ARADDR := cgra.io.mem.ar.bits.addr
//   m_axi_gmem.ARID := cgra.io.mem.ar.bits.id
//   m_axi_gmem.ARUSER := cgra.io.mem.ar.bits.user
//   m_axi_gmem.ARLEN := cgra.io.mem.ar.bits.len
//   m_axi_gmem.ARSIZE := cgra.io.mem.ar.bits.size
//   m_axi_gmem.ARBURST := cgra.io.mem.ar.bits.burst
//   m_axi_gmem.ARLOCK := cgra.io.mem.ar.bits.lock
//   m_axi_gmem.ARCACHE := cgra.io.mem.ar.bits.cache
//   m_axi_gmem.ARPROT := cgra.io.mem.ar.bits.prot
//   m_axi_gmem.ARQOS := cgra.io.mem.ar.bits.qos
//   m_axi_gmem.ARREGION := cgra.io.mem.ar.bits.region

//   cgra.io.mem.r.valid := m_axi_gmem.RVALID
//   m_axi_gmem.RREADY := cgra.io.mem.r.ready
//   cgra.io.mem.r.bits.data := m_axi_gmem.RDATA
//   cgra.io.mem.r.bits.resp := m_axi_gmem.RRESP
//   cgra.io.mem.r.bits.last := m_axi_gmem.RLAST
//   cgra.io.mem.r.bits.id := m_axi_gmem.RID
//   cgra.io.mem.r.bits.user := m_axi_gmem.RUSER

//   // host
//   cgra.io.host.aw.valid := s_axi_control.AWVALID
//   s_axi_control.AWREADY := cgra.io.host.aw.ready
//   cgra.io.host.aw.bits.addr := s_axi_control.AWADDR

//   cgra.io.host.w.valid := s_axi_control.WVALID
//   s_axi_control.WREADY := cgra.io.host.w.ready
//   cgra.io.host.w.bits.data := s_axi_control.WDATA
//   cgra.io.host.w.bits.strb := s_axi_control.WSTRB

//   s_axi_control.BVALID := cgra.io.host.b.valid
//   cgra.io.host.b.ready := s_axi_control.BREADY
//   s_axi_control.BRESP := cgra.io.host.b.bits.resp

//   cgra.io.host.ar.valid := s_axi_control.ARVALID
//   s_axi_control.ARREADY := cgra.io.host.ar.ready
//   cgra.io.host.ar.bits.addr := s_axi_control.ARADDR

//   s_axi_control.RVALID := cgra.io.host.r.valid
//   cgra.io.host.r.ready := s_axi_control.RREADY
//   s_axi_control.RDATA := cgra.io.host.r.bits.data
//   s_axi_control.RRESP := cgra.io.host.r.bits.resp

//   interrupt := cgra.io.host.interrupt

//  override def desiredName = "krnl_cgra_rtl"
//   override def postprocess(): Unit = {}

// }



class IntelCGRAFabric(prop:mutable.Map[String, Any], debug: Boolean = false)(implicit val p: Parameters) extends Module with IRPrintable {

  val io = IO(new Bundle {
    val host = new AXIClient(p(CoreKey).hostParams)
    val mem = new AXIMaster(p(CoreKey).memParams)
  })
  val ctrl = Module(new Control(prop, debug))
  val rme = Module(new MemEngine(prop, debug))
  val core = Module(new Core(prop, debug))

  core.io.ctrl <> ctrl.io.Ctrl
  rme.io.rme <> core.io.rme
  io.mem <> rme.io.mem

  io.host.aw.ready := ctrl.io.host.aw.ready
  ctrl.io.host.aw.valid := io.host.aw.valid
  ctrl.io.host.aw.bits.addr := io.host.aw.bits.addr
  io.host.w.ready := ctrl.io.host.w.ready
  ctrl.io.host.w.valid := io.host.w.valid
  ctrl.io.host.w.bits.data := io.host.w.bits.data
  ctrl.io.host.w.bits.strb := io.host.w.bits.strb
  ctrl.io.host.b.ready := io.host.b.ready
  io.host.b.valid := ctrl.io.host.b.valid
  io.host.b.bits.resp := ctrl.io.host.b.bits.resp
  io.host.b.bits.id := io.host.w.bits.id

  io.host.ar.ready := ctrl.io.host.ar.ready
  ctrl.io.host.ar.valid := io.host.ar.valid
  ctrl.io.host.ar.bits.addr := io.host.ar.bits.addr
  ctrl.io.host.r.ready := io.host.r.ready
  io.host.r.valid := ctrl.io.host.r.valid
  io.host.r.bits.data := ctrl.io.host.r.bits.data
  io.host.r.bits.resp := ctrl.io.host.r.bits.resp
  io.host.r.bits.id := io.host.ar.bits.id

  io.host.b.bits.user <> DontCare
  io.host.r.bits.user <> DontCare
  io.host.r.bits.last := 1.U

  override def postprocess(): Unit = {}

}
