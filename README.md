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


os数据流下，4x4x4,8x8x8的矩阵都可以运行成功；
不同规格下，不同的负载大小，布局布线均可运行成功；
目前存在一个问题，如果连续同时运行多个实验，后续实验可能会产生错误结果，需要逐步排查原因；
在ws数据流下，由于unifiedBuffer下，gl2r的write address生成存在问题，由于addGens的io_step是根据port sel来使能，导致当add_stride存在0步长时不一定能正确选择步长，目前考虑的解决方案时，移除addGens使能信号中由port sel决定的部分，改为由start address来控制起始地址，需要修改Transpose、UnifiedBuffer中的相关代码，目前已注释；其次，需要修改affine_generated中的相关代码。需要注意的时，目前affine_generated中，对于Transpose、UnifiedBuffer而言，读写地址的步长都是2，是否需要根据硬件特征变化需要考虑，可能要根据波形来检验和判断。