package rsat.verif

import chisel3._
import rsat.util.config._

case class VerifParams(trace: Boolean)
case object VerifKey extends Field[VerifParams]