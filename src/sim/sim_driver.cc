#include "virtual_device.h"
#include <tvm/runtime/module.h>
#include <tvm/runtime/registry.h>
#include <iostream>
#include <sstream>
#include <string>
#include <boost/filesystem.hpp>
#include <cstdlib>
#include <cstring>
#include <rsat/hw_spec_const.h>
#include <rsat/driver.h>

/* This identifier is used to differentiate between offset and virtual
 * address, it will prevent zero been returned as a valid address */
#define MEM_ADDR_IDENTIFIER (0x18000000)

static VituralDevice sim_device;

static inline void* mem_get_addr(vir_mem_off_t offset) {
  void* ret = reinterpret_cast<void*>(offset + MEM_ADDR_IDENTIFIER);
  // void* ret = reinterpret_cast<void*>(offset);
  return ret;
}

static inline vir_mem_off_t mem_get_offset(const void* addr) {
  vir_mem_off_t ret = (vir_mem_off_t)addr - MEM_ADDR_IDENTIFIER;
  return ret;
}

void* RSATMemAlloc(size_t size, int cached) {
  vir_mem_off_t offset = sim_device.alloc(size);
  LOG(INFO)  << "RSATMemAlloc size: " <<  size;
  // LOG(INFO)  << "MEM_OFF_ERR: " <<  MEM_OFF_ERR;
  if (offset == MEM_OFF_ERR) return NULL;
  void* addr = mem_get_addr(offset);
  LOG(INFO)  << "RSATMemAlloc addr: 0x" << std::hex << std::setfill('0') << std::setw(16) << reinterpret_cast<uint64_t>(offset);
  return addr;
}

void RSATMemFree(void* buf) {
  vir_mem_off_t offset = mem_get_offset(buf);
  sim_device.free(offset);
}

rsat_phy_addr_t RSATMemGetPhyAddr(void* buf) {
  vir_mem_off_t offset = mem_get_offset(buf);
  LOG(INFO)  << "RSATMemGetPhyAddr addr: 0x" << std::hex << std::setfill('0') << std::setw(16) << (rsat_phy_addr_t)offset;
  return (rsat_phy_addr_t)offset;
}

void RSATMemCopyFromHost(void* dst, const void* src, size_t size) {
  LOG(INFO) << "RSATMemCopyFromHost";
  std::cout << "dst address: " << dst << " src address: " << src << " size: " << size << std::endl;  
  // const size_t* srcBytes = reinterpret_cast<const size_t*>(src);
  std::cout << "Data to be transferred: " << std::endl; 
  const size_t numBytes = size / 8; // 64 bits = 8 bytes
  const uint64_t* dataBytes = reinterpret_cast<const uint64_t*>(src);
  std::cout << "Data in 512-bit hexadecimal format: \n";
  for (size_t i = 0; i < numBytes; i += 2) {
    for (size_t j = 0; j < 2; j++) {
      std::cout << std::hex << std::setfill('0') << std::setw(16) << dataBytes[i + j] << " ";
    }
    std::cout << std::endl;

    if ((i + 2) % 16 == 0) {
      std::cout << std::endl;
    }
  }
  std::cout << std::endl;
  vir_mem_off_t dst_offset = mem_get_offset(dst);
  LOG(INFO)  << "RSATMemCopyFromHost addr: " << dst_offset;
  sim_device.writeMem(dst_offset, src, size);
}

void RSATMemCopyToHost(void* dst, const void* src, size_t size) {
  LOG(INFO) << "RSATMemCopyToHost";
  std::cout << "dst address: " << dst << " src address: " << src << " size: " << size << std::endl;  
  // const size_t* srcBytes = reinterpret_cast<const size_t*>(src);
  std::cout << "Data to be transferred: " << std::endl; 
  const size_t numBytes = size / 8; // 64 bits = 8 bytes
  const uint64_t* dataBytes = reinterpret_cast<const uint64_t*>(src);

  std::cout << "Data in 512-bit hexadecimal format: \n";
  for (size_t i = 0; i < numBytes; i += 2) {
    for (size_t j = 0; j < 2; j++) {
      std::cout << std::hex << std::setfill('0') << std::setw(16) << dataBytes[i + j] << " ";
    }
    std::cout << std::endl;

    if ((i + 2) % 16 == 0) {
      std::cout << std::endl;
    }
  }
  std::cout << std::endl;
  vir_mem_off_t src_offset = mem_get_offset(src);
  LOG(INFO)  << "RSATMemCopyToHost addr: " << src_offset;
  sim_device.readMem(src_offset, dst, size);
}


RSATDeviceHandle RSATDeviceAlloc() { return (RSATDeviceHandle) & sim_device; }

void RSATDeviceFree(RSATDeviceHandle handle) { (void)handle; }

int RSATDeviceRun(RSATDeviceHandle handle, rsat_phy_addr_t insn_phy_addr, uint32_t insn_count,
                 uint32_t wait_cycles) {
  (void)wait_cycles;
  vir_mem_off_t offset = (vir_mem_off_t)insn_phy_addr;
  LOG(INFO) << "insn_count: " << insn_count;
  LOG(INFO) << "insn_phy_addr: " << insn_phy_addr;
  return sim_device.Run(offset, insn_count, wait_cycles);
}