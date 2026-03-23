# Licensed to the Apache Software Foundation (ASF) under one
# or more contributor license agreements.  See the NOTICE file
# distributed with this work for additional information
# regarding copyright ownership.  The ASF licenses this file
# to you under the Apache License, Version 2.0 (the
# "License"); you may not use this file except in compliance
# with the License.  You may obtain a copy of the License at
#
#   http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing,
# software distributed under the License is distributed on an
# "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
# KIND, either express or implied.  See the License for the
# specific language governing permissions and limitations
# under the License.
"""RSAT config tool"""
import os
import sys
import json
import argparse
import math
class PkgConfig(object):
    """Simple package config tool for RSAT.

    This is used to provide runtime specific configurations.

    Parameters
    ----------
    cfg : dict
        The config dictionary
    """
    cfg_keys = [
        "TARGET",
        "BUS_WIDTH",
        "INST_WIDTH",
        "COMP_CONFIG_WIDTH",
        "AFF_CONFIG_WIDTH",
        "COM_DATA_WIDTH",
        "MEM_DATA_WIDTH",
        "CONFIG_BUFF_SIZE",
        "DATA_BUFF_SIZE",
        "INST_BUFF_SIZE",

    ]

    def __init__(self, cfg):

        # Derived parameters
        cfg["BUS_WIDTH"] = cfg["mem_data_width"]
        cfg["INST_WIDTH"] = 128

        cfg["COMP_CONFIG_WIDTH"] = cfg["comp_config_data_width"]
        cfg["AFF_CONFIG_WIDTH"] = cfg["aff_config_data_width"]
        cfg["COM_DATA_WIDTH"] = cfg["comp_data_width"]
        cfg["MEM_DATA_WIDTH"] = cfg["mem_data_width"]
        cfg["CONFIG_BUFF_SIZE"] = cfg["cfg_buff_size"]
        cfg["DATA_BUFF_SIZE"] = cfg["data_buff_size"]
        cfg["INST_BUFF_SIZE"] = cfg["inst_buff_size"]

        cfg["TARGET"] = "rsat" if (cfg["target"] == "Xilinx") else "tsim"
        
        cfg["UB_ADDR_WIDTH"] = cfg["ubAddrBits"]
        cfg["UB_MASK_WIDTH"] = cfg["ubMaskBits"]
        
        cfg["UB_SHIFTER_ADDR_WIDTH"] = int(max(math.log2(int(cfg["comp_data_width"] // cfg["granularity"])), 1))

        cfg["cfg_dict"] = cfg

        if cfg["AFF_CONFIG_WIDTH"] == 16:
            cfg["AFF_TYPE"] = "uint16_t"
            
        elif cfg["AFF_CONFIG_WIDTH"] == 32:
            cfg["AFF_TYPE"] = "uint32_t"
            
        elif cfg["AFF_CONFIG_WIDTH"] == 64:
            cfg["AFF_TYPE"] = "uint64_t"

        elif cfg["AFF_CONFIG_WIDTH"] == 128:
            cfg["AFF_TYPE"] = "__uint128_t"

        else:
            raise ValueError("Invalid CONFIG_WIDTH")
        
        if cfg["COMP_CONFIG_WIDTH"] == 16:
            cfg["CFG_TYPE"] = "uint16_t"

        elif cfg["COMP_CONFIG_WIDTH"] == 32:
            cfg["CFG_TYPE"] = "uint32_t"

        elif cfg["COMP_CONFIG_WIDTH"] == 64:
            cfg["CFG_TYPE"] = "uint64_t"

        elif cfg["COMP_CONFIG_WIDTH"] == 128:
            cfg["CFG_TYPE"] = "__uint128_t"
        else:
            raise ValueError("Invalid CONFIG_WIDTH")
        # Update cfg now that we've extended it
        self.__dict__.update(cfg)

def get_rsat_hw_path():
    """Get the RSAT HW path."""
    curr_path = os.path.dirname(os.path.abspath(os.path.expanduser(__file__)))
    rsat_hw_default = os.path.abspath(os.path.join(curr_path, "../IR"))
    RSAT_HW_PATH = os.getenv("RSAT_HW_PATH", rsat_hw_default)
    return os.path.abspath(RSAT_HW_PATH)



def gen_hw_spec_const(pkg, file):
    with open(file, "w") as fo:
        fo.write("\n#ifndef RSAT_HW_SPEC_CONST_H_")
        fo.write("\n#define RSAT_HW_SPEC_CONST_H_")
        fo.write("\n#include <boost/multiprecision/cpp_int.hpp>\n")
        fo.write("\ntypedef {} rsat_aff_t;\n".format(pkg.AFF_TYPE))
        fo.write("\ntypedef {} rsat_cfg_t;\n".format(pkg.CFG_TYPE))
        fo.write("\n#define USE_RSAT64\n")
        fo.write("\n/*! Memory bus width */\n")
        fo.write("#define RSAT_BUS_WIDTH {}\n".format(pkg.BUS_WIDTH))
        fo.write("\n/*! Instruction data type width */\n")
        fo.write("#define RSAT_INS_WIDTH {}\n".format(pkg.INST_WIDTH))
        fo.write("\n/*! Compute data type width */\n")
        fo.write("#define RSAT_DATA_WIDTH {}\n".format(pkg.COM_DATA_WIDTH))
        fo.write("\n/*! module configure type width */\n")
        fo.write("#define RSAT_CONFIG_WIDTH {}\n".format(pkg.COMP_CONFIG_WIDTH))
        fo.write("\n/*! affine configure type width */\n")
        fo.write("#define RSAT_AFFINE_WIDTH {}\n".format(pkg.AFF_CONFIG_WIDTH))
        
        fo.write("\n/*! unified buffer mask type width */\n")
        fo.write("#define UB_MASK_WIDTH {}\n".format(pkg.UB_MASK_WIDTH))
        fo.write("\n/*! unified buffer addr width */\n")
        fo.write("#define UB_ADDR_WIDTH {}\n".format(pkg.UB_ADDR_WIDTH))
        fo.write("\n/*! unified buffer shifter addr width */\n")
        fo.write("#define UB_SHIFTER_ADDR_WIDTH {}\n".format(pkg.UB_SHIFTER_ADDR_WIDTH))
        fo.write("\n/*! Compute data VECTOR SIZE */\n")
        fo.write("\n#define RSAT_DATA_VECTOR_SIZE {}\n".format(1))
        fo.write("\n/*! Input vector size in bits */\n")
        fo.write("\n#define RSAT_DATA_MATRIX_WIDTH (RSAT_DATA_VECTOR_SIZE * RSAT_DATA_WIDTH)")
        fo.write("\n/*! Weight vector size in bits */\n")
        fo.write("\n#define RSAT_CONFIG_MATRIX_WIDTH RSAT_CONFIG_WIDTH")
        fo.write("\n/*! Accumulator vector size in bits */\n")
        fo.write("\n#define RSAT_AFFINE_MATRIX_WIDTH RSAT_AFFINE_WIDTH")
        fo.write("\n/*! Ratio between input matrix size and axi width */\n")
        fo.write("\n#define DATA_MAT_AXI_RATIO (RSAT_DATA_MATRIX_WIDTH / RSAT_BUS_WIDTH)")
        fo.write("\n/*! Ratio between weight matrix size and axi width */\n")
        fo.write("\n#define CONFIG_MAT_AXI_RATIO (RSAT_CONFIG_MATRIX_WIDTH / RSAT_BUS_WIDTH)")
        fo.write("\n/*! Ratio between accumulator matrix size and axi width */\n")
        fo.write("\n#define AFFINE_MAT_AXI_RATIO (RSAT_AFFINE_MATRIX_WIDTH / RSAT_BUS_WIDTH)")
        fo.write("\n/*! Ratio between output matrix size and axi width */\n")
        fo.write("\n#define OUT_MAT_AXI_RATIO (RSAT_OUT_MATRIX_WIDTH / RSAT_BUS_WIDTH)")
        fo.write("\n/*! Size of instruction buffer element in B */\n")
        fo.write("\n#define RSAT_INS_ELEM_BYTES (RSAT_INS_WIDTH / 8)")
        fo.write("\n/*! Size of uop buffer element in B*/\n")
        fo.write("\n#define RSAT_CONFIG_ELEM_BYTES (RSAT_CONFIG_MATRIX_WIDTH / 8)")
        fo.write("\n/*! Size of activation buffer element in B*/\n")
        fo.write("\n#define RSAT_AFFINE_ELEM_BYTES (RSAT_AFFINE_MATRIX_WIDTH / 8)")
        fo.write("\n/*! Size of weight buffer element in B*/\n")
        fo.write("\n#define RSAT_DATA_ELEM_BYTES (RSAT_DATA_MATRIX_WIDTH / 8)")
        fo.write("\n/*! data buffer depth */\n")
        fo.write("\n#define RSAT_DATA_BUFF_DEPTH {}".format(pkg.DATA_BUFF_SIZE))
        fo.write("\n/*!  instruction buffer depth*/\n")
        fo.write("\n#define RSAT_INST_BUFF_DEPTH {}".format(pkg.INST_BUFF_SIZE))
        fo.write("\n/*! affine configure buffer depth */\n")
        fo.write("\n#define RSAT_AFFINE_BUFF_DEPTH {}".format(pkg.CONFIG_BUFF_SIZE))
        fo.write("\n/*!  array configure infomation buffer depth*/\n")
        fo.write("\n#define RSAT_CONFIG_BUFF_DEPTH {}".format(pkg.CONFIG_BUFF_SIZE))
        fo.write("\n/*! Instruction opcode field bitwidth */\n")
        fo.write("\n#define RSAT_OPCODE_BIT_WIDTH 3")
        fo.write("\n/*! Opcode: load encoding */\n")
        fo.write("#define RSAT_OPCODE_LOAD 1")
        fo.write("\n/*! Opcode: store encoding */\n")
        fo.write("#define RSAT_OPCODE_STORE 2")
        fo.write("\n/*! Opcode: GEMM encoding */\n")
        fo.write("#define RSAT_OPCODE_COMPUTE 3")
        fo.write("\n/*! Opcode: finish encoding */\n")
        fo.write("#define RSAT_OPCODE_FINISH 4")
        fo.write("\n/*! Memory type field bitwidth */\n")
        fo.write("#define RSAT_MEMOP_ID_BIT_WIDTH 4")
        fo.write("\n/*! Load/Store Instruction: DRAM address width*/\n")
        fo.write("#define RSAT_MEMOP_SRAM_ADDR_BIT_WIDTH 16")
        fo.write("\n/*! Load/Store Instruction: DRAM address width*/\n")
        fo.write("#define RSAT_MEMOP_DRAM_ADDR_BIT_WIDTH 32")
        fo.write("\n/*! Load/Store Instruction: transfer size width*/\n")
        fo.write("#define RSAT_MEMOP_SIZE_BIT_WIDTH 16")
        fo.write("\n/*! Load/Store Instruction: stride size width*/\n")
        fo.write("#define RSAT_MEMOP_STRIDE_BIT_WIDTH 16")
        fo.write("\n/*! Load/Store Instruction: padding width*/\n")
        fo.write("#define RSAT_MEMOP_PAD_BIT_WIDTH 4")
        fo.write("\n/*! Load/Store Instruction: padding value encoding width*/\n")
        fo.write("#define RSAT_MEMOP_PAD_VAL_BIT_WIDTH 2")
        fo.write("\n/*! Mem ID constant: inp1 */\n")
        fo.write("#define RSAT_MEM_ID_INP1 0")
        fo.write("\n/*! Mem ID constant: inp2 */\n")
        fo.write("#define RSAT_MEM_ID_INP2 1")
        fo.write("\n/*! Mem ID constant: out1 */\n")
        fo.write("#define RSAT_MEM_ID_OUT1 2")
        fo.write("\n/*! Mem ID constant: out2 */\n")
        fo.write("#define RSAT_MEM_ID_OUT2 3")
        fo.write("\n/*! Mem ID constant: config */\n")
        fo.write("#define RSAT_MEM_ID_AFF 4\n")        
        fo.write("\n/*! Mem ID constant: affine */\n")
        fo.write("#define RSAT_MEM_ID_CFG 5")
        fo.write("\n/*! Mem ID constant: out1 */\n")
        fo.write("#define RSAT_MEM_ID_INIT_OUT1 6")
        fo.write("\n/*! Mem ID constant: out2 */\n")
        fo.write("#define RSAT_MEM_ID_INIT_OUT2 7")
        fo.write("\n/*! Mem ID constant: inp3 */\n")
        fo.write("#define RSAT_MEM_ID_INP3 8")
        fo.write("\n/*! Mem ID constant: inp4 */\n")
        fo.write("#define RSAT_MEM_ID_INP4 9")
        fo.write("\n#endif  // RSAT_HW_SPEC_CONST_H_")
        

def main():
    """Main funciton"""
    parser = argparse.ArgumentParser()
    parser.add_argument("--ir_path", type=str, default="../IR/rsat_config.json",
                        help="the path of IR file")
    parser.add_argument("--hw_spec_path", type=str, default="../include/rsat/hw_spec_const.h",
                        help="the path of hw_spec_const file")
    args = parser.parse_args()
    cfg = json.load(open(args.ir_path))
    pkg = PkgConfig(cfg)
    gen_hw_spec_const(pkg, args.hw_spec_path)

if __name__ == "__main__":
    main()
