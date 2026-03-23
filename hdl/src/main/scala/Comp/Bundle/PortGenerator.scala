package rsat.comp.bundle


import chisel3._
import chisel3.util._

object PortGenerator {
  def gc_port (p:ReqAckConfBundle, t:String):Unit={
    if(!t.contains("Data"))
      p.bits := DontCare
    if(!t.contains("Valid"))
      p.valid := DontCare
    if(!t.contains("Ready"))
      p.ready := DontCare
    if(!t.contains("Config"))
      p.config := DontCare
  }
}

case class ConfigWire(ww:Int) extends Bundle {
  val bits = UInt(ww.W)
  val config = Bool()
}

class HasBitsIO(ww:Int) extends Bundle {
  val bits : UInt = Output(UInt(ww.W))
}

trait HasValidIO extends Bundle {
  val valid : Bool = Output(Bool())
}

trait HasReadyIO extends Bundle {
  val ready : Bool = Input(Bool())
}

trait HasConfigIO extends Bundle {
  val config : Bool = Output(Bool())
}
