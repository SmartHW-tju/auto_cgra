package rsat.mem

import rsat.mem.config.{AggrParams,SPMParams,TransParams,UBParams}
import rsat.util.config._

/** memory parameters. */
case class MemParams(
    configBits: Int,
    // data_width: Int,
    // mem_data_width: Int,
    ub_height: Int,
    isFPGA: Boolean,
    aggrParams: AggrParams,
    spmParams: SPMParams,
    transParams: TransParams,
    ubParams: UBParams,
)

case object MemKey extends Field[MemParams]

class MemConfig_64_8 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 64,
        ub_height = 8,
        isFPGA = false,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class FPGAMemConfig_64_8 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 64,
        ub_height = 8,
        isFPGA = true,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class MemConfig_64_16 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 64,
        ub_height = 16,
        isFPGA = false,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class FPGAMemConfig_64_16 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 64,
        ub_height = 16,
        isFPGA = true,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class MemConfig_64_32 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 64,
        ub_height = 32,
        isFPGA = false,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class FPGAMemConfig_64_32 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 64,
        ub_height = 32,
        isFPGA = true,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class MemConfig_128_8 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 128,
        ub_height = 8,
        isFPGA = false,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class FPGAMemConfig_128_8 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 128,
        ub_height = 8,
        isFPGA = true,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class MemConfig_128_16 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 128,
        ub_height = 16,
        isFPGA = false,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class FPGAMemConfig_128_16 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 128,
        ub_height = 16,
        isFPGA = true,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class MemConfig_128_32 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 128,
        ub_height = 32,
        isFPGA = false,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})

class FPGAMemConfig_128_32 extends Config((site, here, up) => {
  case MemKey =>
    MemParams(
        configBits = 128,
        ub_height = 32,
        isFPGA = true,
        aggrParams = AggrParams(),
        spmParams = SPMParams(),
        transParams = TransParams(),
        ubParams = UBParams()
    )
})