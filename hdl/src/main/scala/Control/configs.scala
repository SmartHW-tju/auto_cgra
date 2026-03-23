package rsat.ctrl

import rsat.ctrl.config.{CtrlParams,RMEParams,AccessParams}
import rsat.util.config._
import rsat.axi.AXIParams
import rsat.verif._

/** contral parameters. */
case class CoreParams(
    instBits: Int,
    instMemDepth: Int,
    cfgMemDepth: Int,
    spmMemDepth: Int,
    maskBits: Int,
    ubAddrBits:Int,
    compDim: Int,
    instQueueEntries: Int,
    supportOut2Inp: Boolean,
    vectorSize: Int,
    cycInt: Int,
    cycDecimal: Int,
    cycleCountBits: Int,
    hostParams: AXIParams,
    memParams: AXIParams,
    ctrlParams: CtrlParams,
    rmeParams: RMEParams,
    accessParams: AccessParams
)

case object CoreKey extends Field[CoreParams]

class CtrlConfig_512B extends Config((site, here, up) => {
  case CoreKey =>
    CoreParams(
      instBits = 128,
      instMemDepth = 1024,
      cfgMemDepth = 1024,
      spmMemDepth = 1024,
      compDim = 6,
      maskBits = 8,
      ubAddrBits = 12,
      instQueueEntries = 512,
      supportOut2Inp = false,
      vectorSize = 1,
      cycInt = 8,
      cycDecimal = 3,
      cycleCountBits = 16, // cycInt*2,
      hostParams = AXIParams(coherent = false,
        addrBits = 12,
        dataBits = 32,
        lenBits = 8,
        userBits = 1),
      memParams = AXIParams(coherent = true,
        addrBits = 64,
        dataBits = 512,
        lenBits = 8,
        userBits = 1),
      ctrlParams = CtrlParams(),
      rmeParams = RMEParams(),
      accessParams = AccessParams()
    )
  case VerifKey =>
    val chisel_trace = System.getenv("CHISEL_TRACE")
    VerifParams(
      trace = if (chisel_trace == "1") true else false
    )
})


class CtrlConfig_1024B extends Config((site, here, up) => {
  case CoreKey =>
    CoreParams(
      instBits = 128,
      instMemDepth = 512,
      cfgMemDepth = 512,
      spmMemDepth = 512,
      compDim = 6,
      maskBits = 5,
      ubAddrBits = 8,
      instQueueEntries = 512,
      supportOut2Inp = false,
      vectorSize = 1,
      cycInt = 8,
      cycDecimal = 3,
      cycleCountBits = 16, // cycInt*2, 
      hostParams = AXIParams(coherent = false,
        addrBits = 12,
        dataBits = 32,
        lenBits = 8,
        userBits = 1),
      memParams = AXIParams(coherent = true,
        idBits = 8,
        addrBits = 64,
        dataBits = 1024,
        lenBits = 8,
        userBits = 1),
      ctrlParams = CtrlParams(),
      rmeParams = RMEParams(),
      accessParams = AccessParams()
    )
  case VerifKey =>
    val chisel_trace = System.getenv("CHISEL_TRACE")
    VerifParams(
      trace = if (chisel_trace == "1") true else false
    )
})