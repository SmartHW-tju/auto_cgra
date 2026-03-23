/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package rsat.top.config

import rsat.ctrl.{CtrlConfig_512B, CtrlConfig_1024B}
import rsat.mem.{MemConfig_64_8, FPGAMemConfig_64_8, 
                 MemConfig_64_16, FPGAMemConfig_64_16, 
                 MemConfig_64_32, FPGAMemConfig_64_32, 
                 MemConfig_128_8, FPGAMemConfig_128_8, 
                 MemConfig_128_16, FPGAMemConfig_128_16, 
                 MemConfig_128_32, FPGAMemConfig_128_32}
import rsat.comp.{CompConfig_64_64, FPGACompConfig_64_64, 
                  CompConfig_128_64, FPGACompConfig_128_64, 
                  CompConfig_256_64, FPGACompConfig_256_64}


import rsat.util.config._

/** PynqConfig. Shell configuration for ZCU104 */
class DefaultConfig extends Config(new CtrlConfig_512B ++ new CompConfig_64_64 ++ new MemConfig_64_8)
class FPGADefaultConfig extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_8)

class Config_512_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_64_64 ++ new MemConfig_64_8)
class FPGA_Config_512_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_8)

class Config_512_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_64_64 ++ new MemConfig_64_16)
class FPGA_Config_512_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_16)

class Config_512_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_64_64 ++ new MemConfig_64_32)
class FPGA_Config_512_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_32)

class Config_512_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_128_64 ++ new MemConfig_64_8)
class FPGA_Config_512_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_8)

class Config_512_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_128_64 ++ new MemConfig_64_16)
class FPGA_Config_512_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_16)

class Config_512_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_128_64 ++ new MemConfig_64_32)
class FPGA_Config_512_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_32)

class Config_512_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_64_64 ++ new MemConfig_128_8)
class FPGA_Config_512_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_8)

class Config_512_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_64_64 ++ new MemConfig_128_16)
class FPGA_Config_512_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_16)

class Config_512_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_64_64 ++ new MemConfig_64_32)
class FPGA_Config_512_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_32)

class Config_512_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_128_64 ++ new MemConfig_128_8)
class FPGA_Config_512_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_8)

class Config_512_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_128_64 ++ new MemConfig_128_16)
class FPGA_Config_512_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_16)

class Config_512_Mem_128_Data_128_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new CompConfig_128_64 ++ new MemConfig_128_32)
class FPGA_Config_512_Mem_128_Data_128_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_512B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_32)

class Config_1024_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_64_64 ++ new MemConfig_64_8)
class FPGA_Config_1024_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_8)

class Config_1024_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_64_64 ++ new MemConfig_64_16)
class FPGA_Config_1024_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_16)

class Config_1024_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_64_64 ++ new MemConfig_64_32)
class FPGA_Config_1024_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_32)

class Config_1024_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_128_64 ++ new MemConfig_64_8)
class FPGA_Config_1024_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_8)

class Config_1024_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_128_64 ++ new MemConfig_64_16)
class FPGA_Config_1024_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_16)

class Config_1024_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_128_64 ++ new MemConfig_64_32)
class FPGA_Config_1024_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_64_32)

class Config_1024_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_64_64 ++ new MemConfig_128_8)
class FPGA_Config_1024_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_8)

class Config_1024_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_64_64 ++ new MemConfig_128_16)
class FPGA_Config_1024_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_16)

class Config_1024_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_64_64 ++ new MemConfig_64_32)
class FPGA_Config_1024_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_32)

class Config_1024_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_128_64 ++ new MemConfig_128_8)
class FPGA_Config_1024_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_8)

class Config_1024_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_128_64 ++ new MemConfig_128_16)
class FPGA_Config_1024_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_16)

class Config_1024_Mem_128_Data_128_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new CompConfig_128_64 ++ new MemConfig_128_32)
class FPGA_Config_1024_Mem_128_Data_128_AffCfg_32_UB_64_ComCfg extends Config(new CtrlConfig_1024B ++ new FPGACompConfig_64_64 ++ new FPGAMemConfig_128_32)
