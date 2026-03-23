// XRT includes
#include "xrt/xrt_bo.h"
#include "xrt/xrt_device.h"

#include "xrt_memory.h"
#include<cmath>

DeviceBuffer::DeviceBuffer(const xrt::device *handle, void *data, size_t size)
  : handle_(handle), tbuf_(nullptr), size_(size), phys_addr_(0), data_(data) {
}

XrtDeviceBuffer::XrtDeviceBuffer(const xrt::device *handle, void *data, size_t size)
  : DeviceBuffer(handle, data, size) {
  mem_bo_ = xrt::bo(devHandle, data, 1);
  // if (mem_bo_ == NULLBO)
  //   throw std::bad_alloc();
  phys_addr_ = mem_bo_.address();
}

void XrtDeviceBuffer::upload() const {
  mem_bo_.sync(XCL_BO_SYNC_BO_TO_DEVICE);
}

void XrtDeviceBuffer::download() const {
  mem_bo_.sync(XCL_BO_SYNC_BO_FROM_DEVICE);
}

void XrtDeviceBuffer::sync_for_read(uint64_t offset, size_t size) {
  xclSyncBO(mem_bo_, XCL_BO_SYNC_BO_FROM_DEVICE, size, offset);
}

void XrtDeviceBuffer::sync_for_write(uint64_t offset, size_t size) {
  xclSyncBO(mem_bo_, XCL_BO_SYNC_BO_TO_DEVICE, size, offset);
}

void XrtDeviceBuffer::copy_from_host(const void* buf, size_t size, size_t offset) {
  auto myHandle = dynamic_cast<const XrtDeviceHandle*>(handle_);
  auto devHandle = myHandle->get_context().get_dev_handle();
  auto ok = xclUnmgdPwrite(devHandle, 0, buf, size, get_phys_addr() + offset);
  CHECK_EQ(ok, 0);
}

void XrtDeviceBuffer::copy_to_host(void* buf, size_t size, size_t offset) {
  auto myHandle = dynamic_cast<const XrtDeviceHandle*>(handle_);
  auto devHandle = myHandle->get_context().get_dev_handle();
  auto ok = xclUnmgdPread(devHandle, 0, buf, size, get_phys_addr() + offset);
  CHECK_EQ(ok, 0);
}

XrtDeviceBuffer::~XrtDeviceBuffer() {
  xrtBOFree(mem_bo_);
}