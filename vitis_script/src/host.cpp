#include "cmdlineparser.h"
#include <iostream>
#include <cstring>
#include <fstream>
#include <vector>
#include <string>

// XRT includes
#include "experimental/xrt_bo.h"
#include "experimental/xrt_ip.h"
#include "experimental/xrt_device.h"
#include "experimental/xrt_kernel.h"
#include "experimental/xrt_xclbin.h"

#include "data.h"

#define IP_START 0x1
#define IP_IDLE 0xC
#define CSR_OFFSET 0x0
#define DATA_SIZE 128

int read_raw_data(const std::string &filename, int data_length ,int* a) {

	int ret = 0;
	int i = 0;
	FILE *fp = fopen(filename.c_str(), "r");

	if (fp == NULL)
	{
		printf("Fail to read raw data file!");
		ret = -1;
		return ret;
	}
	for (i = 0; i < data_length; i++)
	{
		fscanf(fp, "%d", &a[i]);
	}
	fclose(fp);

	return ret;
}

int main(int argc, char** argv) {
    // Command Line Parser
    sda::utils::CmdLineParser parser;

    // Switches
    //**************//"<Full Arg>",  "<Short Arg>", "<Description>", "<Default>"
    parser.addSwitch("--xclbin_file", "-x", "input binary file string", "");
    parser.addSwitch("--device_id", "-d", "device index", "0");
    parser.addSwitch("--test_path", "-file", "the path of test data", "./data/");
    parser.parse(argc, argv);

    // Read settings
    std::string binaryFile = parser.value("xclbin_file");
    int device_index = stoi(parser.value("device_id"));
    std::string dataFile = parser.value("test_path");

    if (argc < 3) {
        parser.printHelp();
        return EXIT_FAILURE;
    }

    std::cout << "Open the device " << device_index << std::endl;
    auto device = xrt::device(device_index);
    std::cout << "Load the xclbin " << binaryFile << std::endl;
    auto uuid = device.load_xclbin(binaryFile);

    size_t vector_size_bytes = sizeof(int) * DATA_SIZE;

    xrt::xclbin::mem mem_used;
    xrt::xclbin::kernel kernel_used;

    std::vector<xrt::xclbin::ip> cu;
    auto ip = xrt::ip(device, uuid, "cgra");
    auto xclbin = xrt::xclbin(binaryFile);
    std::cout << "Fetch compute Units" << std::endl;
    for (auto& kernel : xclbin.get_kernels()) {
        if (kernel.get_name() == "cgra") {
            cu = kernel.get_cus();
        }
    }

    if (cu.empty()) throw std::runtime_error("IP cgra not found in the provided xclbin");

    std::cout << "Determine memory index\n";
    for (auto& mem : xclbin.get_mems()) {
        if (mem.get_used()) {
            mem_used = mem;
            break;
        }
    }
    std::cout << "device name:     " << device.get_info<xrt::info::device::name>() << "\n";
    std::cout << "device bdf:      " << device.get_info<xrt::info::device::bdf>() << "\n";

    std::cout << "Allocate Buffer in Global Memory\n";
    auto inst = xrt::bo(device, sizeof(unsigned) * 32, mem_used.get_index());
    auto aff = xrt::bo(device, sizeof(unsigned) * 256, mem_used.get_index());
    auto cfg = xrt::bo(device, sizeof(unsigned) * 256, mem_used.get_index());
    auto inp1 = xrt::bo(device, sizeof(unsigned) * 128, mem_used.get_index());
    auto inp2 = xrt::bo(device, sizeof(unsigned) * 128, mem_used.get_index());
    auto out1 = xrt::bo(device, sizeof(unsigned) * 128, mem_used.get_index());

    // Map the contents of the buffer object into host memory
    auto ins_map = inst.map<unsigned*>();
    auto aff_map = aff.map<unsigned*>();
    auto cfg_map = cfg.map<unsigned*>();
    auto inp1_map = inp1.map<unsigned*>();
    auto inp2_map = inp2.map<unsigned*>();
    auto out1_map = out1.map<unsigned*>();

    // // Create the test data
    int bufReference[128];
    for (int i = 0; i < 128; ++i) {
        inp1_map[i] = i;
        inp2_map[i] = i*2+1;
        bufReference[i] = inp1_map[i];
    }
    for (int i = 0; i < 32; ++i) {
        ins_map[i] = inst_data[i];
    }
    for (int i = 0; i < 256; ++i) {
        aff_map[i] = aff_data[i];
    }
    for (int i = 0; i < 256; ++i) {
        cfg_map[i] = cfg_data[i];
    }
    // std::memcmp(ins_map, inst_data, 32);
    // std::memcmp(aff_map, aff_data, 256);
    // std::memcmp(cfg_map, cfg_data, 256);

    for (int i = 0; i < 32; ++i) {
        std::cout << "ins_map[" << i << "] = " << ins_map[i] << std::endl;
    }

    int num_instruments = 6;

    std::cout << "loaded the data" << std::endl;
    uint64_t buf_addr[7];
    // Get the buffer physical address
    buf_addr[0] = 6;
    buf_addr[1] = inst.address();
    buf_addr[2] = aff.address();
    buf_addr[3] = cfg.address();
    buf_addr[4] = inp1.address();
    buf_addr[5] = inp2.address();
    buf_addr[6] = out1.address();

    std::cout << "INFO: based address for inst " << buf_addr[1] << std::endl;
    std::cout << "INFO: based address for aff " << buf_addr[2] << std::endl;
    std::cout << "INFO: based address for cfg " << buf_addr[3] << std::endl;
    std::cout << "INFO: based address for inp1 " << buf_addr[4] << std::endl;
    std::cout << "INFO: based address for inp2 " << buf_addr[5] << std::endl;
    std::cout << "INFO: based address for out1 " << buf_addr[6] << std::endl;

    // Synchronize buffer content with device side
    std::cout << "synchronize input buffer data to device global memory\n";

    inst.sync(XCL_BO_SYNC_BO_TO_DEVICE);
    aff.sync(XCL_BO_SYNC_BO_TO_DEVICE);
    cfg.sync(XCL_BO_SYNC_BO_TO_DEVICE);
    inp1.sync(XCL_BO_SYNC_BO_TO_DEVICE);
    inp2.sync(XCL_BO_SYNC_BO_TO_DEVICE);

    std::cout << "INFO: Setting IP Data" << std::endl;

    auto args = cu[0].get_args();

    std::cout << "Setting the 1st Register \"ins_count\" (instruments Address)" << std::endl;
    ip.write_register(args[0].get_offset(), num_instruments);

    std::cout << "Setting the 5st Register \"ins_baddr\" (instruments Address)" << std::endl;
    ip.write_register(args[4].get_offset(), buf_addr[1]);
    ip.write_register(args[4].get_offset() + 4, buf_addr[1] >> 32);

    std::cout << "Setting the 6nd Register \"aff_baddr\" (affine Address)" << std::endl;
    ip.write_register(args[5].get_offset(), buf_addr[2]);
    ip.write_register(args[5].get_offset() + 4, buf_addr[2] >> 32);

    std::cout << "Setting the 7rd Register \"cfg_baddr\" (configure Address)" << std::endl;
    ip.write_register(args[6].get_offset(), buf_addr[3]);
    ip.write_register(args[6].get_offset() + 4, buf_addr[3] >> 32);

    std::cout << "Setting the 8rd Register \"inp1_baddr\" (input1 Address)" << std::endl;
    ip.write_register(args[7].get_offset(), buf_addr[4]);
    ip.write_register(args[7].get_offset() + 4, buf_addr[4] >> 32);

    std::cout << "Setting the 9rd Register \"inp2_baddr\" (input2 Address)" << std::endl;
    ip.write_register(args[8].get_offset(), buf_addr[5]);
    ip.write_register(args[8].get_offset() + 4, buf_addr[5] >> 32);

    std::cout << "Setting the 10rd Register \"out1_baddr\" (output Address)" << std::endl;
    ip.write_register(args[9].get_offset(), buf_addr[6]);
    ip.write_register(args[9].get_offset() + 4, buf_addr[6] >> 32);


    uint32_t axi_ctrl = 0;

    std::cout << "INFO: IP Start" << std::endl;
    axi_ctrl = IP_START;
    ip.write_register(CSR_OFFSET, axi_ctrl);

    // Wait until the IP is DONE

    axi_ctrl = 0;
    while ((axi_ctrl & IP_IDLE) != IP_IDLE) {
        axi_ctrl = ip.read_register(CSR_OFFSET);
    }

    std::cout << "INFO: IP Done" << std::endl;

    // Get the output;
    std::cout << "Get the output data from the device" << std::endl;
    out1.sync(XCL_BO_SYNC_BO_FROM_DEVICE);

    for (int i = 0; i < 16; ++i) {
        std::cout << "out1_map[" << i << "] = " << out1_map[i] << std::endl;
        std::cout << "bufReference[" << i << "] = " << bufReference[i] << std::endl;

    }

    // Validate our results
    if (std::memcmp(out1_map, bufReference, 16)) {
        throw std::runtime_error("Value read back does not match reference");
        return 0;
    }

    std::cout << "TEST PASSED\n";
    return 0;
}