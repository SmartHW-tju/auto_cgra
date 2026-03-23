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

/*!
 * \file hw_spec.h
 * \brief Preprocessor definitions for RSAT HLS design and runtime.
 */

#ifndef RSAT_HW_SPEC_H_
#define RSAT_HW_SPEC_H_

// #ifdef __cplusplus
// extern "C" {
// #endif

#include <stdint.h>
#include <rsat/hw_spec_const.h>


/*! \brief RSAT generic instruction */
typedef struct {
  /*! \brief The instruction opcode */
  uint64_t opcode         : RSAT_OPCODE_BIT_WIDTH;
  /*! \brief Unused in this instruction */
  uint64_t pop_prev_dep   : 1;
  /*! \brief Pop dependence token from GEMM stage */
  uint64_t pop_next_dep   : 1;
  /*! \brief Unused in this instruction */
  uint64_t push_prev_dep  : 1;
  /*! \brief Push dependence token to GEMM stage */
  uint64_t push_next_dep  : 1;
  /*! \brief Padding */
  uint64_t pad_0          : 64 - RSAT_OPCODE_BIT_WIDTH - 4;
  /*! \brief Padding */
  uint64_t pad_1          : 64;
} RSATGenericInsn;

/*! \brief RSAT load/store instruction
*   Load/store instruction can describe a 2D strided access pattern
*   with padding, which can be useful to perform spatial padding
*   on the fly on a tensor on which to perform 2D convolution.
*   For instance if we try to load a 4x4 spatial tile from a 16x16
*   matrix with padding of size 1 on all dimensions:
*   y_size = 4, x_size = 4, x_stride = 16, y_pad_0 = 1, y_pad_1 = 1,
*   x_pad_0 = 1, x_pad_1 = 1.
*/
typedef struct {
  /*! \brief The instruction opcode */
  uint64_t opcode         : RSAT_OPCODE_BIT_WIDTH;
  /*! \brief Unused in this instruction */
  uint64_t pop_prev_dep   : 1;
  /*! \brief Pop dependence token from GEMM stage */
  uint64_t pop_next_dep   : 1;
  /*! \brief Unused in this instruction */
  uint64_t push_prev_dep  : 1;
  /*! \brief Push dependence token to GEMM stage */
  uint64_t push_next_dep  : 1;
  /*! \brief Source/destination SRAM for store/load instruction */
  uint64_t memory_type    : RSAT_MEMOP_ID_BIT_WIDTH;
  /*! \brief SRAM base address (pointer to memory elem type) */
  uint64_t sram_base      : RSAT_MEMOP_SRAM_ADDR_BIT_WIDTH;
  /*! \brief DRAM base address (pointer to memory elem type) */
  uint64_t dram_base      : RSAT_MEMOP_DRAM_ADDR_BIT_WIDTH;
  /*! \brief the padding value is 0 */
  uint64_t is_init        : 1;
  /*! \brief empty */
  uint64_t empty_0        : 4;
  /*! \brief 2D access pattern: y-size */
  uint64_t y_size         : RSAT_MEMOP_SIZE_BIT_WIDTH;
  /*! \brief 2D access pattern: x-size (in terms of memory elements) */
  uint64_t x_size         : RSAT_MEMOP_SIZE_BIT_WIDTH;
  /*! \brief 2D access pattern: x-stride (in terms of memory elements) */
  uint64_t x_stride       : RSAT_MEMOP_STRIDE_BIT_WIDTH;
  /*! \brief 2D access pattern: start padding along y dimension */
  uint64_t y_pad_0        : RSAT_MEMOP_PAD_BIT_WIDTH;
  /*! \brief 2D access pattern: end padding along y dimension */
  uint64_t y_pad_1        : RSAT_MEMOP_PAD_BIT_WIDTH;
  /*! \brief 2D access pattern: start padding along x dimension */
  uint64_t x_pad_0        : RSAT_MEMOP_PAD_BIT_WIDTH;
  /*! \brief 2D access pattern: end padding along x dimension */
  uint64_t x_pad_1        : RSAT_MEMOP_PAD_BIT_WIDTH;
} RSATMemInsn;

/*! \brief RSAT Comp instruction
*   Compute instruction completes the dataflow configuration of the reconfigurable accelerator 
*   by loading a series of configuration information, 
*/
typedef struct {
  /*! \brief The instruction opcode */
  uint64_t opcode         : RSAT_OPCODE_BIT_WIDTH;
  /*! \brief Pop dependence token from load stage */
  uint64_t pop_prev_dep   : 1;
  /*! \brief Pop dependence token from store stage */
  uint64_t pop_next_dep   : 1;
  /*! \brief Push dependence token to load stage */
  uint64_t push_prev_dep  : 1;
  /*! \brief Push dependence token to store stage */
  uint64_t push_next_dep  : 1;
  /*! \brief Source/destination SRAM for store/load instruction, NOTED: not used */
  uint64_t memory_type    : RSAT_MEMOP_ID_BIT_WIDTH;


  /*! \brief SRAM base address (pointer to memory elem type) */
  uint64_t aff_sram_base  : RSAT_MEMOP_SRAM_ADDR_BIT_WIDTH;
  /*! \brief affine configure size */
  uint64_t aff_size       : RSAT_MEMOP_SIZE_BIT_WIDTH;
  /*! \brief empty */
  uint64_t empty_0        : 15;
  /*! \brief memory type for storing calculation results */
  uint64_t sink_mem       : 3;
  /*! \brief load data form inp1 */
  uint64_t load_inp1      : 1;
  /*! \brief load data form inp2 */
  uint64_t load_inp2      : 1;
  /*! \brief load data form inp3 */
  uint64_t load_inp3      : 1;
  /*! \brief load data form inp4 */
  uint64_t load_inp4      : 1;
  /*! \brief load data form out1 */
  uint64_t load_out1      : 1;
  /*! \brief load data form out2 */
  uint64_t load_out2      : 1;
  /*! \brief SRAM base address (pointer to memory elem type) */
  uint64_t cfg_sram_base  : RSAT_MEMOP_SRAM_ADDR_BIT_WIDTH;
  /*! \brief affine configure size */
  uint64_t cfg_size       : RSAT_MEMOP_SIZE_BIT_WIDTH;
  /*! \brief empty */
  uint64_t empty_1        : 29;
} RSATCompInsn;


/*! \brief RSAT ALU instruction converter */
union RSATInsn {
  /*! \brief RSAT generic instruction */
  RSATGenericInsn generic;
  /*! \brief RSAT load/store instruction */
  RSATMemInsn mem;
  /*! \brief RSAT compute instruction */
  RSATCompInsn comp;
};


// #ifdef __cplusplus
// }
// #endif
#endif  // RSAT_HW_SPEC_H_
