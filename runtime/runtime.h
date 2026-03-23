/*!
 * \file runtime.h
 * \brief RSAT runtime library.
 */

#ifndef RSAT_RUNTIME_RUNTIME_H_
#define RSAT_RUNTIME_RUNTIME_H_
#include <boost/multiprecision/cpp_int.hpp>
#ifdef __cplusplus
extern "C" {
#endif

#include <tvm/runtime/c_runtime_api.h>
// #include <tvm/runtime/container/string.h>
// #include <boost/multiprecision/cpp_int.hpp>
#include <rsat/hw_spec_const.h>
#include <rsat/driver.h>

#include <string>

#define RSAT_MEMCPY_H2D 1
#define RSAT_MEMCPY_D2H 2
#define RSAT_MEMCPY_D2D 3

#define RSAT_DEBUG_DUMP_INSN (1 << 1)
#define RSAT_DEBUG_DUMP_CONFIGUREINFO (1 << 2)
#define RSAT_DEBUG_SKIP_READ_BARRIER (1 << 3)
#define RSAT_DEBUG_SKIP_WRITE_BARRIER (1 << 4)
#define RSAT_DEBUG_FORCE_SERIAL (1 << 5)

#define ALLOC_ALIGNMENT 64

/*!
 * \brief Allocate data buffer.
 * \param size Buffer size.
 * \return A pointer to the allocated buffer.
 */
TVM_DLL void* RSATBufferAlloc(size_t size);

/*!
 * \brief Free data buffer.
 * \param buffer The data buffer to be freed.
 */
TVM_DLL void RSATBufferFree(void* buffer);

/*!
 * \brief Copy data buffer from one location to another.
 * \param from The source buffer base address.
 * \param from_offset The offset of the source buffer.
 * \param to The target buffer base address.
 * \param to_offset The offset of the target buffer.
 * \param size Size of copy.
 * \param kind_mask The memory copy kind.
 */
TVM_DLL void RSATBufferCopy(const void* from, size_t from_offset, void* to, size_t to_offset,
                           size_t size, int kind_mask);

/*! \brief RSAT command handle */
typedef void* RSATCommandHandle;

/*! \brief Shutdown hook of RSAT to cleanup resources */
TVM_DLL void RSATRuntimeShutdown();

/*!
 * \brief Get thread local command handle.
 * \return A thread local command handle.
 */
TVM_DLL RSATCommandHandle RSATTLSCommandHandle();

/*!
 * \brief Get the buffer access pointer on CPU.
 * \param cmd The RSAT command handle.
 * \param buffer The data buffer.
 * \return The pointer that can be accessed by the CPU.
 */
TVM_DLL void* RSATBufferCPUPtr(RSATCommandHandle cmd, void* buffer);

/*!
 * \brief Perform a write barrier to make a memory region visible to the CPU.
 * \param cmd The RSAT command handle.
 * \param buffer The head buffer pointer.
 * \param elem_bits The size in bits of each element.
 * \param start The start of the region (in elements).
 * \param extent The end of the region (in elements).
 */
TVM_DLL void RSATWriteBarrier(RSATCommandHandle cmd, void* buffer, uint32_t elem_bits, uint32_t start,
                             uint32_t extent);

/*!
 * \brief Perform a read barrier to a memory region visible to RSAT.
 * \param cmd The RSAT command handle.
 * \param buffer The head buffer pointer.
 * \param elem_bits The unit bits of each elements.
 * \param start The start of the region (in elements).
 * \param extent The end of the region (in elements).
 */
TVM_DLL void RSATReadBarrier(RSATCommandHandle cmd, void* buffer, uint32_t elem_bits, uint32_t start,
                            uint32_t extent);

/*!
 * \brief Set debug mode on the command handle.
 * \param cmd The RSAT command handle.
 * \param debug_flag The debug flag.
 */
TVM_DLL void RSATSetDebugMode(RSATCommandHandle cmd, int debug_flag);

/*!
 * \brief Perform a 2D data load from DRAM.
 *  Sizes are measured in units of vector elements.
 * \param cmd The RSAT command handle.
 * \param src_dram_addr Source DRAM address.
 * \param src_elem_offset The source DRAM offset in number of unit elements.
 * \param x_size The lowest dimension (x axis) size in number of unit elements.
 * \param y_size The number of rows (y axis).
 * \param x_stride The x axis stride.
 * \param x_pad_before The start padding on x axis.
 * \param y_pad_before The start padding on y axis.
 * \param x_pad_after The end padding on x axis.
 * \param y_pad_after The end padding of y axis.
 * \param dst_sram_index Destination SRAM index.
 * \param dst_memory_type Destination memory type.
 */
TVM_DLL void RSATLoadBuffer2D(RSATCommandHandle cmd, void* src_dram_addr, uint32_t src_elem_offset,
                             uint32_t x_size, uint32_t y_size, uint32_t x_stride,
                             uint32_t x_pad_before, uint32_t y_pad_before, uint32_t x_pad_after,
                             uint32_t y_pad_after, uint32_t dst_sram_index,
                             uint32_t dst_memory_type);

/*!
 * \brief Perform a 2D data load from DRAM.
 *  Sizes are measured in units of vector elements.
 * \param cmd The RSAT command handle.
 * \param src_elem_offset The source DRAM offset in number of unit elements.
 * \param x_size The lowest dimension (x axis) size in number of unit elements.
 * \param y_size The number of rows (y axis).
 * \param x_stride The x axis stride.
 * \param x_pad_before The start padding on x axis.
 * \param y_pad_before The start padding on y axis.
 * \param x_pad_after The end padding on x axis.
 * \param y_pad_after The end padding of y axis.
 * \param dst_sram_index Destination SRAM index.
 * \param dst_memory_type Destination memory type.
 */
TVM_DLL void RSATStoreInitBuffer2D(RSATCommandHandle cmd, uint32_t src_elem_offset,
                             uint32_t x_size, uint32_t y_size, uint32_t x_stride,
                             uint32_t x_pad_before, uint32_t y_pad_before, uint32_t x_pad_after,
                             uint32_t y_pad_after, uint32_t dst_sram_index,
                             uint32_t dst_memory_type);



/*!
 * \brief Perform a 2D data store into DRAM
 *  Sizes are measured in units of vector elements.
 * \param cmd The RSAT command handle.
 * \param src_sram_index Source SRAM index.
 * \param src_memory_type Source memory type.
 * \param dst_dram_addr Destination DRAM address.
 * \param dst_elem_offset The destination DRAM offset in number of unit elements.
 * \param x_size The lowest dimension (x axis) size in number of unit elements.
 * \param y_size The number of rows.
 * \param x_stride The x axis stride.
 */
TVM_DLL void RSATStoreBuffer2D(RSATCommandHandle cmd, uint32_t src_sram_index,
                              uint32_t src_memory_type, void* dst_dram_addr,
                              uint32_t dst_elem_offset, uint32_t x_size, uint32_t y_size,
                              uint32_t x_stride);

/*!
 * \brief Push affine infomation
 * \param affine_bit The configure information of affine configure
 */
TVM_DLL void RSATExternAff(RSATCommandHandle cmd, int comp_aff_index, 
                            int comp_inp1_start_addr, int comp_inp2_start_addr, 
                            int comp_inp3_start_addr, int comp_inp4_start_addr, 
                            int comp_out1_start_addr, int comp_out2_start_addr, 
                            int preload_aff_index, 
                            int preload_inp1_start_addr, int preload_inp2_start_addr, 
                            int preload_inp3_start_addr, int preload_inp4_start_addr, 
                            int preload_out1_start_addr, int preload_out2_start_addr);

/*!
 * \brief Push affine infomation
 * \param cfg_bit The configure information of config configure
 */
TVM_DLL void RSATExternCfg(RSATCommandHandle cmd, int comp_cfg_index, int preload_cfg_index);

/*!
 * \brief Push dependence token.
 * \param cmd The RSAT command handle.
 * \param from_qid The source queue.
 * \param to_qid The destination queue.
 * \return 0 if success.
 */
TVM_DLL int RSATDepPush(RSATCommandHandle cmd, int from_qid, int to_qid);

/*!
 * \brief Pop dependence signal.
 * \param cmd The RSAT command handle.
 * \param from_qid The source queue.
 * \param to_qid The destination queue.
 * \return 0 if success.
 */
TVM_DLL int RSATDepPop(RSATCommandHandle cmd, int from_qid, int to_qid);

/*!
 * \brief Synchronize the command handle.
 *  Commit all the instructions to RSAT and wait until
 *  the accelerator finishes its job.
 *  Perform all of the out-of-order DRAM stores.
 * \param cmd The RSAT command handle.
 * \param wait_cycles The limit of poll cycles.
 *
 */
TVM_DLL void RSATSynchronize(RSATCommandHandle cmd, uint32_t wait_cycles);

/*!
 * \brief compute the command handle.
 *  Commit all the instructions to RSAT and wait until
 *  the accelerator finishes its job.
 *  Perform all of the out-of-order DRAM stores.
 * \param cmd The RSAT command handle.
 * \param prload_port The preload adg port.
 * \param compute_port The compute adg port.
 * \param affine_bit The affine configure bit.
 * \param config_bit The rsat configure bit.
 *
 */
TVM_DLL void RSATComp(RSATCommandHandle cmd, 
                      int isLoadInp1, int isLoadInp2, 
                      int isLoadInp3, int isLoadInp4, 
                      int isLoadOut1, int isLoadOut2, 
                      int StoreMem, 
                      int aff_index, int cfg_index, 
                      int inp1_start_addr, int inp2_start_addr, 
                      int inp3_start_addr, int inp4_start_addr, 
                      int out1_start_addr, int out2_start_addr);


/*!
 * \brief compute the command handle.
 *  Commit all the instructions to RSAT and wait until
 *  the accelerator finishes its job.
 *  Perform all of the out-of-order DRAM stores.
 * \param cmd The RSAT command handle.
 * \param prload_port The preload adg port.
 * \param compute_port The compute adg port.
 * \param affine_bit The affine configure bit.
 * \param config_bit The rsat configure bit.
 *
 */
TVM_DLL void RSATCompLoad(RSATCommandHandle cmd, 
                      int isLoadInp1, int isLoadInp2, 
                      int isLoadInp3, int isLoadInp4, 
                      int isLoadOut1, int isLoadOut2, 
                      int StoreMem, 
                      int aff_index, int cfg_index, 
                      int inp1_start_addr, int inp2_start_addr, 
                      int inp3_start_addr, int inp4_start_addr, 
                      int out1_start_addr, int out2_start_addr);

#ifdef __cplusplus
}
#endif
#endif  // RSAT_RUNTIME_RUNTIME_H_
