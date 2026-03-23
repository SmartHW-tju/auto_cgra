import math
from typing import List

import tvm
import tvm._ffi
from tvm.runtime import Object
from . import _ffi_api
from tvm import tir, te
import numpy as np
from rsat.generateDFG.data_flow_graph import Substitute
from rsat.generateDFG.UBAffineCfg import UBAffineCfg
from rsat.generateDFG.buf_attr import BufferAttr
from rsat.generateDFG.op_visitor import DetectStrides
from rsat.mapping.arch import Arch
from rsat.mapping.utils import int2bin, log2ceil, list2str
from rsat.utils import dtype_to_bits
import rsat.utils as ut
from rsat.logger import LOG

def get_time_stride(buff_time_map, buff_port_var_vmap, buff_range):
    analyzer = tvm.arith.Analyzer()
    t = te.var("t", "int32")
    res = []
    for port_var_vmap in buff_port_var_vmap:
        tmp = []
        for map in buff_time_map:
            for var, var_range in buff_range.items():
                # print("var:{}, var_range:{}".format(var, var_range))
                analyzer.update(var, tvm.arith.ConstIntBound(var_range.min.value, var_range.extent.value))   
            # print("time_map: {}".format(Substitute(map, port_var_vmap))) 
            bd = analyzer.const_int_bound(Substitute(map, port_var_vmap))
            # print("min_value:{}, max_value:{}".format(bd.min_value, bd.max_value))
            tmp.append(bd)
        res.append(tmp)
    return res

def listElemAddOne(l):
    return [x + 1 for x in l]

class AffineBuild:
    def __init__(self, arch, LoopInfo, BlockInfo, decomposer, granularity) -> None:

        self.arch_ = arch
        self.inports_ = {}
        self.outports_ = {}
        self.granularity = granularity
        self.decomposer = decomposer
        self.compute_data_width = granularity*decomposer
        
        self.cyc_int_bit = 0
        self.cyc_decimal_bit = 0
        
        for name, attr in self.arch_.inports().items():
            self.inports_[name] = UBAffineCfg( num_port = attr._num_port, id = attr._id, id_width = attr._num_id_bit, 
                                              max_dim = attr._max_dim, mask_bits = attr._mask_bits, mem_height = attr._mem_height, config_type_width = attr._config_type_width,
                                              rd_wr_addr_width = attr._rd_wr_addr_width, port_sel_addr_width = attr._port_sel_addr_width,
                                              config_width = attr._config_width, 
                                              cyc_int_bit = attr._cyc_int_bit, 
                                              cyc_decimal_bit = attr._cyc_decimal_bit,
                                              spm_addr_gen_id = attr._rd_addr_id, spm_addr_gen_max_dim = attr._rd_addr_max_dim,
                                              spm_addr_gen_mask_bits = attr._rd_addr_mask_bits, spm_addr_gen_addr_width = attr._rd_addr_addr_width, 
                                              spm_addr_gen_config_width = attr._rd_addr_config_width, 
                                              spm_cyc_int_bit = attr._rd_cyc_int_bit, 
                                              spm_cyc_decimal_bit = attr._rd_cyc_decimal_bit,
                                              is_input = True, phy_output = False, decomposer = decomposer, granularity = granularity, num_ports=attr._num_port,
                                              fetch_addr_width=attr._fetch_addr_width, 
                                              height_addr_width=attr._height_addr_width)
            self.cyc_int_bit = attr._cyc_int_bit
            self.cyc_decimal_bit = attr._cyc_decimal_bit
            
        for name, attr in self.arch_.outports().items():
            self.inports_[name] = UBAffineCfg( num_port = attr._num_port, id = attr._id, id_width = attr._num_id_bit, 
                                              max_dim = attr._max_dim, mask_bits = attr._mask_bits, mem_height = attr._mem_height, config_type_width = attr._config_type_width,
                                              rd_wr_addr_width = attr._rd_wr_addr_width, port_sel_addr_width = attr._port_sel_addr_width,
                                              config_width = attr._config_width, 
                                              cyc_int_bit = attr._cyc_int_bit, 
                                              cyc_decimal_bit = attr._cyc_decimal_bit,
                                              spm_addr_gen_id = attr._rd_addr_id, spm_addr_gen_max_dim = attr._rd_addr_max_dim,
                                              spm_addr_gen_mask_bits = attr._rd_addr_mask_bits, spm_addr_gen_addr_width = attr._rd_addr_addr_width, 
                                              spm_addr_gen_config_width = attr._rd_addr_config_width, 
                                              spm_cyc_int_bit = attr._rd_cyc_int_bit, 
                                              spm_cyc_decimal_bit = attr._rd_cyc_decimal_bit,
                                              is_input = True, phy_output = True, decomposer = decomposer, granularity = granularity, num_ports=attr._num_port,
                                              fetch_addr_width=attr._fetch_addr_width, 
                                              height_addr_width=attr._height_addr_width)
            
        for name, attr in self.arch_.outports().items():
            self.outports_[name] = UBAffineCfg( num_port = attr._num_port, id = attr._id, id_width = attr._num_id_bit, 
                                              max_dim = attr._max_dim, mask_bits = attr._mask_bits, mem_height = attr._mem_height, config_type_width = attr._config_type_width,
                                              rd_wr_addr_width = attr._rd_wr_addr_width, port_sel_addr_width = attr._port_sel_addr_width,
                                              config_width = attr._config_width, 
                                              cyc_int_bit = attr._cyc_int_bit, 
                                              cyc_decimal_bit = attr._cyc_decimal_bit,
                                              spm_addr_gen_id = attr._wr_addr_id, spm_addr_gen_max_dim = attr._wr_addr_max_dim,
                                              spm_addr_gen_mask_bits = attr._wr_addr_mask_bits, spm_addr_gen_addr_width = attr._wr_addr_addr_width, 
                                              spm_addr_gen_config_width = attr._wr_addr_config_width, 
                                              spm_cyc_int_bit = attr._wr_cyc_int_bit, 
                                              spm_cyc_decimal_bit = attr._wr_cyc_decimal_bit,
                                              is_input = False,  phy_output = True, decomposer = decomposer, granularity = granularity, num_ports=attr._num_port,
                                              fetch_addr_width=attr._fetch_addr_width, 
                                              height_addr_width=attr._height_addr_width)
            
            self.cyc_int_bit = attr._cyc_int_bit
            self.cyc_decimal_bit = attr._cyc_decimal_bit
            
        self.space_loops = LoopInfo["space_loops"]
        self.time_loops = LoopInfo["time_loops"]
        self.block_info = BlockInfo
        self.affine_comput = {}
        self.affine_preload = {}
        self.affine_build = {}
        
        self.writes_port = {}
        self.reads_port = {}
        self.reads_port_none_pop = {}

        self.pre_load_port = {}
        self.pre_load_buf = []
        
        self.space_range = {}
        for i in range(len(self.space_loops)):
            loop = self.space_loops[i]
            self.space_range[loop.loop_var] = loop.loop_range
        
        self.genPortInfo()
        
        self.port_access_ptr = {}
        self.port_access_ptr["preload"] = {}
        self.port_access_ptr["compute"] = {}
        
        self.port_cache_size = {}
        self.port_cache_size["preload"] = {}
        self.port_cache_size["compute"] = {}
        
    def get_port_access_ptr(self):
        return self.port_access_ptr
    
    def get_port_cache_size(self):
        return self.port_cache_size
    
    def flattenLoop(self, var):
        for i in range(len(self.space_loops)):
            loop = self.space_loops[i]
            if var == loop.loop_var:
                return [tir.const(i, "int32") for i in range(loop.loop_range.min.value, loop.loop_range.extent.value)]
        return [var]
    
    def isSpaceLoop(self, var):
        for i in range(len(self.space_loops)):
            loop = self.space_loops[i]
            if var == loop.loop_var:
                return True
        return False
    
    def genPortInfo(self):
        
        def add_element_to_nested_lists(nested_list, new_element):
            if isinstance(nested_list, list):
                if all(isinstance(item, list) for item in nested_list):
                    return [add_element_to_nested_lists(item, new_element) for item in nested_list]
                else:
                    return nested_list + [new_element]
            else:
                return nested_list
        
        
        for rd, indices in self.block_info.reads_indices.items():
            
            tmp_flatten = [self.flattenLoop(i) for i in indices]
            
            # print("\tBuffer:{}, indices:{}, flatten:{}".format(rd, indices,tmp_flatten))
            flatten = [[]]
            for sublist in tmp_flatten:
                flatten = [x + [y] for x in flatten for y in sublist]
            self.reads_port[rd] = flatten
            
            tmp_space = [self.isSpaceLoop(i) for i in indices]
            if sum(1 for item in tmp_space if item) >=2 :
                self.pre_load_buf.append(rd)
                time_lp = [i for i in indices if not self.isSpaceLoop(i)]
                
                space_load = []
                is_time_lp = False
                for i in range(len(tmp_flatten)):
                    tmp = space_load.copy()
                    for tmp_t_lp in tmp_flatten[i]:
                        for t_lp in time_lp:
                            if t_lp == tmp_t_lp:
                                space_load = add_element_to_nested_lists(space_load, t_lp)
                                is_time_lp = True
                                continue
                    if not is_time_lp:
                        is_time_lp = False
                        if len(tmp) == 0:
                            for j in range(len(tmp_flatten[i])):
                                space_load.append([tmp_flatten[i][j]])
                        else:
                            space_load.clear()
                            for k in tmp:
                                tmp2 = []
                                for j in range(len(tmp_flatten[i])):
                                    tmp2.append(k+[tmp_flatten[i][j]])
                                space_load.append(tmp2)
                    
                self.pre_load_port[rd] = space_load
                
        for wr, indices in self.block_info.writes_indices.items():
            tmp_flatten = [self.flattenLoop(i) for i in indices]
            flatten = [[]]
            for sublist in tmp_flatten:
                flatten = [x + [y] for x in flatten for y in sublist]
            self.writes_port[wr] = flatten
        
        self.reads_port_none_pop = self.reads_port.copy()
        # delete preload buffer from reads_port
        for rd in self.pre_load_port:
            self.reads_port.pop(rd)
    
    def getWritePort(self):
        return self.writes_port
    
    def getReadPort(self):
        return self.reads_port
    
    def getPreLoad(self):
        return self.pre_load_port    
    
    def getSpaceRange(self):
        return self.space_range
    
    def getPreLoadBuf(self):
        return list(self.pre_load_buf.keys())
    
    def isPreLoadBuf(self, buff_name):
        for buf in self.pre_load_buf:
            if buf.name == buff_name:
                return True
        return False
    
    def getBufferRange(self, indices):
        buf_range = {}
        for var in indices:
            for i in range(len(self.space_loops)):
                loop = self.space_loops[i]
                if var == loop.loop_var:
                    buf_range[var] = loop.loop_range

            for i in range(len(self.time_loops)):
                loop = self.time_loops[i]
                if var == loop.loop_var:
                    buf_range[var] = loop.loop_range
        return buf_range
    
    def getBufferTimeAccessFunc(self, buf_loop_var, time_mat):
        stt_var = [sl.loop_var for sl in self.space_loops] + [tl.loop_var for tl in self.time_loops]
        time_map = []
        time_mat_np = np.array(time_mat) 

        for idx in range(time_mat_np.shape[0]):
            tmp = 0
            for idy in range(time_mat_np.shape[1]):
                tmp = tmp + stt_var[idy] * int(time_mat_np[idx, idy])
            time_map.append(tmp)
                
        buffer_vmap = {}
        
        for s_var_idx in range(len(stt_var)):
            s_var = stt_var[s_var_idx]
            if s_var in buf_loop_var:
                buffer_vmap[s_var] = s_var
            else:
                buffer_vmap[s_var] = tvm.tir.const(0, "int32")
        
        buff_time_map = []
        for mp in time_map:
            buff_time_map.append(Substitute(mp, buffer_vmap))
        
        return buff_time_map
    
    def check_data_Decomposer(self, dtype, vector_size):
        dtype_bits = dtype_to_bits(dtype)
        if dtype_bits*vector_size > self.compute_data_width:
            return False
        else:
            return True
    
    def get_folding_ratio(self, read_buffer, port_constrints, adg_port_bank):
        folding_ration = {}
        for access_ptr, mat in read_buffer.items():
            access_ptr_name = access_ptr.args[1]
            buff_name = access_ptr_name.name.split("_")[0]
            if not self.isPreLoadBuf(buff_name):
                for rd, _ in self.block_info.reads_indices.items():
                    if (rd.name == buff_name) and (not self.isPreLoadBuf(buff_name)):
                        port_name = port_constrints["compute"]["INPUT_"+buff_name]
                        adg_mem_bank = adg_port_bank[port_name]
                        buf_loop = self.block_info.reads_indices[rd]
                        for var in buf_loop:
                            if self.isSpaceLoop(var):
                                folding_ration[var] = int(self.space_range[var].extent.value // adg_mem_bank)
        return folding_ration
    
    def get_port_logic_start_time(self, time_mat, port_constrints):
        start_time = {}
        for buf, port in self.reads_port.items():
            buff_name = buf.name
            port_name = port_constrints["compute"]["INPUT_"+buff_name]
            adg_port = self.arch_.top().get_port_name(port_name)
            
            buff_port_var_vmap = []
            for rd, _ in self.block_info.reads_indices.items():
                if rd.name == buff_name:
                    buf_loop = self.block_info.reads_indices[rd]                            
                    for port in self.reads_port[rd]:
                        tmp = {}
                        for port_var_idx in range(len(port)):
                            port_var = buf_loop[port_var_idx]
                            tmp[port_var] = port[port_var_idx]
                        buff_port_var_vmap.append(tmp)
                    break
                
                            
            buff_time_map = self.getBufferTimeAccessFunc(buf_loop, time_mat)
            read_aff_range = get_time_stride(buff_time_map, buff_port_var_vmap, self.getBufferRange(buf_loop))
            
            for idx in range(len(read_aff_range)):# for each port
                port = read_aff_range[idx]
                for cb in port:
                    name = "INPUT_"+buff_name+"."+str(idx)
                    start_time[name] = cb.min_value
                    
        return start_time
    
    def genAffCfg(self, write_buffer, read_buffer, loop, vector_loop, time_mat, port_constrints, 
                  last_time_end, match_buffer, match_buffer_elem_offset, space_time_matrix, ub_rd_latency=2, output_preload=False, compute_buf_order=[], adg_port_bank={},mem_bank_order={}, input_time = {}, output_time = {}):
        
        """_summary_

        Args:
            write_buffer (dict(tir.expr.call, tirexpr.StringImm)):
            read_buffer (dict(tir.expr.call, tirexpr.StringImm)): 
            loop (list(tir.for)): _description_
            cacheline_size (int): _description_
            time_mat (mat): _description_
        """
        pre_load_aff = {}
        compute_load_aff = {}
        compute_store_aff = {}
        
        write_buff_attrs = {}
        read_buff_attrs = {}
        
        folding_ratio = self.get_folding_ratio(read_buffer, port_constrints, adg_port_bank)
        
        all_folding_ratio = 1
        for num in list(folding_ratio.values()):
            all_folding_ratio *= num
        
        tmp_loop = [lp.loop_var for lp in (loop + vector_loop)]
        match_buffer_shape = None
        for lp_buf in match_buffer:
            if all(lp in tmp_loop for lp in lp_buf[0]):
                match_buffer_shape = lp_buf[1]
                break
            
        buffer_elem_offset_var_stride = {}
        for kind, buf_offset in match_buffer_elem_offset.items():
            buffer_elem_offset_var_stride[kind] = {}
            for buf_name, offset in buf_offset.items():
                var_stride = DetectStrides(offset).get_var_stride()
                buffer_elem_offset_var_stride[kind][buf_name] = var_stride
                
        replace_loop_ = {}
        outer_loop = {}
        loop_extents = []
        # vector_lps = {} 
        for lp in loop:
            outer_loop[lp.loop_var] = lp.extent.value
            replace_loop_[lp.loop_var] = tir.const(0, "int32")
        for vlp in vector_loop:
            # vector_lps[vlp.loop_var] = vlp.extent.value
            replace_loop_[vlp.loop_var] = tir.const(0, "int32")
        
        input_max_preload_data_num_per_iter = 0
        for buf, port_time in input_time.items():
            input_max_preload_data_num_per_iter = max(input_max_preload_data_num_per_iter, len(port_time))
        input_compute_start_cycle_min = input_max_preload_data_num_per_iter * ub_rd_latency
        
        output_max_store_data_num_per_iter = 0
        for buf, port_time in output_time.items():
            output_max_store_data_num_per_iter = max(output_max_store_data_num_per_iter, len(port_time))
        output_compute_start_cycle_min = output_max_store_data_num_per_iter * ub_rd_latency
        # compute_start_cycle_min = max(input_max_preload_data_num_per_iter, output_max_store_data_num_per_iter) * ub_rd_latency
        
        tmp_read_buf = []
        for access_ptr, mat in read_buffer.items():
            access_ptr_name = access_ptr.args[1]
            buff_name = access_ptr_name.name.split("_")[0]
            tmp_read_buf.append(buff_name)
        
        for access_ptr, mat in write_buffer.items():
            
            access_ptr_name = access_ptr.args[1]
            buff_name = access_ptr_name.name.split("_")[0]
            instrin_index = access_ptr.args[2]
            dtype = access_ptr.args[0].dtype
            acc_mat = ut.str2list(mat.value)
            buffer_shape = match_buffer_shape[access_ptr_name.name]
            port_name = port_constrints["compute"]["OUTPUT_"+buff_name]
            adg_port = self.arch_.top().get_port_name(port_name)
            ub_mem_height = self.inports_[adg_port].mem_height
            one_iter_time = last_time_end["compute"] # * all_folding_ratio
            
            bank_order = mem_bank_order["compute"][adg_port]
            
            buff_port_var_vmap = []
            
            space_var = None
            not_flatten_loop = {}
            space_loop = []
            for wr, _ in self.block_info.writes_indices.items():
                if wr.name == buff_name:
                    buf_loop = self.block_info.writes_indices[wr]
                    tmp_buf_loop = [i for i in buf_loop]
                    is_first_space_loop = False
                    for var in buf_loop:
                        if self.isSpaceLoop(var):
                            space_loop.append(var)
                            if not is_first_space_loop:
                                is_first_space_loop = True
                                space_var = var
                                tmp_buf_loop.remove(var)
                                continue
                            not_flatten_loop[var] = self.getBufferRange([var])
                            # space_var = var
                            # tmp_buf_loop.remove(var)
                            # break
                    for port in self.flattenLoop(space_var):
                        tmp = {}
                        tmp[space_var] = port
                        for port_var in tmp_buf_loop:
                            tmp[port_var] = port_var
                        buff_port_var_vmap.append(tmp)
        
            buff_time_map = self.getBufferTimeAccessFunc(buf_loop, time_mat)
            write_aff_range = get_time_stride(buff_time_map, buff_port_var_vmap, self.getBufferRange(buf_loop))   
            buffer_range = self.getBufferRange(buf_loop)  
            
            buf_output_time = output_time["OUTPUT_"+buff_name]
            
            tmp_buf = BufferAttr(access_ptr = access_ptr, 
                                 buffer_shape = match_buffer_shape[access_ptr_name.name], 
                                 buffer_elem_offset_var_stride = buffer_elem_offset_var_stride["wr"][access_ptr_name.name],
                                 buffer_range = buffer_range,
                                 port_range = write_aff_range,
                                 is_preload = self.isPreLoadBuf(buff_name), 
                                 outer_loop = outer_loop,
                                 vector_loop = vector_loop, 
                                 replace_loop_var = replace_loop_, 
                                 port_name = port_name, 
                                 adg_port = adg_port, 
                                 adg_mem_bank = adg_port_bank[port_name],
                                 mem_height = ub_mem_height,
                                 one_iter_time = one_iter_time,
                                 compute_start_cycle_min = output_compute_start_cycle_min,
                                 cyc_int_bit = self.cyc_int_bit, 
                                 cyc_decimal_bit = self.cyc_decimal_bit,
                                 compute_data_width = self.compute_data_width, 
                                 granularity = self.granularity,
                                 space_loop = space_loop,
                                 stt_mat = space_time_matrix, 
                                 stt_space_loop = self.space_loops,
                                 stt_time_loop = self.time_loops,
                                 access_mat = acc_mat,
                                 iswrite = True,
                                 not_flatten_loop = not_flatten_loop,
                                 ub_rd_latency = ub_rd_latency,
                                 folding_ratio = folding_ratio,
                                 bank_order = bank_order,
                                 buf_time = buf_output_time)
                        
            if buff_name in tmp_read_buf:
                tmp_buf.set_in_out(True)

            self.port_access_ptr["compute"][port_name] = Substitute(tmp_buf.instrin_index, replace_loop_)
            self.port_cache_size["preload"][adg_port] = (tmp_buf.cacheline_size, tmp_buf.vector_data_decomposer)

            write_buff_attrs[buff_name] = tmp_buf
        
        
        compute_iter_load_store_data_num = 0
        compute_iter_load_store_data_num_cycle = 0
        for buf, port_time in output_time.items():
            buf_name = buf.split("_")[1]
            stride = write_buff_attrs[buf_name].get_space_rd_spm_stride_cyc()
            compute_iter_load_store_data_num = max(len(port_time), compute_iter_load_store_data_num)
            compute_iter_load_store_data_num_cycle = max(len(port_time) * stride, compute_iter_load_store_data_num_cycle)

        compute_one_iter_time = last_time_end["compute"] + ub_rd_latency * all_folding_ratio 
        if compute_one_iter_time < compute_iter_load_store_data_num_cycle:
            compute_one_iter_time = compute_iter_load_store_data_num_cycle
        
        for buf_name in list(write_buff_attrs.keys()):
            write_buff_attrs[buff_name].one_iter_time = compute_one_iter_time
        
        for access_ptr, mat in read_buffer.items():
            
            access_ptr_name = access_ptr.args[1]
            buff_name = access_ptr_name.name.split("_")[0]
            instrin_index = access_ptr.args[2]
            dtype = access_ptr.args[0].dtype
            buffer_shape = match_buffer_shape[access_ptr_name.name]
            acc_mat = ut.str2list(mat.value)
            if self.isPreLoadBuf(buff_name):
                port_name = port_constrints["preload"]["INPUT_"+buff_name]
            else:
                port_name = port_constrints["compute"]["INPUT_"+buff_name]
            adg_port = self.arch_.top().get_port_name(port_name)            
            ub_mem_height = self.inports_[adg_port].mem_height
            if self.isPreLoadBuf(buff_name):
                bank_order = mem_bank_order["preLoad"][adg_port]
                buf_input_time = {}
            else:
                bank_order = mem_bank_order["compute"][adg_port]
                buf_input_time = input_time["INPUT_"+buff_name]
            
            for rd, _ in self.block_info.reads_indices.items():
                if rd.name == buff_name:
                    buf_loop = self.block_info.reads_indices[rd]
                    break
            buffer_range = self.getBufferRange(buf_loop)  
            
            LOG.log("info", buffer_range)
            
            buff_port_var_vmap = []
            space_loop = []
            for rd, _ in self.block_info.reads_indices.items():
                if (rd.name == buff_name) and (not self.isPreLoadBuf(buff_name)):
                    buf_loop = self.block_info.reads_indices[rd]
                    for var in buf_loop:
                        if self.isSpaceLoop(var):
                            space_loop.append(var)                
                    for port in self.reads_port[rd]:
                        tmp = {}
                        for port_var_idx in range(len(port)):
                            port_var = buf_loop[port_var_idx]
                            tmp[port_var] = port[port_var_idx]
                        buff_port_var_vmap.append(tmp)
            
            buf_order = 0
            if not self.isPreLoadBuf(buff_name):                    
                buff_time_map = self.getBufferTimeAccessFunc(buf_loop, time_mat)
                read_aff_range = get_time_stride(buff_time_map, buff_port_var_vmap, self.getBufferRange(buf_loop))  
                one_iter_time = compute_one_iter_time # last_time_end["compute"]
                buf_order = compute_buf_order.index(buff_name)
            else:
                read_aff_range = self.flattenLoop(buf_loop[0])
                one_iter_time = last_time_end["preLoad"] * all_folding_ratio
            
            tmp_buf = BufferAttr(access_ptr = access_ptr, 
                                 buffer_shape = match_buffer_shape[access_ptr_name.name], 
                                 buffer_elem_offset_var_stride = buffer_elem_offset_var_stride["rd"][access_ptr_name.name],
                                 buffer_range = buffer_range,
                                 port_range = read_aff_range,
                                 is_preload = self.isPreLoadBuf(buff_name), 
                                 outer_loop = outer_loop,
                                 vector_loop = vector_loop, 
                                 replace_loop_var = replace_loop_, 
                                 port_name = port_name, 
                                 adg_port = adg_port, 
                                 adg_mem_bank = adg_port_bank[port_name],
                                 mem_height = ub_mem_height,
                                 one_iter_time = one_iter_time,
                                 compute_start_cycle_min = input_compute_start_cycle_min,
                                 cyc_int_bit = self.cyc_int_bit, 
                                 cyc_decimal_bit = self.cyc_decimal_bit,
                                 compute_data_width = self.compute_data_width, 
                                 granularity = self.granularity,
                                 space_loop = space_loop,
                                 stt_mat = space_time_matrix, 
                                 stt_space_loop = self.space_loops,
                                 stt_time_loop = self.time_loops,
                                 access_mat = acc_mat,
                                 ub_rd_latency = ub_rd_latency,
                                 compute_order = buf_order,
                                 folding_ratio = folding_ratio,
                                 bank_order = bank_order,
                                 buf_time = buf_input_time)
            
            if buff_name in list(write_buff_attrs.keys()):
                tmp_buf.set_in_out(True)
                    
            if self.isPreLoadBuf(buff_name):
                self.port_access_ptr["preload"][port_name] = Substitute(tmp_buf.instrin_index, replace_loop_)
                self.port_cache_size["preload"][adg_port] = (tmp_buf.cacheline_size, tmp_buf.vector_data_decomposer)
            else:
                self.port_access_ptr["compute"][port_name] = Substitute(tmp_buf.instrin_index, replace_loop_)
                self.port_cache_size["compute"][adg_port] = (tmp_buf.cacheline_size, tmp_buf.vector_data_decomposer)
            read_buff_attrs[buff_name] = tmp_buf
        
        
        in_out_overstep_var_size = {}
        in_out_mem_overstep_var_size = {}
        preload_outer_loop = []
        for _, attrs in read_buff_attrs.items():
            tmp, tmp_mem = attrs.get_in_out_mem_sum()
            in_out_overstep_var_size.update(tmp)        
            in_out_mem_overstep_var_size.update(tmp_mem)
            if attrs.is_preload:
                preload_outer_loop = preload_outer_loop + attrs.preload_outer_loop
        for _, attrs in write_buff_attrs.items():
            tmp, tmp_mem = attrs.get_in_out_mem_sum()
            in_out_overstep_var_size.update(tmp)        
            in_out_mem_overstep_var_size.update(tmp_mem)        
        
        for _, attrs in read_buff_attrs.items():
            adg_port = attrs.adg_port
            ub = self.inports_[adg_port].__deepcopy__()  
                      
            attrs.get_spm_acc_attr(preload_outer_loop)
            attrs.get_port_acc_attr(preload_outer_loop, ub.fetch_addr_width, ub.height_addr_width)
            attrs.get_port_cycle(preload_outer_loop)
            
            LOG.log("subtitle", "Affine Access Module Configure")
            LOG.log("INFO", attrs.dump())
            

            # ub.phy_port_name = attrs.port_name
            # ub.vector_data_decomposer = attrs.vector_data_decomposer
            # ub.cacheline_size = attrs.cacheline_size
            # ub.replica = attrs.broadcast
            # ub.vector_size = attrs.vector_size
            
            for aff_idx in range(len(attrs.spm_addr_gen_range)):
                tmp_ub = ub.__deepcopy__()
                tmp_ub.phy_port_name = attrs.port_name
                tmp_ub.vector_data_decomposer = attrs.vector_data_decomposer
                tmp_ub.cacheline_size = attrs.cacheline_size
                tmp_ub.replica = attrs.broadcast
                tmp_ub.vector_size = attrs.vector_size
                for idx in range(attrs.adg_mem_bank):
                    tmp_ub.update_read_aff(attrs.rd_range[aff_idx][idx], 
                                           attrs.rd_stride[aff_idx][idx], 
                                           attrs.rd_start_addr[aff_idx][idx], 
                                           len(attrs.rd_range[aff_idx][idx]), 
                                           attrs.rd_cyc_stride[aff_idx][idx], 
                                           attrs.rd_cyc_start_addr[aff_idx][idx], 
                                           len(attrs.rd_range[aff_idx][idx]))
                    
                    tmp_ub.update_write_aff(attrs.wr_range[aff_idx][idx], 
                                            attrs.wr_stride[aff_idx][idx], 
                                            attrs.wr_start_addr[aff_idx][idx], 
                                            len(attrs.wr_range[aff_idx][idx]),
                                            attrs.wr_cyc_stride[aff_idx][idx], 
                                            attrs.wr_cyc_start_addr[aff_idx][idx], 
                                            len(attrs.wr_range[aff_idx][idx]))
                        
                tmp_ub.update_port_sel_aff(attrs.port_sel_rang[aff_idx], 
                                               attrs.port_sel_stride[aff_idx], 
                                               attrs.port_sel_start_addr[aff_idx], 
                                               len(attrs.port_sel_rang[aff_idx]),
                                               attrs.wr_cyc_stride[aff_idx][0], 
                                               attrs.wr_cyc_start_addr[aff_idx][0], 
                                               len(attrs.wr_range[aff_idx][0]))
                    
                tmp_ub.update_spm_addr_gen_aff(attrs.spm_addr_gen_range[aff_idx], 
                                                   attrs.spm_addr_gen_stride[aff_idx], 
                                                   attrs.spm_addr_gen_start_addr[aff_idx], 
                                                   len(attrs.spm_addr_gen_range[aff_idx]),
                                                   attrs.wr_cyc_stride[aff_idx][0], 
                                                   attrs.wr_cyc_start_addr[aff_idx][0], 
                                                   len(attrs.wr_range[aff_idx][0]))
                if attrs.is_preload:
                    if not aff_idx in pre_load_aff:
                        pre_load_aff[aff_idx] = []
                    pre_load_aff[aff_idx].append(tmp_ub)
                else:
                    if not aff_idx in compute_load_aff:
                        compute_load_aff[aff_idx] = []
                    compute_load_aff[aff_idx].append(tmp_ub)

                
        for _, attrs in write_buff_attrs.items():
            adg_port = attrs.adg_port
            ub = self.outports_[adg_port].__deepcopy__()
            
            attrs.get_spm_acc_attr(preload_outer_loop)
            attrs.get_port_acc_attr(preload_outer_loop, ub.fetch_addr_width, ub.height_addr_width)
            attrs.get_port_cycle(preload_outer_loop)
            
            LOG.log("subtitle", "Affine Access Module Configure")
            LOG.log("INFO", attrs.dump())
            
            for aff_idx in range(len(attrs.spm_addr_gen_range)):
                tmp_ub = ub.__deepcopy__()
                tmp_ub.in_out = attrs.is_preload
                tmp_ub.phy_port_name = attrs.port_name
                tmp_ub.vector_data_decomposer = attrs.vector_data_decomposer
                tmp_ub.cacheline_size = attrs.cacheline_size
                tmp_ub.replica = attrs.broadcast
                tmp_ub.vector_size = attrs.vector_size
                for idx in range(attrs.adg_mem_bank):
                    tmp_ub.update_read_aff(attrs.rd_range[aff_idx][idx], 
                                           attrs.rd_stride[aff_idx][idx], 
                                           attrs.rd_start_addr[aff_idx][idx], 
                                           len(attrs.rd_range[aff_idx][idx]), 
                                           attrs.rd_cyc_stride[aff_idx][idx], 
                                           attrs.rd_cyc_start_addr[aff_idx][idx], 
                                           len(attrs.rd_range[aff_idx][idx]))
                    
                    tmp_ub.update_write_aff(attrs.wr_range[aff_idx][idx], 
                                            attrs.wr_stride[aff_idx][idx], 
                                            attrs.wr_start_addr[aff_idx][idx], 
                                            len(attrs.wr_range[aff_idx][idx]),
                                            attrs.wr_cyc_stride[aff_idx][idx], 
                                            attrs.wr_cyc_start_addr[aff_idx][idx], 
                                            len(attrs.wr_range[aff_idx][idx]))
                    
                # tmp_ub.update_port_shifter(attrs.port_sel_rang[aff_idx], 
                #                                attrs.shifter_stride[aff_idx], 
                #                                attrs.shifter_start_addr[aff_idx], 
                #                                len(attrs.shifter_stride[aff_idx]))
                        
                tmp_ub.update_port_sel_aff(attrs.port_sel_rang[aff_idx], 
                                               attrs.port_sel_stride[aff_idx], 
                                               attrs.port_sel_start_addr[aff_idx], 
                                               len(attrs.port_sel_rang[aff_idx]),
                                               attrs.rd_cyc_spm_stride[aff_idx][0], 
                                               attrs.rd_cyc_spm_start_addr[aff_idx][0], 
                                               len(attrs.rd_range_spm[aff_idx][0]))
                    
                tmp_ub.update_spm_addr_gen_aff(attrs.spm_addr_gen_range[aff_idx], 
                                                   attrs.spm_addr_gen_stride[aff_idx], 
                                                   attrs.spm_addr_gen_start_addr[aff_idx], 
                                                   len(attrs.spm_addr_gen_range[aff_idx]),
                                                   attrs.rd_cyc_spm_stride[aff_idx][0], 
                                                   attrs.rd_cyc_spm_start_addr[aff_idx][0], 
                                                   len(attrs.rd_range_spm[aff_idx][0]))
                if not aff_idx in compute_store_aff:
                    compute_store_aff[aff_idx] = []
                compute_store_aff[aff_idx].append(tmp_ub)
            
        res = {}

        if len(pre_load_aff) > 0:
            res["preload"] = {}
            for idx, ubs in pre_load_aff.items():
                for ub in ubs:
                    res["preload"][idx] = [ub.gen_cfg_bit()]
        res["compute"] = {}
        res["compute"] = {}
        
        assert len(compute_store_aff) == len(compute_load_aff)
        for ub_idx in range(len(compute_store_aff)):
            load_ubs = compute_load_aff[ub_idx]
            comp_ubs = compute_store_aff[ub_idx]
            tmp = []
            for ub in load_ubs:
                ub_cfg_bits = ub.gen_cfg_bit()
                isUpdate = False
                for idx in range(len(tmp)):
                    port = list(tmp[idx].keys())[0]
                    if list(ub_cfg_bits.keys())[0] == port:
                        tmp_port = tmp[idx][port]
                        tmp[idx][port] = {**tmp_port, **ub_cfg_bits[port]}
                        isUpdate = True
                        continue
                if not isUpdate:
                    tmp.append(ub_cfg_bits)
            for ub in comp_ubs:
                ub_cfg_bits = ub.gen_cfg_bit()
                isUpdate = False
                for idx in range(len(tmp)):
                    port = list(tmp[idx].keys())[0]
                    if list(ub_cfg_bits.keys())[0] == port:
                        tmp_port = tmp[idx][port]
                        tmp[idx][port] = {**tmp_port, **ub_cfg_bits[port]}
                        isUpdate = True
                        continue
                if not isUpdate:
                    tmp.append(ub_cfg_bits)
            res["compute"][ub_idx] = tmp

        assert len(res["compute"]) == len(res["preload"])

        return res