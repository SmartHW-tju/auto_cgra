package rsat.axi

import chisel3._
import chisel3.util._
import rsat.util.genericbundle._

case class AXIParams(
    coherent: Boolean = false,
    idBits: Int = 6,
    addrBits: Int = 32,
    dataBits: Int = 64,
    lenBits: Int = 8,
    userBits: Int = 1
) {
  require(addrBits > 0)
  require(dataBits >= 8 && dataBits % 2 == 0)

  val strbBits = dataBits / 8
  val sizeBits = 3
  val burstBits = 2
  val lockBits = 2
  val cacheBits = 4
  val protBits = 3
  val qosBits = 4
  val regionBits = 4
  val respBits = 2
  val sizeConst = log2Ceil(dataBits / 8)
  val idConst = 0
  val userConst = if (coherent) 1 else 0
  val burstConst = 1
  val lockConst = 0
  val cacheConst = if (coherent) 15 else 3
  val protConst = if (coherent) 4 else 0
  val qosConst = 0
  val regionConst = 0
}

abstract class AXIBase(params: AXIParams)
  extends GenericParameterizedBundle(params)
