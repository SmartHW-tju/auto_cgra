#include <iostream>
#include <cstdint>
#include <bitset>
#include <sstream>
#include <rsat/hw_spec_const.h>
#include <rsat/driver.h>

std::string GenericInsnToString(const RSATGenericInsn& insn) {
  std::stringstream ss;
  ss << std::bitset<64>(insn.pad_1);
  ss << std::bitset<64-RSAT_OPCODE_BIT_WIDTH-4>(insn.pad_0);
  ss << std::bitset<1>(insn.push_next_dep);
  ss << std::bitset<1>(insn.push_prev_dep);
  ss << std::bitset<1>(insn.pop_next_dep);
  ss << std::bitset<1>(insn.pop_prev_dep);
  ss << std::bitset<RSAT_OPCODE_BIT_WIDTH>(insn.opcode);
  return ss.str();
}

std::string MemToString(const RSATMemInsn& insn) {
  std::stringstream ss;

  ss << std::bitset<RSAT_MEMOP_PAD_BIT_WIDTH>(insn.x_pad_1);
  ss << std::bitset<RSAT_MEMOP_PAD_BIT_WIDTH>(insn.x_pad_0);
  ss << std::bitset<RSAT_MEMOP_PAD_BIT_WIDTH>(insn.y_pad_1);
  ss << std::bitset<RSAT_MEMOP_PAD_BIT_WIDTH>(insn.y_pad_0);
  ss << std::bitset<RSAT_MEMOP_STRIDE_BIT_WIDTH>(insn.x_stride);
  ss << std::bitset<RSAT_MEMOP_SIZE_BIT_WIDTH>(insn.x_size);
  ss << std::bitset<RSAT_MEMOP_SIZE_BIT_WIDTH>(insn.y_size);
  ss << std::bitset<4>(insn.empty_0);
  ss << std::bitset<1>(insn.is_init);
  ss << std::bitset<RSAT_MEMOP_DRAM_ADDR_BIT_WIDTH>(insn.dram_base);
  ss << std::bitset<RSAT_MEMOP_SRAM_ADDR_BIT_WIDTH>(insn.sram_base);
  ss << std::bitset<RSAT_MEMOP_ID_BIT_WIDTH>(insn.memory_type);
  ss << std::bitset<1>(insn.push_next_dep);
  ss << std::bitset<1>(insn.push_prev_dep);
  ss << std::bitset<1>(insn.pop_next_dep);
  ss << std::bitset<1>(insn.pop_prev_dep);
  ss << std::bitset<RSAT_OPCODE_BIT_WIDTH>(insn.opcode);

  std::string binaryString = ss.str();
  if (binaryString.length() < RSAT_INS_WIDTH) {
    binaryString = std::string(RSAT_INS_WIDTH - binaryString.length(), '0') + binaryString;
  }

return binaryString;
}


std::string CompToString(const RSATCompInsn& insn) {
  std::stringstream ss;

  ss << std::bitset<29>(insn.empty_1);
  ss << std::bitset<RSAT_MEMOP_SIZE_BIT_WIDTH>(insn.cfg_size);
  ss << std::bitset<RSAT_MEMOP_SRAM_ADDR_BIT_WIDTH>(insn.cfg_sram_base);
  ss << std::bitset<1>(insn.load_out2);
  ss << std::bitset<1>(insn.load_out1);
  ss << std::bitset<1>(insn.load_inp4);
  ss << std::bitset<1>(insn.load_inp3);
  ss << std::bitset<1>(insn.load_inp2);
  ss << std::bitset<1>(insn.load_inp1);
  ss << std::bitset<3>(insn.sink_mem);
  ss << std::bitset<15>(insn.empty_0);
  ss << std::bitset<RSAT_MEMOP_SIZE_BIT_WIDTH>(insn.aff_size);
  ss << std::bitset<RSAT_MEMOP_SRAM_ADDR_BIT_WIDTH>(insn.aff_sram_base);
  ss << std::bitset<RSAT_MEMOP_ID_BIT_WIDTH>(insn.memory_type);
  ss << std::bitset<1>(insn.push_next_dep);
  ss << std::bitset<1>(insn.push_prev_dep);
  ss << std::bitset<1>(insn.pop_next_dep);
  ss << std::bitset<1>(insn.pop_prev_dep);
  ss << std::bitset<RSAT_OPCODE_BIT_WIDTH>(insn.opcode);

  std::string binaryString = ss.str();
  if (binaryString.length() < RSAT_INS_WIDTH) {
  binaryString = std::string(RSAT_INS_WIDTH - binaryString.length(), '0') + binaryString;
  }
return binaryString;
}

template <int mask_bits, int addr_width>
std::vector<std::string> get_spm_aff_bit(int config_width,
                                         int total_cfg_bits, int unit_cfg_bits, int cfg_need_bits,
                                         std::string id, int start_addr,
                                         std::string addr_strides, std::string other_info)
{
    int cfg_index = cfg_need_bits / unit_cfg_bits + 1;

    
    std::string cfg;
    cfg.reserve(addr_strides.length() + addr_width + other_info.length());
    cfg.append(addr_strides);
    cfg.append(std::bitset<addr_width>(start_addr).to_string());
    cfg.append(other_info);

    assert(cfg.length() == std::max(total_cfg_bits, config_width));

    // LOG(INFO) << "get_spm_aff_bit\n" << cfg;
    std::vector<std::string> info;
    info.reserve(cfg_index);
    for (int i = 0; i < cfg_index; i++) {
        std::string head_mask = std::bitset<mask_bits>(i).to_string();
        // std::cout << "\t" << cfg.substr(i * unit_cfg_bits, (i + 1)*unit_cfg_bits) << std::endl;
        info.emplace_back(id + head_mask +cfg.substr((cfg_index - i - 1) * unit_cfg_bits, (cfg_index - i)*unit_cfg_bits));
        // info.back().append(head_mask);
        // info.back().append(cfg.substr((cfg_index - i - 1) * unit_cfg_bits, (cfg_index - i)*unit_cfg_bits));
        // info.back().append(cfg.substr(i * unit_cfg_bits, (i + 1)*unit_cfg_bits)); 

    }


    // printf("cfg_need_bits: %d, cfg_index: %d, unit_cfg_bits: %d, config_width: %d, addr_width: %d\n",
    //         cfg_need_bits, cfg_index, unit_cfg_bits, config_width, addr_width);
    // for(auto& i : info){
    //   std::cout << "\t\t" << i << std::endl;
    // }

    return info;
}


template <int mask_bits, int addr_width>
std::vector<std::string> get_shifter_aff_bit(int config_width,
                                         int total_cfg_bits, int unit_cfg_bits, int cfg_need_bits,
                                         std::string id, int start_addr, int start_addr_, int decomposer,
                                         std::string addr_strides, std::string other_info, std::string cfg_type)
{
    int cfg_index = cfg_need_bits / unit_cfg_bits + 1;


    int new_start_addr = (start_addr + start_addr_ ) % decomposer;


    std::string cfg;
    cfg.reserve(addr_strides.length() + addr_width + other_info.length());
    cfg.append(addr_strides);
    cfg.append(std::bitset<addr_width>(new_start_addr).to_string());
    cfg.append(other_info);

    assert(cfg.length() == std::max(total_cfg_bits, config_width));

    std::vector<std::string> info;
    info.reserve(cfg_index);
    for (int i = 0; i < cfg_index; i++) {
        std::string head_mask = std::bitset<mask_bits>(i).to_string();
        // std::cout << "\t" << cfg.substr(i * unit_cfg_bits, unit_cfg_bits) << std::endl;
        info.emplace_back(id);
        info.back().append(cfg_type);
        info.back().append(head_mask);
        info.back().append(cfg.substr((cfg_index - i - 1) * unit_cfg_bits, (cfg_index - i)*unit_cfg_bits));
    }

    // LOG(INFO) << "get_shifter_aff_bit";
    // printf("cfg_need_bits: %d, cfg_index: %d, unit_cfg_bits: %d, config_width: %d, addr_width: %d, cfg_index: %d\n",
            // cfg_need_bits, cfg_index, unit_cfg_bits, config_width, addr_width, cfg_index);
    // for(auto& i : info){
    //   std::cout << "\t\t" << i << std::endl;
    // }

    return info;
}

