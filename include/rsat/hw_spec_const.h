
#ifndef RSAT_HW_SPEC_CONST_H_
#define RSAT_HW_SPEC_CONST_H_
#include <boost/multiprecision/cpp_int.hpp>

typedef uint64_t rsat_aff_t;

typedef uint64_t rsat_cfg_t;

#define USE_RSAT64

/*! Memory bus width */
#define RSAT_BUS_WIDTH 512

/*! Instruction data type width */
#define RSAT_INS_WIDTH 128

/*! Compute data type width */
#define RSAT_DATA_WIDTH 64

/*! module configure type width */
#define RSAT_CONFIG_WIDTH 64

/*! affine configure type width */
#define RSAT_AFFINE_WIDTH 64

/*! unified buffer mask type width */
#define UB_MASK_WIDTH 8

/*! unified buffer addr width */
#define UB_ADDR_WIDTH 18

/*! unified buffer shifter addr width */
#define UB_SHIFTER_ADDR_WIDTH 3

/*! Compute data VECTOR SIZE */

#define RSAT_DATA_VECTOR_SIZE 1

/*! Input vector size in bits */

#define RSAT_DATA_MATRIX_WIDTH (RSAT_DATA_VECTOR_SIZE * RSAT_DATA_WIDTH)
/*! Weight vector size in bits */

#define RSAT_CONFIG_MATRIX_WIDTH RSAT_CONFIG_WIDTH
/*! Accumulator vector size in bits */

#define RSAT_AFFINE_MATRIX_WIDTH RSAT_AFFINE_WIDTH
/*! Ratio between input matrix size and axi width */

#define DATA_MAT_AXI_RATIO (RSAT_DATA_MATRIX_WIDTH / RSAT_BUS_WIDTH)
/*! Ratio between weight matrix size and axi width */

#define CONFIG_MAT_AXI_RATIO (RSAT_CONFIG_MATRIX_WIDTH / RSAT_BUS_WIDTH)
/*! Ratio between accumulator matrix size and axi width */

#define AFFINE_MAT_AXI_RATIO (RSAT_AFFINE_MATRIX_WIDTH / RSAT_BUS_WIDTH)
/*! Ratio between output matrix size and axi width */

#define OUT_MAT_AXI_RATIO (RSAT_OUT_MATRIX_WIDTH / RSAT_BUS_WIDTH)
/*! Size of instruction buffer element in B */

#define RSAT_INS_ELEM_BYTES (RSAT_INS_WIDTH / 8)
/*! Size of uop buffer element in B*/

#define RSAT_CONFIG_ELEM_BYTES (RSAT_CONFIG_MATRIX_WIDTH / 8)
/*! Size of activation buffer element in B*/

#define RSAT_AFFINE_ELEM_BYTES (RSAT_AFFINE_MATRIX_WIDTH / 8)
/*! Size of weight buffer element in B*/

#define RSAT_DATA_ELEM_BYTES (RSAT_DATA_MATRIX_WIDTH / 8)
/*! data buffer depth */

#define RSAT_DATA_BUFF_DEPTH 1024
/*!  instruction buffer depth*/

#define RSAT_INST_BUFF_DEPTH 1024
/*! affine configure buffer depth */

#define RSAT_AFFINE_BUFF_DEPTH 1024
/*!  array configure infomation buffer depth*/

#define RSAT_CONFIG_BUFF_DEPTH 1024
/*! Instruction opcode field bitwidth */

#define RSAT_OPCODE_BIT_WIDTH 3
/*! Opcode: load encoding */
#define RSAT_OPCODE_LOAD 1
/*! Opcode: store encoding */
#define RSAT_OPCODE_STORE 2
/*! Opcode: GEMM encoding */
#define RSAT_OPCODE_COMPUTE 3
/*! Opcode: finish encoding */
#define RSAT_OPCODE_FINISH 4
/*! Memory type field bitwidth */
#define RSAT_MEMOP_ID_BIT_WIDTH 4
/*! Load/Store Instruction: DRAM address width*/
#define RSAT_MEMOP_SRAM_ADDR_BIT_WIDTH 16
/*! Load/Store Instruction: DRAM address width*/
#define RSAT_MEMOP_DRAM_ADDR_BIT_WIDTH 32
/*! Load/Store Instruction: transfer size width*/
#define RSAT_MEMOP_SIZE_BIT_WIDTH 16
/*! Load/Store Instruction: stride size width*/
#define RSAT_MEMOP_STRIDE_BIT_WIDTH 16
/*! Load/Store Instruction: padding width*/
#define RSAT_MEMOP_PAD_BIT_WIDTH 4
/*! Load/Store Instruction: padding value encoding width*/
#define RSAT_MEMOP_PAD_VAL_BIT_WIDTH 2
/*! Mem ID constant: inp1 */
#define RSAT_MEM_ID_INP1 0
/*! Mem ID constant: inp2 */
#define RSAT_MEM_ID_INP2 1
/*! Mem ID constant: out1 */
#define RSAT_MEM_ID_OUT1 2
/*! Mem ID constant: out2 */
#define RSAT_MEM_ID_OUT2 3
/*! Mem ID constant: config */
#define RSAT_MEM_ID_AFF 4

/*! Mem ID constant: affine */
#define RSAT_MEM_ID_CFG 5
/*! Mem ID constant: out1 */
#define RSAT_MEM_ID_INIT_OUT1 6
/*! Mem ID constant: out2 */
#define RSAT_MEM_ID_INIT_OUT2 7
/*! Mem ID constant: inp3 */
#define RSAT_MEM_ID_INP3 8
/*! Mem ID constant: inp4 */
#define RSAT_MEM_ID_INP4 9
#endif  // RSAT_HW_SPEC_CONST_H_