#include <cstdint>
#include <type_traits>
#include <mutex>
#include <vector>
#include <map>
#include <unordered_map>
#include <memory>
#include <iostream>
#include <sstream>
#include <string>
#include <rsat/hw_spec_const.h>
#include <rsat/driver.h>

#define MEM_OFF_ERR (SIZE_MAX)

#define MEM_SIZE 128*1024

typedef size_t vir_mem_off_t;

typedef struct {
  vir_mem_off_t offset;
  size_t size;
  bool occupied;
} mem_chunk_t;

class VituralDevice {
private:
    std::list<mem_chunk_t> _mem_chunks;
    char* _mem;
    size_t mem_size_;
    size_t _alignment;

public:
    VituralDevice(){init(MEM_SIZE);};

    void init(size_t mem_size);

    /* Allocate Memory on VituralDevice */
    vir_mem_off_t alloc(size_t size);

    /* Free Memory on VituralDevice */
    void free(vir_mem_off_t offset);

    /* Write to memory on VituralDevice */
    void writeMem(vir_mem_off_t offset, const void *buf, size_t nbyte);

    /* Read from memory on VituralDevice */
    void readMem(vir_mem_off_t offset, void *buf, size_t nbyte);

    /* Execute RSAT instructions on VituralDevice */
    int Run(vir_mem_off_t offset, uint32_t insn_count, uint32_t wait_cycles);

    /* De-initialize instance, release OpenCL resources */
    void deinit();

    /*!
    * \brief write data that storedin the device memory (virtual) to the filemame.
    * \param filename The path of file
    */
    void WriteVirtualMemoryToFile();
    void ReadDataFromFile();

    std::string tempDirPath_;
    std::string datafileName_;

  ~VituralDevice();
};
