/*!
 * \file runtime.cc
 * \brief Generic RSAT runtime in C++11.
 *
 *  The runtime depends on specific instruction
 *  stream spec as specified in hw_spec.h
 */


#include <malloc.h>
#include <stdlib.h>
#include <tvm/runtime/c_runtime_api.h>
#include <boost/filesystem.hpp>
#include <iostream>
#include <boost/multiprecision/cpp_int.hpp>

#include <algorithm>
#include <cassert>
#include <cstring>
#include <memory>
#include <mutex>
#include <set>
#include <thread>
#include <vector>
#include <nlohmann/json.hpp>
#include <unordered_map>
#include <vector>
#include <string>
#include <functional>
#include <bitset>
#include <dmlc/logging.h>
#include <rsat/hw_spec.h>
#include <rsat/hw_spec_const.h>
#include <rsat/driver.h>
#include "runtime.h"
#include "utils.h"
// typedef uint64_t rsat_phy_addr_t;

namespace rsat {

/*! \brief Enable coherent access of data buffers between RSAT and CPU */
static const bool kBufferCoherent = true;
/*! \brief Always cache buffers (otherwise, write back to DRAM from CPU) */
static const bool kAlwaysCache = true;

template <typename T, std::size_t N = ALLOC_ALIGNMENT>
class AlignmentAllocator : public std::allocator<T> {
 public:
  typedef T value_type;
  typedef std::size_t size_type;
  typedef std::ptrdiff_t difference_type;

  typedef T* pointer;
  typedef const T* const_pointer;

  typedef T& reference;
  typedef const T& const_reference;

  inline AlignmentAllocator() throw() {}

  template <typename T2>
  inline AlignmentAllocator(const AlignmentAllocator<T2, N>&) throw() {}

  inline ~AlignmentAllocator() throw() {}

  inline pointer address(reference r) { return &r; }

  inline const_pointer address(const_reference r) const { return &r; }

  inline pointer allocate(size_type n) { return (pointer)memalign(N, n * sizeof(value_type)); }

  inline void deallocate(pointer p, size_type) { free(p); }

  inline void construct(pointer p, const value_type& wert) { new (p) value_type(wert); }

  inline void destroy(pointer p) { p->~value_type(); }

  inline size_type max_size() const throw() { return size_type(-1) / sizeof(value_type); }

  template <typename T2>
  struct rebind {
    typedef AlignmentAllocator<T2, N> other;
  };

  bool operator!=(const AlignmentAllocator<T, N>& other) const { return !(*this == other); }

  // Returns true if and only if storage allocated from *this
  // can be deallocated from other, and vice versa.
  // Always returns true for stateless allocators.
  bool operator==(const AlignmentAllocator<T, N>& other) const { return true; }
};

class DeviceAllocStat {
 public:
  void AddAlloc(const void* ptr) {
    std::lock_guard<std::mutex> lock(mtx_);
    allocated_.insert(ptr);
  }

  bool CheckAlloc(const void* ptr) {
    std::lock_guard<std::mutex> lock(mtx_);
    return allocated_.count(ptr);
  }

  void DelAlloc(const void* ptr) {
    std::lock_guard<std::mutex> lock(mtx_);
    allocated_.erase(ptr);
  }

 private:
  std::set<const void*> allocated_;
  std::mutex mtx_;
};

// here we use a global variable to memorize the allocation stats
static std::shared_ptr<DeviceAllocStat> alloc_stat(new DeviceAllocStat());

/*!
 * \brief Data buffer represents data on CMA.
 */
struct DataBuffer {
  DataBuffer() { alloc_stat_ = alloc_stat; }

  /*! \return Virtual address of the data. */
  void* virt_addr() const { return data_; }
  /*! \return Physical address of the data. */
  rsat_phy_addr_t phy_addr() const { return phy_addr_; }
  /*!
   * \brief Invalidate the cache of given location in data buffer.
   * \param offset The offset to the data.
   * \param size The size of the data.
   */
  void InvalidateCache(size_t offset, size_t size) {
    if (!kBufferCoherent && kAlwaysCache) {
      RSATInvalidateCache(reinterpret_cast<char*>(data_) + offset, phy_addr_ + offset, size);
    }
  }
  void FlushCache(size_t offset, size_t size) {
    if (!kBufferCoherent && kAlwaysCache) {
      RSATFlushCache(reinterpret_cast<char*>(data_) + offset, phy_addr_ + offset, size);
    }
  }
  /*!
   * \brief Performs a copy operation from host memory to buffer allocated with RSATMemAlloc.
   * \param dst The desination buffer in FPGA-accessible memory. Has to be allocated with
   * RSATMemAlloc(). \param src The source buffer in host memory. \param size Size of the region in
   * Bytes.
   */
  void MemCopyFromHost(void* dst, const void* src, size_t size) {
    RSATMemCopyFromHost(dst, src, size);
  }
  /*!
   * \brief Performs a copy operation from buffer allocated with RSATMemAlloc to host memory.
   * \param dst The desination buffer in host memory.
   * \param src The source buffer in FPGA-accessible memory. Has to be allocated with RSATMemAlloc().
   * \param size Size of the region in Bytes.
   */
  void MemCopyToHost(void* dst, const void* src, size_t size) { RSATMemCopyToHost(dst, src, size); }
  /*!
   * \brief Allocate a buffer of a given size.
   * \param size The size of the buffer.
   */
  static DataBuffer* Alloc(size_t size) {
    LOG(INFO) << "DataBuffer";
    void* data = RSATMemAlloc(size, kAlwaysCache);
    CHECK(data != nullptr);
    DataBuffer* buffer = new DataBuffer();
    buffer->data_ = data;
    buffer->phy_addr_ = RSATMemGetPhyAddr(data);
    // printf("phy_addr_ = 0x%08x\n", static_cast<int>(buffer->phy_addr_));
    alloc_stat->AddAlloc(buffer);
    return buffer;
  }
  /*!
   * \brief Free the data buffer.
   * \param buffer The buffer to be freed.
   */
  static void Free(DataBuffer* buffer) {
    alloc_stat->DelAlloc(buffer);
    RSATMemFree(buffer->data_);
    delete buffer;
  }
  /*!
   * \brief Create data buffer header from buffer ptr.
   * \param buffer The buffer pointer.
   * \return The corresponding data buffer header.
   */
  static DataBuffer* FromHandle(const void* buffer) {
    if (alloc_stat->CheckAlloc(buffer)) {
      return const_cast<DataBuffer*>(reinterpret_cast<const DataBuffer*>(buffer));
    } else {
      return nullptr;
    }
  }

 private:
  /*! \brief The internal data. */
  void* data_;
  /*! \brief The physical address of the buffer, excluding header. */
  rsat_phy_addr_t phy_addr_;

  // a copy of global shared_ptr instance
  // to avoid the global instance is destructed before there are still some pending DataBuffers not
  // destructed
  std::shared_ptr<DeviceAllocStat> alloc_stat_;
};

/*!
* \brief Configure kenel 
*/
class CfgKernel{
  public:
  /*!
   * \brief Construct CfgKernel with signature.
   * \param signature The pointer to signature.
   * \param nbytes Number of bytes.
   */
  CfgKernel(const int signature) : signature_(signature) 
  {}
  /*! \return Whether the kernel is cached in SRAM. */
  bool cached() const { return sram_begin_ != sram_end_; }
  /*! \return The length of the micro op sequence. */
  size_t size() const { return seq_.size(); }
  /*! \return The micro-op data. */
  const rsat_cfg_t* data() const { return seq_.data(); }


  /*!
   * \brief Push micro op into kernel.
   */
  void PushCfg(std::vector<rsat_cfg_t> cfg_bit) {
    for (auto& v : cfg_bit) {
      seq_.push_back(v);
    }
  }

  /*! \brief Dump kernel micro ops to stdout. */
  void Dump() {
    uint32_t size = seq_.size();
    printf("There are %u configure infomation\n", size);
    // for (uint32_t i = 0; i < size; ++i) {
    //   printf("[%04u]\t configureInfo=%lu,\n", i, seq_[i]);
    // }
    printf("\n");
  }

 private:
  // The configure buffer
  template <int, bool, bool>
  friend class CfgQueue;
  friend class CommandQueue;
  // SRAM location if begin != end
  uint32_t sram_begin_{0};
  uint32_t sram_end_{0};
  // The signature used for verification
  int signature_;
  // Internal sequence
  std::vector<rsat_cfg_t> seq_;
};


/*!
* \brief Affine Configure kenel 
*/
class AffKernel{
  public:
  /*!
   * \brief Construct CfgKernel with signature.
   * \param signature The pointer to signature.
   * \param nbytes Number of bytes.
   */
  AffKernel(const int signature) : signature_(signature) 
  {}

  /*! \return Whether the kernel is cached in SRAM. */
  bool cached() const { return sram_begin_ != sram_end_; }
  /*! \return The length of the micro op sequence. */
  size_t size() const { return seq_.size(); }
  /*! \return The micro-op data. */
  const rsat_aff_t* data() const { return seq_.data(); }
  /*!
   * \brief Push micro op into kernel.
   */
  void PushAff(std::vector<rsat_aff_t> aff_bit) {
    for (auto& v : aff_bit) {
      seq_.push_back(v);
    }
  }
  /*! \brief Dump kernel micro ops to stdout. */
  void Dump() {
    uint32_t size = seq_.size();
    printf("There are %u Affine configure infomation\n", size);
    // for (uint32_t i = 0; i < size; ++i) {
    //   printf("[%04u]\t Affine configureInfo=%lu,\n", i, seq_[i]);
    // }
    printf("\n");
  }

 private:
  // The configure buffer
  template <int, bool, bool>
  friend class AffQueue;
  friend class CommandQueue;
  // SRAM location if begin != end
  uint32_t sram_begin_{0};
  uint32_t sram_end_{0};
  // The signature used for verification
  int signature_;
  // Internal sequence
  std::vector<rsat_aff_t> seq_;
};

/*!
 * \brief Base class of all queues to send and recv serial data.
 */
template <class T>
class BaseQueue {
 public:
  virtual ~BaseQueue() {
    if (fpga_buff_ != nullptr) {
      RSATMemFree(fpga_buff_);
    }
  }
  /*! \return Content of DRAM buffer. */
  char* dram_buffer() const { return dram_buffer_; }
  /*! \return Physical address of DRAM. */
  rsat_phy_addr_t dram_phy_addr() const {
    CHECK(fpga_buff_phy_);
    return fpga_buff_phy_;
  }
  /*! \return Whether there is pending information. */
  bool pending() const { return sram_begin_ != sram_end_; }
  /*! \brief Initialize the space of the buffer. */
  void InitSpace(uint32_t elem_bytes, uint32_t max_bytes, bool coherent, bool always_cache) {
    coherent_ = coherent;
    always_cache_ = always_cache;
    elem_bytes_ = elem_bytes;
    // Allocate buffer ahead of time
    fpga_buff_ = static_cast<char*>(RSATMemAlloc(max_bytes, coherent_ || always_cache_));
    CHECK(fpga_buff_ != nullptr);
    fpga_buff_phy_ = RSATMemGetPhyAddr(fpga_buff_);
  }
  /*!
   * \brief Reset the pointer of the buffer.
   *  Set SRAM pointer to be the current end.
   */
  virtual void Reset() {
    dram_buffer_.clear();
    // reset to 0 as we always copy data to area starting from fpga_buff base
    // we do mem copy for every DeviceRun
    sram_end_ = 0;
    sram_begin_ = sram_end_;
  }

 protected:
  // Cache coherence access (shared memory only)
  bool coherent_{false};
  // Make the buffer cacheable
  bool always_cache_{false};
  // Element bytes
  uint32_t elem_bytes_{0};
  // Begin location of current SRAM read in FIFO mode
  uint32_t sram_begin_{0};
  // End location of current SRAM write in FIFO mode
  uint32_t sram_end_{0};
  // The buffer in DRAM
  std::vector<T, AlignmentAllocator<T, ALLOC_ALIGNMENT>> dram_buffer_;
  // FPGA accessible buffer
  void* fpga_buff_{NULL};
  // Physical address of the FPGA buffer
  rsat_phy_addr_t fpga_buff_phy_{0};
};



/*!
 * \brief Micro op buffer that manages the micro op cache.
 */
template <int kMaxBytes, bool kCoherent, bool kAlwaysCache>
class CfgQueue : public BaseQueue<rsat_cfg_t> {
 public:
  void InitSpace() { BaseQueue::InitSpace(kElemBytes, kMaxBytes, kCoherent, kAlwaysCache); }
  // Push data to the queue
  template <typename FAutoSync>
  void Push(CfgKernel* kernel, FAutoSync fautosync) {
    // if the micro-op is cached in RSAT SRAM, skip
    if (kernel->cached()) return;
    // check if we've exceeded the size of the allocated FPGA readable buffer
    size_t num_op = kernel->size();
    if (dram_buffer_.size() + num_op > kMaxElems) {
      fautosync();
      CHECK(dram_buffer_.size() <= kMaxElems);
    }
    // Cannot have a micro-op kernel larger than SRAM buffer
    CHECK(num_op <= kMaxNumCFG);
    uint32_t cfg_begin = 0;
    if (sram_end_ + num_op > kMaxNumCFG) {
      // Need to evict
      cache_idx_ = 0;
      sram_begin_ = 0;
      sram_end_ = num_op;
    } else {
      cfg_begin = sram_end_;
      sram_end_ += num_op;
    }
    // Simple eviction policy
    uint32_t evict_begin = cache_idx_;
    for (; cache_idx_ < cache_.size(); ++cache_idx_) {
      if (cache_[cache_idx_]->sram_begin_ >= sram_end_) break;
      // Mark the kernel as "invalid"
      cache_[cache_idx_]->sram_begin_ = 0;
      cache_[cache_idx_]->sram_end_ = 0;
    }
    // Increase size of buffer
    kernel->sram_begin_ = cfg_begin;
    kernel->sram_end_ = sram_end_;
    CHECK(kernel->cached());
    cache_.insert(cache_.begin() + cache_idx_, kernel);
    cache_.erase(cache_.begin() + evict_begin, cache_.begin() + cache_idx_);
    cache_idx_ = evict_begin + 1;
  }

  template <typename FAutoSync>
  void ForcePush(CfgKernel* kernel, FAutoSync fautosync) {
    // cache_.clear();
    // check if we've exceeded the size of the allocated FPGA readable buffer
    size_t num_op = kernel->size();
    if (dram_buffer_.size() + num_op > kMaxElems) {
      fautosync();
      CHECK(dram_buffer_.size() <= kMaxElems);
    }
    // Cannot have a micro-op kernel larger than SRAM buffer
    CHECK(num_op <= kMaxNumCFG);
    uint32_t cfg_begin = 0;
    cache_idx_ = 0;
    sram_begin_ = 0;
    sram_end_ = num_op;
    // Simple eviction policy
    uint32_t evict_begin = cache_idx_;
    for (; cache_idx_ < cache_.size(); ++cache_idx_) {
      if (cache_[cache_idx_]->sram_begin_ >= sram_end_) break;
      // Mark the kernel as "invalid"
      cache_[cache_idx_]->sram_begin_ = 0;
      cache_[cache_idx_]->sram_end_ = 0;
    }
    // Increase size of buffer
    kernel->sram_begin_ = cfg_begin;
    kernel->sram_end_ = sram_end_;
    CHECK(kernel->cached());
    cache_.insert(cache_.begin() + cache_idx_, kernel);
    cache_.erase(cache_.begin() + evict_begin, cache_.begin() + cache_idx_);
    cache_idx_ = evict_begin + 1;
  }

  size_t PushCheck(CfgKernel* kernel, size_t pre_num_op){
    if (kernel->cached()) return -1;
    // check if we've exceeded the size of the allocated FPGA readable buffer
    size_t num_op = kernel->size() + pre_num_op;
    if (dram_buffer_.size() + num_op >= kMaxElems) {
      return -2;
    }
    // Cannot have a micro-op kernel larger than SRAM buffer
    // uint32_t cfg_begin = 0;
    if (sram_end_ + num_op >= kMaxNumCFG) {
      return 0;
    } else {
      return sram_end_ + num_op;
    }
  }

  // Flush cfg load instruction
  void FlushCfgLoad(RSATMemInsn* insn) {
    if (sram_begin_ != sram_end_) {
      LOG(INFO) << "FlushCfgLoad: ";

      // Derive offset in FPGA-readable buffer
      int32_t offset = 0;
      for (uint32_t i = 0; i < cache_idx_ - 1; ++i) {
        offset += cache_[i]->size() * kElemBytes;
      }
      insn->sram_base = sram_begin_;
      insn->memory_type = RSAT_MEM_ID_CFG;
      // Update cache idx to physical address map
      insn->dram_base = (fpga_buff_phy_ + offset + last_cache_offset_) / kElemBytes;
      insn->y_size = 1;
      insn->x_size = (sram_end_ - sram_begin_);
      insn->x_stride = (sram_end_ - sram_begin_);
      insn->y_pad_0 = 0;
      insn->y_pad_1 = 0;
      insn->x_pad_0 = 0;
      insn->x_pad_1 = 0;
      // Reset indices
      sram_begin_ = sram_end_;
      printf("\tAFF_WINDTH %d, fpga_buff_phy_ 0x%08x, offset %d, KelemBytes %d\n",static_cast<int>(RSAT_AFFINE_WIDTH), static_cast<int>(fpga_buff_phy_), offset, kElemBytes);
      // printf("\topcode %d\n", static_cast<int>(insn->opcode));
      // printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
      //           static_cast<int>(insn->pop_prev_dep), static_cast<int>(insn->pop_next_dep),
      //           static_cast<int>(insn->push_prev_dep), static_cast<int>(insn->push_next_dep));
      // printf("\tMemory type: %d\n", static_cast<int>(insn->memory_type));
      printf("\tDRAM: 0x%08x, SRAM:0x%04x\n", static_cast<int>(insn->dram_base),
                static_cast<int>(insn->sram_base));
      // printf("\ty: size=%d, pad=[%d, %d]\n", static_cast<int>(insn->y_size),
      //           static_cast<int>(insn->y_pad_0), static_cast<int>(insn->y_pad_1));
      // printf("\tx: size=%d, stride=%d, pad=[%d, %d]\n", static_cast<int>(insn->x_size),
      //           static_cast<int>(insn->x_stride), static_cast<int>(insn->x_pad_0),
      //           static_cast<int>(insn->x_pad_1));
    }
  }

  size_t last_cache_offset_ = 0;
  int dst_dram_offset_ = 0;
  void clear(){
    for (uint32_t i = 0; i < cache_idx_; ++i) {
        last_cache_offset_ += cache_[i]->size() * kElemBytes;
      }
    AutoReadBarrier();
    dst_dram_offset_ = static_cast<int>(last_cache_offset_);
    cache_.clear();
    cache_idx_ = 0;
  }


  /*! \brief clear cache and reset base queue buffer.*/
  void Reset() {
    // unmark "cached" status
    // as we cannot assume it is still in SRAM across DeviceRun
    for (CfgKernel* kernel : cache_) {
      kernel->sram_begin_ = 0;
      kernel->sram_end_ = 0;
    }

    cache_.clear();
    cache_idx_ = 0;
    BaseQueue<rsat_cfg_t>::Reset();
  }
  void AutoReadBarrier() { ReadBarrier(); }
  /*! \brief Writer barrier to make sure that data written by CPU is visible to RSAT. */
  void ReadBarrier() {
    CHECK(fpga_buff_ != nullptr);
    CHECK(fpga_buff_phy_);
    std::cout << "CFGQueue phy addr: " << fpga_buff_phy_ << std::endl;
    // Iterate over caches; allocate buffer in FPGA-readable memory
    uint32_t buff_size = 0;
    for (uint32_t i = 0; i < cache_.size(); ++i) {
      buff_size += cache_[i]->size() * kElemBytes;
    }
    CHECK(buff_size <= kMaxBytes);

    // merge all the cache entries and do CopyFromHost once
    uint32_t total_size = 0;
    for (uint32_t i = 0; i < cache_.size(); ++i) {
      uint32_t ksize = cache_[i]->size() * kElemBytes;
      total_size += ksize;
    }

    char* lbuf = (char*)memalign(ALLOC_ALIGNMENT, total_size);
    uint32_t offset = 0;
    for (uint32_t i = 0; i < cache_.size(); ++i) {
      uint32_t ksize = cache_[i]->size() * kElemBytes;
      memcpy(lbuf + offset, cache_[i]->data(), ksize);
      offset += ksize;
    }
    RSATMemCopyFromHost(static_cast<char*>(fpga_buff_) + dst_dram_offset_, lbuf, total_size);
    free(lbuf);
  }
    CfgKernel* FindCfgKernelByIndex(const int signature) {
      for (CfgKernel* kernel : cache_) {
          if (kernel->signature_ == signature) {
              return kernel; 
          }
      }
      return nullptr;
    }

//  RSATMemInsn* load_insn = nullptr;
 private:
  // Cache pointer
  uint32_t cache_idx_{0};
  // Cached ring, sorted by sram_begin
  std::vector<CfgKernel*> cache_;
  // Constants
  static constexpr int kElemBytes = RSAT_CONFIG_WIDTH/8;
  static constexpr int kMaxNumCFG = RSAT_CONFIG_BUFF_DEPTH;
  static constexpr int kMaxElems = kMaxBytes / kElemBytes;
  
};


/*!
 * \brief Micro op buffer that manages the micro op cache.
 */
template <int kMaxBytes, bool kCoherent, bool kAlwaysCache>
class AffQueue : public BaseQueue<rsat_cfg_t> {
 public:
  void InitSpace() { BaseQueue::InitSpace(kElemBytes, kMaxBytes, kCoherent, kAlwaysCache); }
  // Push data to the queue
  template <typename FAutoSync>
  void Push(AffKernel* kernel, FAutoSync fautosync) {
    // if the micro-op is cached in RSAT SRAM, skip
    if (kernel->cached()) return;
    // check if we've exceeded the size of the allocated FPGA readable buffer
    size_t num_op = kernel->size();
    if (dram_buffer_.size() + num_op > kMaxElems) {
      fautosync();
      CHECK(dram_buffer_.size() <= kMaxElems);
    }
    // Cannot have a micro-op kernel larger than SRAM buffer
    CHECK(num_op <= kMaxNumAff);
    uint32_t aff_begin = 0;
    if (sram_end_ + num_op > kMaxNumAff) {
      // Need to evict
      cache_idx_ = 0;
      sram_begin_ = 0;
      sram_end_ = num_op;
    } else {
      aff_begin = sram_end_;
      sram_end_ += num_op;
    }
    // Simple eviction policy
    uint32_t evict_begin = cache_idx_;
    for (; cache_idx_ < cache_.size(); ++cache_idx_) {
      if (cache_[cache_idx_]->sram_begin_ >= sram_end_) break;
      // Mark the kernel as "invalid"
      cache_[cache_idx_]->sram_begin_ = 0;
      cache_[cache_idx_]->sram_end_ = 0;
    }
    // Increase size of buffer
    kernel->sram_begin_ = aff_begin;
    kernel->sram_end_ = sram_end_;
    CHECK(kernel->cached());
    cache_.insert(cache_.begin() + cache_idx_, kernel);
    cache_.erase(cache_.begin() + evict_begin, cache_.begin() + cache_idx_);
    cache_idx_ = evict_begin + 1;
  }

  template <typename FAutoSync>
  void ForcePush(AffKernel* kernel, FAutoSync fautosync) {
    // if the micro-op is cached in RSAT SRAM, skip
    // if (kernel->cached()) return;
    // check if we've exceeded the size of the allocated FPGA readable buffer
    // cache_.clear();
    size_t num_op = kernel->size();
    if (dram_buffer_.size() + num_op > kMaxElems) {
      fautosync();
      CHECK(dram_buffer_.size() <= kMaxElems);
    }
    // Cannot have a micro-op kernel larger than SRAM buffer
    CHECK(num_op <= kMaxNumAff);
    uint32_t aff_begin = 0;
    cache_idx_ = 0;
    sram_begin_ = 0;
    sram_end_ = num_op;
    // Simple eviction policy
    uint32_t evict_begin = cache_idx_;
    for (; cache_idx_ < cache_.size(); ++cache_idx_) {
      if (cache_[cache_idx_]->sram_begin_ >= sram_end_) break;
      // Mark the kernel as "invalid"
      cache_[cache_idx_]->sram_begin_ = 0;
      cache_[cache_idx_]->sram_end_ = 0;
    }
    // Increase size of buffer
    kernel->sram_begin_ = aff_begin;
    kernel->sram_end_ = sram_end_;
    CHECK(kernel->cached());
    cache_.insert(cache_.begin() + cache_idx_, kernel);
    cache_.erase(cache_.begin() + evict_begin, cache_.begin() + cache_idx_);
    cache_idx_ = evict_begin + 1;
  }


  size_t PushCheck(AffKernel* kernel, size_t pre_num_op){
    if (kernel->cached()) return -1;
    // check if we've exceeded the size of the allocated FPGA readable buffer
    size_t num_op = kernel->size() + pre_num_op;
    if (dram_buffer_.size() + num_op >= kMaxElems) {
      return -2;
    }
    // Cannot have a micro-op kernel larger than SRAM buffer
    if (sram_end_ + num_op >= kMaxNumAff) {
      return 0;
    } else {
      return sram_end_ + num_op;
    }
  }


  // Flush cfg load instruction
  void FlushAffLoad(RSATMemInsn* insn) {
    if (sram_begin_ != sram_end_) {
      LOG(INFO) << "FlushAffLoad: ";

      // Derive offset in FPGA-readable buffer
      int32_t offset = 0;
      for (uint32_t i = 0; i < cache_idx_ - 1; ++i) {
        offset += cache_[i]->size() * kElemBytes;
      }
      insn->sram_base = sram_begin_;
      insn->memory_type = RSAT_MEM_ID_AFF;
      // Update cache idx to physical address map
      insn->dram_base = (fpga_buff_phy_ + offset + last_cache_offset_) / kElemBytes;
      insn->y_size = 1;
      insn->x_size = (sram_end_ - sram_begin_);
      insn->x_stride = (sram_end_ - sram_begin_);
      insn->y_pad_0 = 0;
      insn->y_pad_1 = 0;
      insn->x_pad_0 = 0;
      insn->x_pad_1 = 0;
      // Reset indices
      sram_begin_ = sram_end_;

    printf("\tAFF_WINDTH %d, fpga_buff_phy_ 0x%08x, offset %d, KelemBytes %d\n",static_cast<int>(RSAT_AFFINE_WIDTH), static_cast<int>(fpga_buff_phy_), offset, kElemBytes);
    // printf("\topcode %d\n", static_cast<int>(insn->opcode));
    // printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
    //            static_cast<int>(insn->pop_prev_dep), static_cast<int>(insn->pop_next_dep),
    //            static_cast<int>(insn->push_prev_dep), static_cast<int>(insn->push_next_dep));
    // printf("\tMemory type: %d\n", static_cast<int>(insn->memory_type));
    printf("\tDRAM: 0x%08x, SRAM:0x%04x\n", static_cast<int>(insn->dram_base),
               static_cast<int>(insn->sram_base));
    // printf("\ty: size=%d, pad=[%d, %d]\n", static_cast<int>(insn->y_size),
    //            static_cast<int>(insn->y_pad_0), static_cast<int>(insn->y_pad_1));
    // printf("\tx: size=%d, stride=%d, pad=[%d, %d]\n", static_cast<int>(insn->x_size),
    //            static_cast<int>(insn->x_stride), static_cast<int>(insn->x_pad_0),
    //            static_cast<int>(insn->x_pad_1));
    }
  }

  size_t last_cache_offset_ = 0;
  int dst_dram_offset_ = 0;
  void clear(){
    for (uint32_t i = 0; i < cache_idx_; ++i) {
        last_cache_offset_ += cache_[i]->size() * kElemBytes;
      }
    AutoReadBarrier();
    dst_dram_offset_ = static_cast<int>(last_cache_offset_);
    cache_.clear();
    cache_idx_ = 0;
  }

  /*! \brief clear cache and reset base queue buffer.*/
  void Reset() {
    // unmark "cached" status
    // as we cannot assume it is still in SRAM across DeviceRun
    for (AffKernel* kernel : cache_) {
      kernel->sram_begin_ = 0;
      kernel->sram_end_ = 0;
    }

    cache_.clear();
    cache_idx_ = 0;
    BaseQueue<rsat_aff_t>::Reset();
  }
  void AutoReadBarrier() { ReadBarrier(); }
  /*! \brief Writer barrier to make sure that data written by CPU is visible to RSAT. */
  void ReadBarrier() {
    CHECK(fpga_buff_ != nullptr);
    CHECK(fpga_buff_phy_);
    std::cout << "AffQueue phy addr: " << fpga_buff_phy_ << std::endl;
    // Iterate over caches; allocate buffer in FPGA-readable memory
    uint32_t buff_size = 0;
    for (uint32_t i = 0; i < cache_.size(); ++i) {
      buff_size += cache_[i]->size() * kElemBytes;
    }
    CHECK(buff_size <= kMaxBytes);

    // merge all the cache entries and do CopyFromHost once
    uint32_t total_size = 0;
    for (uint32_t i = 0; i < cache_.size(); ++i) {
      uint32_t ksize = cache_[i]->size() * kElemBytes;
      total_size += ksize;
    }

    char* lbuf = (char*)memalign(ALLOC_ALIGNMENT, total_size);
    uint32_t offset = 0;
    for (uint32_t i = 0; i < cache_.size(); ++i) {
      uint32_t ksize = cache_[i]->size() * kElemBytes;
      memcpy(lbuf + offset, cache_[i]->data(), ksize);
      offset += ksize;
    }
    RSATMemCopyFromHost(static_cast<char*>(fpga_buff_) + dst_dram_offset_, lbuf, total_size);
    free(lbuf);
  }

  AffKernel* FindAffKernelByIndex(const int signature) {
    for (AffKernel* kernel : cache_) {
      if (kernel->signature_ == signature) {
        return kernel; 
        }
    }

    // LOG(INFO) << "Not find AffKernel: " << signature;
    // for (AffKernel* kernel : cache_) {
    //   printf("\t%d\n",static_cast<int>(kernel->signature_));
    // }
    return nullptr;
  }

//  RSATMemInsn* load_insn = nullptr;
 private:
  // Cache pointer
  uint32_t cache_idx_{0};
  // Cached ring, sorted by sram_begin
  std::vector<AffKernel*> cache_;
  // Constants
  static constexpr int kElemBytes = RSAT_AFFINE_WIDTH/8;
  static constexpr int kMaxNumAff = RSAT_AFFINE_BUFF_DEPTH;
  static constexpr int kMaxElems = kMaxBytes / kElemBytes;
  
};


enum PipelineStage : int { kNoneStage = 0, kLoadStage = 1, kComputeStage = 2, kStoreStage = 3, KConfigureStage = 4 };

std::string OpCodeToString(int opcode){
  if(opcode == RSAT_OPCODE_LOAD){
    return "Load";
  }else if(opcode == RSAT_OPCODE_STORE){
    return "Store";
  }else if(opcode == RSAT_OPCODE_COMPUTE){
    return "Compute";
  }else if(opcode == RSAT_OPCODE_FINISH){
    return "Finish";
  }else {
    return "None";
  }
}

std::string MemTypeToString(int memtype){
  if(memtype == RSAT_MEM_ID_INP1){
    return "Inp1";
  }else if(memtype == RSAT_MEM_ID_INP2){
    return "Inp2";
  }else if(memtype == RSAT_MEM_ID_INP3){
    return "Inp3";
  }else if(memtype == RSAT_MEM_ID_INP4){
    return "Inp4";
  }else if(memtype == RSAT_MEM_ID_OUT1){
    return "Out1";
  }else if(memtype == RSAT_MEM_ID_OUT2){
    return "Out2";
  }else if(memtype == RSAT_MEM_ID_AFF){
    return "Aff";
  }else if(memtype == RSAT_MEM_ID_CFG){
    return "Cfg";
  }else if(memtype == RSAT_MEM_ID_INIT_OUT1){
    return "Init_out1";
  }else if(memtype == RSAT_MEM_ID_INIT_OUT2){
    return "Init_out2";
  }else {
    return "None";
  }
}

// Instruction Queue
template <int kMaxBytes, bool kCoherent, bool kAlwaysCache>
class InsnQueue : public BaseQueue<RSATGenericInsn> {
 public:
  /*! \brief Initialize the space. */
  void InitSpace() {
    BaseQueue::InitSpace(kElemBytes, kMaxBytes, kCoherent, kAlwaysCache);
    // Initialize the stage
    std::fill(pending_pop_prev_, pending_pop_prev_ + 5, 0);
    std::fill(pending_pop_next_, pending_pop_next_ + 5, 0);
  }
  /*! \return The data pointer. */
  RSATGenericInsn* data() { return dram_buffer_.data(); }
  /*! \return Number of instructions. */
  uint32_t count() { return dram_buffer_.size(); }
  // Insert dependency push of load
  void DepPop(int from, int to) {
    // boost::filesystem::path current_path = boost::filesystem::current_path();
    // std::cout << "Current path is " << current_path << std::endl;
    // if(from == kLoadStage && to == kStoreStage){
    //   DepPop(from, kComputeStage);
    //   DepPush(from, kComputeStage);
    //   DepPop(kComputeStage, to);
    // }else if(from == kStoreStage && to == kLoadStage){
    //   DepPop(from, kComputeStage);
    //   DepPush(from, kComputeStage);
    //   DepPop(kComputeStage, to);
    // }else{

    // LOG(INFO) << "DepPop: \t" << from << " -> " << to; 
    // printf("\tpending_pop_prev [0]: %d, [1]: %d, [2]: %d, [3]: %d, [4]: %d\n", pending_pop_prev_[0], pending_pop_prev_[1], pending_pop_prev_[2], pending_pop_prev_[3], pending_pop_prev_[4]);
    // printf("\tpending_pop_next [0]: %d, [1]: %d, [2]: %d, [3]: %d, [4]: %d\n", pending_pop_next_[0], pending_pop_next_[1], pending_pop_next_[2], pending_pop_next_[3], pending_pop_prev_[4]);
    // NOTE: This instruction executes on queue[to]
    // uint32_t = ((from == kComputeStage) && (to == kLoadStage));
    if (from < to) {
      if((from == kLoadStage) && (to == kStoreStage)){
        // if(pending_pop_prev_[to]){
        //   // pending_pop_prev_[kComputeStage] = pending_pop_prev_[to];   
        //   pending_pop_prev_[to] = 0;   
        //   this->CommitPendingPop(to);
        // }
        // pending_pop_prev_[kComputeStage] = 1;
        PushNoComp(false, false, true, false);
        if (pending_pop_prev_[to]) {
          this->CommitPendingPop(to);
        }
        // pending_pop_prev_[to] = 1;       
      } else if((from == kStoreStage) && (to == KConfigureStage)) {
        PushNoComp(true, false, false, true);
        if (pending_pop_prev_[to]) {
          this->CommitPendingPop(to);
        }
        pending_pop_next_[to] = 1; 
      } else if((from == kComputeStage) && (to == KConfigureStage)) {
        if (pending_pop_next_[to]) {
          this->CommitPendingPop(to);
        }
        pending_pop_next_[to] = 1;   
      } else if((from == kLoadStage) && (to == KConfigureStage)) {
        ;
      }else{
        if (pending_pop_prev_[to]) {
          this->CommitPendingPop(to);
        }
        pending_pop_prev_[to] = 1;        
      }
    } else {
      if((from == kStoreStage) && (to == kLoadStage)){
        PushNoComp(true, false, false, true);
        if (pending_pop_prev_[to]) {
          this->CommitPendingPop(to);
        }
        pending_pop_next_[to] = 1;  
      } else if((from == KConfigureStage) && (to == kStoreStage)) {
        PushNoComp(false, false, true, false);
        if (pending_pop_prev_[to]) {
          this->CommitPendingPop(to);
        }
      } else if((from == KConfigureStage) && (to == kComputeStage)) {
        if (pending_pop_prev_[to]) {
          this->CommitPendingPop(to);
        }
        pending_pop_prev_[to] = 1; 
      } else if((from == KConfigureStage) && (to == kLoadStage)) {
        ;
      }else{
        if (pending_pop_next_[to]) {
          this->CommitPendingPop(to);
        }
        pending_pop_next_[to] = 1;        
      }


    }
    // LOG(INFO) << "DepPop: \n\t" << from << " -> " << to; 
    // printf("\tpending_pop_prev [0]: %d, [1]: %d, [2]: %d, [3]: %d, [4]: %d\n", pending_pop_prev_[0], pending_pop_prev_[1], pending_pop_prev_[2], pending_pop_prev_[3], pending_pop_prev_[4]);
    // printf("\tpending_pop_next [0]: %d, [1]: %d, [2]: %d, [3]: %d, [4]: %d\n", pending_pop_next_[0], pending_pop_next_[1], pending_pop_next_[2], pending_pop_next_[3], pending_pop_prev_[4]);
    
    // Impossible condition
    // CHECK(from != kLoadStage || to != kStoreStage);
    // CHECK(from != kStoreStage || to != kLoadStage);
    // }
  }
  // Insert dependency push of load
  void DepPush(int from, int to) {
    // NOTE: this instruction executes on queue[from]
    // LOG(INFO) << "DepPush: \t" << from << " -> " << to; 
    // printf("\tpending_pop_prev [0]: %d, [1]: %d, [2]: %d, [3]: %d, [4]: %d\n", pending_pop_prev_[0], pending_pop_prev_[1], pending_pop_prev_[2], pending_pop_prev_[3], pending_pop_prev_[4]);
    // printf("\tpending_pop_next [0]: %d, [1]: %d, [2]: %d, [3]: %d, [4]: %d\n", pending_pop_next_[0], pending_pop_next_[1], pending_pop_next_[2], pending_pop_next_[3], pending_pop_prev_[4]);
    
    // if(from == kStoreStage && to == kLoadStage){
    //   DepPush(from, kComputeStage);
    //   DepPop(from, kComputeStage);
    //   DepPush(kComputeStage, to);
    // }
    this->CommitPendingPop(from);
    if (!dram_buffer_.empty()) {
      RSATMemInsn* mptr = reinterpret_cast<RSATMemInsn*>(&dram_buffer_.back());
      // printf("\n\tinsn stage = %d, from = %d, to = %d\n", GetPipelineStage(mptr), from, to);
      if (GetPipelineStage(mptr) == from) {
        if(from == KConfigureStage){
          // printf("\tKConfigureStage push_next_dep\n");
          if(!mptr->push_next_dep){
            mptr->push_next_dep = true;
            return;
          }
        }else if(from == kLoadStage && to == KConfigureStage){
          return ;
        }else if(to == KConfigureStage){
          // printf("\tKConfigureStage push_prev_dep\n");
          if(!mptr->push_prev_dep){
            mptr->push_prev_dep = true;
            return;   
          }
        }else{
          // printf("\tnot KConfigureStage\n");
          if (from < to && !mptr->push_next_dep) {
              mptr->push_next_dep = true;
              return;
          } else if (from > to && !mptr->push_prev_dep) {
              mptr->push_prev_dep = true;
              return;            
          }
        }
      }else if((GetPipelineStage(mptr) == to) && (from < to)){
        if (!mptr->push_prev_dep) { mptr->push_prev_dep = true;}
        PushNoComp(false, true, false, true);
        // PushNoop(to, false, false, true, false);
        return;    
      }
    }
    if (from < to) {
      // Push next dep
      PushNoop(from, false, true, false, false);
      // if(from == kLoadStage && to == kStoreStage){
      //   // PushNoop(from, false, true, false, false);
      // }
    } else {
      // Push prev dep
      PushNoop(from, true, false, false, false);
      // if(from == kStoreStage && to == kLoadStage){
      //   // PushNoop(from, false, true, false, false);
      // }

    }
    // }
  }
  // Create a new instruction for a Compute stage
  RSATCompInsn* CreateCompInsn() { return reinterpret_cast<RSATCompInsn*>(Create(kComputeStage)); }
  // Create a new instruction for a memory stage
  RSATMemInsn* CreateMemInsn(int memory_type) {
    return reinterpret_cast<RSATMemInsn*>(Create(GetMemPipelineStage(memory_type)));
  }
  // create a new instruction for a store stage
  RSATMemInsn* CreateStoreInsn() { return reinterpret_cast<RSATMemInsn*>(Create(kStoreStage)); }

  void RewriteForceSerial() {
    int insn_count = count();
    RSATMemInsn* mem_ptr = reinterpret_cast<RSATMemInsn*>(data());
    RSATMemInsn* mem_last_store_ptr = nullptr;
    RSATMemInsn* mem_last_ptr = nullptr;
    for (int i = 1; i < insn_count; ++i) {
      PipelineStage prev = GetPipelineStageAll(mem_ptr + i - 1);
      PipelineStage now = GetPipelineStageAll(mem_ptr + i);
      if (prev == kLoadStage && now == kComputeStage) {
        mem_ptr[i - 1].push_prev_dep = false;
        mem_ptr[i - 1].push_next_dep = true;
        mem_ptr[i].pop_prev_dep = true;
        mem_ptr[i].pop_next_dep = false;
      } else if (prev == kComputeStage && now == kLoadStage) {
        mem_ptr[i - 1].push_prev_dep = true;
        mem_ptr[i - 1].push_next_dep = false;
        mem_ptr[i].pop_prev_dep = false;
        mem_ptr[i].pop_next_dep = true;
      } else if (prev == kStoreStage && now == kComputeStage) {
        mem_ptr[i - 1].push_prev_dep = true;
        mem_ptr[i - 1].push_next_dep = false;
        mem_ptr[i].pop_prev_dep = false;
        mem_ptr[i].pop_next_dep = true;
      } else if (prev == kComputeStage && now == kStoreStage) {
        mem_ptr[i - 1].push_prev_dep = false;
        mem_ptr[i - 1].push_next_dep = true;
        mem_ptr[i].pop_prev_dep = true;
        mem_ptr[i].pop_next_dep = false;
      } else {
        mem_ptr[i - 1].push_prev_dep = false;
        mem_ptr[i - 1].push_next_dep = false;
        mem_ptr[i].pop_prev_dep = false;
        mem_ptr[i].pop_next_dep = false;
      }
      if (now == kStoreStage) {
        mem_last_store_ptr = &mem_ptr[i];
      }
      mem_last_ptr = &mem_ptr[i];
    }

    // set dependency to make sure all core instruction get excuted
    // before last FINISH instruction
    if (mem_last_store_ptr && mem_last_ptr == mem_last_store_ptr) {
      mem_last_store_ptr->push_prev_dep = true;
      if (!pending_pop_next_[kComputeStage]) {
        DepPop(kStoreStage, kComputeStage);
      }
      CommitPendingPop(kComputeStage);
    } else {
      pending_pop_next_[kComputeStage] = 0;
    }
    DepPush(kComputeStage, kLoadStage);
    DepPop(kLoadStage, kComputeStage);
    if (!pending_pop_next_[kLoadStage]) {
      DepPop(kComputeStage, kLoadStage);
    }
    CommitPendingPop(kLoadStage);
    DepPush(kLoadStage, kComputeStage);
    CommitPendingPop(kComputeStage);
  }

  // // compress the queue of instructions
  // void CompressInsn(){

  // }

  // Dump instructions in the queue
  void DumpInsn() {
    // Keep tabs on dependence queues
    int l2g_queue = 0;
    int g2l_queue = 0;
    int s2g_queue = 0;
    int g2s_queue = 0;
    // Converter
    union RSATInsn c;
    // Iterate over all instructions
    int insn_count = count();
    const RSATGenericInsn* insn = data();
    printf("There are %u instructions\n", insn_count);
    for (int i = 0; i < insn_count; ++i) {
      // Fetch instruction and decode opcode
      c.generic = insn[i];
      printf("INSTRUCTION %u: ", i);
      if (c.mem.opcode == RSAT_OPCODE_LOAD || c.mem.opcode == RSAT_OPCODE_STORE) {
        if (c.mem.x_size == 0) {
          if (c.mem.opcode == RSAT_OPCODE_STORE){
            if ((static_cast<int>(c.mem.x_pad_0) != 0) || (static_cast<int>(c.mem.y_pad_0) != 0) 
            || (static_cast<int>(c.mem.x_pad_1) != 0) || (static_cast<int>(c.mem.y_pad_1) != 0)){
              printf("INIT STORE\n");
            }else{
              printf("NOP-STORE-STAGE\n");
            }
          } else if (GetMemPipelineStage(c.mem.memory_type) == kComputeStage) {
            printf("NOP-COMPUTE-STAGE\n");
          } else {
            printf("NOP-LOAD-MEMORY-STAGE\n");
          }
          printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
                 static_cast<int>(c.mem.pop_prev_dep), static_cast<int>(c.mem.pop_next_dep),
                 static_cast<int>(c.mem.push_prev_dep), static_cast<int>(c.mem.push_next_dep));
          // Count status in queues
          if (c.mem.opcode == RSAT_OPCODE_STORE) {
            CHECK(c.mem.pop_next_dep == false);
            CHECK(c.mem.push_next_dep == false);
            if (c.mem.pop_prev_dep) g2s_queue--;
            if (c.mem.push_prev_dep) s2g_queue++;
          } else if (c.mem.opcode == RSAT_OPCODE_LOAD &&
                     (c.mem.memory_type == RSAT_MEM_ID_INP1 || c.mem.memory_type == RSAT_MEM_ID_INP2 ||
                      c.mem.memory_type == RSAT_MEM_ID_INP3 || c.mem.memory_type == RSAT_MEM_ID_INP4 ||
                      c.mem.memory_type == RSAT_MEM_ID_CFG || c.mem.memory_type == RSAT_MEM_ID_AFF)) {
            CHECK(c.mem.pop_prev_dep == false);
            CHECK(c.mem.push_prev_dep == false);
            if (c.mem.pop_next_dep) g2l_queue--;
            if (c.mem.push_next_dep) l2g_queue++;
          } else {
            if (c.mem.pop_prev_dep) l2g_queue--;
            if (c.mem.push_prev_dep) g2l_queue++;
            if (c.mem.pop_next_dep) s2g_queue--;
            if (c.mem.push_next_dep) g2s_queue++;
          }
          printf("\tl2g_queue = %d, g2l_queue = %d\n", l2g_queue, g2l_queue);
          printf("\ts2g_queue = %d, g2s_queue = %d\n", s2g_queue, g2s_queue);
          continue;
        }
        // Print instruction field information
        if (c.mem.opcode == RSAT_OPCODE_LOAD) {
          printf("LOAD ");
          if (c.mem.memory_type == RSAT_MEM_ID_AFF) printf("AFF\n");
          if (c.mem.memory_type == RSAT_MEM_ID_CFG) printf("CFG\n");
          if (c.mem.memory_type == RSAT_MEM_ID_INP1) printf("INP1\n");
          if (c.mem.memory_type == RSAT_MEM_ID_INP2) printf("INP2\n");
          if (c.mem.memory_type == RSAT_MEM_ID_INP3) printf("INP3\n");
          if (c.mem.memory_type == RSAT_MEM_ID_INP4) printf("INP4\n");
        }
        if (c.mem.opcode == RSAT_OPCODE_STORE) {
          printf("STORE:\n");
        }
        printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
               static_cast<int>(c.mem.pop_prev_dep), static_cast<int>(c.mem.pop_next_dep),
               static_cast<int>(c.mem.push_prev_dep), static_cast<int>(c.mem.push_next_dep));
        printf("\tDRAM: 0x%08x, SRAM:0x%04x\n", static_cast<int>(c.mem.dram_base),
               static_cast<int>(c.mem.sram_base));
        printf("\ty: size=%d, pad=[%d, %d]\n", static_cast<int>(c.mem.y_size),
               static_cast<int>(c.mem.y_pad_0), static_cast<int>(c.mem.y_pad_1));
        printf("\tx: size=%d, stride=%d, pad=[%d, %d]\n", static_cast<int>(c.mem.x_size),
               static_cast<int>(c.mem.x_stride), static_cast<int>(c.mem.x_pad_0),
               static_cast<int>(c.mem.x_pad_1));
      } else if (c.mem.opcode == RSAT_OPCODE_COMPUTE) {
        // Print instruction field information
        printf("Compute\n");

        printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
               static_cast<int>(c.mem.pop_prev_dep), static_cast<int>(c.mem.pop_next_dep),
               static_cast<int>(c.mem.push_prev_dep), static_cast<int>(c.mem.push_next_dep));
        printf("\tisLoadInp1: %d\n", static_cast<int>(c.comp.load_inp1));
        printf("\tisLoadInp2: %d\n", static_cast<int>(c.comp.load_inp2));
        printf("\tisLoadInp3: %d\n", static_cast<int>(c.comp.load_inp3));
        printf("\tisLoadInp4: %d\n", static_cast<int>(c.comp.load_inp4));
        printf("\tStoreMem: %d\n", static_cast<int>(c.comp.sink_mem));
        printf("\tAff sram offset: %d, size: %d\n",
               static_cast<int>(c.comp.aff_sram_base), static_cast<int>(c.comp.aff_size));
        printf("\tCfg sram offset: %d, size: %d\n",
               static_cast<int>(c.comp.cfg_sram_base), static_cast<int>(c.comp.cfg_size));
      } else if (c.mem.opcode == RSAT_OPCODE_FINISH) {
        printf("FINISH\n");
      }

      // Count status in queues
      if (c.mem.opcode == RSAT_OPCODE_LOAD || c.mem.opcode == RSAT_OPCODE_STORE) {
        if (c.mem.opcode == RSAT_OPCODE_STORE) {
          CHECK(c.mem.pop_next_dep == false);
          CHECK(c.mem.push_next_dep == false);
          if (c.mem.pop_prev_dep) g2s_queue--;
          if (c.mem.push_prev_dep) s2g_queue++;
        } else if (c.mem.opcode == RSAT_OPCODE_LOAD &&
                   (c.mem.memory_type == RSAT_MEM_ID_INP1 || c.mem.memory_type == RSAT_MEM_ID_INP2 ||
                    c.mem.memory_type == RSAT_MEM_ID_INP3 || c.mem.memory_type == RSAT_MEM_ID_INP4 ||
                    c.mem.memory_type == RSAT_MEM_ID_CFG || c.mem.memory_type == RSAT_MEM_ID_AFF)) {
          CHECK(c.mem.pop_prev_dep == false);
          CHECK(c.mem.push_prev_dep == false);
          if (c.mem.pop_next_dep) g2l_queue--;
          if (c.mem.push_next_dep) l2g_queue++;
        } else {
          if (c.mem.pop_prev_dep) l2g_queue--;
          if (c.mem.push_prev_dep) g2l_queue++;
          if (c.mem.pop_next_dep) s2g_queue--;
          if (c.mem.push_next_dep) g2s_queue++;
        }
      } else if (c.mem.opcode == RSAT_OPCODE_COMPUTE) {
        // Print instruction field information
        if (c.comp.pop_prev_dep) l2g_queue--;
        if (c.comp.push_prev_dep) g2l_queue++;
        if (c.comp.pop_next_dep) s2g_queue--;
        if (c.comp.push_next_dep) g2s_queue++;
      }
      printf("\tl2g_queue = %d, g2l_queue = %d\n", l2g_queue, g2l_queue);
      printf("\ts2g_queue = %d, g2s_queue = %d\n", s2g_queue, g2s_queue);
    }

    std::vector<std::string> insn_str;
    printf("\n\n\n\n");
    for (int i = 0; i < insn_count; ++i) {
      c.generic = insn[i];
      insn_str.push_back(GenericInsnToString(c.generic));
      printf("INSTRUCTION %u: ", i);
      if(c.mem.opcode == RSAT_OPCODE_LOAD || c.mem.opcode == RSAT_OPCODE_STORE) {
        printf("\topcode %d\n", static_cast<int>(c.mem.opcode));
        printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
               static_cast<int>(c.mem.pop_prev_dep), static_cast<int>(c.mem.pop_next_dep),
               static_cast<int>(c.mem.push_prev_dep), static_cast<int>(c.mem.push_next_dep));
        printf("\tMemory type: %d\n", static_cast<int>(c.mem.memory_type));
        printf("\tInit: %d\n", static_cast<int>(c.mem.is_init));
        printf("\tDRAM: 0x%08x, SRAM:0x%04x\n", static_cast<int>(c.mem.dram_base),
               static_cast<int>(c.mem.sram_base));
        printf("\ty: size=%d, pad=[%d, %d]\n", static_cast<int>(c.mem.y_size),
               static_cast<int>(c.mem.y_pad_0), static_cast<int>(c.mem.y_pad_1));
        printf("\tx: size=%d, stride=%d, pad=[%d, %d]\n", static_cast<int>(c.mem.x_size),
               static_cast<int>(c.mem.x_stride), static_cast<int>(c.mem.x_pad_0),
               static_cast<int>(c.mem.x_pad_1));
      } else if(c.mem.opcode == RSAT_OPCODE_COMPUTE) {
        printf("\topcode %d\n", static_cast<int>(c.comp.opcode));
        printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
               static_cast<int>(c.mem.pop_prev_dep), static_cast<int>(c.mem.pop_next_dep),
               static_cast<int>(c.mem.push_prev_dep), static_cast<int>(c.mem.push_next_dep));
        printf("\tisLoadInp1: %d\n", static_cast<int>(c.comp.load_inp1));
        printf("\tisLoadInp2: %d\n", static_cast<int>(c.comp.load_inp2));
        printf("\tisLoadInp3: %d\n", static_cast<int>(c.comp.load_inp3));
        printf("\tisLoadInp4: %d\n", static_cast<int>(c.comp.load_inp4));
        printf("\tisLoadOut1: %d\n", static_cast<int>(c.comp.load_out1));
        printf("\tisLoadOut2: %d\n", static_cast<int>(c.comp.load_out2));
        printf("\tStoreMem: %d\n", static_cast<int>(c.comp.sink_mem));
        printf("\tAff sram offset: %d, size: %d\n",
               static_cast<int>(c.comp.aff_sram_base), static_cast<int>(c.comp.aff_size));
        printf("\tCfg sram offset: %d, size: %d\n",
               static_cast<int>(c.comp.cfg_sram_base), static_cast<int>(c.comp.cfg_size));
      } else if (c.mem.opcode == RSAT_OPCODE_FINISH){
        printf("\topcode %d\n", static_cast<int>(c.mem.opcode));
        printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
               static_cast<int>(c.mem.pop_prev_dep), static_cast<int>(c.mem.pop_next_dep),
               static_cast<int>(c.mem.push_prev_dep), static_cast<int>(c.mem.push_next_dep));
      }
    }

  boost::filesystem::path currentPath = boost::filesystem::current_path();
  std::string tempDirName = "temp_tsim_insn"; 
  // tempDirName += std::to_string(std::chrono::system_clock::now().time_since_epoch().count());
  std::string tempDirPath = currentPath.string() + "/" + tempDirName;
  if (boost::filesystem::exists(tempDirPath)) {
    boost::filesystem::remove_all(tempDirPath);
  }
  if (boost::filesystem::create_directory(tempDirPath)) {
    std::cout << "Created temporary directory: " << tempDirPath << std::endl;
    std::string datafileName = tempDirPath + "/" +  "insn.txt";

    std::ofstream file(datafileName);
    if (!file.is_open()) {
      std::cerr << "Failed to open file: " << datafileName << std::endl;
      return;
    }
    for (const std::string& str : insn_str) {
      file << str << std::endl;
    }
    file.close();
    std::cout << "File written successfully." << std::endl;

  }


  }
  // Commit all pending pop of corresponding stage
  void CommitPendingPop(int stage) {
    // LOG(INFO) << "CommitPendingPop : " << stage;
    // Handle the LD<->compute queue
    // NOTE: pop executes on target(stage)
    // (int stage, bool push_prev_dep, bool push_next_dep, bool pop_prev_dep, bool pop_next_dep)
    CHECK(stage > 0 && stage < 5);
    if (pending_pop_prev_[stage] || pending_pop_next_[stage]) {
      PushNoop(stage, false, false, pending_pop_prev_[stage], pending_pop_next_[stage]);
      pending_pop_prev_[stage] = 0;
      pending_pop_next_[stage] = 0;
    }
    // LOG(INFO) << "CommitPendingPop : " << stage;
    // printf("\tpending_pop_prev [0]: %d, [1]: %d, [2]: %d, [3]: %d, [4]: %d\n", pending_pop_prev_[0], pending_pop_prev_[1], pending_pop_prev_[2], pending_pop_prev_[3], pending_pop_prev_[4]);
    // printf("\tpending_pop_next [0]: %d, [1]: %d, [2]: %d, [3]: %d, [4]: %d\n", pending_pop_next_[0], pending_pop_next_[1], pending_pop_next_[2], pending_pop_next_[3], pending_pop_prev_[4]);
    
  }
  void CommitPending() {
    for (int i = kLoadStage; i <= kStoreStage; ++i) {
      CommitPendingPop(i);
    }
  }
  bool PendingPop() {
    for (int i = kLoadStage; i <= kStoreStage; ++i) {
      if (pending_pop_prev_[i]) return true;
      if (pending_pop_next_[i]) return true;
    }
    return false;
  }
  void AutoReadBarrier() { ReadBarrier(); }
  /*! \brief Writer barrier to make sure that data written by CPU is visible to RSAT. */
  void ReadBarrier() {
    CHECK(fpga_buff_ != nullptr);
    CHECK(fpga_buff_phy_);
    uint32_t buff_size = dram_buffer_.size() * elem_bytes_;
    LOG(INFO) << "insnQuene phy addr: 0x" << std::hex << std::setfill('0') << std::setw(16) << fpga_buff_phy_;
    CHECK(buff_size <= kMaxBytes);
    // Copy contents of DRAM buffer to FPGA buff
    RSATMemCopyFromHost(fpga_buff_, dram_buffer_.data(), buff_size);
  }

  int load_init_done_flag = 0;
  int load_config_done_flag = 0; 

 protected:
  /*! \return Add new instruction to the buffer. */
  RSATGenericInsn* NextInsn() {
    RSATGenericInsn insn = {};
    dram_buffer_.push_back(insn);
    return &dram_buffer_.back();
  }
  // Create a new instruction for a given stage
  RSATGenericInsn* Create(PipelineStage stage) {
    RSATGenericInsn* gptr = NextInsn();
    RSATMemInsn* mptr = reinterpret_cast<RSATMemInsn*>(gptr);
    mptr->pop_prev_dep = pending_pop_prev_[stage];
    mptr->pop_next_dep = pending_pop_next_[stage];
    mptr->push_prev_dep = false;
    mptr->push_next_dep = false;
    pending_pop_prev_[stage] = 0;
    pending_pop_next_[stage] = 0;
    return gptr;
  }
  // Get stage of the memory
  static PipelineStage GetMemPipelineStage(int memory_type) {
    if (memory_type == RSAT_MEM_ID_AFF || memory_type == RSAT_MEM_ID_CFG) return KConfigureStage;
    if (memory_type == RSAT_MEM_ID_INIT_OUT1 || memory_type == RSAT_MEM_ID_INIT_OUT2) return kStoreStage;
    if (memory_type == RSAT_MEM_ID_OUT1 || memory_type == RSAT_MEM_ID_OUT2) return kStoreStage;
    return kLoadStage;
  }
  // Get stage of the computation
  static PipelineStage GetPipelineStage(RSATMemInsn* insn) {
    // LOG(INFO) << "PipelineStage: opcode = " << insn->opcode;
    if (insn->opcode == RSAT_OPCODE_COMPUTE) return kComputeStage;
    if (insn->opcode == RSAT_OPCODE_LOAD) {
      if (insn->memory_type == RSAT_MEM_ID_AFF || insn->memory_type == RSAT_MEM_ID_CFG)
      return KConfigureStage;      
      if (insn->x_size == 0) return kNoneStage;
      if (insn->memory_type == RSAT_MEM_ID_INP1 || insn->memory_type == RSAT_MEM_ID_INP2 ||
      insn->memory_type == RSAT_MEM_ID_INP3 || insn->memory_type == RSAT_MEM_ID_INP4)
      return kLoadStage;
    }
    if (insn->opcode == RSAT_OPCODE_STORE) {
      if (insn->memory_type == RSAT_MEM_ID_INIT_OUT1 || insn->memory_type == RSAT_MEM_ID_INIT_OUT2)
        return kStoreStage;
      // FIXME: Right now memory_type is a 2-bit field which means that
      //        RSAT_MEM_ID_OUT will appear as 0. For now we'll refrain from
      //        checking the memory_type to avoid an CHECK error...
      return kStoreStage;
    }
    LOG(FATAL) << "not reached";
  }

  // Get stage of memory and computation
  static PipelineStage GetPipelineStageAll(RSATMemInsn* insn) {
    PipelineStage stage = GetPipelineStage(insn);
    if (stage != kNoneStage) return stage;
    return GetMemPipelineStage(insn->memory_type);
  }

  // Push no-op
  void PushNoop(int stage, bool push_prev_dep, bool push_next_dep, bool pop_prev_dep,
                bool pop_next_dep) {
    
    // LOG(INFO) << "PushNoop: " << stage;

    if(stage == kComputeStage){
      PushNoComp(push_prev_dep, push_next_dep, pop_prev_dep, pop_next_dep);
    }else{

    RSATMemInsn* insn = reinterpret_cast<RSATMemInsn*>(NextInsn());
    // insn->opcode = (stage == kLoadStage ? RSAT_OPCODE_LOAD : RSAT_OPCODE_STORE);
    insn->opcode = (stage ==  kStoreStage ? RSAT_OPCODE_STORE : RSAT_OPCODE_LOAD);

    insn->push_prev_dep = push_prev_dep;
    insn->push_next_dep = push_next_dep;
    insn->pop_prev_dep = pop_prev_dep;
    insn->pop_next_dep = pop_next_dep;
    insn->sram_base = 0;
    insn->dram_base = 0;
    insn->y_size = 0;
    insn->x_size = 0;
    insn->x_stride = 0;
    insn->y_pad_0 = 0;
    insn->y_pad_1 = 0;
    insn->x_pad_0 = 0;
    insn->x_pad_1 = 0;
    insn->empty_0 = 0;
    insn->memory_type = (stage == kLoadStage ? RSAT_MEM_ID_INP1 : RSAT_MEM_ID_OUT1);

    // LOG(INFO) << "Push No op:";
    // printf("\topcode %d\n", static_cast<int>(insn->opcode));
    // printf("\tdep - push prev: %d, push next: %d, pop prev: %d, pop next: %d\n",
    //            static_cast<int>(insn->push_prev_dep), static_cast<int>(insn->push_next_dep),
    //            static_cast<int>(insn->pop_prev_dep), static_cast<int>(insn->pop_next_dep));
    }

  }

  void PushNoComp(bool push_prev_dep, bool push_next_dep, bool pop_prev_dep,
                bool pop_next_dep){
    RSATCompInsn* insn = reinterpret_cast<RSATCompInsn*>(NextInsn());
    insn->opcode = RSAT_OPCODE_COMPUTE;
    insn->memory_type = 0;
    insn->aff_sram_base = 0;
    insn->aff_size = 0;
    insn->empty_0 = 0;
    insn->sink_mem = 0;
    insn->load_inp1 = 0;
    insn->load_inp2 = 0;
    insn->load_inp3 = 0;
    insn->load_inp4 = 0;
    insn->load_out1 = 0;
    insn->load_out2 = 0;
    insn->cfg_sram_base = 0;
    insn->cfg_size = 0;
    insn->empty_1 = 0;
    insn->push_next_dep = push_next_dep;
    insn->push_prev_dep = push_prev_dep;
    insn->pop_next_dep = pop_next_dep;
    insn->pop_prev_dep = pop_prev_dep;
    // LOG(INFO) << "Push No Compute:";
    // printf("\topcode %d\n", static_cast<int>(insn->opcode));
    // printf("\tdep - push prev: %d, push next: %d, pop prev: %d, pop next: %d\n",
    //            static_cast<int>(insn->push_prev_dep), static_cast<int>(insn->push_next_dep),
    //            static_cast<int>(insn->pop_prev_dep), static_cast<int>(insn->pop_next_dep));
  }

 private:
  // Pending pop of each isntruction queue, qid=0 is not used
  int pending_pop_prev_[5];
  int pending_pop_next_[5];
  static constexpr int kElemBytes = sizeof(RSATGenericInsn);
  static constexpr int kMaxElems = kMaxBytes / kElemBytes;
};

/*!
 * \brief The command queue object that handles the request.
 */
class CommandQueue {
 public:
  CommandQueue() { this->InitSpace(); }
  void InitSpace() {
    aff_queue_.InitSpace();
    cfg_queue_.InitSpace();
    insn_queue_.InitSpace();
    device_ = RSATDeviceAlloc();
    // init_cfg_info_data_map();
    // init_aff_info_data_map();
    CHECK(device_ != nullptr);
  }

  ~CommandQueue() { RSATDeviceFree(device_); }

  uint32_t GetElemBytes(uint32_t memory_id) {
    uint32_t elem_bytes = 0;
    switch (memory_id) {
      case RSAT_MEM_ID_INP1:
        elem_bytes = RSAT_DATA_WIDTH/8;
        break;
      case RSAT_MEM_ID_INP2:
        elem_bytes = RSAT_DATA_WIDTH/8;
        break;
      case RSAT_MEM_ID_INP3:
        elem_bytes = RSAT_DATA_WIDTH/8;
        break;
      case RSAT_MEM_ID_INP4:
        elem_bytes = RSAT_DATA_WIDTH/8;
        break;
      case RSAT_MEM_ID_OUT1:
        elem_bytes = RSAT_DATA_WIDTH/8;
        break;
      case RSAT_MEM_ID_OUT2:
        elem_bytes = RSAT_DATA_WIDTH/8;
        break;
      case RSAT_MEM_ID_INIT_OUT1:
        elem_bytes = RSAT_DATA_WIDTH/8;
        break;
      case RSAT_MEM_ID_INIT_OUT2:
        elem_bytes = RSAT_DATA_WIDTH/8;
        break;
      case RSAT_MEM_ID_CFG:
        elem_bytes = RSAT_CONFIG_WIDTH/8;
        break;
      case RSAT_MEM_ID_AFF:
        elem_bytes = RSAT_AFFINE_WIDTH/8;
        break;
      default:
        LOG(FATAL) << "Memory id not recognized:" << memory_id;
        break;
    }
    /*
     * elements size should not larger than RSAT_PAGE_BYTES.
     *
     */
    CHECK_GE(RSAT_PAGE_BYTES, elem_bytes);
    return elem_bytes;
  }

  void LoadBuffer2D(void* src_dram_addr, uint32_t src_elem_offset, uint32_t x_size, uint32_t y_size,
                    uint32_t x_stride, uint32_t x_pad_before, uint32_t y_pad_before,
                    uint32_t x_pad_after, uint32_t y_pad_after, uint32_t dst_sram_index,
                    uint32_t dst_memory_type) {

    // LOG(INFO) << " the insn in insn_que:\n";
    // insn_queue_.DumpInsn();
    
    LOG(INFO) << "LoadBuffer: \n";
    // LOG(INFO) << "x_size: " << x_size << ", y_size: " << y_size << ", x_stride: " << x_stride;
    // LOG(INFO) << "y_pad_0: " << y_pad_before << ", y_pad_1: " << y_pad_after;
    // LOG(INFO) << "x_pad_0: " << x_pad_before << ", x_pad_1: " << x_pad_after;

    RSATMemInsn* insn = insn_queue_.CreateMemInsn(dst_memory_type);
    insn->opcode = RSAT_OPCODE_LOAD;
    insn->memory_type = dst_memory_type;
    insn->sram_base = dst_sram_index;
    DataBuffer* src = DataBuffer::FromHandle(src_dram_addr);
    printf("\tphy_addr = %d\n", static_cast<int>(src->phy_addr()));
    printf("\tGetElemBytes = %d\n", static_cast<int>(GetElemBytes(dst_memory_type)));
    printf("\tsrc_elem_offset = %d\n", static_cast<int>(src_elem_offset));

    insn->dram_base = src->phy_addr() / GetElemBytes(dst_memory_type) + src_elem_offset;
    insn->is_init = 0;
    insn->y_size = y_size;
    insn->x_size = x_size;
    insn->x_stride = x_stride;
    insn->y_pad_0 = y_pad_before;
    insn->y_pad_1 = y_pad_after;
    insn->x_pad_0 = x_pad_before;
    insn->x_pad_1 = x_pad_after;
    insn->empty_0 = 0;

    printf("\topcode %s\n", OpCodeToString(static_cast<int>(insn->opcode)).c_str());
    // printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
    //            static_cast<int>(insn->pop_prev_dep), static_cast<int>(insn->pop_next_dep),
    //            static_cast<int>(insn->push_prev_dep), static_cast<int>(insn->push_next_dep));
    printf("\tMemory type: %s\n", MemTypeToString(static_cast<int>(insn->memory_type)).c_str());

    printf("\tDRAM: 0x%08x, SRAM:0x%04x\n", static_cast<int>(insn->dram_base),
               static_cast<int>(insn->sram_base));
    // printf("\ty: size=%d, pad=[%d, %d]\n", static_cast<int>(insn->y_size),
    //            static_cast<int>(insn->y_pad_0), static_cast<int>(insn->y_pad_1));
    // printf("\tx: size=%d, stride=%d, pad=[%d, %d]\n", static_cast<int>(insn->x_size),
    //            static_cast<int>(insn->x_stride), static_cast<int>(insn->x_pad_0),
    //            static_cast<int>(insn->x_pad_1));

    this->CheckInsnOverFlow();
  }
  void StoreInitBuffer2D(uint32_t src_elem_offset, uint32_t x_size, uint32_t y_size,
                    uint32_t x_stride, uint32_t x_pad_before, uint32_t y_pad_before,
                    uint32_t x_pad_after, uint32_t y_pad_after, uint32_t dst_sram_index,
                    uint32_t dst_memory_type) {
    LOG(INFO) << "StoreInitBuffer2D: ";
    // LOG(INFO) << "x_size: " << x_size << ", y_size: " << y_size << ", x_stride: " << x_stride;
    // LOG(INFO) << "y_pad_0: " << y_pad_before << ", y_pad_1: " << y_pad_after;
    // LOG(INFO) << "x_pad_0: " << x_pad_before << ", x_pad_1: " << x_pad_after;
    RSATMemInsn* insn = insn_queue_.CreateMemInsn(dst_memory_type);
    uint32_t replace_mem_type;
    if(dst_memory_type == RSAT_MEM_ID_INIT_OUT1){
      replace_mem_type = RSAT_MEM_ID_OUT1;
    }else if(dst_memory_type == RSAT_MEM_ID_INIT_OUT2){
      replace_mem_type = RSAT_MEM_ID_OUT2;
    }else{
       LOG(FATAL) << "Memory type not recognized:" << dst_memory_type;
    }
    insn->opcode = RSAT_OPCODE_STORE;
    insn->memory_type = replace_mem_type;
    insn->sram_base = src_elem_offset;
    insn->dram_base = 0;
    insn->is_init = 1;
    insn->empty_0 = 0;
    insn->y_size = y_size;
    insn->x_size = x_size;
    insn->x_stride = x_stride;
    insn->y_pad_0 = y_pad_before;
    insn->y_pad_1 = y_pad_after;
    insn->x_pad_0 = x_pad_before;
    insn->x_pad_1 = x_pad_after;
    // int tmp = insn->pop_next_dep;
    // insn->pop_prev_dep = 0;
    // insn->pop_next_dep = 0;
    // if(insn_queue_.load_init_done_flag == 0){
    //   insn_queue_.load_init_done_flag = 1;
    // }
    // insn->pop_next_dep = insn->push_prev_dep;
    // insn->push_prev_dep = tmp;
    // insn_queue_.forceSetPopNextDep(kComputeStage, 1);
    // insn_queue_.forceSetPopPrevDep(kComputeStage, 1);

    // printf("\topcode %d\n", static_cast<int>(insn->opcode));
    // printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
    //            static_cast<int>(insn->pop_prev_dep), static_cast<int>(insn->pop_next_dep),
    //            static_cast<int>(insn->push_prev_dep), static_cast<int>(insn->push_next_dep));
    // printf("\tMemory type: %d\n", static_cast<int>(insn->memory_type));

    printf("\tDRAM: 0x%08x, SRAM:0x%04x\n", static_cast<int>(insn->dram_base),
               static_cast<int>(insn->sram_base));
    // printf("\ty: size=%d, pad=[%d, %d]\n", static_cast<int>(insn->y_size),
    //            static_cast<int>(insn->y_pad_0), static_cast<int>(insn->y_pad_1));
    // printf("\tx: size=%d, stride=%d, pad=[%d, %d]\n", static_cast<int>(insn->x_size),
    //            static_cast<int>(insn->x_stride), static_cast<int>(insn->x_pad_0),
    //            static_cast<int>(insn->x_pad_1));

    this->CheckInsnOverFlow();
  }
  void StoreBuffer2D(uint32_t src_elem_offset, uint32_t src_memory_type, void* dst_dram_addr,
                     uint32_t dst_elem_offset, uint32_t x_size, uint32_t y_size,
                     uint32_t x_stride) {
    LOG(INFO) << "StoreBuffer2D: ";

    RSATMemInsn* insn = insn_queue_.CreateStoreInsn();
    insn->opcode = RSAT_OPCODE_STORE;
    insn->memory_type = src_memory_type;
    insn->sram_base = src_elem_offset;
    DataBuffer* dst = DataBuffer::FromHandle(dst_dram_addr);

    printf("\tphy_addr = %d\n", static_cast<int>(dst->phy_addr()));
    printf("\tGetElemBytes = %d\n", static_cast<int>(GetElemBytes(src_memory_type)));
    printf("\tsrc_elem_offset = %d\n", static_cast<int>(dst_elem_offset));

    insn->dram_base = dst->phy_addr() / GetElemBytes(src_memory_type) + dst_elem_offset;
    insn->is_init = 0;
    insn->y_size = y_size;
    insn->x_size = x_size;
    insn->x_stride = x_stride;
    insn->y_pad_0 = 0;
    insn->y_pad_1 = 0;
    insn->x_pad_0 = 0;
    insn->x_pad_1 = 0;
    insn->empty_0 = 0;

    printf("\topcode %s\n", OpCodeToString(static_cast<int>(insn->opcode)).c_str());
    // printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
    //            static_cast<int>(insn->pop_prev_dep), static_cast<int>(insn->pop_next_dep),
    //            static_cast<int>(insn->push_prev_dep), static_cast<int>(insn->push_next_dep));
    printf("\tMemory type: %s\n", MemTypeToString(static_cast<int>(insn->memory_type)).c_str());

    printf("\tDRAM: 0x%08x, SRAM:0x%04x\n", static_cast<int>(insn->dram_base),
               static_cast<int>(insn->sram_base));
    // printf("\ty: size=%d, pad=[%d, %d]\n", static_cast<int>(insn->y_size),
    //            static_cast<int>(insn->y_pad_0), static_cast<int>(insn->y_pad_1));
    // printf("\tx: size=%d, stride=%d, pad=[%d, %d]\n", static_cast<int>(insn->x_size),
    //            static_cast<int>(insn->x_stride), static_cast<int>(insn->x_pad_0),
    //            static_cast<int>(insn->x_pad_1));
    this->CheckInsnOverFlow();
  }

  void Compute(int isLoadInp1, int isLoadInp2, 
               int isLoadInp3, int isLoadInp4, 
               int isLoadOut1, int isLoadOut2, 
               int StoreMem, 
               int aff_index, int cfg_index, 
               bool is_spm, 
               int inp1_start_addr, int inp2_start_addr, 
               int inp3_start_addr, int inp4_start_addr, 
               int out1_start_addr, int out2_start_addr) {

    LOG(INFO) << "Compute: ";
    LOG(INFO) << "isLoadInp1: " << isLoadInp1 << ", isLoadInp2: " << isLoadInp2;
    LOG(INFO) << "isLoadInp3: " << isLoadInp3 << ", isLoadInp4: " << isLoadInp4;
    LOG(INFO) << "isLoadOut1: " << isLoadOut1 << ", isLoadOut2: " << isLoadOut2;
    LOG(INFO) << "StoreMem: " << StoreMem;
    LOG(INFO) << "aff_index: " << aff_index << ", cfg_index: " << cfg_index;
    LOG(INFO) << "is_spm: " << is_spm;
    LOG(INFO) << "inp1_start_addr: " << inp1_start_addr << ", inp2_start_addr: " << inp2_start_addr;
    LOG(INFO) << "inp3_start_addr: " << inp3_start_addr << ", inp4_start_addr: " << inp4_start_addr;
    LOG(INFO) << "out1_start_addr: " << out1_start_addr << ", out2_start_addr: " << out2_start_addr;

    IndexType ub_aff(aff_index, "aff");
    IndexType ub_spm(aff_index, "spm");
    int aff_hash = get_IndexType_hash(ub_aff);

    int spm_hash = get_IndexType_hash_with_addr(ub_spm, 
                                                inp1_start_addr, inp2_start_addr, 
                                                inp3_start_addr, inp4_start_addr, 
                                                out1_start_addr, out2_start_addr);
    LOG(INFO) << "Compute: aff_hash: " << aff_hash << ", spm_hash: " << spm_hash;
    AffKernel* aff_kptr = aff_queue_.FindAffKernelByIndex(aff_hash);
    // LOG(INFO) << "Compute: AffKernel";
    AffKernel* spm_kptr = aff_queue_.FindAffKernelByIndex(spm_hash);
    // LOG(INFO) << "Compute: spmKernel: " << spm_kptr->sram_begin_ << ", " << spm_kptr->size();
    // LOG(INFO) << "Compute: AffKernel: " << aff_kptr->sram_begin_ << ", " << aff_kptr->size();
    if(spm_kptr == nullptr){
      LOG(INFO) << "Compute: spm_kptr is nullptr";
    }
    if(aff_kptr == nullptr){
      LOG(INFO) << "Compute: aff_kptr is nullptr";
    }
    // LOG(INFO) << "Compute: spmKernel: " << spm_kptr->sram_begin_ << ", " << spm_kptr->size();
    // LOG(INFO) << "Compute: AffKernel: " << aff_kptr->sram_begin_ << ", " << aff_kptr->size();
    CfgKernel* cfg_kptr = cfg_queue_.FindCfgKernelByIndex(cfg_index);
    // LOG(INFO) << "Compute: CFGKernel: " << cfg_kptr->sram_begin_ << ", " << cfg_kptr->size();
    RSATCompInsn* insn = insn_queue_.CreateCompInsn();
    insn->opcode = RSAT_OPCODE_COMPUTE;
    insn->memory_type = 0;
    insn->aff_sram_base = is_spm? spm_kptr->sram_begin_:aff_kptr->sram_begin_;
    insn->aff_size = is_spm? spm_kptr->size():aff_kptr->size();
    insn->empty_0 = 0;
    insn->sink_mem = is_spm? 0 : StoreMem;
    insn->load_inp1 = is_spm? 0 : isLoadInp1;
    insn->load_inp2 = is_spm? 0 : isLoadInp2;
    insn->load_inp3 = is_spm? 0 : isLoadInp3;
    insn->load_inp4 = is_spm? 0 : isLoadInp4;
    insn->load_out1 = is_spm? 0 : isLoadOut1;
    insn->load_out2 = is_spm? 0 : isLoadOut2;
    insn->cfg_sram_base = is_spm? 0 : cfg_kptr->sram_begin_;
    insn->cfg_size = is_spm? 0 : cfg_kptr->size();
    insn->empty_1 = 0;
    this->CheckInsnOverFlow();

    // printf("\topcode %s\n", OpCodeToString(static_cast<int>(insn->opcode)).c_str());
    // printf("\tdep - pop prev: %d, pop next: %d, push prev: %d, push next: %d\n",
    //            static_cast<int>(insn->pop_prev_dep), static_cast<int>(insn->pop_next_dep),
    //            static_cast<int>(insn->push_prev_dep), static_cast<int>(insn->push_next_dep));
    // printf("\t load_inp1: %d, load_inp2: %d, load_out1: %d, load_out2: %d\n",static_cast<int>(insn->load_inp1),
    //                                                                         static_cast<int>(insn->load_inp2),
    //                                                                         static_cast<int>(insn->load_out1),
    //                                                                         static_cast<int>(insn->load_out2));
    // printf("\tsink_mem: %s\n",MemTypeToString(static_cast<int>(insn->sink_mem)).c_str());
    // printf("\taff_sram_base: 0x%04x, size: %d\n", static_cast<int>(insn->aff_sram_base),
    //            static_cast<int>(insn->aff_size));
    // printf("\tcfg_sram_base: 0x%04x, size: %d\n", static_cast<int>(insn->cfg_sram_base),
    //            static_cast<int>(insn->cfg_size));
  }


  void DepPush(int from_qid, int to_qid) { insn_queue_.DepPush(from_qid, to_qid); }

  void DepPop(int from_qid, int to_qid) { insn_queue_.DepPop(from_qid, to_qid); }

  void ReadBarrier(void* buffer, uint32_t elem_bits, uint32_t start, uint32_t extent) {
    if (!(debug_flag_ & RSAT_DEBUG_SKIP_READ_BARRIER)) {
      uint32_t elem_bytes = (elem_bits + 8 - 1) / 8;
      DataBuffer::FromHandle(buffer)->FlushCache(elem_bytes * start, elem_bytes * extent);
    }
  }

  void WriteBarrier(void* buffer, uint32_t elem_bits, uint32_t start, uint32_t extent) {
    if (!(debug_flag_ & RSAT_DEBUG_SKIP_WRITE_BARRIER)) {
      uint32_t elem_bytes = (elem_bits + 8 - 1) / 8;
      DataBuffer::FromHandle(buffer)->InvalidateCache(elem_bytes * start, elem_bytes * extent);
    }
  }

  void Synchronize(uint32_t wait_cycles) {
    // Insert dependences to force serialization
    if (debug_flag_ & RSAT_DEBUG_FORCE_SERIAL) {
      insn_queue_.RewriteForceSerial();
    } else {
      // This will issue finish after last store finishes
      insn_queue_.DepPush(kStoreStage, kComputeStage);
      insn_queue_.DepPush(kLoadStage, kComputeStage);
      insn_queue_.DepPop(kStoreStage, kComputeStage);
      insn_queue_.DepPop(kLoadStage, kComputeStage);
      insn_queue_.CommitPendingPop(kComputeStage);
    }
    // insn_queue_.RewriteForceSerial();

    // NOTE: FINISH cannot contain pop
    RSATCompInsn* insn = insn_queue_.CreateCompInsn();
    insn->opcode = RSAT_OPCODE_FINISH;
    CHECK(!insn_queue_.PendingPop());
    // Check if there are no instruction to execute at all
    if (insn_queue_.count() == 0) return;
    // Synchronization for the queues
    aff_queue_.AutoReadBarrier();
    cfg_queue_.AutoReadBarrier();
    insn_queue_.AutoReadBarrier();
    // Dump instructions if debug enabled
    if (debug_flag_ & RSAT_DEBUG_DUMP_INSN) {
      insn_queue_.DumpInsn();
    }
    // insn_queue_.DumpInsn();
    // Make sure that the last instruction is a finish instruction
    LOG(INFO) << "instruction count = : " << insn_queue_.count()-1;
    LOG(INFO) << "instruction addr = : " <<  std::hex << reinterpret_cast<rsat_phy_addr_t>(insn_queue_.dram_phy_addr());
    CHECK(reinterpret_cast<RSATMemInsn*>(insn_queue_.data())[insn_queue_.count() - 1].opcode ==
          RSAT_OPCODE_FINISH);

    // Make sure that we don't exceed contiguous physical memory limits
    CHECK(insn_queue_.count() * sizeof(RSATGenericInsn) <= RSAT_MAX_XFER);
    int timeout =
        RSATDeviceRun(device_, insn_queue_.dram_phy_addr(), insn_queue_.count(), wait_cycles);
    CHECK_EQ(timeout, 0);
    // Reset buffers
    aff_queue_.Reset();
    cfg_queue_.Reset();
    insn_queue_.Reset();
  }

  // Get record kernel
  AffKernel* record_aff_kernel() const {
    CHECK(record_aff_kernel_ != nullptr);
    return record_aff_kernel_;
  }

  CfgKernel* record_cfg_kernel() const {
    CHECK(record_cfg_kernel_ != nullptr);
    return record_cfg_kernel_;
  }

  // Set debug flag
  void SetDebugFlag(int debug_flag) { debug_flag_ = debug_flag; }

  struct IndexType {
        int index;
        std::string type;
      IndexType(int index, const std::string& type)
          : index(index), type(type)  {}
  };

  int get_IndexType_hash(const IndexType& unit) {
    std::hash<int> intHasher;
    std::hash<std::string> stringHasher;
    int hashValue = intHasher(unit.index) ^ (stringHasher(unit.type) << 1);
    return hashValue;
  }
  int get_IndexType_hash_with_addr(const IndexType& unit, 
              int inp1_start_addr, int inp2_start_addr, 
              int inp3_start_addr, int inp4_start_addr,
              int out1_start_addr, int out2_start_addr) {
    std::hash<int> intHasher;
    std::hash<std::string> stringHasher;
    size_t hashValue = 17;
    hashValue = hashValue * 31 + intHasher(unit.index);
    hashValue = hashValue * 31 + stringHasher(unit.type);
    hashValue = hashValue * 31 + stringHasher("inp1") + intHasher(inp1_start_addr);
    hashValue = hashValue * 31 + stringHasher("inp2") + intHasher(inp2_start_addr);
    hashValue = hashValue * 31 + stringHasher("inp3") + intHasher(inp3_start_addr);
    hashValue = hashValue * 31 + stringHasher("inp4") + intHasher(inp4_start_addr);
    hashValue = hashValue * 31 + stringHasher("out1") + intHasher(out1_start_addr);
    hashValue = hashValue * 31 + stringHasher("out2") + intHasher(out2_start_addr);
    
    return static_cast<int>(hashValue);
  }

  void PushAff(int comp_aff_index,
               int comp_inp1_start_addr, int comp_inp2_start_addr, 
               int comp_inp3_start_addr, int comp_inp4_start_addr, 
               int comp_out1_start_addr, int comp_out2_start_addr, 
               int preload_aff_index, 
               int preload_inp1_start_addr, int preload_inp2_start_addr, 
               int preload_inp3_start_addr, int preload_inp4_start_addr, 

               int preload_out1_start_addr, int preload_out2_start_addr){

    LOG(INFO) << "Push Aff: ";
    printf("\tcomp_aff_index: %d\n", comp_aff_index);
    printf("\tinp1 start addr: %d, inp2 start addr: %d\n", comp_inp1_start_addr, comp_inp2_start_addr);
    printf("\tinp3 start addr: %d, inp4 start addr: %d\n", comp_inp3_start_addr, comp_inp4_start_addr);
    printf("\tout1 start addr: %d, out2 start addr: %d\n", comp_out1_start_addr, comp_out2_start_addr);
    printf("\tpreload_aff_index: %d\n", preload_aff_index);
    printf("\tinp1 start addr: %d, inp2 start addr: %d\n", preload_inp1_start_addr, preload_inp2_start_addr);
    printf("\tout1 start addr: %d, out2 start addr: %d\n", preload_out1_start_addr, preload_out2_start_addr);
    if (ub_info_json_map_.empty()) {
          init_ub_info_json_map();
    }

    std::vector<rsat_aff_t> comp_ub_aff_bit;
    std::vector<rsat_aff_t> preload_ub_aff_bit;

    nlohmann::json idxJsonData;
    std::vector<rsat_aff_t> inp1_aff_bit;
    std::vector<rsat_aff_t> inp2_aff_bit;
    std::vector<rsat_aff_t> inp3_aff_bit;
    std::vector<rsat_aff_t> inp4_aff_bit;
    std::vector<rsat_aff_t> out1_aff_bit;
    std::vector<rsat_aff_t> out2_aff_bit;

    idxJsonData = ub_info_json_map_[comp_aff_index];
    inp1_aff_bit = get_ub_aff_bit(idxJsonData["inp1"]);
    inp2_aff_bit = get_ub_aff_bit(idxJsonData["inp2"]);
    inp3_aff_bit = get_ub_aff_bit(idxJsonData["inp3"]);
    inp4_aff_bit = get_ub_aff_bit(idxJsonData["inp4"]);
    out1_aff_bit = get_ub_aff_bit(idxJsonData["out1"]);
    out2_aff_bit = get_ub_aff_bit(idxJsonData["out2"]);

    comp_ub_aff_bit.insert(comp_ub_aff_bit.end(), inp1_aff_bit.begin(), inp1_aff_bit.end());
    comp_ub_aff_bit.insert(comp_ub_aff_bit.end(), inp2_aff_bit.begin(), inp2_aff_bit.end());
    comp_ub_aff_bit.insert(comp_ub_aff_bit.end(), inp3_aff_bit.begin(), inp3_aff_bit.end());
    comp_ub_aff_bit.insert(comp_ub_aff_bit.end(), inp4_aff_bit.begin(), inp4_aff_bit.end());
    comp_ub_aff_bit.insert(comp_ub_aff_bit.end(), out1_aff_bit.begin(), out1_aff_bit.end());
    comp_ub_aff_bit.insert(comp_ub_aff_bit.end(), out2_aff_bit.begin(), out2_aff_bit.end());

    if(preload_aff_index != 0){
      inp1_aff_bit.clear();
      inp2_aff_bit.clear();
      inp3_aff_bit.clear();
      inp4_aff_bit.clear();
      out1_aff_bit.clear();
      out2_aff_bit.clear();
      idxJsonData = ub_info_json_map_[preload_aff_index];
      inp1_aff_bit = get_ub_aff_bit(idxJsonData["inp1"]);
      inp2_aff_bit = get_ub_aff_bit(idxJsonData["inp2"]);
      inp3_aff_bit = get_ub_aff_bit(idxJsonData["inp3"]);
      inp4_aff_bit = get_ub_aff_bit(idxJsonData["inp4"]);
      out1_aff_bit = get_ub_aff_bit(idxJsonData["out1"]);
      out2_aff_bit = get_ub_aff_bit(idxJsonData["out2"]);      
      preload_ub_aff_bit.insert(preload_ub_aff_bit.end(), inp1_aff_bit.begin(), inp1_aff_bit.end());
      preload_ub_aff_bit.insert(preload_ub_aff_bit.end(), inp2_aff_bit.begin(), inp2_aff_bit.end());
      preload_ub_aff_bit.insert(preload_ub_aff_bit.end(), inp3_aff_bit.begin(), inp3_aff_bit.end());
      preload_ub_aff_bit.insert(preload_ub_aff_bit.end(), inp4_aff_bit.begin(), inp4_aff_bit.end());
      preload_ub_aff_bit.insert(preload_ub_aff_bit.end(), out1_aff_bit.begin(), out1_aff_bit.end());
      preload_ub_aff_bit.insert(preload_ub_aff_bit.end(), out2_aff_bit.begin(), out2_aff_bit.end());      
    }

    // LOG(INFO) << "PushAff " << "ub_aff_bit size: " << ub_aff_bit.size();
    // for(auto aff_bit_i : ub_aff_bit){
    //   std::cout << "\t"<< aff_bit_i << "\n";
    // }

    std::vector<rsat_aff_t> comp_ub_spm_bit;
    std::vector<rsat_aff_t> preload_ub_spm_bit;

    std::vector<rsat_aff_t> inp1_spm_bit;
    std::vector<rsat_aff_t> inp2_spm_bit;
    std::vector<rsat_aff_t> inp3_spm_bit;
    std::vector<rsat_aff_t> inp4_spm_bit;

    std::vector<rsat_aff_t> out1_spm_bit;
    std::vector<rsat_aff_t> out2_spm_bit;

    idxJsonData = ub_info_json_map_[comp_aff_index];
    inp1_spm_bit = get_ub_spm_bit(idxJsonData["inp1"], comp_inp1_start_addr);
    inp2_spm_bit = get_ub_spm_bit(idxJsonData["inp2"], comp_inp2_start_addr);
    inp3_spm_bit = get_ub_spm_bit(idxJsonData["inp3"], comp_inp3_start_addr);
    inp4_spm_bit = get_ub_spm_bit(idxJsonData["inp4"], comp_inp4_start_addr);

    out1_spm_bit = get_ub_spm_bit(idxJsonData["out1"], comp_out1_start_addr);
    out2_spm_bit = get_ub_spm_bit(idxJsonData["out2"], comp_out2_start_addr);

    comp_ub_spm_bit.insert(comp_ub_spm_bit.end(), inp1_spm_bit.begin(), inp1_spm_bit.end());
    comp_ub_spm_bit.insert(comp_ub_spm_bit.end(), inp2_spm_bit.begin(), inp2_spm_bit.end());
    comp_ub_spm_bit.insert(comp_ub_spm_bit.end(), inp3_spm_bit.begin(), inp3_spm_bit.end());
    comp_ub_spm_bit.insert(comp_ub_spm_bit.end(), inp4_spm_bit.begin(), inp4_spm_bit.end());

    comp_ub_spm_bit.insert(comp_ub_spm_bit.end(), out1_spm_bit.begin(), out1_spm_bit.end());
    comp_ub_spm_bit.insert(comp_ub_spm_bit.end(), out2_spm_bit.begin(), out2_spm_bit.end());

    // LOG(INFO) << "PushAff " << "comp_ub_spm_bit size: " << comp_ub_spm_bit.size();
    // for(auto aff_bit_i : comp_ub_spm_bit){
    //   std::cout << "\t"<< aff_bit_i << "\n";
    // }

    if(preload_aff_index != 0){
      inp1_spm_bit.clear();
      inp2_spm_bit.clear();
      inp3_spm_bit.clear();
      inp4_spm_bit.clear();
      out1_spm_bit.clear();
      out2_spm_bit.clear();

      idxJsonData = ub_info_json_map_[preload_aff_index];
      inp1_spm_bit = get_ub_spm_bit(idxJsonData["inp1"], preload_inp1_start_addr);
      inp2_spm_bit = get_ub_spm_bit(idxJsonData["inp2"], preload_inp2_start_addr);
      inp3_spm_bit = get_ub_spm_bit(idxJsonData["inp3"], preload_inp3_start_addr);
      inp4_spm_bit = get_ub_spm_bit(idxJsonData["inp4"], preload_inp4_start_addr);
      out1_spm_bit = get_ub_spm_bit(idxJsonData["out1"], preload_out1_start_addr);
      out2_spm_bit = get_ub_spm_bit(idxJsonData["out2"], preload_out2_start_addr);

      preload_ub_spm_bit.insert(preload_ub_spm_bit.end(), inp1_spm_bit.begin(), inp1_spm_bit.end());
      preload_ub_spm_bit.insert(preload_ub_spm_bit.end(), inp2_spm_bit.begin(), inp2_spm_bit.end());
      preload_ub_spm_bit.insert(preload_ub_spm_bit.end(), inp3_spm_bit.begin(), inp3_spm_bit.end());
      preload_ub_spm_bit.insert(preload_ub_spm_bit.end(), inp4_spm_bit.begin(), inp4_spm_bit.end());


      preload_ub_spm_bit.insert(preload_ub_spm_bit.end(), out1_spm_bit.begin(), out1_spm_bit.end());
      preload_ub_spm_bit.insert(preload_ub_spm_bit.end(), out2_spm_bit.begin(), out2_spm_bit.end());
      // LOG(INFO) << "PushAff " << "preload_ub_spm_bit size: " << preload_ub_spm_bit.size();
      // for(auto aff_bit_i : preload_ub_spm_bit){
      //   std::cout << "\t"<< aff_bit_i << "\n";
      // }
    }


    IndexType comp_ub_aff(comp_aff_index, "aff");
    IndexType comp_ub_spm(comp_aff_index, "spm");
    IndexType preload_ub_aff(preload_aff_index, "aff");
    IndexType preload_ub_spm(preload_aff_index, "spm");


    int comp_aff_hash = get_IndexType_hash(comp_ub_aff);
    int comp_spm_hash = get_IndexType_hash_with_addr(comp_ub_spm, 
                                                      comp_inp1_start_addr, comp_inp2_start_addr, 
                                                      comp_inp3_start_addr, comp_inp4_start_addr,
                                                      comp_out1_start_addr, comp_out2_start_addr);

    int preload_aff_hash = get_IndexType_hash(preload_ub_aff);
    int preload_spm_hash = get_IndexType_hash_with_addr(preload_ub_spm, 
                                                        preload_inp1_start_addr, preload_inp2_start_addr, 
                                                        preload_inp3_start_addr, preload_inp4_start_addr, 
                                                        preload_out1_start_addr, preload_out2_start_addr);

    // LOG(INFO) << "comp_aff_hash: " << aff_hash;
    // LOG(INFO) << "comp_spm_hash: " << aff_hash;
    // LOG(INFO) << "preload_aff_hash: " << aff_hash;
    // LOG(INFO) << "preload_aff_hash: " << aff_hash;

    auto it1 = ub_aff_info_data_map_.find(comp_aff_hash);
    if (it1 == ub_aff_info_data_map_.end()) {
      ub_aff_info_data_map_[comp_aff_hash] = comp_ub_aff_bit;
    }

    auto it2 = ub_spm_info_data_map_.find(comp_spm_hash);
    if (it2 == ub_spm_info_data_map_.end()) {
      ub_spm_info_data_map_[comp_spm_hash] = comp_ub_spm_bit;
    }

    if(preload_aff_index != 0){
      auto it3 = ub_aff_info_data_map_.find(preload_aff_hash);
      if (it3 == ub_aff_info_data_map_.end()) {
        ub_aff_info_data_map_[preload_aff_hash] = preload_ub_aff_bit;
      }
      auto it4 = ub_spm_info_data_map_.find(preload_spm_hash);
      if (it4 == ub_spm_info_data_map_.end()) {
        ub_spm_info_data_map_[preload_spm_hash] = preload_ub_spm_bit;
      }
    }

    if(preload_aff_index != 0){
      LOG(INFO) << "PushAff " << "comp_aff_hash: " << comp_aff_hash << " comp_spm_hash: " << comp_spm_hash;
      LOG(INFO) << "PushAff " << "preload_aff_hash: " << preload_aff_hash << " preload_spm_hash: " << preload_spm_hash;
      PushPartAff(comp_aff_hash, comp_spm_hash, preload_aff_hash, preload_spm_hash);                                            
    }else{
      LOG(INFO) << "PushAff " << "comp_aff_hash: " << comp_aff_hash << " comp_spm_hash: " << comp_spm_hash;
      PushPartAff(comp_aff_hash, comp_spm_hash, 0, 0); 
    }
  }

  AffKernel* get_AffKernel(int hash, int is_aff){
    std::vector<rsat_aff_t> aff_bit;
    if(is_aff == 1){
      aff_bit = ub_aff_info_data_map_[hash];
    }else{
      aff_bit = ub_spm_info_data_map_[hash];
    }
    AffKernel* kptr = new AffKernel(hash);
    kptr->PushAff(aff_bit);
    return kptr;
  }

  void PushPartAff(int comp_aff_hash, int comp_spm_hash, int preload_aff_hash, int preload_spm_hash) {
    std::map<int, AffKernel*> same_iter;

    if(preload_aff_hash != 0){
      same_iter[comp_aff_hash] = get_AffKernel(comp_aff_hash, 1);
      same_iter[preload_aff_hash] = get_AffKernel(preload_aff_hash, 1);
      same_iter[comp_spm_hash] = get_AffKernel(comp_spm_hash, 0);
      same_iter[preload_spm_hash] = get_AffKernel(preload_spm_hash, 0);
    }else{
      same_iter[comp_aff_hash] = get_AffKernel(comp_aff_hash, 1);
      same_iter[comp_spm_hash] = get_AffKernel(comp_spm_hash, 0);
    }
    size_t prev_num_op = 0;
    bool force_flag = false;
    for (auto& entry : same_iter) {
      auto iter = entry.second;
      int check_bit = aff_queue_.PushCheck(iter, prev_num_op);
      // LOG(INFO) << "AFF push check: " << check_bit;
      // if ((check_bit == -2) || (check_bit == -1) || (check_bit == 0)) {
        if ((check_bit == -2) || (check_bit == 0)) {
          force_flag = true;
          aff_queue_.clear();
          break;
        }
        prev_num_op += iter->size();
    }

    if(force_flag){
      // LOG(INFO) << "Force aff"; 
      if(!same_iter.empty()){
        auto it = same_iter.begin();
        AffKernel* force_aff_kernel = it->second;
        aff_queue_.ForcePush(force_aff_kernel, [this]() { this->AutoSync(); });
        RSATMemInsn* insn = insn_queue_.CreateMemInsn(RSAT_MEM_ID_AFF);
        insn->opcode = RSAT_OPCODE_LOAD;
        insn->empty_0 = 0;
        aff_queue_.FlushAffLoad(insn);
        this->CheckInsnOverFlow();
        same_iter.erase(it);             
      }
    }

    for (auto& entry : same_iter) {
      auto index = entry.first;
      AffKernel* kptr = entry.second;
      AffKernel* find_kptr = aff_queue_.FindAffKernelByIndex(index);
      if(find_kptr == nullptr){
        aff_queue_.Push(kptr, [this]() { this->AutoSync(); });
      }
      if (aff_queue_.pending()) {
        RSATMemInsn* insn = insn_queue_.CreateMemInsn(RSAT_MEM_ID_AFF);
        insn->opcode = RSAT_OPCODE_LOAD;
        insn->empty_0 = 0;
        aff_queue_.FlushAffLoad(insn);
      }else{
        RSATMemInsn* insn = insn_queue_.CreateMemInsn(RSAT_MEM_ID_AFF);
        insn->opcode = RSAT_OPCODE_LOAD;
        insn->empty_0 = 0,
        insn->sram_base = 0;
        insn->memory_type = RSAT_MEM_ID_AFF;
        insn->dram_base = 0;
        insn->y_size = 0;
        insn->x_size = 0;
        insn->x_stride = 0;
        insn->y_pad_0 = 0;
        insn->y_pad_1 = 0;
        insn->x_pad_0 = 0;
        insn->x_pad_1 = 0;    
      }
      this->CheckInsnOverFlow();
    }
  }

  CfgKernel* get_CfgKernel(int hash){
    auto cfg_bit = cfg_info_data_map_[hash];
    CfgKernel* kptr = new CfgKernel(hash);
    kptr->PushCfg(cfg_bit);
    return kptr;
  }

  void PushCfg(int comp_index, int preload_index) {
    if (cfg_info_data_map_.empty()) {
      init_cfg_info_data_map();
    }
    std::map<int, CfgKernel*> same_iter;

    same_iter[comp_index] = get_CfgKernel(comp_index);
    if(preload_index != 0){
      same_iter[preload_index] = get_CfgKernel(preload_index);
    } 

    size_t prev_num_op = 0;
    bool force_flag = false;
    for (auto& entry : same_iter) {
      auto iter = entry.second;
      int check_bit = cfg_queue_.PushCheck(iter, prev_num_op);
      // if ((check_bit == -2) || (check_bit == -1) || (check_bit == 0)) {
      if ((check_bit == -2) || (check_bit == 0)) {
        force_flag = true;
        cfg_queue_.clear();
        break;
      }
      prev_num_op += iter->size();
    }

    if(force_flag) {
      auto it = same_iter.begin();
      if (it != same_iter.end()) {
          CfgKernel* force_cfg_kernel = it->second;
          cfg_queue_.ForcePush(force_cfg_kernel, [this]() { this->AutoSync(); });
          RSATMemInsn* insn = insn_queue_.CreateMemInsn(RSAT_MEM_ID_CFG);
          insn->opcode = RSAT_OPCODE_LOAD;
          insn->empty_0 = 0;
          cfg_queue_.FlushCfgLoad(insn);
          this->CheckInsnOverFlow();
          same_iter.erase(it);
      }
    }

    for (auto& entry : same_iter) {
      auto index = entry.first;
      CfgKernel* kptr = entry.second;
      CfgKernel* find_kptr = cfg_queue_.FindCfgKernelByIndex(index);
      if(find_kptr == nullptr){
        cfg_queue_.Push(kptr, [this]() { this->AutoSync(); });
      }
      if (cfg_queue_.pending()) {
        RSATMemInsn* insn = insn_queue_.CreateMemInsn(RSAT_MEM_ID_CFG);
        insn->opcode = RSAT_OPCODE_LOAD;
        insn->empty_0 = 0;
        cfg_queue_.FlushCfgLoad(insn);
      }else{
        RSATMemInsn* insn = insn_queue_.CreateMemInsn(RSAT_MEM_ID_CFG);
        insn->opcode = RSAT_OPCODE_LOAD;
        insn->empty_0 = 0,
        insn->sram_base = 0;
        insn->memory_type = RSAT_MEM_ID_CFG;
        insn->dram_base = 0;
        insn->y_size = 0;
        insn->x_size = 0;
        insn->x_stride = 0;
        insn->y_pad_0 = 0;
        insn->y_pad_1 = 0;
        insn->x_pad_0 = 0;
        insn->x_pad_1 = 0;   
      }
      this->CheckInsnOverFlow();
    }
  }

  static std::shared_ptr<CommandQueue>& ThreadLocal() {
    static std::shared_ptr<CommandQueue> inst = std::make_shared<CommandQueue>();
    if (inst == nullptr) {
      inst = std::make_shared<CommandQueue>();
    }
    return inst;
  }

  static void Shutdown() { ThreadLocal().reset(); }

  std::unordered_map<int, std::vector<rsat_cfg_t>> cfg_info_data_map_;
  std::unordered_map<int, std::vector<rsat_aff_t>> ub_aff_info_data_map_;
  std::unordered_map<int, std::vector<rsat_aff_t>> ub_spm_info_data_map_;


  std::unordered_map<int, nlohmann::json> ub_info_json_map_;

  void init_cfg_info_data_map() {
    // boost::filesystem::path currentPath = boost::filesystem::current_path();
    const char* path = std::getenv("RSAT_PATH");
    if (path == nullptr) {
        LOG(ERROR) << "RSAT_PATH environment variable is not set";
    }
    std::string json_file = std::string(path) + "/rpc_tmp/cfg_info.json";
    LOG(INFO)  << "json_file path = " << json_file;

    std::ifstream is(json_file);
    nlohmann::json jsonData = nlohmann::json::parse(is);
    // Iterate over the JSON object and extract the values
    for (auto& entry : jsonData.items()) {
        std::string key = entry.key();
        std::vector<rsat_cfg_t> innerVector;
        // Iterate over the inner JSON object and extract the values
        for (const auto& element : entry.value()) {
            std::bitset<RSAT_CONFIG_WIDTH> bits(element.get<std::string>());
            unsigned long long number_ = bits.to_ullong();
            rsat_cfg_t number = static_cast<rsat_cfg_t>(number_);
            innerVector.push_back(number);

            // boost::multiprecision::cpp_int num(element.get<std::string>());
            // rsat_cfg_t number = static_cast<rsat_cfg_t>(num);
            // innerVector.push_back(number);
        }
        int int_key = std::stoi(key);
        cfg_info_data_map_[int_key] = innerVector;
    }
  }

  void init_ub_info_json_map() {
    // boost::filesystem::path currentPath = boost::filesystem::current_path();
    // std::string json_file_path = currentPath.string() + "/tmp/" + "ub_info.json";

    const char* path = std::getenv("RSAT_PATH");
    if (path == nullptr) {
        LOG(ERROR) << "RSAT_PATH environment variable is not set";
    }
    std::string json_file_path = std::string(path) + "/rpc_tmp/ub_info.json";
    LOG(INFO)  << "json_file path = " << json_file_path;
    std::ifstream json_file(json_file_path);
    nlohmann::json jsonData = nlohmann::json::parse(json_file);
    // Iterate over the JSON object and extract the values
    for (auto& entry : jsonData.items()) {
      std::string key = entry.key();
      std::map<std::string, nlohmann::json> aff_info;
      for(auto& element : entry.value()){
        std::map<std::string, nlohmann::json> ele_map = element.get<std::map<std::string, nlohmann::json>>();
        aff_info.insert(ele_map.begin(), ele_map.end());
      }
      int int_key = std::stoi(key);
      ub_info_json_map_.emplace(int_key, std::move(aff_info));
    }
  }

  std::vector<rsat_aff_t> get_ub_spm_bit(nlohmann::json jsonData, int start_addr) {
    std::vector<rsat_aff_t> cfg_bit;
    for (auto& entry : jsonData.items()) {
      std::string key = entry.key();
      if ((key == "l2r_spm") || (key == "r2l_spm")) {
        int total_cfg_bits = entry.value().at("total_cfg_bits");
        int unit_cfg_bits = entry.value().at("unit_cfg_bits");
        int cfg_need_bits = entry.value().at("cfg_need_bits");
        // int vector = entry.value().at("vector");
        std::string id = entry.value().at("id");
        std::string addr_strides = entry.value().at("addr_strides");
        std::string other_info = entry.value().at("other_info");
        int start_addr_new = entry.value().at("start_addr").get<int>();
        start_addr_new = start_addr_new + start_addr;

        // int decomposer = entry.value().at("decomposer");

        // int new_start_addr = static_cast<int>(start_addr_new / decomposer);// << static_cast<int>(decomposer));

        // LOG(INFO) << "get_spm_aff_bit start_addr\n\t" << "start_addr: " << start_addr << "  old_start_addr: " 
        //   << entry.value().at("start_addr").get<int>() << "  start_addr_new: " << start_addr_new;

        std::vector<std::string> spm_cfg_bit = get_spm_aff_bit<UB_MASK_WIDTH, UB_ADDR_WIDTH>(
            RSAT_AFFINE_WIDTH,
            total_cfg_bits,
            unit_cfg_bits,
            cfg_need_bits,
            id,
            // static_cast<int>(start_addr_new/vector),
            start_addr_new,
            addr_strides,
            other_info);

        for (auto& bit : spm_cfg_bit) {
          // rsat_aff_t number = str2num<RSAT_AFFINE_WIDTH, rsat_aff_t>(bit);
          // boost::multiprecision::cpp_int num(bit);
          // rsat_aff_t number = static_cast<rsat_aff_t>(num);
          // cfg_bit.emplace_back(number);

          std::bitset<RSAT_AFFINE_WIDTH> bits(bit);
          unsigned long long number_ = bits.to_ullong();
          rsat_aff_t number = static_cast<rsat_aff_t>(number_);
          cfg_bit.emplace_back(number);
        }
      }else if((key == "l2r_shifter") || key == "r2l_shifter")
      {
        // LOG(INFO) << "processing Shifter";
        int total_cfg_bits = entry.value().at("total_cfg_bits");
        int unit_cfg_bits = entry.value().at("unit_cfg_bits");
        int cfg_need_bits = entry.value().at("cfg_need_bits");
        int decomposer = entry.value().at("decomposer");
        // int used_port = entry.value().at("used_port");
        std::string id = entry.value().at("id");
        std::string addr_strides = entry.value().at("addr_strides");
        std::string other_info = entry.value().at("other_info");
        std::string cfg_type = entry.value().at("cfg_type");

        std::vector<std::string> spm_cfg_bit = get_shifter_aff_bit<UB_MASK_WIDTH, UB_SHIFTER_ADDR_WIDTH>(
            RSAT_AFFINE_WIDTH,
            total_cfg_bits,
            unit_cfg_bits,
            cfg_need_bits,
            id,
            entry.value().at("start_addr"),
            start_addr,
            decomposer,
            addr_strides,
            other_info,
            cfg_type);

        for (auto& bit : spm_cfg_bit) {
          std::bitset<RSAT_AFFINE_WIDTH> bits(bit);
          unsigned long long number_ = bits.to_ullong();
          rsat_aff_t number = static_cast<rsat_aff_t>(number_);
          cfg_bit.emplace_back(number);
        }
      }
      
    }
    return cfg_bit;
  }

  std::vector<rsat_aff_t> get_ub_aff_bit(nlohmann::json jsonData) {
    std::vector<rsat_aff_t> cfg_bit;
    for (auto& entry : jsonData.items()) {
      std::string key = entry.key();
      if ((key != "l2r_spm") & (key != "l2r_shifter") & (key != "r2l_spm") & (key != "r2l_shifter")) {
        // rd, wr, port_sel
        for (auto& part_ub_value : entry.value()) {

          std::bitset<RSAT_AFFINE_WIDTH> bits(part_ub_value.get<std::string>());
          unsigned long long number_ = bits.to_ullong();
          rsat_aff_t number = static_cast<rsat_aff_t>(number_);
          cfg_bit.emplace_back(number);

          // boost::multiprecision::cpp_int num(part_ub_value.get<std::string>());
          // rsat_aff_t number = static_cast<rsat_aff_t>(num);
          // cfg_bit.emplace_back(number);
        }
      }
    }
    return cfg_bit;
  }

 private:
  void CheckInsnOverFlow() {
    // At each API call, we can at most commit:
    // at most: 2 NOP-COMPUTE-STAGE -> 2 NOP-MEMORY-STAGE -> 1 NOP-COMPUTE-STAGE -> 1 FINISH
    if ((insn_queue_.count() + 6) * sizeof(RSATGenericInsn) > RSAT_MAX_XFER) {
      this->AutoSync();
    }
  }
  // Auto sync when instruction overflow
  void AutoSync() { this->Synchronize(1 << 31); }

  // compress the queue of instrcutions
  int compress_aff_flag_{0};
  int compress_cfg_flag_{0};

  // Internal debug flag
  int debug_flag_{0};

  // The kernel we are currently recording
  AffKernel* record_aff_kernel_{nullptr};

  CfgKernel* record_cfg_kernel_{nullptr};

  // configure information queue
  CfgQueue<RSAT_MAX_XFER, kBufferCoherent, kAlwaysCache> cfg_queue_; 

  // affine information queue
  AffQueue<RSAT_MAX_XFER, kBufferCoherent, kAlwaysCache> aff_queue_; 

  // instruction queue
  InsnQueue<RSAT_MAX_XFER, kBufferCoherent, kAlwaysCache> insn_queue_;
  
  // Device handle
  RSATDeviceHandle device_{nullptr};
};

}  // namespace rsat

void* RSATBufferAlloc(size_t size) { return rsat::DataBuffer::Alloc(size); }

void RSATBufferFree(void* buffer) { rsat::DataBuffer::Free(rsat::DataBuffer::FromHandle(buffer)); }

void RSATBufferCopy(const void* from, size_t from_offset, void* to, size_t to_offset, size_t size,
                   int kind_mask) {
  rsat::DataBuffer* from_buffer = nullptr;
  rsat::DataBuffer* to_buffer = nullptr;

  if (kind_mask & 2) {
    from_buffer = rsat::DataBuffer::FromHandle(from);
    from = from_buffer->virt_addr();
  }
  if (kind_mask & 1) {
    to_buffer = rsat::DataBuffer::FromHandle(to);
    to = to_buffer->virt_addr();
  }

  if (from_buffer) {
    // This is an FPGA to host mem transfer
    from_buffer->InvalidateCache(from_offset, size);
    from_buffer->MemCopyToHost(static_cast<char*>(to) + to_offset,
                               static_cast<const char*>(from) + from_offset, size);
  } else if (to_buffer) {
    // This is a host to FPGA mem transfer
    to_buffer->MemCopyFromHost(static_cast<char*>(to) + to_offset,
                               static_cast<const char*>(from) + from_offset, size);
  }
}

RSATCommandHandle RSATTLSCommandHandle() { return rsat::CommandQueue::ThreadLocal().get(); }

void RSATRuntimeShutdown() { rsat::CommandQueue::Shutdown(); }

void RSATSetDebugMode(RSATCommandHandle cmd, int debug_flag) {
  static_cast<rsat::CommandQueue*>(cmd)->SetDebugFlag(debug_flag);
}

void* RSATBufferCPUPtr(RSATCommandHandle cmd, void* buffer) {
  auto data_buf = rsat::DataBuffer::FromHandle(buffer);
  if (data_buf) {
    return data_buf->virt_addr();
  } else {  // it is a raw ptr allocated by CPU
    return buffer;
  }
}

void RSATWriteBarrier(RSATCommandHandle cmd, void* buffer, uint32_t elem_bits, uint32_t start,
                     uint32_t extent) {
  static_cast<rsat::CommandQueue*>(cmd)->WriteBarrier(buffer, elem_bits, start, extent);
}

void RSATReadBarrier(RSATCommandHandle cmd, void* buffer, uint32_t elem_bits, uint32_t start,
                    uint32_t extent) {
  static_cast<rsat::CommandQueue*>(cmd)->ReadBarrier(buffer, elem_bits, start, extent);
}

void RSATLoadBuffer2D(RSATCommandHandle cmd, void* src_dram_addr, uint32_t src_elem_offset,
                     uint32_t x_size, uint32_t y_size, uint32_t x_stride, uint32_t x_pad_before,
                     uint32_t y_pad_before, uint32_t x_pad_after, uint32_t y_pad_after,
                     uint32_t dst_sram_index, uint32_t dst_memory_type) {
  static_cast<rsat::CommandQueue*>(cmd)->LoadBuffer2D(
      src_dram_addr, src_elem_offset, x_size, y_size, x_stride, x_pad_before, y_pad_before,
      x_pad_after, y_pad_after, dst_sram_index, dst_memory_type);
}

void RSATStoreInitBuffer2D(RSATCommandHandle cmd, uint32_t src_elem_offset,
                             uint32_t x_size, uint32_t y_size, uint32_t x_stride,
                             uint32_t x_pad_before, uint32_t y_pad_before, uint32_t x_pad_after,
                             uint32_t y_pad_after, uint32_t dst_sram_index,
                             uint32_t dst_memory_type){
  static_cast<rsat::CommandQueue*>(cmd)->StoreInitBuffer2D(
      src_elem_offset, x_size, y_size, x_stride, x_pad_before, y_pad_before,
      x_pad_after, y_pad_after, dst_sram_index, dst_memory_type);
}

void RSATStoreBuffer2D(RSATCommandHandle cmd, uint32_t src_sram_index, uint32_t src_memory_type,
                      void* dst_dram_addr, uint32_t dst_elem_offset, uint32_t x_size,
                      uint32_t y_size, uint32_t x_stride) {
  static_cast<rsat::CommandQueue*>(cmd)->StoreBuffer2D(
      src_sram_index, src_memory_type, dst_dram_addr, dst_elem_offset, x_size, y_size, x_stride);
}

void RSATExternAff(RSATCommandHandle cmd, int comp_aff_index,
                    int comp_inp1_start_addr, int comp_inp2_start_addr,
                    int comp_inp3_start_addr, int comp_inp4_start_addr,
                    int comp_out1_start_addr, int comp_out2_start_addr, 
                    int preload_aff_index, 
                    int preload_inp1_start_addr, int preload_inp2_start_addr, 
                    int preload_inp3_start_addr, int preload_inp4_start_addr, 
                    int preload_out1_start_addr, int preload_out2_start_addr) {
  static_cast<rsat::CommandQueue*>(cmd)->PushAff(comp_aff_index, 
                                              comp_inp1_start_addr, comp_inp2_start_addr, 
                                              comp_inp3_start_addr, comp_inp4_start_addr, 
                                              comp_out1_start_addr, comp_out2_start_addr, 
                                              preload_aff_index, 
                                              preload_inp1_start_addr, preload_inp2_start_addr, 
                                              preload_inp3_start_addr, preload_inp4_start_addr, 
                                              preload_out1_start_addr, preload_out2_start_addr);
}

void RSATExternCfg(RSATCommandHandle cmd, int comp_index, int preload_index) {
    static_cast<rsat::CommandQueue*>(cmd)->PushCfg(comp_index, preload_index);
}


void RSATComp(RSATCommandHandle cmd, 
              int isLoadInp1, int isLoadInp2, 
              int isLoadInp3, int isLoadInp4, 
              int isLoadOut1, int isLoadOut2, 
              int StoreMem, 
              int aff_index, int cfg_index,
              int inp1_start_addr, int inp2_start_addr, 
              int inp3_start_addr, int inp4_start_addr, 
              int out1_start_addr, int out2_start_addr){
    LOG(INFO) << "RSATComp: ";
    LOG(INFO) << "isLoadInp1: " << isLoadInp1 << ", isLoadInp2: " << isLoadInp2;
    LOG(INFO) << "isLoadInp3: " << isLoadInp3 << ", isLoadInp4: " << isLoadInp4;
    LOG(INFO) << "isLoadOut1: " << isLoadOut1 << ", isLoadOut2: " << isLoadOut2;
    LOG(INFO) << "StoreMem: " << StoreMem;
    LOG(INFO) << "aff_index: " << aff_index << ", cfg_index: " << cfg_index;
    // LOG(INFO) << "is_spm: " << is_spm;
    LOG(INFO) << "inp1_start_addr: " << inp1_start_addr << ", inp2_start_addr: " << inp2_start_addr;
    LOG(INFO) << "inp3_start_addr: " << inp3_start_addr << ", inp4_start_addr: " << inp4_start_addr;
    LOG(INFO) << "out1_start_addr: " << out1_start_addr << ", out2_start_addr: " << out2_start_addr;
  static_cast<rsat::CommandQueue*>(cmd)->Compute(
      isLoadInp1, isLoadInp2, isLoadInp3, isLoadInp4, isLoadOut1, isLoadOut2, StoreMem, aff_index, cfg_index, true, 
      inp1_start_addr, inp2_start_addr, inp3_start_addr, inp4_start_addr, out1_start_addr, out2_start_addr);
  static_cast<rsat::CommandQueue*>(cmd)->Compute(
      isLoadInp1, isLoadInp2, isLoadInp3, isLoadInp4, isLoadOut1, isLoadOut2, StoreMem, aff_index, cfg_index, false, 
      inp1_start_addr, inp2_start_addr, inp3_start_addr, inp4_start_addr, out1_start_addr, out2_start_addr);
}

void RSATCompLoad(RSATCommandHandle cmd, int isLoadInp1, int isLoadInp2, 
                  int isLoadInp3, int isLoadInp4, 
                  int isLoadOut1, int isLoadOut2, 
                  int StoreMem, 
                  int aff_index, int cfg_index, 
                  int inp1_start_addr, int inp2_start_addr, 
                  int inp3_start_addr, int inp4_start_addr, 
                  int out1_start_addr, int out2_start_addr){
  static_cast<rsat::CommandQueue*>(cmd)->Compute(
      isLoadInp1, isLoadInp2, isLoadInp3, isLoadInp4, isLoadOut1, isLoadOut2, StoreMem, aff_index, cfg_index, true,
      inp1_start_addr, inp2_start_addr, inp3_start_addr, inp4_start_addr, out1_start_addr, out2_start_addr);
  static_cast<rsat::CommandQueue*>(cmd)->Compute(
      isLoadInp1, isLoadInp2, isLoadInp3, isLoadInp4, isLoadOut1, isLoadOut2, StoreMem, aff_index, cfg_index, false,
      inp1_start_addr, inp2_start_addr, inp3_start_addr, inp4_start_addr, out1_start_addr, out2_start_addr);
}


int RSATDepPush(RSATCommandHandle cmd, int from_qid, int to_qid) {
  static_cast<rsat::CommandQueue*>(cmd)->DepPush(from_qid, to_qid);
  return 0;
}

int RSATDepPop(RSATCommandHandle cmd, int from_qid, int to_qid) {
  static_cast<rsat::CommandQueue*>(cmd)->DepPop(from_qid, to_qid);
  return 0;
}

void RSATSynchronize(RSATCommandHandle cmd, uint32_t wait_cycles) {
  static_cast<rsat::CommandQueue*>(cmd)->Synchronize(wait_cycles);
}
