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
import rsat.dpi._

/** RSATHost.
 *
 * This module translate the DPI protocol into AXI. This is a simulation only
 * module and used to test host-to-RSAT communication. This module should be updated
 * for testing hosts using a different bus protocol, other than AXI.
 */
class RSATHost(implicit p: Parameters) extends Module {
  val io = IO(new Bundle {
    val axi = new AXILiteMaster(p(CoreKey).hostParams)
  })
  val host_dpi = Module(new RSATHostDPI)
  val host_axi = Module(new RSATHostDPIToAXI)
  host_dpi.io.reset := reset
  host_dpi.io.clock := clock
  host_axi.io.dpi <> host_dpi.io.dpi
  io.axi <> host_axi.io.axi
}

/** RSATMem.
 *
 * This module translate the DPI protocol into AXI. This is a simulation only
 * module and used to test RSAT-to-memory communication. This module should be updated
 * for testing memories using a different bus protocol, other than AXI.
 */
class RSATMem(implicit p: Parameters) extends Module {
  val io = IO(new Bundle {
    val axi = new AXIClient(p(CoreKey).hostParams)
  })
  val mem_dpi = Module(new RSATMemDPI)
  val mem_axi = Module(new RSATMemDPIToAXI)
  mem_dpi.io.reset := reset
  mem_dpi.io.clock := clock
  mem_dpi.io.dpi <> mem_axi.io.dpi
  mem_axi.io.axi <> io.axi
}

/** RSATSim.
 *
 * This module is used to handle hardware simulation thread, such as halting
 * or terminating the simulation thread. The sim_wait port is used to halt
 * the simulation thread when it is asserted and resume it when it is
 * de-asserted.
 */
class RSATSim(implicit p: Parameters) extends MultiIOModule {
  val sim_wait = IO(Output(Bool()))
  val sim = Module(new RSATSimDPI)
  sim.io.reset := reset
  sim.io.clock := clock
  sim_wait := sim.io.dpi_wait
}

/** SimShell.
 *
 * The simulation shell instantiate the sim, host and memory DPI modules that
 * are connected to the RSATShell. An extra clock, sim_clock, is used to eval
 * the RSATSim DPI function when the main simulation clock is on halt state.
 */
class SimShell(implicit p: Parameters) extends MultiIOModule {
  val mem = IO(new AXIClient(p(CoreKey).hostParams))
  val host = IO(new AXILiteMaster(p(CoreKey).hostParams))
  val sim_clock = IO(Input(Clock()))
  val sim_wait = IO(Output(Bool()))
  val mod_sim = Module(new RSATSim)
  val mod_host = Module(new RSATHost)
  val mod_mem = Module(new RSATMem)
  mem <> mod_mem.io.axi
  host <> mod_host.io.axi
  mod_sim.reset := reset
  mod_sim.clock := sim_clock
  sim_wait := mod_sim.sim_wait
}



/** Test. This generates a testbench file for simulation */
class Test(prop:mutable.Map[String, Any], debug: Boolean = false)(implicit val p: Parameters) extends MultiIOModule
  with IRPrintable {
  // add the initial property
  apply(prop)

  val sim_clock = IO(Input(Clock()))
  val sim_wait = IO(Output(Bool()))
  val sim_shell = Module(new SimShell)
  val cgra = Module(new DefualtCGRAFabric(prop))

  sim_shell.sim_clock := sim_clock
  sim_wait := sim_shell.sim_wait
  sim_shell.mem <> cgra.io.mem
  cgra.io.host <> sim_shell.host

  override def desiredName = "Test"
  override def postprocess(): Unit = {
    cgra.postprocess()
    apply(cgra.getProps)
  }
  printIR("generated/rsat_config", "json","yaml")
}
