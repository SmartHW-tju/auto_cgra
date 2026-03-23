Reconfigurable Spatial Accelerator for Tensor Computing
=======================
## Components
|     SubSystem   |        Module       |   Code    | simulation | eimulation |
|-----------------|---------------------|:---------:|:----------:|:----------:|
|                 |    Register file    |    ✅    |     ✅     |            |
|                 |         ALU         |    ✅    |     ✅     |            |
|                 |     DupliactorN     |    ✅    |     ✅     |            |
| Compute Engine  |        Delay        |    ✅    |     ✅     |            |
|                 |  ProcessingElement  |    ✅    |     ✅     |            |
|                 |       Switch        |    ✅    |     ✅     |            |
|-----------------|---------------------|-----------|------------|------------|
|                 |     addressGen      |    ✅    |     ✅     |            |
|                 |     ScheduleGen     |    ✅    |     ✅     |            |
|                 |      ForLoopGen     |    ✅    |     ✅     |            |
|  Memory Engine  |      Aggragator     |    ✅    |     ✅     |            |
|                 |      Transpose      |    ✅    |     ✅     |            |
|                 |SinglePortSyncReadRAM|    ✅    |     ✅     |            |
|-----------------|---------------------|-----------|------------|------------|
|                 |   AXI_data_master   |    ✅    |     ✅     |            |
|    Interface    |   AXI_data_slave    |    ✅    |     ✅     |            |
|                 |       AXI_ctrl      |    ✅    |     ✅     |            |
|-----------------|---------------------|-----------|------------|------------|
### Todo
- ✅  Done
- ⭕  Doing
-     To be done


## Generate IR

Please add `<ssfabric>.printIR(<your_cgra_name>)` at the end of your CGRA description file.

### run ss-cgra-gen from terminal

 please run 
```
sbt "runMain <your_cgra_package>.<ssfabric>"
```
For example:
```
sbt "runMain rsat.top.demo"
```

### run ss-cgra-gen from sbt

Please start sbt first
```
sbt
```
Then run ss-cgra-gen
```
runMain top.demo
```

## Generate RTL (Verilog via Chisel)

### run ss-cgra-gen from terminal

 please run 
```
sbt "runMain rsat.top.Generator <your_cgra.json>"
```
For example:
```
sbt "runMain rsat.top.Generator test_cgra.json"
```

### run ss-cgra-gen from sbt

Please start sbt first
```
sbt
```
Then run ss-cgra-gen
```
runMain cgra.driver.generator <your_cgra.json>
```


sbt "testOnly unittest.top.TopOSMesh"

generate hardware
 make all TARGET=hw PLATFORM=/tools/Xilinx/Vitis/2022.2/base_platforms/xilinx_zcu102_base_202220_1 EDGE_COMMON_SW=/opt/xilinx/platforms/xilinx-zynqmp-common-v2022.2_10141622/xilinx-zynqmp-common-v2022.2

make all TARGET=hw EDGE_COMMON_SW=/opt/xilinx/platforms/xilinx-zynqmp-common-v2022.2_10141622/xilinx-zynqmp-common-v2022.2
