/*!
 * \file rsat/driver.h
 * \brief Driver interface that is used by runtime.
 *
 * Driver's implementation is device specific.
 */
#ifndef RSAT_DRIVER_H_
#define RSAT_DRIVER_H_
// #include <iostream>
// #include <cstring>
// #include <fstream>
// #include <vector>
// #include <string>
#include <rsat/hw_spec_const.h>

#ifdef __cplusplus
extern "C" {
#endif

#include <stdint.h>
#include <stdlib.h>

/*! \brief Physically contiguous buffer size limit */
#ifndef RSAT_MAX_XFER
// #define RSAT_MAX_XFER (1<<25)
#define RSAT_MAX_XFER (1<<16)
#endif

/*! PAGE SIZE */
#define RSAT_PAGE_BITS 16
#define RSAT_PAGE_BYTES (1 << RSAT_PAGE_BITS)

/*! \brief Device resource context  */
typedef void * RSATDeviceHandle;

// /*! \brief physical address */
// #ifdef USE_RSAT64
typedef uint64_t rsat_phy_addr_t;
// #else
// typedef uint32_t rsat_phy_addr_t;
// #endif

// #if USE_CFG16
// typedef uint16_t rsat_cfg_t;
// #elif USE_CFG32
// typedef uint32_t rsat_cfg_t;
// #elif USE_CFG64
// typedef uint64_t rsat_cfg_t;
// #elif USE_CFG128
// typedef uint128_t rsat_cfg_t;
// #endif

// #if USE_AFF16
// typedef uint16_t rsat_aff_t;
// #elif USE_AFF32
// typedef uint32_t rsat_aff_t;
// #elif USE_AFF64
// typedef uint64_t rsat_aff_t;
// #elif USE_AFF128
// typedef uint128_t rsat_aff_t;
// #endif

// typedef unsigned long long uint64_t;

/*!
 * \brief Allocate a device resource handle
 * \return The device handle.
 */
RSATDeviceHandle RSATDeviceAlloc();

/*!
 * \brief Free a device handle
 * \param handle The device handle to be freed.
 */
void RSATDeviceFree(RSATDeviceHandle handle);

/*!
 * \brief Launch the instructions block until done.
 * \param device The device handle.
 * \param insn_phy_addr The physical address of instruction stream.
 * \param insn_count Instruction count.
 * \param wait_cycles The maximum of cycles to wait
 *
 * \return 0 if running is successful, 1 if timeout.
 */
int RSATDeviceRun(RSATDeviceHandle device,
                 rsat_phy_addr_t insn_phy_addr,
                 uint32_t insn_count,
                 uint32_t wait_cycles);

/*!
 * \brief Allocates physically contiguous region in memory readable/writeable by FPGA.
 * \param size Size of the region in Bytes.
 * \param cached Region can be set to not cached (write-back) if set to 0.
 * \return A pointer to the allocated region.
 */
void* RSATMemAlloc(size_t size, int cached);

/*!
 * \brief Frees a physically contiguous region in memory readable/writeable by FPGA.
 * \param buf Buffer to free.
 */
void RSATMemFree(void* buf);

/*!
 * \brief Returns a physical address to the region of memory allocated with RSATMemAlloc.
 * \param buf Pointer to memory region allocated with RSATMemAlloc.
 * \return The physical address of the memory region.
 */
rsat_phy_addr_t RSATMemGetPhyAddr(void* buf);

/*!
 * \brief Performs a copy operation from host memory to buffer allocated with RSATMemAlloc.
 * \param dst The desination buffer in FPGA-accessible memory. Has to be allocated with RSATMemAlloc.
 * \param src The source buffer in host memory.
 * \param size Size of the region in Bytes.
 */
void RSATMemCopyFromHost(void* dst, const void* src, size_t size);

/*!
 * \brief Performs a copy operation from buffer allocated with RSATMemAlloc to host memory.
 * \param dst The destination buffer in host memory.
 * \param src The source buffer in FPGA-accessible memory. Has to be allocated with RSATMemAlloc.
 * \param size Size of the region in Bytes.
 */
void RSATMemCopyToHost(void* dst, const void* src, size_t size);

/*!
 * \brief Flushes the region of memory out of the CPU cache to DRAM.
 * \param vir_addr Pointer to memory region allocated with VTAMemAlloc to be flushed.
 *                 This need to be the virtual address.
 * \param phy_addr Pointer to memory region allocated with VTAMemAlloc to be flushed.
 *                 This need to be the physical address.
 * \param size Size of the region to flush in Bytes.
 */
void RSATFlushCache(void* vir_addr, rsat_phy_addr_t phy_addr, int size);

/*!
 * \brief Invalidates the region of memory that is cached.
 * \param vir_addr Pointer to memory region allocated with RSATMemAlloc to be invalidated.
 *                 This need to be the virtual address.
 * \param phy_addr Pointer to memory region allocated with RSATMemAlloc to be invalidated.
 *                 This need to be the physical address.
 * \param size Size of the region to invalidate in Bytes.
 */
void RSATInvalidateCache(void* vir_addr, rsat_phy_addr_t phy_addr, int size);

#ifdef __cplusplus
}
#endif
#endif // RSAT_DRIVER_H_