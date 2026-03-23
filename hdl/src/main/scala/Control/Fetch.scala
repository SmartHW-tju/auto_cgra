package rsat.ctrl

import scala.math.pow

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}
import rsat.ctrl.bundle.FetchInstBundle

class Fetch(debug: Boolean = false)(implicit p: Parameters) extends Module {
  val vp = p(CoreKey).ctrlParams
  val mp = p(CoreKey).memParams
  val io = IO(new FetchInstBundle(mp, vp))
  val fetch =
    Module( if (mp.dataBits >= 128) {
      // wide cacheline
      new FetchInstWide(debug)
    } else {
      new FetchInst64B(debug)
    })

    io <> fetch.io
}