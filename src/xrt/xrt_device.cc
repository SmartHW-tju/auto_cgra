
#include "xrt_device.h"
#include <dmlc/logging.h>
#include <tvm/runtime/logging.h>
#include <rsat/hw_spec.h>
#include <cstring>
#include <numeric>

XRTFPGADevice::XRTFPGADevice() {
  slotid = -1;
  init(slotid);
}

void XRTFPGADevice::init(const int device_index) {
  if (device_index == -1) {
    fprintf(stderr, "Device ID not specified. Assuming Device 0.\n");
    // Open the FPGA device
    LOG(INFO) << "Open the device " << device_index;
    device_handle = xrt::device(0);
  }else{
    // Open the FPGA device
    LOG(INFO) << "Open the device " << device_index;
    device_handle = xrt::device(device_index);
  }
}

int XRTFPGADevice::setup(size_t mem_size, std::string bitstream_file) {

  LOG(INFO)  << "Load the xclbin " << bitstream_file ;
  // Load the XCLBIN (get handle, then load)
  uuid = device_handle.load_xclbin(bitstream_file);

  // Open Kernel
  kernel_handle = xrt::ip(device_handle, uuid, "cgra");

  LOG(INFO)  << "Allocate Buffer in Global Memory size: " << mem_size << "\n";
  // LOG(INFO)  << "kernel memroy index: " << mem_used.get_index() << "\n";

  _mem = xrt::bo(device_handle, mem_size, 1); // xrt::bo(device_handle, mem_size, mem_handle.get_index());

  LOG(INFO)  << "Allocate Buffer in Global Memory Done";

  mem_chunk_t init_chunk = {.offset = 0, .size = mem_size, .occupied = false};
  _mem_chunks.push_back(init_chunk);
  _alignment = sizeof(int);

  // Get the buffer physical address
  uint64_t buf_addr = _mem.address();

  LOG(INFO)  << "address of the physical buffer: 0x" << std::hex << std::setfill('0') << std::setw(16) << buf_addr;

  // LOG(INFO)  << "[INFO] Setting the 6nd Register \"aff_baddr\" (affine Address)" ;
  kernel_handle.write_register(AFF_OFFSET, buf_addr & 0xffffffff);
  kernel_handle.write_register(AFF_OFFSET + 4, (buf_addr >> 32) & 0xffffffff);
  LOG(INFO)  << "[INFO] the affine address: 0x" << std::hex << std::setfill('0') << std::setw(8) << kernel_handle.read_register(AFF_OFFSET+4) << kernel_handle.read_register(AFF_OFFSET);

  // LOG(INFO)  << "[INFO] Setting the 7rd Register \"cfg_baddr\" (configure Address)" ;
  kernel_handle.write_register(CFG_OFFSET, buf_addr & 0xffffffff);
  kernel_handle.write_register(CFG_OFFSET + 4, (buf_addr >> 32) & 0xffffffff);
  LOG(INFO)  << "[INFO] the config address: 0x" << std::hex << std::setfill('0') << std::setw(8) << kernel_handle.read_register(CFG_OFFSET+4) << kernel_handle.read_register(CFG_OFFSET);

  // LOG(INFO)  << "[INFO] Setting the 8rd Register \"inp1_baddr\" (input1 Address)" ;
  kernel_handle.write_register(INP1_OFFSET, buf_addr & 0xffffffff);
  kernel_handle.write_register(INP1_OFFSET + 4, (buf_addr >> 32) & 0xffffffff);
  LOG(INFO)  << "[INFO] the INP1 address: 0x" << std::hex << std::setfill('0') << std::setw(8) << kernel_handle.read_register(INP1_OFFSET+4) << kernel_handle.read_register(INP1_OFFSET);

  // LOG(INFO)  << "[INFO] Setting the 9rd Register \"inp2_baddr\" (input2 Address)" ;
  kernel_handle.write_register(INP2_OFFSET, buf_addr & 0xffffffff);
  kernel_handle.write_register(INP2_OFFSET + 4, (buf_addr >> 32) & 0xffffffff);
  LOG(INFO)  << "[INFO] the INP2 address: 0x" << std::hex << std::setfill('0') << std::setw(8) << kernel_handle.read_register(INP2_OFFSET+4) << kernel_handle.read_register(INP2_OFFSET);

  // LOG(INFO)  << "[INFO] Setting the 10rd Register \"out1_baddr\" (output Address)" ;
  kernel_handle.write_register(OUT1_OFFSET, buf_addr & 0xffffffff);
  kernel_handle.write_register(OUT1_OFFSET + 4, (buf_addr >> 32) & 0xffffffff);
  LOG(INFO)  << "[INFO] the OUT1 address: 0x" << std::hex << std::setfill('0') << std::setw(8) << kernel_handle.read_register(OUT1_OFFSET+4) << kernel_handle.read_register(OUT1_OFFSET);

  // LOG(INFO)  << "[INFO] Setting the 11rd Register \"out2_baddr\" (output Address)" ;
  kernel_handle.write_register(OUT2_OFFSET, buf_addr & 0xffffffff);
  kernel_handle.write_register(OUT2_OFFSET + 4, (buf_addr >> 32) & 0xffffffff);
  LOG(INFO)  << "[INFO] the OUT2 address: 0x" << std::hex << std::setfill('0') << std::setw(8) << kernel_handle.read_register(OUT2_OFFSET+4) << kernel_handle.read_register(OUT2_OFFSET);

  return 0;
}

xrt_mem_off_t XRTFPGADevice::alloc(size_t size) {
  LOG(INFO) << "XRTFPGADevice size = " << size;
  auto iter = _mem_chunks.begin();
  // size_t aligned_size = ((size + _alignment - 1) / _alignment) * _alignment;
  LOG(INFO) << "iter info: \n\tsize = " << iter->size << "\toffset = " << iter->offset << "\toccupied = " << iter->occupied;
  while (iter != _mem_chunks.end() && (iter->occupied || (iter->size < size))) {
    iter++;
  }

  if (iter == _mem_chunks.end()) return XRT_MEM_OFF_ERR;

  iter->occupied = true;
  if (iter->size != size) {
    mem_chunk_t rem = {iter->offset + size, iter->size - size, false};
    iter->size = size;
    _mem_chunks.insert(std::next(iter), rem);
  }
  return iter->offset;
}

void XRTFPGADevice::free(xrt_mem_off_t offset) {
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
void XRTFPGADevice::writeMem(xrt_mem_off_t offset, const void *buf, size_t nbyte) {
  LOG(INFO)  << "Write Mem: offset = " << offset << ", nbyte = " << nbyte;
  _mem.write(buf, nbyte, offset);
  _mem.sync(XCL_BO_SYNC_BO_TO_DEVICE, nbyte, offset);  
}

void XRTFPGADevice::readMem(xrt_mem_off_t offset, void *buf, size_t nbyte) {
  LOG(INFO)  << "Read Mem: offset = " << offset << ", nbyte = " << nbyte;
  _mem.sync(XCL_BO_SYNC_BO_FROM_DEVICE, nbyte, offset);
  _mem.read(buf, nbyte, offset); 
}

int XRTFPGADevice::executeInstructions(xrt_mem_off_t offset, size_t count) {

  uint64_t insn_offset = offset / RSAT_INS_WIDTH;
  unsigned int insn_count = count;

  LOG(INFO)  << "[INFO] Setting the 1st Register \"ins_count\" (instruments Address)" ;
  kernel_handle.write_register(INST_COUNT_OFFSET, insn_count & 0xffffffff);
  LOG(INFO)  << "[INFO] Setting the 5st Register \"ins_baddr\" (instruments Address)" ;
  kernel_handle.write_register(INST_OFFSET, insn_offset & 0xffffffff);
  kernel_handle.write_register(INST_OFFSET + 4, (insn_offset >> 32) & 0xffffffff);

  uint32_t axi_ctrl = 0;
  LOG(INFO)  << "[INFO] RSAT IP Control register value: " << std::hex << std::setfill('0') << std::setw(4) << kernel_handle.read_register(CSR_OFFSET);
  LOG(INFO)  << "[INFO] RSAT IP Start Executing" ;
  axi_ctrl = RSAT_START;
  kernel_handle.write_register(CSR_OFFSET, axi_ctrl);

  // Wait until the IP is DONE
  int i = 0;
  axi_ctrl = 0;
  while ((axi_ctrl & RSAT_IDLE) != RSAT_IDLE) {
      axi_ctrl = kernel_handle.read_register(CSR_OFFSET);
      // LOG(INFO)  << "[INFO] RSAT IP State. out1 write event " << kernel_handle.read_register(OUT1_WR_ENVT_OFFSET);
      i = i + 1;
      if (i > 1000000) {
        axi_ctrl = RSAT_IDLE;
        kernel_handle.write_register(CSR_OFFSET, axi_ctrl);
      }
  }
  LOG(INFO)  << "[INFO] RSAT IP State. out1 write event " << kernel_handle.read_register(OUT1_WR_ENVT_OFFSET);
  LOG(INFO)  << "[INFO] RSAT IP Execute Done" ;
  LOG(INFO)  << "[INFO] RSAT IP cycle count " << kernel_handle.read_register(CYCLE_COUNT_OFFSET);

  return 0;
}

void XRTFPGADevice::deinit() {
  // xrtBOFree(_mem);
  // if (kernel_handle) {
  //   xrtKernelClose(kernel_handle); 
  // }
  // if (device_handle) {
  //   xrtDeviceClose(device_handle);
  // }
}

XRTFPGADevice::~XRTFPGADevice() { deinit(); }
