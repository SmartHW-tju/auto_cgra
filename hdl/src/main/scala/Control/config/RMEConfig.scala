package rsat.ctrl.config

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.util.genericbundle.GenericParameterizedBundle

/** RSAT memory engine (RME) parameters.
 *
 * These parameters are used on RME interfaces and modules.
 */
case class RMEParams
  (val nReadClients: Int = 5,
    val nWriteClients: Int = 1,
    val clientBits : Int = 3,
    val RequestQueueDepth : Int = 16,
    val rmeParams : Int = 18,
    val clientCmdQueueDepth : Int = 1,
    val clientTagBitWidth : Int = 21,
    val clientDataQueueDepth : Int = 16
    ) {

  val RequestQueueMaskBits : Int = RequestQueueDepth.toInt

  require(nReadClients > 0,
  s"\n\n[RSAT] [RMEParams] nReadClients must be larger than 0\n\n")
  require(
    nWriteClients == 1,
    s"\n\n[RSAT] [RMEParams] nWriteClients must be 1, only one-write-client support atm\n\n")
}

/** RMEBase. Parametrize base class. */
abstract class RMEBase(implicit p: Parameters) extends GenericParameterizedBundle(p)
