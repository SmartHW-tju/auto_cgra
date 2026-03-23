package rsat.comp

import rsat.comp.config.{PEParams,SWParams}
import rsat.util.config._


/** compute parameters. */
case class CompParams(
    data_width: Int,
    configBits: Int,
    granularity: Int,
    flow_control: Boolean,
    isFPGA: Boolean,
    peParams: PEParams,
    swParams: SWParams
)

case object CompKey extends Field[CompParams]

class CompConfig_64_64 extends Config((site, here, up) => {
  case CompKey =>
    CompParams(
        data_width = 64,
        configBits = 64,
        granularity = 8,
        flow_control = true,
        isFPGA = false,
        peParams = PEParams(
          BRAM=false,
          FPGACompIp=false
          ),
        swParams = SWParams(
          BRAM=false
          )
    )
})

class FPGACompConfig_64_64 extends Config((site, here, up) => {
  case CompKey =>
    CompParams(
        data_width = 64,
        configBits = 64,
        granularity = 8,
        flow_control = true,
        isFPGA = true,
        peParams = PEParams(
          BRAM=false,
          FPGACompIp=false
          ),
        swParams = SWParams(
          BRAM=false
          )
    )
})

class CompConfig_128_64 extends Config((site, here, up) => {
  case CompKey =>
    CompParams(
        data_width = 128,
        configBits = 64,
        granularity = 8,
        flow_control = true,
        isFPGA = false,
        peParams = PEParams(
          BRAM=false,
          FPGACompIp=false
          ),
        swParams = SWParams(
          BRAM=false
          )
    )
})

class FPGACompConfig_128_64 extends Config((site, here, up) => {
  case CompKey =>
    CompParams(
        data_width = 128,
        configBits = 64,
        granularity = 8,
        flow_control = true,
        isFPGA = true,
        peParams = PEParams(
          BRAM=false,
          FPGACompIp=false
          ),
        swParams = SWParams(
          BRAM=false
          )
    )
})


class CompConfig_256_64 extends Config((site, here, up) => {
  case CompKey =>
    CompParams(
        data_width = 256,
        configBits = 64,
        granularity = 8,
        flow_control = true,
        isFPGA = false,
        peParams = PEParams(
          BRAM=false,
          FPGACompIp=false
          ),
        swParams = SWParams(
          BRAM=false
          )
    )
})

class FPGACompConfig_256_64 extends Config((site, here, up) => {
  case CompKey =>
    CompParams(
        data_width = 256,
        configBits = 64,
        granularity = 8,
        flow_control = true,
        isFPGA = true,
        peParams = PEParams(
          BRAM=false,
          FPGACompIp=false
          ),
        swParams = SWParams(
          BRAM=false
          )
    )
})