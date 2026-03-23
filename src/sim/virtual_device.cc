#include <dmlc/logging.h>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <list>
#include <utility>
#include <iterator>
#include <unordered_map>
#include <map>
#include <mutex>
#include <iostream>
#include <sstream>
#include <string>
#include <boost/filesystem.hpp>
#include <rsat/hw_spec_const.h>
#include "virtual_device.h"


void VituralDevice::init(size_t mem_size) {
    char* mem = new char[mem_size];
    mem_size_ = mem_size;
    _mem = mem;
    _alignment = 4096;
    mem_chunk_t init_chunk = {.offset = 0, .size = mem_size, .occupied = false};
    _mem_chunks.push_back(init_chunk);
}

vir_mem_off_t VituralDevice::alloc(size_t size) {
    LOG(INFO) << "VituralDevice size = " << size;
  auto iter = _mem_chunks.begin();
  size_t aligned_size = ((size + _alignment - 1) / _alignment) * _alignment;

  while (iter != _mem_chunks.end() && (iter->occupied || (iter->size < aligned_size))) {
    iter++;
  }

    if (iter == _mem_chunks.end()) return MEM_OFF_ERR;

  iter->occupied = true;
  if (iter->size != aligned_size) {
    mem_chunk_t rem = {iter->offset + aligned_size, iter->size - aligned_size, false};
    iter->size = aligned_size;
    _mem_chunks.insert(std::next(iter), rem);
  }
    return iter->offset;
}

void VituralDevice::free(vir_mem_off_t offset) {
    auto iter = _mem_chunks.begin();
    while (iter != _mem_chunks.end() && iter->offset < offset) iter++;

    if (iter == _mem_chunks.end() || iter->offset != offset || !iter->occupied) {
        return;
    }
    iter->occupied = false;
    if (iter != _mem_chunks.begin() && !std::prev(iter)->occupied) iter--;

    while (std::next(iter) != _mem_chunks.end() && !std::next(iter)->occupied) {
        iter->size += std::next(iter)->size;
        _mem_chunks.erase(std::next(iter));
    }
}


// MemCopyFromHost
void VituralDevice::writeMem(vir_mem_off_t offset, const void *buf, size_t nbyte) {
    LOG(INFO)  << "Write Mem: offset = " << offset << ", nbyte = " << nbyte;

    if (offset + nbyte > mem_size_) {
        LOG(ERROR) << "Memory access out of bounds!";
    }
    memcpy(_mem + offset, buf, nbyte); 

  LOG(INFO) << "writeMem after"; 
  const size_t numBytes = nbyte / 8; // 64 bits = 8 bytes
  const uint64_t* dataBytes = reinterpret_cast<const uint64_t*>(_mem + offset);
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

}

void VituralDevice::readMem(vir_mem_off_t offset, void *buf, size_t nbyte) {
    LOG(INFO)  << "Read Mem: offset = " << offset << ", nbyte = " << nbyte;
    memcpy(buf, _mem + offset, nbyte);
}

void VituralDevice::deinit() {
    delete[] _mem;
}
void VituralDevice::WriteVirtualMemoryToFile() {
    // 创建临时目录和文件
    boost::filesystem::path currentPath = boost::filesystem::current_path();
    std::string tempDirName = "temp_sim";
    tempDirPath_ = currentPath.string() + "/" + tempDirName;

    if (boost::filesystem::exists(tempDirPath_)) {
        boost::filesystem::remove_all(tempDirPath_);
    }

    if (boost::filesystem::create_directory(tempDirPath_)) {
        datafileName_ = tempDirPath_ + "/" + "vmem.txt";

        std::ofstream file(datafileName_, std::ios::binary); 
        if (!file.is_open()) {
            std::cerr << "Failed to open file: " << datafileName_ << std::endl;
            return;
        }
        const uint64_t* dataBytes = reinterpret_cast<const uint64_t*>(_mem);
        for (size_t i = 0; i < mem_size_; i += 1) {
            for (size_t j = 0; j < 1; j++) {
                file << std::hex << std::setfill('0') << std::setw(16) << dataBytes[i + j];
            }
            file << std::endl;
        }
        file.close();
        std::cout << "Created temporary directory Done! " << std::endl;

    //     std::string BindatafileName_ = tempDirPath_ + "/" + "vmem.bin";
    //     std::ofstream fileBin(BindatafileName_, std::ifstream::binary); 
    //     if (!fileBin.is_open()) {
    //         std::cerr << "Failed to open file: " << datafileName_ << std::endl;
    //         return;
    //     }
    //     fileBin.write(reinterpret_cast<const char*>(_mem), mem_size_);
    //     fileBin.close();
    }
    std::cout << "Virtual memory written to file Done! " << std::endl;
}

void VituralDevice::ReadDataFromFile() {
    std::string result = tempDirPath_ + "/" + "vmem_out.txt";
    std::ifstream file(result);
    if (!file.is_open()) {
        std::cerr << "Failed to open file: " << result << std::endl;
        return;
    }

    for (size_t j = 0; j < mem_size_; j++) {
        std::string line;
        if (std::getline(file, line)) {
            int data = std::stoi(line, nullptr, 16);
            // 将整数数据写入到页面中
            _mem[j] = static_cast<unsigned char>(data);
        } else {
            // 文件中的数据不足，处理错误情况
            std::cerr << "Not enough data in file: " << datafileName_ << std::endl;
            return;
        }
    }
    file.close();    
}

VituralDevice::~VituralDevice() { deinit(); }


int VituralDevice::Run(rsat_phy_addr_t insn_phy_addr,
          uint32_t insn_count,
          uint32_t wait_cycles) {
    std::cout << "RSAT tsim starting ...: " << std::endl;
    this->WriteVirtualMemoryToFile();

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
        return 1;
    }

    if (chdir(targetDirectory) != 0) {
        perror("Error changing to target directory");
        // free(currentDirectory);
        return 1;
    }
    return 0;
  }
