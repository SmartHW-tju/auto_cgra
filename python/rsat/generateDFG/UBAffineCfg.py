import math
from typing import List

import tvm
import tvm._ffi
from tvm.runtime import Object
from . import _ffi_api
from tvm import tir, te
import numpy as np
from rsat.generateDFG.data_flow_graph import Substitute
from rsat.mapping.arch import Arch
from rsat.mapping.utils import int2bin, log2ceil, list2str
from rsat.utils import dtype_to_bits
from rsat.logger import LOG
import copy


# def transform_strides_and_ranges(ranges, strides, dimensionality):
#     assert len(ranges) == len(strides), "Strides and ranges should be same length..."
#     tform_ranges = [range_item - 2 for range_item in ranges[0:dimensionality]]
#     range_sub_1 = [range_item - 1 for range_item in ranges]
#     tform_strides = [strides[0]]
#     offset = 0
#     for i in range(dimensionality - 1):
#         offset -= (range_sub_1[i] * strides[i])
#         tform_strides.append(strides[i + 1] + offset)
#     for j in range(len(ranges) - dimensionality):
#         tform_strides.append(0)
#         tform_ranges.append(0)
#     return (tform_ranges, tform_strides)

def transform_strides_and_ranges(ranges, strides, dimensionality):
    assert len(ranges) == len(strides), "Strides and ranges should be same length..."
    tform_ranges = [range_item - 2 for range_item in ranges[0:dimensionality]]
    range_sub_1 = [range_item - 1 for range_item in ranges]
    tform_strides = [strides[0]]
    offset = 0
    for i in range(dimensionality - 1):
        offset -= (range_sub_1[i] * strides[i])
        if strides[i+1] == 0:
            tform_strides.append(strides[i + 1] + offset)
        else:
            tform_strides.append(strides[i + 1])    
    for j in range(len(ranges) - dimensionality):
        tform_strides.append(0)
        tform_ranges.append(0)
    return (tform_ranges, tform_strides)

def spm_transform_strides_and_ranges(ranges, strides, dimensionality):
    assert len(ranges) == len(strides), "Strides and ranges should be same length..."
    tform_ranges = [range_item - 2 for range_item in ranges[0:dimensionality]]
    range_sub_1 = [range_item - 1 for range_item in ranges]
    tform_strides = [strides[0]]
    offset = 0
    for i in range(dimensionality - 1):
        offset -= (range_sub_1[i] * strides[i])
        tform_strides.append(strides[i + 1] + offset)
    for j in range(len(ranges) - dimensionality):
        tform_strides.append(0)
        tform_ranges.append(0)
    return (tform_ranges, tform_strides)

def convert_to_fixed_point(number, IntBits=8, DecimalBits=3):
    totalBits = 1 + IntBits + DecimalBits
    range_ = 2 ** IntBits
    if(number < range_):
        return (number << DecimalBits)
    
    result = number / range_
    
    # Step 3: Quantize to 11-bit fixed point (8 integer bits + 3 fractional bits)
    # First, we'll separate the integer and fractional parts
    integer_part = int(result)  # Truncate the decimal part
    fractional_part = result - integer_part  # This gets the fractional part
    
    # Scale the fractional part to fit into 3 bits (0-7 range)
    # We multiply by 8 (2^3) and then round to get the closest integer value
    fractional_part_scaled = round(fractional_part * (2**DecimalBits))
    
    # Ensure the fractional part fits within 3 bits (0-7)
    fractional_part_scaled &= ((2**DecimalBits) - 1)  # Mask to ensure it's within 0-7
    
    # Combine the integer and fractional parts into an 11-bit value
    # We shift the fractional part 8 bits to the left to make room for the integer part
    fixed_point_value = (integer_part << DecimalBits) | fractional_part_scaled
    
    return (1 << (totalBits-1)) | fixed_point_value


def reverse_fixed_point(fixed_point_value, IntBits=8, DecimalBits=3):
    totalBits = 1 + IntBits +DecimalBits
    if(fixed_point_value >> (totalBits-1)):
        return int(fixed_point_value % ((1<<(totalBits-1))) >> DecimalBits)
    # Step 1: Separate the integer and fractional parts
    integer_part = fixed_point_value >> DecimalBits  # Shift right by 3 to get the integer part
    fractional_part_bits = fixed_point_value & (2**DecimalBits-1)  # Mask to get the last 3 bits (fractional part)
    
    # Step 2: Convert the fractional part back to a float (in the range [0, 1])
    fractional_part = fractional_part_bits / float(2**DecimalBits)  # Scale back from 0-7 to 0-1
    
    # Step 3: Combine the integer and fractional parts, then reverse the division by 256
    original_approximation = (integer_part + fractional_part) * (2**IntBits)
    
    # Since we might end up with a fraction due to rounding in the conversion process,
    # we can optionally cast the result back to an integer if that was the expected output type.
    return int(original_approximation)


def mem_height_limited(ranges, strides, dimensionality, max_height, start_addr):
    assert len(ranges) == len(strides), "Strides and ranges should be same length..."
    range_sub_1 = [range_item - 1 for range_item in ranges]
    tform_strides = [strides[0]]
    offset = start_addr
    limited = False
    for i in range(dimensionality - 1):
        offset += (range_sub_1[i] * strides[i])
        if offset > max_height:
            limited = True
            LOG.log("warning", "The access exceeds the memory range, overwriting and reading will occur.")
        if limited:
            tform_strides.append(0)
        else:
            tform_strides.append(strides[i + 1])
    return tform_strides
    
def transform_ranges(ranges, dimensionality):
    assert len(ranges) >= dimensionality, "Strides and ranges should be same length..."
    tform_ranges = [range_item - 2 for range_item in ranges[0:dimensionality]]
    for j in range(len(ranges) - dimensionality):
        tform_ranges.append(0)
    return tform_ranges

# Trim an individual config
def trim_config(addr_width, value):
    bmask = int(math.pow(2, addr_width)) - 1
    return value & bmask

def list2bin(lst, data_width):
    bits = ""
    for i in lst:
        bits = bits + int2bin(i, data_width)
    return bits

def string_split(string, n):
    substrings = []
    length = len(string)
    for i in range(length - n, -1, -n):
        substrings.append(string[i:i+n])
    return substrings
        
def get_cfg_message_bit(id, id_width, cfg_type, type_width, mask_bits, num_ports, config_width,
                        max_dim, addr_width, 
                        addr_strides, addr_range, addr_start_addr, addr_dim, 
                        cyc_strides, cyc_start_addr, cyc_int_bit, cyc_decimal_bit,
                        mode = 0, mask_decomposer=0, mask_decomposer_width=0):
    
    # config_type_bit = 2
    cyc_bits = cyc_int_bit + cyc_decimal_bit + 1
    cfg_need_bits = num_ports * (2 * max_dim + 1) * addr_width + max_dim.bit_length() * num_ports + 2 + num_ports * ( max_dim + 1) * cyc_bits
    unit_cfg_bits = config_width - id_width - mask_bits - type_width
    cfg_index = cfg_need_bits // unit_cfg_bits + 1
    total_cfg_bits = cfg_index * unit_cfg_bits
    num_tail_zero = max(total_cfg_bits, config_width) - cfg_need_bits
    
    # print(hex(int(list2bin(addr_strides, addr_width), 2)))
    # print(hex(int(list2bin(addr_start_addr, addr_width), 2)))
    # print(hex(int(list2bin(addr_range, addr_width), 2)))
    # print(hex(int(list2bin(addr_dim, max_dim.bit_length()), 2)))
    # print(hex(int(list2bin(cyc_strides, addr_width), 2)))
    # print(hex(int(list2bin(cyc_start_addr, addr_width), 2)))

    cfg = ""
    cfg += list2bin(addr_strides, addr_width)
    cfg += list2bin(addr_start_addr, addr_width)
    cfg += list2bin(addr_range, addr_width)
    tmp = max_dim.bit_length()
    cfg += list2bin(addr_dim,  max_dim.bit_length())
    cfg += list2bin(cyc_strides, cyc_bits)
    cfg += list2bin(cyc_start_addr, cyc_bits)
    cfg += int2bin(mode, 2)
    # cfg += int2bin(mask_decomposer, mask_decomposer_width)
    cfg += num_tail_zero * "0"
    
    # print(cfg)
    assert len(cfg) == max(total_cfg_bits, config_width), "cfg length error, cfg length = {}, total_cfg_bits = {}".format(len(cfg), max(total_cfg_bits, config_width))
    
    # print(string_split(cfg, unit_cfg_bits))
    # print("\n\n")
    # for i in string_split(cfg, unit_cfg_bits):
    #     print(hex(int(i, 2))[2:].zfill(13))
    # print("\n\n")
    # print(hex(int(cfg, 2))[2:].zfill(172))
    
    info = []
    cfg_bit_unit = string_split(cfg, unit_cfg_bits)
    for i in range(cfg_index):
        head_mask = int2bin(i, mask_bits)
        # info.append(int2bin(id, id_width) + int2bin(cfg_type, type_width) + head_mask + cfg[(cfg_index - i - 1) * unit_cfg_bits: (cfg_index - i) * unit_cfg_bits])
        # info.append(int2bin(id, id_width) + int2bin(cfg_type, type_width) + head_mask + cfg[(cfg_index-i-1)*unit_cfg_bits: (cfg_index-i)*unit_cfg_bits])
        info.append(int2bin(id, id_width) + int2bin(cfg_type, type_width) + head_mask + cfg_bit_unit[i])
        # print("{} {}".format(info[-1], hex(int(info[-1], 2))[2:].zfill(16)))
        # print(cfg[(cfg_index-i-1)*unit_cfg_bits: (cfg_index-i)*unit_cfg_bits])
        # print(hex(int(cfg[(cfg_index-i-1)*unit_cfg_bits: (cfg_index-i)*unit_cfg_bits], 2))[2:].zfill(13))
        # print(hex(int(int2bin(id, id_width) + int2bin(cfg_type, type_width) + head_mask + cfg[(cfg_index-i-1)*unit_cfg_bits: (cfg_index-i)*unit_cfg_bits], 2))[2:].zfill(16))
        # binary_value = hex(int(cfg[(cfg_index-i-1)*unit_cfg_bits: (cfg_index-i)*unit_cfg_bits], 2))[2:]
    # print("\n\n")
    return info
   
            
def get_spm_cfg_message_bit(id, id_width, mask_bits, config_width,
                        max_dim, addr_width, 
                        addr_strides, addr_range, addr_start_addr, addr_dim, 
                        cyc_strides, cyc_start_addr, cyc_int_bit, cyc_decimal_bit,
                        mode, broadcast, phy_decomposer, shift_bits, vector_data_decomposer, cacheline_size, vector_size):
    # config_type_bit = 2
    cyc_bits = cyc_int_bit + cyc_decimal_bit + 1
    shift_width = (phy_decomposer+1).bit_length()
    cfg_need_bits = (2 * max_dim + 1) * addr_width + max_dim.bit_length() + 3*shift_width + (max_dim + 1) * cyc_bits
    unit_cfg_bits = config_width - id_width - mask_bits
    cfg_index = cfg_need_bits // unit_cfg_bits + 1
    total_cfg_bits = cfg_index * unit_cfg_bits
    num_tail_zero = max(total_cfg_bits, config_width) - cfg_need_bits
    
    info = {}

    cfg = ""
    cfg += list2bin(addr_range, addr_width)
    cfg += list2bin(addr_dim,  max_dim.bit_length())
    cfg += list2bin(cyc_strides, cyc_bits)
    cfg += list2bin(cyc_start_addr, cyc_bits)
    cfg += int2bin(max((vector_size-1).bit_length(), 1), shift_width)      
    cfg += int2bin(vector_data_decomposer, shift_width)
    cfg += int2bin(broadcast, shift_width)  
    cfg += num_tail_zero * "0"

    info["id"] = int2bin(id, id_width)
    info["addr_strides"] = list2bin(addr_strides, addr_width)
    info["addr_width"] = addr_width
    info["start_addr"] = addr_start_addr
    info["other_info"] = cfg
    info["mask_bits"] = mask_bits
    info["total_cfg_bits"] = total_cfg_bits
    info["unit_cfg_bits"] = unit_cfg_bits
    info["cfg_need_bits"] = cfg_need_bits
    info["decomposer"] = vector_data_decomposer
    info["cacheLineSizeBits"] = max((vector_size-1).bit_length(), 1)
    info["phy_decomposer"] = phy_decomposer
    info["shift_width"] = shift_width
    info["vector"] = vector_size
    return info

def get_shifter_cfg_message_bit(id, id_width, cfg_type, type_width, mask_bits, config_width,
                        max_dim, addr_width, addr_strides, addr_start_addr, broadcast, data_decomposer, cacheline_size, decomposer):
    
    # config_type_bit = 2
    cfg_need_bits = (max_dim + 1) * addr_width + 2 * log2ceil(decomposer+1)
    unit_cfg_bits = config_width - id_width - mask_bits - type_width 
    cfg_index = cfg_need_bits // unit_cfg_bits + 1
    total_cfg_bits = cfg_index * unit_cfg_bits
    num_tail_zero = max(total_cfg_bits, config_width) - cfg_need_bits
    
    info = {}

    cfg = ""
    cfg += int2bin(data_decomposer, log2ceil(decomposer+1))
    cfg += int2bin(broadcast, log2ceil(decomposer+1))    
    cfg += num_tail_zero * "0"

    info["id"] = int2bin(id, id_width)
    info["addr_strides"] = list2bin(addr_strides, addr_width)
    info["addr_width"] = addr_width
    info["start_addr"] = addr_start_addr
    info["other_info"] = cfg
    info["mask_bits"] = mask_bits
    info["total_cfg_bits"] = total_cfg_bits
    info["unit_cfg_bits"] = unit_cfg_bits
    info["cfg_need_bits"] = cfg_need_bits
    info["cfg_type"] = int2bin(cfg_type, type_width)
    info["decomposer"] = cacheline_size
    info["broadcast"] = int2bin(broadcast, log2ceil(decomposer+1))
    info["data_decomposer"] = int2bin(data_decomposer, log2ceil(decomposer+1))
    
    # if 1:
    #     cfg = ""
    #     cfg += list2bin(addr_strides, addr_width)
    #     cfg += int2bin(addr_start_addr, addr_width)
    #     cfg += int2bin(data_decomposer, log2ceil(decomposer+1))
    #     cfg += int2bin(broadcast, log2ceil(decomposer+1))   
    #     cfg += num_tail_zero * "0"
        
    #     # assert len(cfg) == max(total_cfg_bits, config_width), "cfg length error, cfg length = {}, total_cfg_bits = {}".format(len(cfg), max(total_cfg_bits, config_width))
        
    #     info_test = []
    #     for i in range(cfg_index):
    #         head_mask = int2bin(i, mask_bits)
    #         # info.append(int2bin(id, id_width) + int2bin(cfg_type, type_width) + head_mask + cfg[(cfg_index - i - 1) * unit_cfg_bits: (cfg_index - i) * unit_cfg_bits])
    #         info_test.append(int2bin(id, id_width) + int2bin(cfg_type, type_width) + head_mask + cfg[(cfg_index-i-1)*unit_cfg_bits: (cfg_index-i)*unit_cfg_bits])

    return info

class AffineCfg:
    def __init__(self):
        self.range_ = []
        self.stride_ = []
        self.start_addr = 0
        self.dim = 0
        
        self.cycle_stride = []
        self.cycle_start_addr = 0
        self.cycle_dim = 0
        
    def update(self, range_:list, stride_:list, start_addr:int, dim:int):
        self.range_ += range_
        self.stride_ += stride_
        self.start_addr = start_addr
        self.dim = dim
    
    def update_cycle(self, stride_:list, start_addr:int, dim:int):
        self.cycle_stride += stride_
        self.cycle_start_addr = start_addr 
        self.cycle_dim = dim

    def dump(self):
        str_ = (
            f'{"range":>30}:  {" ".join(map(str, self.range_)):<100}\n'
            f'{"stride":>30}:  {" ".join(map(str, self.stride_)):<100}\n'
            f'{"start_addr":>30}:  {self.start_addr:<100}\n'
            f'{"dim":>30}:  {self.dim:<100}\n'
            f'{"cycle_stride":>30}:  {" ".join(map(str, self.cycle_stride)):<100}\n'
            f'{"cycle_start_addr":>30}:  {self.cycle_start_addr:<100}\n'
            f'{"cycle_dim":>30}:  {self.cycle_dim:<100}'
        )
        return str_
    
    def propress(self, max_dim, addr_width, cyc_int_bit, cyc_decimal_bit, mem_height = 0, is_spm = False):
        # if(mem_height != 0):
        #     self.stride_ = mem_height_limited(self.range_, self.stride_, self.dim, mem_height, self.start_addr)
        if len(self.range_) > 0:
            if is_spm:
                (self.range_, self.stride_) = spm_transform_strides_and_ranges(self.range_, self.stride_, self.dim)
            else:
                # (self.range_, self.stride_) = transform_strides_and_ranges(self.range_, self.stride_, self.dim)
                (self.range_, self.stride_) = transform_strides_and_ranges(self.range_, self.stride_, self.dim)

        # self.range_  = transform_ranges(self.range_, self.dim)

        if len(self.range_) > max_dim:
            raise RuntimeError("Affine config dimensionality exceeds maximum dimensionality \nmax_dim = {}\nConfigInformation:\n{}.".format(max_dim, self.dump()))
        else:
            if len(self.range_) < max_dim:
                self.range_ += [0] * (max_dim - len(self.range_))
                
        if len(self.stride_) > max_dim:
            self.dump()
            raise RuntimeError("Affine config dimensionality exceeds maximum dimensionality \nmax_dim = {}\nConfigInformation:\n{}.".format(max_dim, self.dump()))
        else:
            if len(self.stride_) < max_dim:
                self.stride_ += [0] * (max_dim - len(self.stride_))
        
        self.cycle_stride = [convert_to_fixed_point(self.cycle_stride[i], cyc_int_bit, cyc_decimal_bit) for i in range(len(self.cycle_stride))]
        self.range_ = [trim_config(addr_width, self.range_[i]) for i in range(len(self.range_))]
        self.stride_ = [trim_config(addr_width, self.stride_[i]) for i in range(len(self.stride_))]
        self.cycle_start_addr = convert_to_fixed_point(self.cycle_start_addr, cyc_int_bit, cyc_decimal_bit)
        
        if len(self.cycle_stride) > max_dim:
            self.dump()
            raise RuntimeError("Affine config dimensionality exceeds maximum dimensionality \nmax_dim = {}\nConfigInformation:\n{}.".format(max_dim, self.dump()))
        else:
            if len(self.cycle_stride) < max_dim:
                self.cycle_stride += [0] * (max_dim - len(self.cycle_stride))
    
class UBAffineCfg:
    def __init__(self,num_port, id, id_width, max_dim, mask_bits, mem_height, config_type_width, 
                 rd_wr_addr_width, port_sel_addr_width, config_width, cyc_int_bit, cyc_decimal_bit,
                 spm_addr_gen_id, spm_addr_gen_max_dim, spm_addr_gen_mask_bits,
                 spm_addr_gen_addr_width, spm_addr_gen_config_width, spm_cyc_int_bit, spm_cyc_decimal_bit, is_input, phy_output, decomposer, granularity, num_ports,
                 fetch_addr_width, height_addr_width):
        
        self.port_sel = AffineCfg() #config_type = 2
        self.write_aff = [] # config_type = 0
        self.read_aff = []  # config_type = 1
        
        self.num_ports = num_port
        self.id_ = id
        self.id_width = id_width
        self.max_dim = max_dim
        self.mask_bits = mask_bits
        self.mem_height = mem_height
        self.rd_wr_addr_width = rd_wr_addr_width
        self.port_sel_addr_width = port_sel_addr_width
        self.config_width = config_width
        self.config_type_width = config_type_width
        self.cyc_int_bit = cyc_int_bit
        self.cyc_decimal_bit = cyc_decimal_bit
        
        self.spm_addr_gen_id = spm_addr_gen_id
        self.spm_addr_gen_max_dim = spm_addr_gen_max_dim
        self.spm_addr_gen_mask_bits = spm_addr_gen_mask_bits
        self.spm_addr_gen_addr_width = spm_addr_gen_addr_width
        self.spm_addr_gen_config_width = spm_addr_gen_config_width
        self.spm_cyc_int_bit = spm_cyc_int_bit
        self.spm_cyc_decimal_bit = spm_cyc_decimal_bit

        self.is_input = is_input
        self.phy_output = phy_output

        self.spm_addr_gen_aff = AffineCfg()
        
        self.port_shifter = AffineCfg()
        
        self.granularity = granularity
        self.decomposer = decomposer
        self.phy_port_name = None
        
        self.vector_data_decomposer = 0
        self.vector_size = 1
        self.cacheline_size = 0
        
        self.replica = 1
        self.num_ports = num_ports
        
        self.is_preload = False
        
        self.fetch_addr_width = fetch_addr_width
        
        self.height_addr_width = height_addr_width
        
    def __deepcopy__(self):
        new_obj = UBAffineCfg(self.num_ports, self.id_, self.id_width, self.max_dim, self.mask_bits, self.mem_height, self.config_type_width,
                              self.rd_wr_addr_width, self.port_sel_addr_width, self.config_width, self.cyc_int_bit, self.cyc_decimal_bit,
                              self.spm_addr_gen_id, self.spm_addr_gen_max_dim, self.spm_addr_gen_mask_bits,
                              self.spm_addr_gen_addr_width, self.spm_addr_gen_config_width, self.spm_cyc_int_bit, self.spm_cyc_decimal_bit,
                              self.is_input, self.phy_output, self.decomposer, self.granularity, self.num_ports, self.fetch_addr_width,  self.height_addr_width)

        new_obj.port_sel = copy.deepcopy(self.port_sel)
        new_obj.write_aff = copy.deepcopy(self.write_aff)
        new_obj.read_aff = copy.deepcopy(self.read_aff)
        new_obj.spm_addr_gen_aff = copy.deepcopy(self.spm_addr_gen_aff)
        new_obj.port_shifter = copy.deepcopy(self.port_shifter)        
        new_obj.vector_data_decomposer = copy.deepcopy(self.vector_data_decomposer)
        new_obj.cacheline_size = copy.deepcopy(self.cacheline_size)
        new_obj.replica = copy.deepcopy(self.replica)
        new_obj.phy_port_name = copy.deepcopy(self.phy_port_name)
        new_obj.vector_size = copy.deepcopy(self.vector_size)
        new_obj.is_preload = copy.deepcopy(self.is_preload)

        return new_obj
    

    def update_write_aff_by_idx(self, idx, 
                                range_:list, stride_:list, start_addr:int, dim:int,
                                cyc_stride: list, cyc_start_addr: int, cyc_dim: int):
        self.write_aff[idx].update(range_, stride_, start_addr, dim)
        self.write_aff[idx].update_cycle(cyc_stride, cyc_start_addr, cyc_dim)
    
    def update_read_aff_by_idx(self, idx,
                                range_:list, stride_:list, start_addr:int, dim:int,
                                cyc_stride: list, cyc_start_addr: int, cyc_dim: int):
        self.read_aff[idx].update(range_, stride_, start_addr, dim)
        self.read_aff[idx].update_cycle(cyc_stride, cyc_start_addr, cyc_dim)
    
    def update_write_aff(self, range_:list, stride_:list, start_addr:int, dim:int,
                         cyc_stride: list, cyc_start_addr: int, cyc_dim: int):
        self.write_aff.append(AffineCfg())
        self.write_aff[-1].update(range_, stride_, start_addr, dim)
        self.write_aff[-1].update_cycle(cyc_stride, cyc_start_addr, cyc_dim)
            
    def update_read_aff(self, range_:list, stride_:list, start_addr:int, dim:int,
                         cyc_stride: list, cyc_start_addr: int, cyc_dim: int):
        self.read_aff.append(AffineCfg())
        self.read_aff[-1].update(range_, stride_, start_addr, dim)
        self.read_aff[-1].update_cycle(cyc_stride, cyc_start_addr, cyc_dim)

    def update_port_sel_aff(self, range_:list, stride_:list, start_addr:int, dim:int,
                            cyc_stride: list, cyc_start_addr: int, cyc_dim: int):
        self.port_sel.update(range_, stride_, start_addr, dim)
        self.port_sel.update_cycle(cyc_stride, cyc_start_addr, cyc_dim)
        
    def update_spm_addr_gen_aff(self, range_:list, stride_:list, start_addr:int, dim:int,
                                cyc_stride: list, cyc_start_addr: int, cyc_dim: int):
        self.spm_addr_gen_aff.update(range_, stride_, start_addr, dim)
        self.spm_addr_gen_aff.update_cycle(cyc_stride, cyc_start_addr, cyc_dim)
    
    # def update_port_shifter(self, range_:list, stride_:list, start_addr:int, dim:int):
    #     self.port_shifter.update(range_, stride_, start_addr, dim)
    
    
    def trans_(self):
        
        # print("################################\n\n\n")
        # for aff in self.write_aff:
        #     print(aff.dump())
        
        # for aff in self.read_aff:
        #     print(aff.dump())
        
        self.write_work_port = 0
        
        for i in range(len(self.write_aff)):
            if len(self.write_aff[i].range_) > 0:
                self.write_work_port += 1            
            self.write_aff[i].propress(self.max_dim, self.rd_wr_addr_width, self.cyc_int_bit, self.cyc_decimal_bit, self.mem_height)

        self.read_work_port = 0
        for i in range(len(self.read_aff)):
            if len(self.read_aff[i].range_) > 0:
                self.read_work_port += 1            
            self.read_aff[i].propress(self.max_dim, self.rd_wr_addr_width, self.cyc_int_bit, self.cyc_decimal_bit, self.mem_height)

        self.port_sel.propress(self.max_dim, self.port_sel_addr_width, self.cyc_int_bit, self.cyc_decimal_bit)
        
        self.spm_addr_gen_aff.propress(self.spm_addr_gen_max_dim, self.spm_addr_gen_addr_width, self.spm_cyc_int_bit, self.spm_cyc_decimal_bit, is_spm=True)
        
        # self.port_shifter.propress(self.max_dim, int(max(math.log2(self.decomposer),1)))
        
        self.wr_range = []
        self.wr_stride = []
        self.wr_start_addr = []
        self.wr_dim = []
        
        self.wr_cycle_stride = []
        self.wr_cycle_start_addr = []
        self.wr_cycle_dim = []
        
        self.rd_range = []
        self.rd_stride = []
        self.rd_start_addr = []
        self.rd_dim = []
        
        self.rd_cycle_stride = []
        self.rd_cycle_start_addr = []
        self.rd_cycle_dim = []
        
        # self.shifter_stride = []
        # self.shifter_start_addr = []
        # self.shifter_dim = []
                
        for aff in self.write_aff:
            self.wr_range += aff.range_
            self.wr_stride += aff.stride_
            self.wr_start_addr += [aff.start_addr]
            self.wr_dim += [aff.dim]
            self.wr_cycle_stride += aff.cycle_stride
            self.wr_cycle_start_addr += [aff.cycle_start_addr]
            self.wr_cycle_dim += [aff.cycle_dim]
            
        for aff in self.read_aff:
            self.rd_range += aff.range_
            self.rd_stride += aff.stride_
            self.rd_start_addr += [aff.start_addr]
            self.rd_dim += [aff.dim]
            self.rd_cycle_stride += aff.cycle_stride
            self.rd_cycle_start_addr += [aff.cycle_start_addr]
            self.rd_cycle_dim += [aff.cycle_dim]
        
        # for aff in self.port_shifter:
        #     self.shifter_stride += aff.stride_
        #     self.shifter_start_addr += [aff.start_addr]
        #     self.shifter_dim += [aff.dim]
            
    def gen_cfg_bit(self):
        in_cfg_type = 0
        out_cfg_type = 0
        port_sel_cfg_type = 0
        num_ports = self.num_ports
        if self.is_input:
            in_cfg_type = 1
            out_cfg_type = 2
            port_sel_cfg_type = 3
            shifter_type = 4
        else:
            in_cfg_type = 5
            out_cfg_type = 6
            port_sel_cfg_type = 7
            shifter_type = 8
        
        
        
        self.trans_()
        LOG.log("subtitle", "Generated Affine Access Module Configure Data")
        info_ = (
            f'{"Module id: ":>20}{self.id_}\n'
            f'{"wr_dim: ":>20}{self.wr_dim}\n'
            f'{"wr_start_addr: ":>20}{self.wr_start_addr}\n'
            f'{"wr_stride: ":>20}{self.wr_stride}\n'
            f'{"wr_range: ":>20}{self.wr_range}\n'
            f'{"wr_cycle_stride: ":>20}{self.wr_cycle_stride}\n'
            f'{"wr_cycle_start_addr: ":>20}{self.wr_cycle_start_addr}\n'
            f'{"rd_dim: ":>20}{self.rd_dim}\n'
            f'{"rd_start_addr: ":>20}{self.rd_start_addr}\n'
            f'{"rd_stride: ":>20}{self.rd_stride}\n'
            f'{"rd_range: ":>20}{self.rd_range}\n'
            f'{"rd_cycle_stride: ":>20}{self.rd_cycle_stride}\n'
            f'{"rd_cycle_start_addr: ":>20}{self.rd_cycle_start_addr}\n'
            f'{"port sel: ":>20}\n{self.port_sel.dump()}\n'
            f'{"spm: ":>20}\n{self.spm_addr_gen_aff.dump()}\n'
        )
        LOG.log("info", info_)
        
        cfg = {}
        
        cfg_wr = get_cfg_message_bit(self.id_, self.id_width, in_cfg_type, self.config_type_width, self.mask_bits, num_ports, self.config_width, 
                                  self.max_dim, self.rd_wr_addr_width, 
                                  self.wr_stride, self.wr_range, self.wr_start_addr, self.wr_dim, 
                                  self.wr_cycle_stride, self.wr_cycle_start_addr, self.cyc_int_bit, self.cyc_decimal_bit,
                                  mode = 1 if self.write_work_port==1 else 0,
                                  mask_decomposer=0, 
                                  mask_decomposer_width=0)
        # print("---------------------------")
        # print(list2str(cfg))
        # print("\n")
        
        cfg_rd = get_cfg_message_bit(self.id_, self.id_width, out_cfg_type, self.config_type_width, self.mask_bits, num_ports, self.config_width, 
                                  self.max_dim, self.rd_wr_addr_width, 
                                  self.rd_stride, self.rd_range, self.rd_start_addr, self.rd_dim, 
                                  self.rd_cycle_stride, self.rd_cycle_start_addr, self.cyc_int_bit, self.cyc_decimal_bit,
                                  mode = 1 if self.read_work_port==1 else 0,
                                  mask_decomposer=0, 
                                  mask_decomposer_width=0)
        # print("\n\n")
        # for var in cfg["rd"]:
        #     binary_value = hex(int(var, 2))[2:]
        #     print("\t", binary_value)
        
        cfg_sel = get_cfg_message_bit(self.id_, self.id_width, port_sel_cfg_type, self.config_type_width, self.mask_bits, 1, self.config_width, 
                                  self.max_dim, self.port_sel_addr_width, 
                                  self.port_sel.stride_, self.port_sel.range_, [self.port_sel.start_addr], [self.port_sel.dim], 
                                  self.port_sel.cycle_stride, [self.port_sel.cycle_start_addr], self.cyc_int_bit, self.cyc_decimal_bit,
                                  mode = 1 if (self.is_preload & (not self.is_input)) else 0,
                                  mask_decomposer=0, 
                                  mask_decomposer_width=0)
        
        mode = 1
        if not self.is_input:
            mode = 0

        shifter_bits = self.vector_data_decomposer
        if self.is_input:
            shifter_bits = int(math.log2(self.vector_data_decomposer))
            
        cfg_spm = get_spm_cfg_message_bit(id = self.spm_addr_gen_id, 
                                          id_width = self.id_width, 
                                          mask_bits = self.spm_addr_gen_mask_bits, 
                                          config_width = self.spm_addr_gen_config_width,
                                          max_dim = self.spm_addr_gen_max_dim, 
                                          addr_width = self.spm_addr_gen_addr_width, 
                                          addr_strides = self.spm_addr_gen_aff.stride_, 
                                          addr_range = self.spm_addr_gen_aff.range_, 
                                          addr_start_addr = self.spm_addr_gen_aff.start_addr, 
                                          addr_dim = [self.spm_addr_gen_aff.dim], 
                                          cyc_strides = self.spm_addr_gen_aff.cycle_stride, 
                                          cyc_start_addr = [self.spm_addr_gen_aff.cycle_start_addr], 
                                          cyc_int_bit = self.spm_cyc_int_bit,
                                          cyc_decimal_bit = self.spm_cyc_decimal_bit, 
                                          mode = mode, 
                                          broadcast = self.replica,
                                          phy_decomposer = self.decomposer,
                                          shift_bits = shifter_bits, 
                                          vector_data_decomposer = self.vector_data_decomposer, 
                                          cacheline_size = self.cacheline_size,
                                          vector_size = self.vector_size)

        if self.is_input:
            cfg["l2r_wr"] = cfg_wr
            cfg["l2r_rd"] = cfg_rd
            cfg["l2r_sel"] = cfg_sel
            cfg["l2r_spm"] = cfg_spm
            # cfg["l2r_shifter"] = cfg_shifter
        else:
            cfg["r2l_wr"] = cfg_wr
            cfg["r2l_rd"] = cfg_rd
            cfg["r2l_sel"] = cfg_sel
            cfg["r2l_spm"] = cfg_spm
            # cfg["r2l_shifter"] = cfg_shifter
        
        return {self.phy_port_name:cfg}

    def dump(self): 
        info_ = (
            f'{"Ub: ":>20}{self.id_}\n'
            f'{"port_sel affine infomation: ":>20}\n{self.port_sel.dump()}\n'
            f'{"write port affine infomation: ":>20}\n'
            + '\n'.join([
                f'{"port id: ":>20}{port_idx}\n{self.write_aff[port_idx].dump()}'
                for port_idx in range(len(self.write_aff))
            ]) + '\n'
            f'{"read port affine infomation: ":>20}\n'
            + '\n'.join([
                f'{"port id: ":>20}{port_idx}\n{self.read_aff[port_idx].dump()}'
                for port_idx in range(len(self.read_aff))
            ]) + '\n'
            f'{"spm_addr_gen affine infomation: ":>20}\n{self.spm_addr_gen_aff.dump()}'
        )