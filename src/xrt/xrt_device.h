#ifndef _RSAT_HW_XRTFPGA_DEVICE_H_
#define _RSAT_HW_XRTFPGA_DEVICE_H_

// #include "cmdlineparser.h"
#include <iostream>
#include <cstring>
#include <fstream>
#include <vector>
#include <string>

// XRT includes
#include "xrt/xrt_bo.h"
#include "xrt/xrt_device.h"
#include <experimental/xrt_xclbin.h>
#include "experimental/xrt_kernel.h"
#include <experimental/xrt_ip.h>

#define RSAT_START 0x1
#define RSAT_IDLE 0xC
#define CSR_OFFSET 0x0
#define USER_OFFSET 0x0
#define ARGS_OFFSET 0x18

#define INST_COUNT_OFFSET 0x10
#define CYCLE_COUNT_OFFSET 0x14
#define OUT1_WR_ENVT_OFFSET 0x18
#define OUT2_WR_ENVT_OFFSET 0x1c
#define INST_OFFSET 0x20
#define AFF_OFFSET 0x28
#define CFG_OFFSET 0x30
#define INP1_OFFSET 0x38
#define INP2_OFFSET 0x40
#define OUT1_OFFSET 0x48
#define OUT2_OFFSET 0x50

// #include <CL/opencl.h>
#include <list>
#include <vector>
#include <string>

typedef size_t xrt_mem_off_t;

#define XRT_MEM_OFF_ERR (SIZE_MAX)

#define DEFAULT_DEVICE_INDEX 0

#define DEFAULT_XCLBIN_PATH "cgra.xclbin"

#define KERNEL_NAME "cgra"

typedef struct {
//   std::string name;
  xrt_mem_off_t offset;
  size_t size;
  bool occupied;
} mem_chunk_t;

class XRTFPGADevice {
 private:
  int slotid;
  xrt::device device_handle;
  xrt::uuid uuid;
  xrt::ip kernel_handle;
  xrt::xclbin kernel_xclbin;
  std::vector<xrt::xclbin::ip> kernel_cu;
  xrt::xclbin::mem mem_handle;
  std::list<mem_chunk_t> _mem_chunks;
  xrt::bo _mem;
  size_t _alignment;
 public:
  XRTFPGADevice();

  /* Initialize instance, create OpenCL context for supported platforms */
  void init(const int device_index);

  /* Configure XRTFPGADevice device to be ready for RSAT tasks */
  int setup(size_t mem_size, std::string bistream_file);

  /* Allocate Memory on XRTFPGADevice */
  xrt_mem_off_t alloc(size_t size);

  /* Free Memory on XRTFPGADevice */
  void free(xrt_mem_off_t offset);

  /* Write to memory on XRTFPGADevice */
  void writeMem(xrt_mem_off_t offset, const void *buf, size_t nbyte);

  /* Read from memory on XRTFPGADevice */
  void readMem(xrt_mem_off_t offset, void *buf, size_t nbyte);

  /* Execute RSAT instructions on XRTFPGADevice */
  int executeInstructions(xrt_mem_off_t offset, size_t count);

  /* De-initialize instance, release OpenCL resources */
  void deinit();

  ~XRTFPGADevice();
};

#endif  // _RSAT_HW_XRTFPGA_DEVICE_H_
