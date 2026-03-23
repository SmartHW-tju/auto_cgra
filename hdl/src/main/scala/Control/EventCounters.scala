package rsat.ctrl

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.verif.{TraceMgr => trace_mgr}
import rsat.verif.VerifKey
import rsat.top.dsl.IRPrintable

import scala.collection.mutable

/** EventCounters.
 *
 * This unit contains all the event counting logic. One common event tracked in
 * hardware is the number of clock cycles taken to achieve certain task. We
 * can count the total number of clock cycles spent in a RSAT run by checking
 * launch and finish signals.
 *
 * The event counter value is passed to the VCR module via the ecnt port, so
 * they can be accessed by the host. The number of event counters (nECnt) is
 * defined in the Shell VCR module as a parameter, see VCRParams.
 *
 * If one would like to add an event counter, then the value of nECnt must be
 * changed in VCRParams together with the corresponding counting logic here.
 */
class EventCounters(prop:mutable.Map[String,Any])(implicit p: Parameters) extends Module with IRPrintable{

  apply(prop)

  val hasOut1 = if(getPropByKey("hasOut1") != None){ getPropByKey("hasOut1").asInstanceOf[Boolean] }else{ false }
  val hasOut2 = if(getPropByKey("hasOut2") != None){ getPropByKey("hasOut2").asInstanceOf[Boolean] }else{ false }

  val vp = p(CoreKey).ctrlParams
  val io = IO(new Bundle {
    val launch = Input(Bool())
    val finish = Input(Bool())
    val ecnt = Vec(vp.nECnt, ValidIO(UInt(vp.regBits.W)))
    val ucnt = Vec(vp.nUCnt, ValidIO(UInt(vp.regBits.W)))
    val out1_wr_event = if(hasOut1) Some(Input(Bool())) else None
    val out2_wr_event = if(hasOut2) Some(Input(Bool())) else None

  })
  val cycle_cnt = RegInit(0.U(vp.regBits.W))
  when(io.launch && !io.finish) {
    cycle_cnt := cycle_cnt + 1.U
  }.otherwise {
    cycle_cnt := 0.U
  }
  io.ecnt(0).valid := io.finish
  io.ecnt(0).bits := cycle_cnt

  val out1_wr_cnt = Reg(UInt(vp.regBits.W))
  val out2_wr_cnt = Reg(UInt(vp.regBits.W))

  when (!io.launch) {
    out1_wr_cnt := 0.U
    out2_wr_cnt := 0.U
  }.otherwise {
    if(hasOut1){
      when (io.out1_wr_event.get) {
        out1_wr_cnt := out1_wr_cnt + 1.U
      }      
    }
    if(hasOut2){
      when (io.out2_wr_event.get) {
        out2_wr_cnt := out2_wr_cnt + 1.U
      }      
    }

  }

  for (i <- 0 until vp.nUCnt) {
    io.ucnt(i).valid := io.finish
  }
  io.ucnt(0).bits := out1_wr_cnt
  io.ucnt(1).bits := out2_wr_cnt


  // trace
  if (p(VerifKey).trace) {
    when(io.launch && !io.finish) {
      trace_mgr.Event("CYCLE", "%x\n", cycle_cnt)
    }
    when (io.out1_wr_event.get) {
      trace_mgr.Event("OUT1WR", "%x\n", out1_wr_cnt)
    }
    when (io.out2_wr_event.get) {
      trace_mgr.Event("OUT2WR", "LACC %x\n", out2_wr_cnt)
    }
    // when(io.finish && io.launch) {
    //   // TODO: use parameter for multiplier.
    //   trace_mgr.Event("FINISH", "   ACC_LD_BYTES:%d\n", acc_ld_cnt * 8.U)
    //   trace_mgr.Event("FINISH", "   INP_LD_BYTES:%d\n", inp_ld_cnt * 8.U)
    // }
  }
    // Post process
    def postprocess(): Unit = {
        print(this)
    }
}
