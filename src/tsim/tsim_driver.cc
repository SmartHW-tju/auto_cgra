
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
#include "virtual_memory.h"

namespace rsat {
namespace tsim {


class Device {
 public:
  Device() {};

  int Run(rsat_phy_addr_t insn_phy_addr,
          uint32_t insn_count,
          uint32_t wait_cycles) {
    std::cout << "RSAT tsim starting ...: " << std::endl;
    this->writeMemToFile();
    this->WaitForCompletion(insn_phy_addr, insn_count, wait_cycles);
    this->readMemFromFile();
    return 0;
  }

 private:
  void writeMemToFile(){
    rsat::vmem::VirtualMemoryManager::Global()->WriteVirtualMemoryToFile();
    std::string tempDirPath_ = rsat::vmem::VirtualMemoryManager::Global()->tempDirPath_;
  }


  void readMemFromFile(){
    rsat::vmem::VirtualMemoryManager::Global()->ReadDataFromFile();
  }

  void WaitForCompletion(rsat_phy_addr_t insn_phy_addr, 
                          uint32_t insn_count,
                          uint32_t wait_cycles) {

    boost::filesystem::path currentPath = boost::filesystem::current_path();
    LOG(INFO) << "Current path: " << currentPath.string();

    const char* targetDirectory = std::getenv("RSAT_HW_PATH");
    if(! targetDirectory){
        std::cout << "RSAT_HW_PATH environment variable not found.\n";
    }
    const char* rsat_hdl_cfg = std::getenv("RSAT_HDL_CONFIGURAL");
    if(! rsat_hdl_cfg){
        std::cout << "RSAT_HDL_CONFIGURAL environment variable not found.\n";
    }

    char* currentDirectory = getcwd(nullptr, 0);
    if (currentDirectory == nullptr) {
        perror("Error getting current directory");
        return;
    }

    if (chdir(targetDirectory) != 0) {
        perror("Error changing to target directory");
        free(currentDirectory);
        return ;
    }

    std::stringstream sbt_cmd;
    sbt_cmd << "sbt 'testOnly unittest.top.tsim'";
    sbt_cmd << " -Dhdl_config=" << (rsat_hdl_cfg);
    sbt_cmd << " -Ddata_path=" << (currentPath.string() + "/temp_tsim");
    sbt_cmd << " -Dmem_addr=" << insn_phy_addr;
    sbt_cmd << " -DinstCount=" << insn_count;
    sbt_cmd << " -Dwait_cycles=" << (100000);
    // 执行 sbt 命令
    [[maybe_unused]] int sbtResult = std::system(sbt_cmd.str().c_str());
    if (chdir(currentDirectory) != 0) {
        perror("Error changing back to current directory");
    }
    free(currentDirectory);

    return;
  }

  std::string tempDirPath_;

  };

  } // namespace tsim
}// namespace rsat


void* RSATMemAlloc(size_t size, int cached) {
  std::cout << "RSATMemAlloc:" << size << std::endl;
  return rsat::vmem::VirtualMemoryManager::Global()->Alloc(size);
}

void RSATMemFree(void* buf) {
  rsat::vmem::VirtualMemoryManager::Global()->Free(buf);
}

rsat_phy_addr_t RSATMemGetPhyAddr(void* buf) {
  return rsat::vmem::VirtualMemoryManager::Global()->GetPhyAddr(buf);
}

void RSATMemCopyFromHost(void* dst, const void* src, size_t size) {
  // rsat::vmem::VirtualMemoryManager::Global()->MemCopyFromHost(dst, src, size);
  // std::cout << "dst address: " << dst << " src address: " << src << " size: " << size << std::endl;  
  // // const size_t* srcBytes = reinterpret_cast<const size_t*>(src);
  // std::cout << "Data to be transferred: " << std::endl; 
  // const size_t numBytes = size / 8; // 64 bits = 8 bytes
  // const uint64_t* dataBytes = reinterpret_cast<const uint64_t*>(src);

  // std::cout << "Data in 512-bit hexadecimal format: \n";
  // for (size_t i = 0; i < numBytes; i += 2) {
  //   for (size_t j = 0; j < 2; j++) {
  //     std::cout << std::hex << std::setfill('0') << std::setw(16) << dataBytes[i + j] << " ";
  //   }
  //   std::cout << std::endl;

  //   if ((i + 2) % 16 == 0) {
  //     std::cout << std::endl;
  //   }
  // }
  // std::cout << std::endl;

  memcpy(dst, src, size);
}

void RSATMemCopyToHost(void* dst, const void* src, size_t size) {
  // rsat::vmem::VirtualMemoryManager::Global()->MemCopyToHost(dst, src, size);
  memcpy(dst, src, size);
}

void RSATFlushCache(void* vir_addr, rsat_phy_addr_t phy_addr, int size) {
}

void RSATInvalidateCache(void* vir_addr, rsat_phy_addr_t phy_addr, int size) {
}

RSATDeviceHandle RSATDeviceAlloc() {
  return new rsat::tsim::Device();
}

void RSATDeviceFree(RSATDeviceHandle handle) {
  delete static_cast<rsat::tsim::Device*>(handle);
}

int RSATDeviceRun(RSATDeviceHandle handle,
                 rsat_phy_addr_t insn_phy_addr,
                 uint32_t insn_count,
                 uint32_t wait_cycles) {
  std::cout << "RSATDeviceRun insn_phy_addr = 0x" << std::hex << insn_phy_addr << std::endl;
  std::cout << "RSATDeviceRun insn_count = " << std::dec << insn_count << std::endl;
  return static_cast<rsat::tsim::Device*>(handle)->Run(
      insn_phy_addr,
      insn_count,
      wait_cycles);
}