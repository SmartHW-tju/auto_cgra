/*!
 * \file virtual_memory.cc
 * \brief Thread-safe virtal memory manager
 */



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
#include <rsat/driver.h>
#include "virtual_memory.h"


namespace rsat {
namespace vmem {

/*!
 * \brief Get virtual address given physical address.
 * \param phy_addr The simulator phyiscal address.
 * \return The true virtual address;
 */
void* VirtualMemoryManager::GetAddr(uint64_t phy_addr) {
  CHECK_NE(phy_addr, 0)
      << "trying to get address that is nullptr";
  std::lock_guard<std::mutex> lock(mutex_);
  uint64_t loc = (phy_addr >> kPageBits) - 1;
  CHECK_LT(loc, ptable_.size())
      << "phy_addr=" << phy_addr;
  Page* p = ptable_[loc];
  CHECK(p != nullptr);
  size_t offset = (loc - p->ptable_begin) << kPageBits;
  offset += phy_addr & (kPageSize - 1);
  // LOG(INFO)  << "GetPhyAddr addr: 0x" << std::hex << std::setfill('0') << std::setw(16) << ((p->ptable_begin) << kPageBits) + offset;
  return reinterpret_cast<char*>(p->data) + offset;
}

/*!
 * \brief Get physical address
 * \param buf The virtual address.
 * \return The true physical address;
 */
rsat_phy_addr_t VirtualMemoryManager::GetPhyAddr(void* buf) {
  std::lock_guard<std::mutex> lock(mutex_);
  auto it = pmap_.find(buf);
  uint64_t offset = 0;
  if (it == pmap_.end()) {
    for (it = pmap_.begin(); it != pmap_.end(); it++) {
      uint64_t bytes = it->second->num_pages << kPageBits;
      if ((buf >= it->first) && (buf < static_cast<char*>(it->first) + bytes)) {
        offset = static_cast<char*>(buf) - static_cast<char*>(it->first);
        break;
      }
    }
    CHECK(it != pmap_.end());
  }
  Page* p = it->second.get();
  // return ((p->ptable_begin + 1) << kPageBits) + offset;
  LOG(INFO)  << "GetPhyAddr addr: 0x" << std::hex << std::setfill('0') << std::setw(16) << ((p->ptable_begin) << kPageBits) + offset;
  return ((p->ptable_begin) << kPageBits) + offset;

}

/*!
 * \brief Allocate memory from manager
 * \param size The size of memory
 * \return The virtual address
 */
void* VirtualMemoryManager::Alloc(size_t size) {
  LOG(INFO) << "Alloc" << "\tsize = " << size;
  std::lock_guard<std::mutex> lock(mutex_);
  size_t npage = (size + kPageSize - 1) / kPageSize;
  auto it = free_map_.lower_bound(npage);
  if (it != free_map_.end()) {
    Page* p = it->second;
    free_map_.erase(it);
    return p->data;
  }
  size_t start = ptable_.size();
  std::unique_ptr<Page> p(new Page(start, npage));
  // insert page entry
  ptable_.resize(start + npage, p.get());
  void* data = p->data;
  pmap_[data] = std::move(p);
  return data;
}

/*!
 * \brief Free the memory.
 * \param size The size of memory
 * \return The virtual address
 */
void VirtualMemoryManager::Free(void* data) {
  std::lock_guard<std::mutex> lock(mutex_);
  if (pmap_.size() == 0) return;
  auto it = pmap_.find(data);
  CHECK(it != pmap_.end());
  Page* p = it->second.get();
  free_map_.insert(std::make_pair(p->num_pages, p));
}

/*!
 * \brief Copy from the host memory to device memory (virtual).
 * \param dst The device memory address (virtual)
 * \param src The host memory address
 * \param size The size of memory
 */
void VirtualMemoryManager::MemCopyFromHost(void* dst, const void * src, size_t size) {
  // std::cout << "\n\n-------------------" << std::endl;
  LOG(INFO) << "MemCopyFromHost" << "\tsize = " << size;
  void * addr = this->GetAddr(reinterpret_cast<uint64_t>(dst));
  memcpy(addr, src, size);
}

/*!
 * \brief Copy from the device memory (virtual) to host memory.
 * \param dst The host memory address
 * \param src The device memory address (virtual)
 * \param size The size of memory
 */
void VirtualMemoryManager::MemCopyToHost(void* dst, const void * src, size_t size) {
  LOG(INFO) << "MemCopyToHost" << "\tsize = " << size;
  void * addr = this->GetAddr(reinterpret_cast<uint64_t>(src));
  memcpy(dst, addr, size);
}

VirtualMemoryManager* VirtualMemoryManager::Global() {
  static VirtualMemoryManager inst;
  return &inst;
}

void VirtualMemoryManager::WriteVirtualMemoryToFile() {

  boost::filesystem::path currentPath = boost::filesystem::current_path();
  std::string tempDirName = "temp_tsim"; // 您可以自定义前缀
  // tempDirName += std::to_string(std::chrono::system_clock::now().time_since_epoch().count());
  tempDirPath_ = currentPath.string() + "/" + tempDirName;

  const size_t numBytes = kPageSize / 64; // 512 bits = 64 bytes

  std::cout << std::dec << std::endl;
  if (boost::filesystem::exists(tempDirPath_)) {
    boost::filesystem::remove_all(tempDirPath_);
  }
  if (boost::filesystem::create_directory(tempDirPath_)) {
    std::cout << "Created temporary directory: " << tempDirPath_ << std::endl;
    datafileName_ = tempDirPath_ + "/" +  "vmem.txt";

    std::ofstream file(datafileName_);
    if (!file.is_open()) {
      std::cerr << "Failed to open file: " << datafileName_ << std::endl;
      return;
    }


        for (const auto& page : ptable_) {
          // std::cout << "num_pages = " << page->num_pages << std::endl;
          for (size_t i = 0; i < page->num_pages; i++) {

            const uint64_t* dataBytes = reinterpret_cast<const uint64_t*>(&page->data[i]);
              // std::cout << "Data in 512-bit hexadecimal format: ";
              for (size_t i = 0; i < numBytes; i += 8) {
                  for (size_t j = 0; j < 8; j++) {
                      file << std::hex << std::setfill('0') << std::setw(16) << dataBytes[i + j] <<  std::endl;
                  }
                  }
          }
        }
      file.close();

      datafileName_ = tempDirPath_ + "/" +  "vmem_byte.txt";
      std::ofstream file_byte(datafileName_);
      if (!file_byte.is_open()) {
        std::cerr << "Failed to open file: " << datafileName_ << std::endl;
        return;
      }
      for (const auto& page : ptable_) {
        for (size_t i = 0; i < page->num_pages; i++) {
          unsigned char* charData = reinterpret_cast<unsigned char*>(&page->data[i]);
          for (size_t i = 0; i < kPageSize; i++) {
            file_byte << std::hex << std::setw(2) << std::setfill('0') << static_cast<int>(charData[i]) << std::endl;
          }
        }
      }
      file_byte.close();



      std::cout << "Virtual memory written to file Done! " << std::endl;
    }
}
void VirtualMemoryManager::ReadDataFromFile() {
  std::string result = tempDirPath_ + "/" + "vmem_out.txt";
  std::ifstream file(result);
  if (!file.is_open()) {
    std::cerr << "Failed to open file: " << result << std::endl;
    return;
  }

for (auto& page : ptable_) {
  for (size_t i = 0; i < page->num_pages; i++) {
    unsigned char* charData = reinterpret_cast<unsigned char*>(&page->data[i]);
    for (size_t j = 0; j < kPageSize; j++) {
      std::string line;
      if (std::getline(file, line)) {
        // 将文件中的数据转换为整数
        int data = std::stoi(line, nullptr, 16);
        // 将整数数据写入到页面中
        charData[j] = static_cast<unsigned char>(data);
      } else {
        // 文件中的数据不足，处理错误情况
        std::cerr << "Not enough data in file: " << datafileName_ << std::endl;
        return;
      }
    }
  }
}

  file.close();

{
  std::string result_byte = tempDirPath_ + "/" + "vmem_out_byte.txt";
  std::ofstream file_byte(result_byte);
  if (!file_byte.is_open()) {
    std::cerr << "Failed to open file: " << datafileName_ << std::endl;
    return;
  }
  const size_t numBytes = kPageSize / 64; // 512 bits = 64 bytes
  for (const auto& page : ptable_) {
    for (size_t i = 0; i < page->num_pages; i++) {
      const uint64_t* dataBytes = reinterpret_cast<const uint64_t*>(&page->data[i]);
      for (size_t i = 0; i < numBytes; i += 8) {
        for (size_t j = 0; j < 8; j++) {
            file_byte << std::hex << std::setfill('0') << std::setw(16) << dataBytes[i + j] <<  std::endl;
          }
        }
      }
    }
  file_byte.close();
}


}

}  // namespace vmem
}  // namespace rsat
