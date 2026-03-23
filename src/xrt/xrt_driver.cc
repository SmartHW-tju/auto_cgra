#include "xrt_device.h"
#include <rsat/driver.h>
#include <tvm/runtime/registry.h>
#include <tvm/runtime/logging.h>
#include <string>
#include <iostream>

/* This identifier is used to differentiate between offset and virtual
 * address, it will prevent zero been returned as a valid address */
#define MEM_ADDR_IDENTIFIER (0x18000000)

static XRTFPGADevice xrt_device;

static inline void* mem_get_addr(xrt_mem_off_t offset) {
  void* ret = reinterpret_cast<void*>(offset + MEM_ADDR_IDENTIFIER);
  // void* ret = reinterpret_cast<void*>(offset);
  return ret;
}

static inline xrt_mem_off_t mem_get_offset(const void* addr) {
  xrt_mem_off_t ret = (xrt_mem_off_t)addr - MEM_ADDR_IDENTIFIER;
  return ret;
}

void* RSATMemAlloc(size_t size, int cached) {
  xrt_mem_off_t offset = xrt_device.alloc(size);
  LOG(INFO)  << "RSATMemAlloc size: " <<  size;
  // LOG(INFO)  << "XRT_MEM_OFF_ERR: " <<  XRT_MEM_OFF_ERR;
  if (offset == XRT_MEM_OFF_ERR) return NULL;
  void* addr = mem_get_addr(offset);
  LOG(INFO)  << "RSATMemAlloc addr: 0x" << std::hex << std::setfill('0') << std::setw(16) << reinterpret_cast<uint64_t>(offset);
  return addr;
}

void RSATMemFree(void* buf) {
  xrt_mem_off_t offset = mem_get_offset(buf);
  xrt_device.free(offset);
}

rsat_phy_addr_t RSATMemGetPhyAddr(void* buf) {
  xrt_mem_off_t offset = mem_get_offset(buf);
  LOG(INFO)  << "RSATMemGetPhyAddr addr: 0x" << std::hex << std::setfill('0') << std::setw(16) << (rsat_phy_addr_t)offset;
  return (rsat_phy_addr_t)offset;
}

void RSATMemCopyFromHost(void* dst, const void* src, size_t size) {
  xrt_mem_off_t dst_offset = mem_get_offset(dst);
  xrt_device.writeMem(dst_offset, src, size);
}

void RSATMemCopyToHost(void* dst, const void* src, size_t size) {
  xrt_mem_off_t src_offset = mem_get_offset(src);
  xrt_device.readMem(src_offset, dst, size);
}


RSATDeviceHandle RSATDeviceAlloc() { return (RSATDeviceHandle) & xrt_device; }

void RSATDeviceFree(RSATDeviceHandle handle) { (void)handle; }

int RSATDeviceRun(RSATDeviceHandle handle, rsat_phy_addr_t insn_phy_addr, uint32_t insn_count,
                 uint32_t wait_cycles) {
  (void)wait_cycles;
  xrt_mem_off_t offset = (xrt_mem_off_t)insn_phy_addr;
  LOG(INFO) << "insn_count: " << insn_count;
  LOG(INFO) << "insn_phy_addr: " << insn_phy_addr;
  return xrt_device.executeInstructions(offset, insn_count);
}

using tvm::runtime::TVMRetValue;
using tvm::runtime::TVMArgs;

TVM_REGISTER_GLOBAL("rsat.fpga.program").set_body([](TVMArgs args, TVMRetValue* rv) {
  std::string bitstream = args[0];
  int64_t mem_size = args[1];
  LOG(INFO) << "Program FPGA";
  xrt_device.setup(mem_size, bitstream);
});
