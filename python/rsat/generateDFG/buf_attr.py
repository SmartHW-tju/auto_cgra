import math
from typing import List

import tvm
import tvm._ffi
from . import _ffi_api
from tvm import tir, te
from rsat.generateDFG.data_flow_graph import Substitute
from rsat.utils import dtype_to_bits
from rsat.generateDFG.op_visitor import DetectStrides
from rsat.mapping.utils import dict2str, list2str, log2ceil
from rsat.logger import LOG

import numpy as np
from numpy.linalg import inv, norm, matrix_rank, pinv
from functools import reduce
import operator

import re

def gen_reuse_vec(matA, matT):
    matA = matA.astype(float)
    matT = matT.astype(float)
    matB = np.matmul(matA, pinv(matT))
    d = []

    def gen(n, x):
        if n == matB.shape[1]:
            return [np.array(x[::-1])]
        else:
            return gen(n + 1, x + [0.0]) + gen(n + 1, x + [1.0]) + gen(n + 1, x + [-1.0])

    testers = gen(0, [])
    for v in testers:
        y = np.matmul(matB, v)
        ny = norm(y)
        nv = norm(v)
        dv = d + [v]
        dv_mat = np.vstack(dv)
        if ny < 1e-5 and nv > 1e-5 and matrix_rank(dv_mat) == dv_mat.shape[0]:
            d.append(v)

    return [x.astype(int) for x in d]

def getMatrix(mat, loop):
    outer_dim = len(loop)
    np_mat = np.array(mat)
    shape = np_mat.shape
    new_shape = tuple(x + outer_dim for x in shape)
    new_mat = np.zeros(new_shape)
    loop_index = 0
    for i in range(new_shape[0]):
        for j in range(new_shape[1]):
            if (i < shape[0]) & (j < shape[1]):
                new_mat[i][j] = mat[i][j]
            elif i - j == shape[0] - shape[1]: 
                new_mat[i][j] = loop[loop_index]
                loop_index = (loop_index + 1)
    return new_mat

class BufferAttr:
    def __init__(self, access_ptr, buffer_shape, buffer_elem_offset_var_stride, buffer_range, 
                 port_range, is_preload, 
                 outer_loop, vector_loop, replace_loop_var, 
                 port_name, adg_port, adg_mem_bank, mem_height, 
                 one_iter_time, compute_start_cycle_min, cyc_int_bit, cyc_decimal_bit, compute_data_width, granularity, 
                 space_loop, stt_mat, stt_space_loop, stt_time_loop, 
                 access_mat, iswrite = False, not_flatten_loop = [], 
                 ub_rd_latency = 2, compute_order=0, folding_ratio={}, 
                 bank_order={}, buf_time = {}):
        
        self.ub_rd_latency = ub_rd_latency
        
        access_ptr_name = access_ptr.args[1]
        
        # string example: A
        self.buf_name = access_ptr_name.name.split("_")[0]
        
        # dict{var:Range}, example: {i:tir.Range(0,2)}
        self.buf_range = buffer_range
        
        self.stt_space_loop = stt_space_loop
        self.stt_time_loop = stt_time_loop
        
        self.stt_space_loop_var = [sl.loop_var for sl in self.stt_space_loop]
        self.stt_time_loop_var = [tl.loop_var for tl in self.stt_time_loop]
        
        self.stt_tensor_iters = [lp for lp in self.stt_space_loop_var if lp in self.buf_range] + [lp for lp in self.stt_time_loop_var if lp in self.buf_range]

        # primExpr
        self.instrin_index = access_ptr.args[2]
        # print(self.instrin_index._dispath_type)

        instrin_var_stride = DetectStrides(self.instrin_index).get_var_stride()
        swap_iters = {}
        swap_iters_stride = {}
        for var, stride in instrin_var_stride.items():
            if var in buffer_elem_offset_var_stride:
                if stride != buffer_elem_offset_var_stride[var]:
                    for tmp, tmp_stride in instrin_var_stride.items():
                        if buffer_elem_offset_var_stride[var] == tmp_stride:
                            swap_iters_stride[var] = tmp_stride
                            swap_iters_stride[tmp] = stride

        LOG.log("info", "buf: {}, swap_iters_stride: {}".format(self.buf_name, buffer_elem_offset_var_stride))

        if swap_iters_stride:
            def postorder(op):
                if isinstance(op, tir.Mul):
                    if isinstance(op.a, tir.Var):
                        if op.a in swap_iters_stride:
                            return tir.Mul(op.a, swap_iters_stride[op.a])
                    elif isinstance(op.b, tir.Var):
                        if op.b in swap_iters_stride:
                            return tir.Mul(swap_iters_stride[op.b], op.b)
                return op

            self.instrin_index = tvm.tir.stmt_functor.ir_transform(tvm.tir.Evaluate(self.instrin_index), None, postorder).value

        instrin_index_stride = DetectStrides(self.instrin_index).get_strides()
        
        # string, example: int32
        self.dtype = access_ptr.args[0].dtype
        
        # list[int], example: [4,4]
        self.buf_shape = buffer_shape
        
        self.buf_var_shape = {}
        dim_idx = 0
        for var, _ in self.buf_range.items():
            self.buf_var_shape[var] = self.buf_shape[dim_idx]
            dim_idx += 1
        
        # dict{port_idx:ConstInBound}, example: {0:ConstInBound[0,2]}
        self.buf_port_range = port_range
        
        # Bool
        self.is_preload = is_preload
        
        # string, example: inp1
        self.port_name = port_name
        
        # string, example: Inport_17
        self.adg_port = adg_port
        
        # dict{var:extent}, example: {k_0:2}
        self.outer_loop = outer_loop
        
        self.mem_height = mem_height
        
        self.one_iter_time = one_iter_time
        
        self.compute_start_cycle_min = compute_start_cycle_min
        
        self.compute_data_width = compute_data_width
        
        self.granularity = granularity
        
        self.space_loop = space_loop
        
        self.is_write = iswrite
        
        assert len(not_flatten_loop) <= 1, "Supports up to two loop unroll, which are space loops, but there are {}.".format(1+len(not_flatten_loop))
        self.not_flatten_loop = not_flatten_loop
        
        self.vector_size, self.cacheline_size, self.data_cacheline_size, self.vector_data_decomposer = self.get_vectorize_cacheline_size(vector_loop)
        
        self.outer_strides = []
        self.vector_strides = []
        self.vector_stride_max = False
        

        outer_loop_var = list(outer_loop.keys())
        if len(outer_loop_var) >= 1:
            strides = tvm.arith.detect_linear_equation(self.instrin_index, outer_loop_var)
            self.outer_strides = [strides[i].value for i in range(len(outer_loop_var))]
        
        vector_lps = {} 
        for vlp in vector_loop:
            vector_lps[vlp.loop_var] = vlp.extent.value
        self.vector_lps = vector_lps
        
        self.vector_loop_var = list(vector_lps.keys())
        if len(self.vector_loop_var) >= 1:
            strides = tvm.arith.detect_linear_equation(self.instrin_index, self.vector_loop_var)
            self.vector_strides = [strides[i].value for i in range(len(self.vector_loop_var))] 
        
            assert len(self.vector_strides) <= 1
            tmp = [self.vector_strides[0] >= st for st in instrin_index_stride]
            
            from functools import reduce
            self.vector_stride_max = reduce(lambda x, y: x & y, tmp)
        
        self.port_access_ptr = Substitute(self.instrin_index, replace_loop_var)
        
        # strides_tmp = [1 if value else 0 for value in self.vector_strides] + [1 if value else 0 for value in self.outer_strides]
        # stt_outer_tmp = [1 for _ in self.vector_strides] + [1 for _ in self.outer_strides]
        strides_tmp = [1 if value else 0 for value in self.outer_strides]
        stt_outer_tmp = [1 for _ in self.outer_strides]
        

        self.stt_space_loop_value = [sl.loop_range.extent.value for sl in self.stt_space_loop]
        self.stt_time_loop_value = [tl.loop_range.extent.value for tl in self.stt_time_loop]
    
        self.vector_var_idx = len(self.stt_space_loop_var) + len(self.stt_time_loop_var)
        self.outer_var_idx = len(self.stt_space_loop_var) + len(self.stt_time_loop)
        
        self.outer_iters = self.stt_space_loop_var + self.stt_time_loop_var + outer_loop_var
        
        self.outer_var_strides = {}
        for idx in range(self.outer_var_idx, len(self.outer_iters)):
            self.outer_var_strides[self.outer_iters[idx]] = self.outer_strides[idx - self.outer_var_idx]
        
        self.tensor_iters = [lp if (lp in self.buf_range) else 0 for lp in self.stt_space_loop_var] + [lp if (lp in self.buf_range) else 0 for lp in self.stt_time_loop_var] + [outer_loop_var[idx] if self.outer_strides[idx] else 0 for idx in range(len(self.outer_strides))]
        
        tmp_stt_tensor_iters = [lp if (lp in self.buf_range) else 0 for lp in self.stt_space_loop_var] + [lp if (lp in self.buf_range) else 0 for lp in self.stt_time_loop_var]
        
        self.stt_tensor_iters = list(filter(lambda x: x != 0, tmp_stt_tensor_iters))
        
        assert len(self.buf_range) == len(self.stt_tensor_iters)
        
        self.stt_tensor_iters_range = {lp:self.buf_range[lp].extent.value for lp in self.stt_tensor_iters}
        
        self.tensor_iters_bool = [1 if lp != 0 else 0 for lp in self.tensor_iters]
  
        self.outer_iters_range = self.stt_space_loop_value + self.stt_time_loop_value + list(outer_loop.values())
        
        self.stt_dim = len(self.stt_space_loop_value) + len(self.stt_time_loop_value)
        
        outer_stt = getMatrix(stt_mat, stt_outer_tmp)
        outer_acc = getMatrix(access_mat, strides_tmp)

        self.reuse_vec = gen_reuse_vec(outer_acc, outer_stt)

        self.broadcast = 1
        # self.is_vector = False
        if len(vector_loop) > 0:
            if self.vector_strides[0] == 0:
                self.broadcast = list(outer_loop.values())[0]
        
        self.preload_outer_loop = []
        if self.is_preload:
            for idx in range(len(self.outer_iters)):
                _iter = self.outer_iters[idx]
                if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
                    continue
                if(self.tensor_iters_bool[idx] == 1) & (_iter not in self.stt_space_loop_var):
                    self.preload_outer_loop.append(self.outer_iters[idx])

        self.max_num_port = max(self.stt_space_loop_value)   
                
        self.in_out = False
        
        self.wr_range = []
        self.wr_stride = []
        self.wr_start_addr = []

        self.rd_range_spm = []

        self.rd_range = []
        self.rd_stride = []
        self.rd_start_addr = []

        self.spm_addr_gen_range = []
        self.spm_addr_gen_stride = []
        self.spm_addr_gen_start_addr = []
        
        self.port_sel_rang = []
        self.port_sel_stride = []
        self.port_sel_start_addr = []
                
        self.wr_cyc_stride  = []
        self.wr_cyc_start_addr = []

        self.rd_cyc_stride  = []
        self.rd_cyc_start_addr = []

        self.rd_cyc_spm_stride  = []
        self.rd_cyc_spm_start_addr = []

        self.adg_mem_bank = adg_mem_bank
        
        self.compute_order = compute_order
        
        self.folding_ratio = folding_ratio
        
        self.bank_order = bank_order

        self.buf_time = {}
        buf_time_tmp = {}
        for edge, time in buf_time.items():
            edge_s = edge.split("-")
            if self.is_write:
                match_buf = re.match(r"OUTPUT_(.*)", edge_s[1])
                self.buf_time[(match_buf.group(1), int(edge_s[2]))] = time
                if match_buf.group(1) not in buf_time_tmp:
                    buf_time_tmp[match_buf.group(1)] = list()
                buf_time_tmp[match_buf.group(1)].append(int(edge_s[2]))
            else:
                match_buf = re.match(r"INPUT_(.*)", edge_s[0])
                self.buf_time[(match_buf.group(1), int(edge_s[2]))] = time
                if match_buf.group(1) not in buf_time_tmp:
                    buf_time_tmp[match_buf.group(1)] = list()
                buf_time_tmp[match_buf.group(1)].append(int(edge_s[2]))
                
        self.buf_folding_replaction = False
        if any(len(value) > 1 for value in buf_time_tmp.values()):
            self.buf_folding_replaction = True
        
        self.get_port_cycle_info()

        self.process_buf_var_offset()

        self.cyc_int_bit = cyc_int_bit
        self.cyc_decimal_bit = cyc_decimal_bit

    def cyc_proc(self, cyc):
        if cyc < (2**self.cyc_int_bit):
            return cyc
        else:
            tmp = 2**self.cyc_int_bit >> self.cyc_decimal_bit
            return math.ceil(cyc / tmp) * tmp
        

    def get_buf_range_size(self):
        sum_ = self.vector_size
        for _, var_range in self.buf_range.items():
            sum_ = sum_ * var_range.extent.value
        return sum_

    def set_in_out(self, in_out):
        self.in_out = in_out
        self.process_buf_var_offset()
    
    def process_buf_var_offset(self):
        self.buf_var_offset = {}
        self.folding_stride = {}
        spm_offset = 1
        dim_idx = 0
        if len(self.vector_loop_var) > 0:
            vector_var_name = self.vector_loop_var[0].name.split("_")[0]
        else:
            vector_var_name = None
        
        LOG.log("info", "buf: {}, buf_range: {}, stt_buf_var: {}".format(self.buf_name, self.buf_range, list(self.buf_range.keys())))

        buf_var_tmp = list(self.buf_range.keys())
        for idx in reversed(range(len(buf_var_tmp))):
            var = buf_var_tmp[idx]
            # folding_size = self.folding_ratio[var] if var in self.folding_ratio else 1
            self.buf_var_offset[var] = spm_offset # if dim_idx == 0 else spm_offset * folding_size
            dim_var_name_ = var.name.split("_")[0]
            if self.in_out & (dim_var_name_ == vector_var_name):
                spm_offset = int(spm_offset * self.buf_shape[dim_idx] // self.vector_size)
            else:
                spm_offset = int(spm_offset * self.buf_shape[dim_idx])
            dim_idx += 1
        
        first_is_space = None
        tmp_folding_ratio = self.folding_ratio.copy()
        for var, folding_size in self.folding_ratio.items():
            if folding_size == 1:
                continue
            if var in self.buf_range:
                if(first_is_space is None):
                    self.folding_stride[var] = int(self.buf_var_offset[var] * folding_size)
                    first_is_space = var
                else:
                    assert len(self.folding_ratio) <= 2,"Currently only supports 2D folding"
                    if self.in_out:
                        self.folding_stride[var] = int(self.buf_var_offset[var] * folding_size)
                        tmp = self.buf_var_offset[var]
                        self.buf_var_offset[var] = self.buf_var_offset[first_is_space]
                        self.buf_var_offset[first_is_space] = tmp
                    else:
                        tmp_1 = int(self.buf_var_offset[var] * folding_size)
                        tmp_2 = self.buf_var_offset[var]
                        self.folding_stride[var] = self.buf_var_offset[first_is_space]
                        self.buf_var_offset[var] = tmp_1
                        self.buf_var_offset[first_is_space] = tmp_2
                tmp_folding_ratio[var] = int(self.buf_range[var].extent.value // folding_size) 
                        
            else:
                if self.buf_folding_replaction:
                    if not (first_is_space is None):
                        self.folding_stride[var] = self.buf_var_offset[first_is_space]
                        self.buf_var_offset[first_is_space] = 0
                    else:
                        self.folding_stride[var] = 0
        self.folding_ratio = tmp_folding_ratio
        LOG.log("info", "buf: {}, buf_var_offset: {}".format(self.buf_name, self.buf_var_offset))
        
    def get_space_rd_spm_stride_cyc(self):
        num_port = 1
        for idx in range(len(self.outer_iters)):
            if (self.outer_iters[idx] in self.space_loop) & self.tensor_iters_bool[idx] == 1:
                num_port = self.outer_iters_range[idx]
                break    
        actual_port = min(num_port, self.adg_mem_bank)
        if num_port > self.adg_mem_bank: # is folding
            space_rd_spm_stride_cyc = self.ub_rd_latency * 4 
        else:
            space_rd_spm_stride_cyc = self.ub_rd_latency
        space_rd_stride_cyc = space_rd_spm_stride_cyc * actual_port if (actual_port > 1) & (len(self.not_flatten_loop) == 0) else space_rd_spm_stride_cyc    
        return space_rd_stride_cyc
    
        
    def check_data_Decomposer(self, vector_size):
        dtype_bits = dtype_to_bits(self.dtype)
        if dtype_bits*vector_size > self.compute_data_width:
            return False
        else:
            return True

    def get_vectorize_cacheline_size(self, vector_loop):
        assert len(vector_loop) <= 1
        phy_cacheline_size = int(self.compute_data_width // (dtype_to_bits(self.dtype)))
        if len(vector_loop) == 0:
            vector_size = 1
            data_cacheline_size = int(self.compute_data_width // (dtype_to_bits(self.dtype) * vector_size))
            vector_data_decomposer = int((dtype_to_bits(self.dtype) * vector_size) // self.granularity)
            return vector_size, phy_cacheline_size, data_cacheline_size, vector_data_decomposer
        else:
            vector_size = vector_loop[0].extent.value
            
        vector_var = []
        vector_strides = []
        for lp in vector_loop:
            vector_var.append(lp.loop_var)
            
        vector_strides = tvm.arith.detect_linear_equation(self.instrin_index, vector_var)
        if vector_strides[0].value != 0:
            if not self.check_data_Decomposer(vector_size):
                raise Exception("can not vectorized, the data width of hardward compute module is {} and the data width is {}, but the vector is {}".format(
                    self.compute_data_width, dtype_to_bits(self.dtype), vector_size))
        else:
            vector_size = 1
        data_cacheline_size = int(self.compute_data_width // (dtype_to_bits(self.dtype) * vector_size))
        vector_data_decomposer = int((dtype_to_bits(self.dtype) * vector_size) // self.granularity)
        return vector_size, phy_cacheline_size, data_cacheline_size, vector_data_decomposer
    
    def get_port_access_ptr(self):
        return self.port_access_ptr

    def get_in_out_mem_sum(self):
        if self.in_out:
            tmp = self.tensor_iters_bool.copy()
            
            is_station = True
            for re_vec in self.reuse_vec:
                for idx in range(0, len(self.stt_space_loop_var)):
                    if re_vec[idx] == 1:
                        is_station = False
                        break
                if len(self.vector_loop_var) > 0:
                    tmp[self.vector_var_idx] = re_vec[self.vector_var_idx]
            if is_station:
                return {}, {}
            
            for idx in range(len(self.tensor_iters_bool)):
                if( self.outer_iters[idx] in self.stt_space_loop_var) or (self.outer_iters[idx] in self.stt_time_loop_var):
                    tmp[idx] = 0
                    
            total_sum = 1
            overstep_var = {}
            mem_overstep_var = {}
            for idx in range(len(tmp)):
                value = tmp[idx]
                if self.tensor_iters_bool[idx]:
                    total_sum = total_sum * self.outer_iters_range[idx]
                if value:
                    overstep_var[self.outer_iters[idx]] = total_sum
                    # total_sum = total_sum * self.outer_iters_range[idx]
                if total_sum > self.mem_height:
                    mem_overstep_var[self.outer_iters[idx]] = total_sum
            #         tmp_sum[self.outer_iters[idx]] = 
            return overstep_var, mem_overstep_var
        
        return {}, {}
        

    def get_spm_acc_attr(self, preload_outer_loop):
        
        # def _check_compact(stride_, range_):
        #     assert len(stride_) == len(range_)
        #     ndim = len(stride_)
        #     size = 1
        #     for i in range(ndim):
        #         if (size - stride_[i]) != 0:
        #             return size
        #         size = size * range_[i]
        #     return size
        
        # if len(self.vector_loop_var) > 0:
        #     vector_var_name = self.vector_loop_var[0].name.split("_")[0]
        # else:
        #     vector_var_name = None
        
        
        ## -----------------------------------------------------------
        ## -----------------------------------------------------------
        ##                       preload buffer
        ## ----------------------------------------------------------- 
        if self.is_preload & (not self.is_write):

            tmp_spm_addr_gen_range = []
            tmp_spm_addr_gen_stride = []
            tmp_spm_addr_gen_start_addr = 0
                
            tmp_port_sel_rang = []
            tmp_port_sel_stride = []
            tmp_port_sel_start_addr = 0
                    
            dim_idx = 0
            
            # spm_offset = self.vector_size
            spm_offset = 1
            
            tmp_outer_loop_offset = self.outer_var_strides.copy()
            
            for var, folding_size in self.folding_ratio.items():
                if folding_size == 1:
                    continue
                if (not self.buf_folding_replaction) and (var not in self.buf_range):
                    continue
                tmp_spm_addr_gen_range.append(folding_size)
                tmp_port_sel_rang.append(folding_size)
                tmp_spm_addr_gen_stride.append(self.folding_stride[var])
                tmp_port_sel_stride.append(0)

            for var, var_range in self.buf_range.items():
                if (int(var_range.extent.value) == 1):
                    continue
                folding_size = 1
                if var in self.folding_ratio:
                    folding_size = self.folding_ratio[var]
                    if (int(var_range.extent.value // folding_size) == 1):
                        continue
                spm_offset = self.buf_var_offset[var]
                if var in preload_outer_loop:
                    tmp_outer_loop_offset[var] = spm_offset
                else:
                    tmp_spm_addr_gen_stride.append(spm_offset)
                    tmp_spm_addr_gen_range.append(int(var_range.extent.value // folding_size))
                    tmp_port_sel_rang.append(int(var_range.extent.value // folding_size))
                    tmp_port_sel_stride.append(0)
                    
                # dim_var_name_ = var.name.split("_")[0]
                # if self.in_out & (dim_var_name_ != vector_var_name):
                #     spm_offset = int(spm_offset * int(self.buf_shape[dim_idx] // self.vector_size) // folding_size)
                # elif folding_size == 1:
                #     spm_offset = int(spm_offset * self.buf_shape[dim_idx]) # var_range.extent.value

                # dim_idx += 1      
                    
            tmp_port_sel_stride[0] = 1
                            
            tmp_outer_loop = {}

            for lp in preload_outer_loop:
                tmp_outer_loop[lp] = self.outer_iters_range[self.outer_iters.index(lp)]

            tmp_spm_addr_gen_stride = [st * self.vector_size for st in tmp_spm_addr_gen_stride]

            if len(tmp_outer_loop) < 1:
                self.spm_addr_gen_range.append(tmp_spm_addr_gen_range)
                self.spm_addr_gen_stride.append(tmp_spm_addr_gen_stride)
                self.spm_addr_gen_start_addr.append(tmp_spm_addr_gen_start_addr)
                self.port_sel_rang.append(tmp_port_sel_rang)
                self.port_sel_stride.append(tmp_port_sel_stride)
                self.port_sel_start_addr.append(tmp_port_sel_start_addr)
            else:
                for lp, lp_range in tmp_outer_loop.items():
                    tmp_offset = tmp_outer_loop_offset[lp] * self.vector_size
                    for j in range(lp_range):
                        tmp_spm_addr_gen_start_addr = j * tmp_offset
                        self.spm_addr_gen_range.append(tmp_spm_addr_gen_range)
                        self.spm_addr_gen_stride.append(tmp_spm_addr_gen_stride)
                        self.spm_addr_gen_start_addr.append(tmp_spm_addr_gen_start_addr)
                        self.port_sel_rang.append(tmp_port_sel_rang)
                        self.port_sel_stride.append(tmp_port_sel_stride)
                        self.port_sel_start_addr.append(tmp_port_sel_start_addr)
            return True
        
        
        
        
        LOG.log("info", "buf: {}, vector_size: {}".format(self.buf_name, self.vector_size))

        ## -----------------------------------------------------------
        ## -----------------------------------------------------------
        ##                            read buffer
        ## -----------------------------------------------------------
        if not self.is_write:
            
            tmp_spm_addr_gen_range = []
            tmp_spm_addr_gen_stride = []
            tmp_spm_addr_gen_start_addr = 0
                
            tmp_port_sel_rang = []
            tmp_port_sel_stride = []
            tmp_port_sel_start_addr = 0
            
            
            first_var_in_buf = True
            for var, folding_size in self.folding_ratio.items():
                if folding_size == 1:
                    continue
                if (not self.buf_folding_replaction) and (var not in self.buf_range):
                    continue
                if (var in self.buf_range) & first_var_in_buf:
                    first_var_in_buf = False
                    tmp_spm_addr_gen_range.insert(0, folding_size)
                    tmp_spm_addr_gen_stride.insert(0, self.folding_stride[var])
                    tmp_port_sel_rang.insert(0, folding_size)
                else:
                    tmp_spm_addr_gen_range.append(folding_size)
                    tmp_spm_addr_gen_stride.append(self.folding_stride[var])
                    tmp_port_sel_rang.append(folding_size)
                tmp_port_sel_stride.append(0)
           
            spm_offset = 1
            dim_idx = 0
            is_first_space = True
            
            preload_outer_loop_offset = {}
            preload_outer_loop_range = {}
            
            stride_iter_tmp_list = []
            stride_iter_tmp_dict = {}
            range_iter_tmp_dict = {}
            
            for idx in range(len(self.outer_iters)):
                folding_size = 1
                if self.outer_iters[idx] in self.folding_ratio:
                    folding_size = self.folding_ratio[self.outer_iters[idx]]
                if(int(self.outer_iters_range[idx] // folding_size) == 1):
                    continue
                if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
                    continue
                iter_range = self.outer_iters_range[idx]
                iter_var = self.outer_iters[idx]
                if(idx < self.outer_var_idx):
                    if(self.tensor_iters_bool[idx] == 1):
                        spm_offset = self.buf_var_offset[iter_var]
                        if iter_var in preload_outer_loop:
                            preload_outer_loop_offset[iter_var] = spm_offset
                            preload_outer_loop_range[iter_var] = self.outer_iters_range[idx]
                            continue
                        buf_range = self.buf_range[iter_var]
                        
                        tmp_spm_addr_gen_range.append(int(buf_range.extent.value // folding_size))
                        tmp_port_sel_rang.append(int(buf_range.extent.value // folding_size))
                        
                        tmp_spm_addr_gen_stride.append(spm_offset)
                        if (iter_var in self.space_loop):
                            tmp_port_sel_stride.insert(0, 1)
                        else:                         
                            tmp_port_sel_stride.append(0)
                    else:
                        if (iter_var in self.stt_space_loop_var):
                            continue
                        if iter_var in preload_outer_loop:
                            preload_outer_loop_offset[iter_var] = 0
                            preload_outer_loop_range[iter_var] = iter_range
                            continue
                        tmp_spm_addr_gen_stride.append(0)
                        tmp_spm_addr_gen_range.append(iter_range)
                        tmp_port_sel_rang.append(iter_range)
                        tmp_port_sel_stride.append(0)

                else:
                    if iter_var in preload_outer_loop:
                        tmp = self.outer_var_strides[iter_var] * self.vector_size
                        tmp_var = iter_var.name.split("_")[0]
                        var_ranges = [ self.buf_var_shape[v_] for v_, _ in self.buf_range.items() if (v_.name.split("_")[0] == tmp_var)]
                        if var_ranges and tmp >= reduce(operator.mul, self.buf_shape, 1):
                            tmp = int(tmp // var_ranges[0])
                        preload_outer_loop_offset[iter_var] = tmp #self.outer_var_strides[iter_var] * self.vector_size
                        preload_outer_loop_range[iter_var] = self.outer_iters_range[idx]
                        continue
                    tmp = self.outer_strides[idx-self.outer_var_idx] * self.vector_size
                    tmp_var = iter_var.name.split("_")[0]
                    var_ranges = [ self.buf_var_shape[v_] for v_, _ in self.buf_range.items() if (v_.name.split("_")[0] == tmp_var)]
                    if var_ranges and tmp >= reduce(operator.mul, self.buf_shape, 1):
                        tmp = int(tmp // var_ranges[0])
                    tmp_spm_addr_gen_range.append(self.outer_iters_range[idx])
                    tmp_port_sel_rang.append(self.outer_iters_range[idx])
                    tmp_port_sel_stride.append(0)
                    tmp_spm_addr_gen_stride.append(int(tmp // self.vector_size)) # self.outer_strides[idx-self.outer_var_idx])

            tmp_spm_addr_gen_stride = [st*self.vector_size for st in tmp_spm_addr_gen_stride]

            if len(preload_outer_loop) < 1:   
                self.spm_addr_gen_range.append(tmp_spm_addr_gen_range)
                self.spm_addr_gen_stride.append(tmp_spm_addr_gen_stride)
                self.spm_addr_gen_start_addr.append(tmp_spm_addr_gen_start_addr)
                self.port_sel_rang.append(tmp_port_sel_rang)
                self.port_sel_stride.append(tmp_port_sel_stride)
                self.port_sel_start_addr.append(tmp_port_sel_start_addr)
                return True
            else:
                # for lp, lp_range in preload_outer_loop_range.items():
                for lp in preload_outer_loop:
                    tmp_offset = preload_outer_loop_offset[lp]
                    lp_range = preload_outer_loop_range[lp]
                    # tmp_offset = self.outer_var_strides[lp] * self.vector_size
                    for j in range(lp_range):
                        if self.tensor_iters_bool[self.outer_iters.index(lp)]:
                            tmp = j * tmp_offset
                            tmp_var = lp.name.split("_")[0]
                            var_ranges = [ self.buf_var_shape[v_] for v_, _ in self.buf_range.items() if (v_.name.split("_")[0] == tmp_var)]
                            if var_ranges and tmp >= reduce(operator.mul, self.buf_shape, 1):
                                tmp = int(tmp // var_ranges[0])
                            tmp_spm_addr_gen_start_addr = tmp # j * tmp_offset
                        else:
                            tmp_spm_addr_gen_start_addr = 0
                        self.spm_addr_gen_range.append(tmp_spm_addr_gen_range)
                        self.spm_addr_gen_stride.append(tmp_spm_addr_gen_stride)
                        self.spm_addr_gen_start_addr.append(tmp_spm_addr_gen_start_addr)
                        self.port_sel_rang.append(tmp_port_sel_rang)
                        self.port_sel_stride.append(tmp_port_sel_stride)
                        self.port_sel_start_addr.append(tmp_port_sel_start_addr)
                return True
           
           


        ## -----------------------------------------------------------
        ## -----------------------------------------------------------
        ##                        write buffer
        ## -----------------------------------------------------------  
        if self.is_write:
            tmp_spm_addr_gen_range = []
            tmp_spm_addr_gen_stride = []
            tmp_spm_addr_gen_start_addr = 0
                
            tmp_port_sel_rang = []
            tmp_port_sel_stride = []
            tmp_port_sel_start_addr = 0
                    
            first_var_in_buf = True
            for var, folding_size in self.folding_ratio.items():
                if folding_size == 1:
                    continue
                if (not self.buf_folding_replaction) and (var not in self.buf_range):
                    continue
                if (var in self.buf_range) & first_var_in_buf:
                    first_var_in_buf = False
                    tmp_spm_addr_gen_range.insert(0, folding_size)
                    tmp_spm_addr_gen_stride.insert(0, self.folding_stride[var])
                    tmp_port_sel_rang.insert(0, folding_size)
                else:
                    tmp_spm_addr_gen_range.append(folding_size)
                    tmp_spm_addr_gen_stride.append(self.folding_stride[var])
                    tmp_port_sel_rang.append(folding_size)
                tmp_port_sel_stride.append(0)

            spm_offset = 1
            is_first_space = True
            
            preload_outer_loop_offset = {}
            preload_outer_loop_range = {}
            
            stride_iter_tmp_list = []
            stride_iter_tmp_dict = {}
            range_iter_tmp_dict = {}
            
            for idx in range(len(self.outer_iters)):
                folding_size = 1
                if self.outer_iters[idx] in self.folding_ratio:
                    folding_size = self.folding_ratio[self.outer_iters[idx]]
                if(int(self.outer_iters_range[idx] // folding_size) == 1):
                    continue
                if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
                    continue
                iter_range = self.outer_iters_range[idx]
                iter_var = self.outer_iters[idx]
                if(idx < self.outer_var_idx):
                    if(self.tensor_iters_bool[idx] == 1):
                        spm_offset = self.buf_var_offset[iter_var]
                        if iter_var in preload_outer_loop:
                            preload_outer_loop_offset[iter_var] = spm_offset * self.vector_size
                            preload_outer_loop_range[iter_var] = self.outer_iters_range[idx]
                            continue
                        
                        buf_range = self.buf_range[iter_var]
                        
                        stride_iter_tmp_list.append(iter_var)
                        stride_iter_tmp_dict[iter_var] = spm_offset
                        range_iter_tmp_dict[iter_var] = int(buf_range.extent.value // folding_size)
                        
                        tmp_spm_addr_gen_stride.append(spm_offset)
                        tmp_spm_addr_gen_range.append(int(buf_range.extent.value // folding_size))
                        tmp_port_sel_rang.append(int(buf_range.extent.value // folding_size))
                        if (iter_var in self.space_loop) & is_first_space:
                            is_first_space = False
                            tmp_port_sel_stride.insert(0, 1)
                        else:
                            tmp_port_sel_stride.append(0)
                    else:
                        if (iter_var in self.stt_space_loop_var):
                            continue
                        if iter_var in preload_outer_loop:
                            preload_outer_loop_offset[iter_var] = 0
                            preload_outer_loop_range[iter_var] = iter_range
                            continue
                        stride_iter_tmp_list.append(iter_var)
                        stride_iter_tmp_dict[iter_var] = 0
                        range_iter_tmp_dict[iter_var] = iter_range
                        
                        tmp_spm_addr_gen_stride.append(0)
                        tmp_spm_addr_gen_range.append(iter_range)
                        tmp_port_sel_rang.append(iter_range)
                        tmp_port_sel_stride.append(0)
                        
                else:
                    # if(idx == self.outer_var_idx):
                    #     if (self.in_out & (len(self.not_flatten_loop) > 0)):
                    #         tmp_spm_addr_gen_range = []
                    #         tmp_spm_addr_gen_stride = []
                    #         tmp_port_sel_rang = []
                    #         stride_iter_tmp = list(filter(lambda x: x not in preload_outer_loop, list(self.buf_range.keys())))
                    #         stride_iter_reverse_tmp = stride_iter_tmp.copy()
                    #         stride_iter_reverse_tmp.reverse()
                    #         reverse_tmp_dict = {stride_iter_reverse_tmp[i]:stride_iter_tmp[i] for i in range(len(stride_iter_tmp))}
                    #         for iter_ in stride_iter_tmp_list:
                    #             if iter_ in reverse_tmp_dict:
                    #                 tmp_stride = stride_iter_tmp_dict[reverse_tmp_dict[iter_]]
                    #                 tmp_range = range_iter_tmp_dict[reverse_tmp_dict[iter_]]
                    #             else:
                    #                 tmp_stride = stride_iter_tmp_dict[iter_]
                    #                 tmp_range = range_iter_tmp_dict[iter_]
                    #             tmp_spm_addr_gen_range.append(tmp_range)
                    #             tmp_spm_addr_gen_stride.append(tmp_stride)
                    #             tmp_port_sel_rang = tmp_spm_addr_gen_range.copy()
  
                    if iter_var in preload_outer_loop:
                        preload_outer_loop_offset[iter_var] = self.outer_var_strides[iter_var] * self.vector_size
                        preload_outer_loop_range[iter_var] = self.outer_iters_range[idx]
                        continue
                    
                    tmp_spm_addr_gen_range.append(self.outer_iters_range[idx])
                    tmp_spm_addr_gen_stride.append(self.outer_strides[idx-self.outer_var_idx])
                    tmp_port_sel_rang.append(self.outer_iters_range[idx])
                    tmp_port_sel_stride.append(0)
                        
            tmp_spm_addr_gen_stride = [st*self.vector_size for st in tmp_spm_addr_gen_stride]
                    
            if len(preload_outer_loop) < 1:
                
                self.spm_addr_gen_range.append(tmp_spm_addr_gen_range)
                self.spm_addr_gen_stride.append(tmp_spm_addr_gen_stride)
                self.spm_addr_gen_start_addr.append(tmp_spm_addr_gen_start_addr)
                self.port_sel_rang.append(tmp_port_sel_rang)
                self.port_sel_stride.append(tmp_port_sel_stride)
                self.port_sel_start_addr.append(tmp_port_sel_start_addr)
                
                return True            
            
            else:
                # tmp_spm_addr_gen_stride = [st*self.vector_size for st in tmp_spm_addr_gen_stride]
                
                # for lp, lp_range in preload_outer_loop_range.items():
                #     tmp_offset = self.outer_var_strides[lp] * self.vector_size
                for lp in preload_outer_loop:
                    tmp_offset = preload_outer_loop_offset[lp]
                    lp_range = preload_outer_loop_range[lp]
                    for j in range(lp_range):
                        if self.tensor_iters_bool[self.outer_iters.index(lp)]:
                            tmp_spm_addr_gen_start_addr = j * tmp_offset 
                        else:
                            tmp_spm_addr_gen_start_addr = 0
                        self.spm_addr_gen_range.append(tmp_spm_addr_gen_range)
                        self.spm_addr_gen_stride.append(tmp_spm_addr_gen_stride)
                        self.spm_addr_gen_start_addr.append(tmp_spm_addr_gen_start_addr)
                        self.port_sel_rang.append(tmp_port_sel_rang)
                        self.port_sel_stride.append(tmp_port_sel_stride)
                        self.port_sel_start_addr.append(tmp_port_sel_start_addr)
                return True
        return False
    
    def get_port_acc_attr(self, preload_outer_loop, fetch_addr_width, height_addr_width):
        
        preload_outer_loop_range = {}
        for lp in preload_outer_loop:
            preload_outer_loop_range[lp] = self.outer_iters_range[self.outer_iters.index(lp)]

        ## -----------------------------------------------------------
        ## -----------------------------------------------------------
        ##                       preload buffer
        ## ----------------------------------------------------------- 
        if self.is_preload & (not self.is_write):
            
            num_port = 1
            for idx in range(len(self.outer_iters)):
                if (self.outer_iters[idx] in self.space_loop) & self.tensor_iters_bool[idx] == 1:
                    num_port = self.outer_iters_range[idx]
                    break
                
            rd_stride = 2**(fetch_addr_width)
            wr_stride = 2**(fetch_addr_width)
            
            tmp_port_wr_range_all = []
            tmp_port_wr_stride_all = []
            tmp_port_wr_start_addr_all = []
                
            tmp_port_rd_range_all = []
            tmp_port_rd_stride_all = []
            tmp_port_rd_start_addr_all = []
                
            tmp_range_rd = []
            tmp_range_wr = []
            # port_num = 0
            is_first = True
            
            
            for var, folding_size in self.folding_ratio.items():
                if (folding_size == 1):
                    continue
                if self.buf_folding_replaction or (var in self.buf_range):
                    tmp_range_wr.append(folding_size)
                    tmp_range_rd.append(folding_size)
                    # break

            for var, var_range in self.buf_range.items():
                folding_size = 1
                if var in self.folding_ratio:
                    folding_size = self.folding_ratio[var]
                if(int(var_range.extent.value // folding_size) == 1):
                    continue
                if (var_range.extent.value == 1):
                    continue
                if var in preload_outer_loop:
                    continue
                if is_first:
                    is_first = False
                    # port_num = var_range.extent.value
                else:
                    tmp_range_rd.append(int(var_range.extent.value // folding_size))
                tmp_range_wr.append(int(var_range.extent.value // folding_size))


            for port_idx in range(self.adg_mem_bank):

                tmp_port_wr_range = []
                tmp_port_wr_stride = []
                tmp_port_wr_start_addr = 0 # -1 * port_idx * wr_stride
                    
                tmp_port_rd_range = []
                tmp_port_rd_stride = []
                tmp_port_rd_start_addr = 0
                for it in tmp_range_rd:
                    tmp_port_rd_range.append(it)
                    tmp_port_rd_stride.append(rd_stride)
                        
                for it in tmp_range_wr:
                    tmp_port_wr_range.append(it)
                    tmp_port_wr_stride.append(wr_stride)
                        
                tmp_port_wr_range_all.append(tmp_port_wr_range)
                tmp_port_wr_stride_all.append(tmp_port_wr_stride)
                tmp_port_wr_start_addr_all.append(tmp_port_wr_start_addr)
                    
                tmp_port_rd_range_all.append(tmp_port_rd_range)
                tmp_port_rd_stride_all.append(tmp_port_rd_stride)
                tmp_port_rd_start_addr_all.append(tmp_port_rd_start_addr)
                    
            # tmp_outer_loop = []
            # for idx in range(self.outer_var_idx, len(self.tensor_iters_bool)):
            #     if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
            #         continue
            #     if(self.tensor_iters_bool[idx] == 1):
            #         tmp_outer_loop.append(self.outer_iters_range[idx])

            tmp_outer_loop = list(preload_outer_loop_range.values())

            if len(tmp_outer_loop) < 1:
                self.wr_range.append(tmp_port_wr_range_all)
                self.wr_stride.append(tmp_port_wr_stride_all)
                self.wr_start_addr.append(tmp_port_wr_start_addr_all)
                    
                self.rd_range.append(tmp_port_rd_range_all)
                self.rd_stride.append(tmp_port_rd_stride_all)
                self.rd_start_addr.append(tmp_port_rd_start_addr_all)
            else:
                for value in tmp_outer_loop:
                    for _ in range(value):
                        self.wr_range.append(tmp_port_wr_range_all)
                        self.wr_stride.append(tmp_port_wr_stride_all)
                        self.wr_start_addr.append(tmp_port_wr_start_addr_all)
                            
                        self.rd_range.append(tmp_port_rd_range_all)
                        self.rd_stride.append(tmp_port_rd_stride_all)
                        self.rd_start_addr.append(tmp_port_rd_start_addr_all)
            return True
        
        
        
        ## -----------------------------------------------------------
        ## -----------------------------------------------------------
        ##                            read buffer
        ## -----------------------------------------------------------
        if not self.is_write:

            tmp_port_wr_ranges = []
            tmp_port_wr_stride = []
            tmp_port_rd_ranges = []
            tmp_port_rd_stride = []
            
            port_offset = 1

            rd_stride = 2**(fetch_addr_width)
            wr_stride = 2**(fetch_addr_width)

            for var, folding_size in self.folding_ratio.items():
                if folding_size == 1:
                    continue
                if self.buf_folding_replaction or var in self.buf_range:
                    tmp_port_wr_ranges.append(folding_size)
                    tmp_port_wr_stride.append(wr_stride)
                    tmp_port_rd_ranges.append(folding_size)
                    tmp_port_rd_stride.append(rd_stride)
                
            for idx in range(len(self.outer_iters)):
                folding_size = 1
                if self.outer_iters[idx] in self.folding_ratio:
                    folding_size = self.folding_ratio[self.outer_iters[idx]]
                if(int(self.outer_iters_range[idx] // folding_size) == 1):
                    continue
                if self.outer_iters[idx] in preload_outer_loop:
                    continue
                if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
                    continue
                iter_var = self.outer_iters[idx]
                if(idx < self.stt_dim):
                    if (self.tensor_iters_bool[idx] == 1):
                        tmp_port_wr_ranges.append(int(self.outer_iters_range[idx] // folding_size))
                        tmp_port_wr_stride.append(wr_stride)
                    else:
                        if(iter_var in self.stt_space_loop_var):
                            continue
                        tmp_port_wr_ranges.append(self.outer_iters_range[idx])
                        tmp_port_wr_stride.append(wr_stride)
                else:
                    tmp_port_wr_ranges.append(self.outer_iters_range[idx])
                    tmp_port_wr_stride.append(wr_stride)
                                        
                                        
            for idx in range(len(self.outer_iters)):
                folding_size = 1
                if self.outer_iters[idx] in self.folding_ratio:
                    folding_size = self.folding_ratio[self.outer_iters[idx]]
                if(int(self.outer_iters_range[idx] // folding_size) == 1):
                    continue
                if self.outer_iters[idx] in preload_outer_loop:
                    continue
                if (self.outer_iters[idx] in self.space_loop) & self.tensor_iters_bool[idx] == 1:
                    continue
                iter_var = self.outer_iters[idx]
                if(idx < self.stt_dim): # & (self.tensor_iters_bool[idx] == 1)):
                    if (iter_var in self.stt_space_loop_var):
                        continue
                    tmp_port_rd_ranges.append(int(self.outer_iters_range[idx] // folding_size))
                    tmp_port_rd_stride.append(rd_stride)
                else:
                    tmp_port_rd_ranges.append(self.outer_iters_range[idx])
                    tmp_port_rd_stride.append(rd_stride)

            # tmp_wr_start_addr = []
            tmp_port_wr_ranges_iters = []
            tmp_port_wr_stride_iters = []
            tmp_wr_start_addr_iters = []
            
            tmp_port_rd_ranges_iters = []
            tmp_port_rd_stride_iters = []
            tmp_rd_start_addr_iters = []
            
            for port_idx in range(self.adg_mem_bank):
                if port_idx < len(self.buf_port_range):       
                    tmp_wr_start_addr_iters.append(0)
                    tmp_port_wr_ranges_iters.append(tmp_port_wr_ranges)
                    tmp_port_wr_stride_iters.append(tmp_port_wr_stride)
                    
                    tmp_port_rd_ranges_iters.append(tmp_port_rd_ranges)
                    tmp_port_rd_stride_iters.append(tmp_port_rd_stride)
                    tmp_rd_start_addr_iters.append(0)
                else:
                    tmp_wr_start_addr_iters.append(0)
                    tmp_port_wr_ranges_iters.append([])
                    tmp_port_wr_stride_iters.append([])
                    
                    tmp_port_rd_ranges_iters.append([])
                    tmp_port_rd_stride_iters.append([])
                    tmp_rd_start_addr_iters.append(0)

            if(len(preload_outer_loop) < 1):
                self.wr_range.append(tmp_port_wr_ranges_iters)
                self.wr_stride.append(tmp_port_wr_stride_iters)       
                self.wr_start_addr.append(tmp_wr_start_addr_iters)
                        
                self.rd_range.append(tmp_port_rd_ranges_iters)
                self.rd_stride.append(tmp_port_rd_stride_iters)
                self.rd_start_addr.append(tmp_rd_start_addr_iters)
            else:
                for lp, lp_range in preload_outer_loop_range.items():
                    for _ in range(lp_range):
                        self.wr_range.append(tmp_port_wr_ranges_iters)
                        self.wr_stride.append(tmp_port_wr_stride_iters)       
                        self.wr_start_addr.append(tmp_wr_start_addr_iters)
                                
                        self.rd_range.append(tmp_port_rd_ranges_iters)
                        self.rd_stride.append(tmp_port_rd_stride_iters)
                        self.rd_start_addr.append(tmp_rd_start_addr_iters)
            return True

                
                
                
        ## -----------------------------------------------------------
        ## -----------------------------------------------------------
        ##                        write buffer
        ## -----------------------------------------------------------
        if self.is_write:
            
            num_port = 1
            for idx in range(len(self.outer_iters)):
                if (self.outer_iters[idx] in self.space_loop) & self.tensor_iters_bool[idx] == 1:
                    num_port = self.outer_iters_range[idx]
                    break
                
            assert num_port == len(self.buf_port_range)
            
            wr_stride = 2**(fetch_addr_width)
            rd_stride = 2**(fetch_addr_width)
            # if num_port <= 1:
            #     rd_stride = 2**(fetch_addr_width)
            #     # wr_stride = 2**(fetch_addr_width)
            # else:
            #     tmp_port = min(num_port, self.adg_mem_bank)
            #     rd_stride =  math.ceil((2**(fetch_addr_width + height_addr_width) + 2**(fetch_addr_width)) // (tmp_port-1)) if len(self.not_flatten_loop) > 0 else math.ceil((2**(fetch_addr_width + height_addr_width) + 1) // (tmp_port-1))
            #     wr_stride = (2**(fetch_addr_width)) * math.ceil(float(rd_stride*tmp_port) // (2**(fetch_addr_width + height_addr_width)))
            
            tmp_port_wr_ranges = []
            tmp_port_wr_stride = []

            tmp_reuse = [0 for _ in self.outer_iters]
            for rev in self.reuse_vec:
                for elem_idx in range(len(rev)):
                    if elem_idx >= (self.outer_var_idx):
                        if rev[elem_idx] != 0:
                            tmp_reuse[elem_idx] = 1

            for var, folding_size in self.folding_ratio.items():
                if folding_size == 1:
                    continue
                if self.buf_folding_replaction or var in self.buf_range:
                    tmp_port_wr_ranges.append(folding_size)
                    tmp_port_wr_stride.append(wr_stride)

            is_first_space_loop = True
            for idx in range(len(self.outer_iters)):
                folding_size = 1
                if self.outer_iters[idx] in self.folding_ratio:
                    folding_size = self.folding_ratio[self.outer_iters[idx]]
                if(int(self.outer_iters_range[idx] // folding_size) == 1):
                    continue
                if self.outer_iters[idx] in preload_outer_loop:
                    continue
                if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
                    continue
                if (idx < self.stt_dim):
                    if self.tensor_iters_bool[idx]:
                        if (self.outer_iters[idx] in self.space_loop) & is_first_space_loop:
                            is_first_space_loop = False
                            continue
                        tmp_port_wr_ranges.append(int(self.outer_iters_range[idx] // folding_size))
                        tmp_port_wr_stride.append(wr_stride)
                    else:
                        if (self.outer_iters[idx] in self.stt_space_loop_var):
                            continue
                        tmp_port_wr_ranges.append(int(self.outer_iters_range[idx] // folding_size))
                        tmp_port_wr_stride.append(wr_stride)
                else:
                    tmp_port_wr_ranges.append(self.outer_iters_range[idx])
                    tmp_port_wr_stride.append(wr_stride)
            
            # if len(self.not_flatten_loop) > 0:
            #     for var, value in self.not_flatten_loop.items():
            #         tmp_port_wr_ranges.append(value[var].extent.value)
            #     # tmp_port_wr_ranges.insert(0, self.outer_iters_range[idx])
            #     tmp_port_wr_stride.insert(0, 2)


            tmp_port_wr_ranges_iters = []
            tmp_port_wr_stride_iters = []
            tmp_wr_start_addr_iters = []
            
            for port_idx in range(self.adg_mem_bank):
                if port_idx >= len(self.buf_port_range):
                    tmp_wr_start_addr_iters.append(0)
                    tmp_port_wr_ranges_iters.append([])
                    tmp_port_wr_stride_iters.append([])
                    continue
                tmp_wr_start_addr_iters.append(0)
                tmp_port_wr_ranges_iters.append(tmp_port_wr_ranges)
                tmp_port_wr_stride_iters.append(tmp_port_wr_stride)
                
                
            if len(preload_outer_loop) < 1:
                self.wr_range.append(tmp_port_wr_ranges_iters)
                self.wr_stride.append(tmp_port_wr_stride_iters)
                self.wr_start_addr.append(tmp_wr_start_addr_iters)
            else:
                for lp, lp_range in preload_outer_loop_range.items():
                    for j in range(lp_range):
                        self.wr_range.append(tmp_port_wr_ranges_iters)
                        self.wr_stride.append(tmp_port_wr_stride_iters)
                        self.wr_start_addr.append(tmp_wr_start_addr_iters)
                        

            tmp_port_rd_ranges_iter = []
            tmp_port_rd_stride_iter = []
            tmp_port_rd_start_addr_iter = []

            tmp_spm_port_rd_ranges_iter = []

            for port_idx in range(self.adg_mem_bank):

                tmp_port_rd_ranges = []
                tmp_port_rd_stride = []
                
                for var, folding_size in self.folding_ratio.items():
                    if folding_size == 1:
                        continue
                    if self.buf_folding_replaction or var in self.buf_range:
                        tmp_port_rd_ranges.append(folding_size)
                        tmp_port_rd_stride.append(rd_stride)
                
                for idx in range(len(self.outer_iters)):
                    folding_size = 1
                    if self.outer_iters[idx] in self.folding_ratio:
                        folding_size = self.folding_ratio[self.outer_iters[idx]]
                    if(int(self.outer_iters_range[idx] // folding_size) == 1):
                        continue
                    if self.outer_iters[idx] in preload_outer_loop:
                        continue
                    if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
                        continue
                    iter_var = self.outer_iters[idx]
                    if (idx < self.stt_dim): # & self.tensor_iters_bool[idx]:
                        if(self.tensor_iters_bool[idx] == 1):
                            if iter_var in self.not_flatten_loop:
                                tmp_port_rd_ranges.insert(0, int(self.outer_iters_range[idx] // folding_size))
                                tmp_port_rd_stride.insert(0, 0)
                            else:
                                tmp_port_rd_ranges.append(int(self.outer_iters_range[idx] // folding_size))
                                tmp_port_rd_stride.append(rd_stride)
                            
                            # if iter_var in self.not_flatten_loop:
                            #     tmp_port_rd_ranges.insert(0, int(self.outer_iters_range[idx] // folding_size))
                            #     tmp_port_rd_stride.insert(0, 0)
                            # else:
                            #     if not (iter_var in self.space_loop):
                            #         tmp_port_rd_ranges.append(int(self.outer_iters_range[idx] // folding_size))
                            #         tmp_port_rd_stride.append(rd_stride)
                        else:
                            if (iter_var in self.stt_space_loop_var):
                                continue                            
                            tmp_port_rd_ranges.append(int(self.outer_iters_range[idx] // folding_size))
                            tmp_port_rd_stride.append(rd_stride)
                    else:
                        tmp_port_rd_ranges.append(self.outer_iters_range[idx])
                        tmp_port_rd_stride.append(rd_stride)
                
                
                tmp_spm_port_rd_ranges = tmp_port_rd_ranges.copy()
                # if (num_port > 1) & (len(self.not_flatten_loop) == 0):
                #     tmp_port_rd_ranges.insert(0, min(num_port, self.adg_mem_bank))
                #     tmp_port_rd_stride.insert(0, 0)

                if port_idx >= num_port:
                    tmp_spm_port_rd_ranges_iter.append([])
                    
                    tmp_port_rd_ranges_iter.append([])
                    tmp_port_rd_stride_iter.append([])
                    tmp_port_rd_start_addr_iter.append(0)
                    
                else:
                    tmp_spm_port_rd_ranges_iter.append(tmp_spm_port_rd_ranges)
                    
                    tmp_port_rd_ranges_iter.append(tmp_port_rd_ranges)
                    tmp_port_rd_stride_iter.append(tmp_port_rd_stride)
                    tmp_port_rd_start_addr_iter.append(0)
                    # if len(self.not_flatten_loop) > 0:
                    #     tmp_port_rd_start_addr_iter.append(0)
                    # else:
                    #     tmp_port_rd_start_addr_iter.append(-1 * port_offset * rd_stride *port_idx)

            if len(preload_outer_loop) < 1:
                self.rd_range_spm.append(tmp_spm_port_rd_ranges_iter)
                
                self.rd_range.append(tmp_port_rd_ranges_iter)
                self.rd_stride.append(tmp_port_rd_stride_iter)
                self.rd_start_addr.append(tmp_port_rd_start_addr_iter)
            else:
                for lp, lp_range in preload_outer_loop_range.items():
                    for _ in range(lp_range):
                        self.rd_range_spm.append(tmp_spm_port_rd_ranges_iter)

                        self.rd_range.append(tmp_port_rd_ranges_iter)
                        self.rd_stride.append(tmp_port_rd_stride_iter)
                        self.rd_start_addr.append(tmp_port_rd_start_addr_iter)
                    
            return True
        
        return False
            
    def get_port_cycle(self, preload_outer_loop):
        
        preload_outer_loop_range = {}
        for lp in preload_outer_loop:
            preload_outer_loop_range[lp] = self.outer_iters_range[self.outer_iters.index(lp)]

        all_folding_ratio = 16
        sum_folding_size = 1
        for num in list(self.folding_ratio.values()):
            sum_folding_size *= num
            all_folding_ratio *= num
        
        num_port = 1
        for idx in range(len(self.outer_iters)):
            if (self.outer_iters[idx] in self.space_loop) & self.tensor_iters_bool[idx] == 1:
                num_port = self.outer_iters_range[idx]
                break    
            
        actual_port = min(num_port, self.adg_mem_bank)
        ## -----------------------------------------------------------
        ## -----------------------------------------------------------
        ##                       preload buffer
        ## ----------------------------------------------------------- 
        if (not self.is_write) and self.is_preload:
            # tmp_outer_loop = []
            # for idx in range(self.outer_var_idx, len(self.tensor_iters_bool)):
            #     if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
            #         continue
            #     if(self.tensor_iters_bool[idx] == 1):
            #         tmp_outer_loop.append(self.outer_iters_range[idx])
                
            tmp_outer_loop = list(preload_outer_loop_range.values())
                
            if (len(tmp_outer_loop)) < 1:
                tmp_wr_cyc_stride_all = []
                tmp_wr_cyc_start_addr_all = []
                
                for bank_idx in range(self.adg_mem_bank):
                    is_first = True
                    first_dim_size = 1    

                    tmp_wr_cyc_stride = []
                    tmp_wr_cyc_start_addr = 0
                    
                    if bank_idx < len(self.buf_port_range):
                    
                        for var, folding_size in self.folding_ratio.items():
                            if folding_size == 1:
                                continue
                            if var in self.buf_range:
                                tmp_wr_cyc_stride.append(self.ub_rd_latency)
                                # break
                    
                        for var, var_range in self.buf_range.items():
                            folding_size = 1
                            if var in self.folding_ratio:
                                folding_size = self.folding_ratio[var]
                            if(int(var_range.extent.value // folding_size) == 1):
                                continue
                            if (var_range.extent.value == 1):
                                continue
                            if var in preload_outer_loop:
                                continue
                            if is_first:
                                is_first = False
                                first_dim_size = var_range.extent.value
                                tmp_wr_cyc_stride.append(self.ub_rd_latency)
                            else:
                                tmp_wr_cyc_stride.append(max(self.cyc_proc(int(self.one_iter_time // first_dim_size)), self.ub_rd_latency))
                        
                        tmp_wr_cyc_stride_all.append(tmp_wr_cyc_stride)
                        tmp_wr_cyc_start_addr_all.append(tmp_wr_cyc_start_addr)                        
                    else:
                        tmp_wr_cyc_stride_all.append([])
                        tmp_wr_cyc_start_addr_all.append(0)
                    
                self.wr_cyc_stride.append(tmp_wr_cyc_stride_all)
                self.wr_cyc_start_addr.append(tmp_wr_cyc_start_addr_all)
            else:
                for value in tmp_outer_loop:
                    for _ in range(value):
                        tmp_wr_cyc_stride_all = []
                        tmp_wr_cyc_start_addr_all = []
                    
                        for _ in range(len(self.buf_port_range)):
                            is_first = True
                            first_dim_size = 1    

                            tmp_wr_cyc_stride = []
                            tmp_wr_cyc_start_addr = 0
                                
                            for var, var_range in self.buf_range.items():
                                folding_size = 1
                                if var in self.folding_ratio:
                                    folding_size = self.folding_ratio[var]
                                if(int(var_range.extent.value // folding_size) == 1):
                                    continue
                                if (var_range.extent.value == 1):
                                    continue
                                if var in preload_outer_loop:
                                    continue
                                if is_first:
                                    is_first = False
                                    first_dim_size = var_range.extent.value
                                    tmp_wr_cyc_stride.append(self.ub_rd_latency)
                                else:
                                    tmp_wr_cyc_stride.append(max(self.cyc_proc(int(self.one_iter_time // first_dim_size)), self.ub_rd_latency))
                                
                            tmp_wr_cyc_stride_all.append(tmp_wr_cyc_stride)
                            tmp_wr_cyc_start_addr_all.append(tmp_wr_cyc_start_addr)
                                
                        self.wr_cyc_stride.append(tmp_wr_cyc_stride_all)
                        self.wr_cyc_start_addr.append(tmp_wr_cyc_start_addr_all)
                            
            # read schedule
            if len(tmp_outer_loop) < 1:
                
                tmp_rd_cyc_stride_all = []
                tmp_rd_cyc_start_addr_all = []
                    
                for bank_idx in range(len(self.buf_port_range)):
                    is_first_space = True
                    tmp_rd_cyc_stride = []
                    tmp_rd_cyc_start_addr = 0     
                    first_dim_size = 1     
                    
                    if bank_idx < len(self.buf_port_range):
                        
                        for var, folding_size in self.folding_ratio.items():
                            if folding_size == 1:
                                continue
                            if var in self.buf_range:
                                tmp_rd_cyc_stride.append(self.ub_rd_latency)
                                
                        for var, var_range in self.buf_range.items():
                            folding_size = 1
                            if var in self.folding_ratio:
                                folding_size = self.folding_ratio[var]
                            if(int(var_range.extent.value // folding_size) == 1):
                                continue
                            if not is_first_space:
                                tmp_rd_cyc_stride.append(self.cyc_proc(self.one_iter_time))                        
                            if is_first_space:
                                is_first_space = False
                                first_dim_size = var_range.extent.value
                        tmp_rd_cyc_start_addr = (sum_folding_size + 2) * self.ub_rd_latency if sum_folding_size > 1 else (first_dim_size + 2) * self.ub_rd_latency

                        tmp_rd_cyc_stride_all.append(tmp_rd_cyc_stride)
                        tmp_rd_cyc_start_addr_all.append(tmp_rd_cyc_start_addr)
                    else:
                        tmp_rd_cyc_stride_all.append([])
                        tmp_rd_cyc_start_addr_all.append(0)
                        
                self.rd_cyc_stride.append(tmp_rd_cyc_stride_all)
                self.rd_cyc_start_addr.append(tmp_rd_cyc_start_addr_all)
            else:
                for value in tmp_outer_loop:
                    for _ in range(value):
                        tmp_rd_cyc_stride_all = []
                        tmp_rd_cyc_start_addr_all = []                            
                        
                        for _ in range(len(self.buf_port_range)):
                            is_first_space = True
                            tmp_rd_cyc_stride = []
                            tmp_rd_cyc_start_addr = []                                
                            for var, var_range in self.buf_range.items():
                                if not is_first_space:
                                    tmp_rd_cyc_stride.append(self.cyc_proc(self.one_iter_time))                                  
                                if is_first_space:
                                    is_first_space = False
                            tmp_rd_cyc_start_addr = self.cyc_proc((sum_folding_size + 2) * self.ub_rd_latency if sum_folding_size > 1 else (first_dim_size + 2) * self.ub_rd_latency)
                            tmp_rd_cyc_stride_all.append(tmp_rd_cyc_stride)
                            tmp_rd_cyc_start_addr_all.append(tmp_rd_cyc_start_addr)
                        self.rd_cyc_stride.append(tmp_rd_cyc_stride_all)
                        self.rd_cyc_start_addr.append(tmp_rd_cyc_start_addr_all)
            return True
        
        
        
        ## -----------------------------------------------------------
        ## -----------------------------------------------------------
        ##                            read buffer
        ## -----------------------------------------------------------
        if (not self.is_write):
            # space_rd_wr_stride = self.ub_rd_latency
            space_wr_stride = self.ub_rd_latency
            if num_port > self.adg_mem_bank:
                space_rd_stride = self.ub_rd_latency * 4 
            else:
                space_rd_stride = self.ub_rd_latency
                        
            if self.one_iter_time >= self.compute_start_cycle_min:
                time_wr_stride = self.cyc_proc(max(self.one_iter_time - self.compute_start_cycle_min, self.ub_rd_latency))
            else:
                time_wr_stride = self.ub_rd_latency
            if self.one_iter_time >= self.compute_start_cycle_min:
                time_rd_stride = self.cyc_proc(self.one_iter_time + self.ub_rd_latency * all_folding_ratio) #+ self.ub_rd_latency * 2 * sum_folding_size) 
            else:
                time_rd_stride = self.cyc_proc(self.compute_start_cycle_min + self.ub_rd_latency * all_folding_ratio + self.ub_rd_latency * sum_folding_size) 
            
            # if all_folding_ratio > 1:
            time_wr_stride = self.cyc_proc(max(time_rd_stride - self.compute_start_cycle_min, self.ub_rd_latency))
            
            tmp_wr_cyc_stride = []
            tmp_wr_cyc_start_addr = 0


            for var, folding_size in self.folding_ratio.items():
                if folding_size == 1:
                    continue
                if self.buf_folding_replaction or (var in self.buf_range):
                    tmp_wr_cyc_stride.append(space_wr_stride)
                # tmp_wr_cyc_stride.append(space_wr_stride)

            is_first = True
            for idx in range(len(self.outer_iters)):
                folding_size = 1
                if self.outer_iters[idx] in self.folding_ratio:
                    folding_size = self.folding_ratio[self.outer_iters[idx]]
                if(int(self.outer_iters_range[idx] // folding_size) == 1):
                    continue
                if self.outer_iters[idx] in preload_outer_loop:
                    continue
                if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
                    continue
                iter_var = self.outer_iters[idx]
                if(idx < self.stt_dim): # & (self.tensor_iters_bool[idx] == 1)):
                    if(iter_var in self.space_loop):
                        tmp_wr_cyc_stride.append(space_wr_stride)
                    else:
                        # if(self.tensor_iters_bool[idx] == 1):
                        #     tmp_wr_cyc_stride.append(time_wr_stride)
                        if (self.outer_iters[idx] in self.stt_space_loop_var):
                            continue
                        tmp_wr_cyc_stride.append(time_wr_stride)
                else:
                    tmp_wr_cyc_stride.append(time_wr_stride)
                            
            num_port = 1
            for idx in range(len(self.outer_iters)):
                if (self.outer_iters[idx] in self.space_loop) & self.tensor_iters_bool[idx] == 1:
                    num_port = self.outer_iters_range[idx]
                    break
                
            assert num_port == len(self.buf_port_range)
            
            wr_cyc_stride_iter = []
            wr_cyc_start_addr_iter = []
            
            for port_idx in range(self.adg_mem_bank):
                if port_idx >= num_port:
                    wr_cyc_stride_iter.append([])
                    wr_cyc_start_addr_iter.append(0)
                    continue
                wr_cyc_stride_iter.append(tmp_wr_cyc_stride)
                # if num_port < num_port:
                #     wr_cyc_start_addr_iter.append(self.ub_rd_latency)
                # else:
                wr_cyc_start_addr_iter.append(tmp_wr_cyc_start_addr)
            
            rd_cyc_stride_iter = []
            rd_cyc_start_addr_iter = []
            
            for port_idx in range(self.adg_mem_bank):
                
                if port_idx >= num_port:
                    rd_cyc_stride_iter.append([])
                    rd_cyc_start_addr_iter.append(0)
                    continue
                    
                tmp_rd_cyc_stride = []
                tmp_rd_cyc_start_addr = 0
                                    
                for var, folding_size in self.folding_ratio.items():
                    if folding_size == 1:
                        continue
                    if self.buf_folding_replaction or (var in self.buf_range):
                        tmp_rd_cyc_stride.append(space_rd_stride)
                    # tmp_rd_cyc_stride.append(space_rd_stride)
                    
                for idx in range(len(self.outer_iters)):
                    
                    folding_size = 1
                    if self.outer_iters[idx] in self.folding_ratio:
                        folding_size = self.folding_ratio[self.outer_iters[idx]]
                    if(int(self.outer_iters_range[idx] // folding_size) == 1):
                        continue
                    if self.outer_iters[idx] in preload_outer_loop:
                        continue
                    if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
                        continue
                    if (self.outer_iters[idx] in self.space_loop) & self.tensor_iters_bool[idx] == 1:
                        continue
                    else:
                        if(idx < self.stt_dim):
                            if (self.outer_iters[idx] in self.stt_space_loop_var):
                                continue
                            tmp_rd_cyc_stride.append(time_rd_stride)
                        else:
                            tmp_rd_cyc_stride.append(time_rd_stride)
                    
                if sum_folding_size > 1:
                    rd_cyc_start_addr = self.cyc_proc((self.max_num_port*2) * self.ub_rd_latency + max(list(self.folding_start.values())) * self.ub_rd_latency)
                else:
                    rd_cyc_start_addr = self.cyc_proc((self.max_num_port*2) * self.ub_rd_latency + self.folding_start[str(port_idx)])  #+ port_idx * self.ub_rd_latency #max(list(self.folding_start.values()))
                
                # rd_cyc_start_addr = (num_port*2) * self.ub_rd_latency + self.folding_start[str(port_idx)] + port_idx

                rd_cyc_stride_iter.append(tmp_rd_cyc_stride)
                rd_cyc_start_addr_iter.append(rd_cyc_start_addr)
        
            if( len(preload_outer_loop) < 1):
                self.wr_cyc_stride.append(wr_cyc_stride_iter)
                self.wr_cyc_start_addr.append(wr_cyc_start_addr_iter)
            
                self.rd_cyc_stride.append(rd_cyc_stride_iter)
                self.rd_cyc_start_addr.append(rd_cyc_start_addr_iter)
            else:
                for lp, lp_range in preload_outer_loop_range.items():
                    for _ in range(lp_range):
                        self.wr_cyc_stride.append(wr_cyc_stride_iter)
                        self.wr_cyc_start_addr.append(wr_cyc_start_addr_iter)
                    
                        self.rd_cyc_stride.append(rd_cyc_stride_iter)
                        self.rd_cyc_start_addr.append(rd_cyc_start_addr_iter)
            return True

        
        
        
        ## -----------------------------------------------------------
        ## -----------------------------------------------------------
        ##                        write buffer
        ## -----------------------------------------------------------
        if(self.is_write):
            num_port = 1
            for idx in range(len(self.outer_iters)):
                if (self.outer_iters[idx] in self.space_loop) & self.tensor_iters_bool[idx] == 1:
                    num_port = self.outer_iters_range[idx]
                    break    
            
            actual_port = min(num_port, self.adg_mem_bank)
            
            if num_port > self.adg_mem_bank:
                space_wr_stride = self.cyc_proc(self.ub_rd_latency*4)
            else:
                space_wr_stride = self.ub_rd_latency
                
            if self.one_iter_time >= self.compute_start_cycle_min:
                time_wr_stride = self.cyc_proc(self.one_iter_time + self.ub_rd_latency * all_folding_ratio)
            else:
                time_wr_stride = self.ub_rd_latency
            
            wr_cyc_stride_iter = []
            wr_cyc_start_addr_iter = []
            
            for port_idx in range(self.adg_mem_bank):
                if port_idx >= num_port:
                    wr_cyc_stride_iter.append([])
                    wr_cyc_start_addr_iter.append(0)
                    continue
                
                tmp_wr_cyc_stride = []
                tmp_wr_cyc_start_addr = 0
                
                for var, folding_size in self.folding_ratio.items():
                    if folding_size == 1:
                        continue
                    if var in self.buf_range:
                        tmp_wr_cyc_stride.append(space_wr_stride)
                
                is_first_space_loop = True
                for idx in range(len(self.outer_iters)):
                    folding_size = 1
                    if self.outer_iters[idx] in self.folding_ratio:
                        folding_size = self.folding_ratio[self.outer_iters[idx]]
                    if(int(self.outer_iters_range[idx] // folding_size) == 1):
                        continue
                    
                    if self.outer_iters[idx] in preload_outer_loop:
                        continue
                    if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
                        continue
                    iter_var = self.outer_iters[idx]
                    if (idx < self.stt_dim):
                        if self.tensor_iters_bool[idx]:
                            if (iter_var in self.space_loop) & is_first_space_loop:
                                is_first_space_loop = False
                                continue
                            if (iter_var in self.space_loop):
                                tmp_wr_cyc_stride.append(space_wr_stride)
                            else:
                                tmp_wr_cyc_stride.append(self.cyc_proc(self.one_iter_time))
                        else:
                            if (iter_var in self.stt_space_loop_var):
                                continue
                            tmp_wr_cyc_stride.append(self.cyc_proc(self.one_iter_time))
                    else:
                        tmp_wr_cyc_stride.append(self.cyc_proc(self.one_iter_time))
                    
                port_cb = self.buf_port_range[port_idx]
                tmp_wr_cyc_start_addr = self.ub_rd_latency # + self.one_iter_time # (port_cb[0].min_value+1)*self.one_iter_time
                
                wr_cyc_stride_iter.append(tmp_wr_cyc_stride)
                wr_cyc_start_addr_iter.append(tmp_wr_cyc_start_addr)



            if num_port > self.adg_mem_bank: # is folding
                space_rd_spm_stride_cyc = self.cyc_proc(self.ub_rd_latency * 4)
            else:
                space_rd_spm_stride_cyc = self.ub_rd_latency
            space_rd_stride_cyc = self.cyc_proc(space_rd_spm_stride_cyc * actual_port) if (actual_port > 1) & (len(self.not_flatten_loop) == 0) else space_rd_spm_stride_cyc


            if self.one_iter_time >= self.compute_start_cycle_min:
                rd_spm_stride_cyc_0 = self.cyc_proc(max((self.one_iter_time + self.ub_rd_latency * all_folding_ratio) - self.compute_start_cycle_min, self.ub_rd_latency))
                rd_spm_stride_cyc_1 = self.cyc_proc(self.one_iter_time + self.ub_rd_latency * all_folding_ratio) 
            else:
                rd_spm_stride_cyc_0 = self.cyc_proc(self.one_iter_time - num_port * self.ub_rd_latency)
                # tmp_1 = self.compute_start_cycle_min + self.ub_rd_latency * all_folding_ratio
                tmp_2 = self.compute_start_cycle_min + self.ub_rd_latency * all_folding_ratio - num_port * self.ub_rd_latency
                rd_spm_stride_cyc_1 = self.cyc_proc(tmp_2)

            if (actual_port > 1) & (len(self.not_flatten_loop) == 0):
                if num_port > self.adg_mem_bank:
                    rd_stride_cyc_0 = self.cyc_proc(rd_spm_stride_cyc_1 + space_rd_spm_stride_cyc)
                    rd_stride_cyc_1 = self.cyc_proc(rd_spm_stride_cyc_1 + space_rd_spm_stride_cyc)
                else:
                    rd_stride_cyc_0 = self.cyc_proc((rd_spm_stride_cyc_0 + self.ub_rd_latency)* actual_port)
                    rd_stride_cyc_1 = self.cyc_proc(rd_spm_stride_cyc_1 * actual_port)
            else:
                if num_port > self.adg_mem_bank:
                    rd_stride_cyc_0 = self.cyc_proc(space_rd_spm_stride_cyc)
                    rd_stride_cyc_1 = self.cyc_proc(rd_spm_stride_cyc_1)
                else:
                    rd_stride_cyc_0 = rd_spm_stride_cyc_0 
                    rd_stride_cyc_1 = rd_spm_stride_cyc_1

            tmp_rd_cyc_spm_stride = []
            tmp_rd_cyc_spm_start_addr = self.ub_rd_latency * 6 # self.one_iter_time
            
            tmp_rd_cyc_stride = []
            tmp_rd_cyc_start_addr = self.ub_rd_latency * 6 # self.one_iter_time


            for var, folding_size in self.folding_ratio.items():
                if folding_size == 1:
                    continue
                if self.buf_folding_replaction or (var in self.buf_range):
                    tmp_rd_cyc_spm_stride.append(space_rd_spm_stride_cyc)
                    tmp_rd_cyc_stride.append(space_rd_stride_cyc)

            for idx in range(len(self.outer_iters)):
                folding_size = 1
                if self.outer_iters[idx] in self.folding_ratio:
                    folding_size = self.folding_ratio[self.outer_iters[idx]]
                if(int(self.outer_iters_range[idx] // folding_size) == 1):
                    continue
                if self.outer_iters[idx] in preload_outer_loop:
                    continue
                if (self.outer_iters_range[idx] == 1) or (self.outer_iters_range[idx] == 0):
                    continue
                iter_var = self.outer_iters[idx]
                if(idx < self.outer_var_idx):
                    if(self.tensor_iters_bool[idx] == 1):
                        if (iter_var in self.space_loop):
                            if num_port > self.adg_mem_bank:
                                tmp_rd_cyc_stride.append(rd_stride_cyc_0)
                                tmp_rd_cyc_spm_stride.append(space_rd_spm_stride_cyc)
                            else:
                                tmp_rd_cyc_stride.append(rd_stride_cyc_0)
                                tmp_rd_cyc_spm_stride.append(rd_spm_stride_cyc_0)
                            # if iter_var in self.not_flatten_loop:
                            #     if num_port > self.adg_mem_bank:
                            #         tmp_rd_cyc_stride.append(rd_stride_cyc_0)
                            #     else:
                            #         tmp_rd_cyc_stride.append(rd_stride_cyc_0)
                            # if num_port > self.adg_mem_bank:
                            #     tmp_rd_cyc_spm_stride.append(space_rd_spm_stride_cyc)
                            # else:
                            #     tmp_rd_cyc_spm_stride.append(rd_spm_stride_cyc_0)
                        else:
                            tmp_rd_cyc_stride.append(rd_stride_cyc_1)
                            tmp_rd_cyc_spm_stride.append(rd_spm_stride_cyc_1)
                    else:
                        if (iter_var in self.stt_space_loop_var):
                            continue
                        tmp_rd_cyc_stride.append(rd_stride_cyc_1)
                        tmp_rd_cyc_spm_stride.append(rd_spm_stride_cyc_1)
                else:
                    tmp_rd_cyc_stride.append(rd_stride_cyc_1)
                    tmp_rd_cyc_spm_stride.append(rd_spm_stride_cyc_1)

            tmp_rd_cyc_stride_iter = []
            tmp_rd_cyc_start_addr_iter = []
            
            tmp_rd_cyc_spm_stride_iter = []
            tmp_rd_cyc_spm_start_addr_iter = []
            
            for port_idx in range(self.adg_mem_bank):
                if port_idx >= num_port:
                    tmp_rd_cyc_stride_iter.append([])
                    tmp_rd_cyc_start_addr_iter.append(0)
                tmp_rd_cyc_stride_iter.append(tmp_rd_cyc_stride)

                if (num_port > 1) & (len(self.not_flatten_loop) == 0):
                    if num_port > self.adg_mem_bank:
                        tmp_rd_cyc_start_addr = self.ub_rd_latency * 6 + port_idx * space_rd_stride_cyc
                    else:
                        tmp_rd_cyc_start_addr = self.ub_rd_latency * 6 + port_idx * rd_spm_stride_cyc_0 # rd_stride_cyc_0

                tmp_rd_cyc_start_addr_iter.append(tmp_rd_cyc_start_addr)

                tmp_rd_cyc_spm_stride_iter.append(tmp_rd_cyc_spm_stride)
                tmp_rd_cyc_spm_start_addr_iter.append(tmp_rd_cyc_spm_start_addr)

            if( len(preload_outer_loop) < 1):
                self.wr_cyc_stride.append(wr_cyc_stride_iter)
                self.wr_cyc_start_addr.append(wr_cyc_start_addr_iter)

                self.rd_cyc_stride.append(tmp_rd_cyc_stride_iter)
                self.rd_cyc_start_addr.append(tmp_rd_cyc_start_addr_iter)
                
                self.rd_cyc_spm_stride.append(tmp_rd_cyc_spm_stride_iter)
                self.rd_cyc_spm_start_addr.append(tmp_rd_cyc_spm_start_addr_iter)
            else:
                for lp, lp_range in preload_outer_loop_range.items():
                    for j in range(lp_range):
                        self.wr_cyc_stride.append(wr_cyc_stride_iter)
                        self.wr_cyc_start_addr.append(wr_cyc_start_addr_iter)
                    
                        self.rd_cyc_stride.append(tmp_rd_cyc_stride_iter)
                        self.rd_cyc_start_addr.append(tmp_rd_cyc_start_addr_iter)
                        
                        self.rd_cyc_spm_stride.append(tmp_rd_cyc_spm_stride_iter)
                        self.rd_cyc_spm_start_addr.append(tmp_rd_cyc_spm_start_addr_iter)
            return True
        return False
    
    def get_port_cycle_info(self):

        def check_Pattrn(lst):
            
            if len(lst) != len(set(lst)):
                return 1
            
            is_increasing = all(lst[i] <= lst[i+1] for i in range(len(lst)-1))
            if is_increasing:
                return 2
            else:
                return 3

        bank_order = {}
        bank_op_order = {}
        for edge, time in self.buf_time.items():
            op_order = edge[1]
            name_bankId_logicBankId = edge[0].split(".") # name.bank_id.logic_bank_id
            bankId = name_bankId_logicBankId[1]
            logicBankId = name_bankId_logicBankId[2]
            if bankId not in bank_order:
                bank_order[bankId] = []
            if bankId not in bank_op_order:
                bank_op_order[bankId] = []
            if (op_order not in bank_op_order[bankId]):
                bank_order[bankId].append((logicBankId, time))
                bank_op_order[bankId].append(op_order)
        
        
        
        folding_stride = {}
        folding_start = {}
        folding_size = {}
        time_size = {}

        for var, size in self.folding_ratio.items():
            if var in self.buf_range:
                folding_size[var] = size
            else:
                time_size[var] = size

        if len(time_size) == 0: # is preload
            for var, size in time_size.items():
                folding_stride[var] = self.ub_rd_latency
            
            for bank_idx, time in bank_order.items():
                time_list = [item[1] for item in time]
                folding_start[bank_idx] = min(time_list)

                delta = []
                if len(time) == 1:
                    delta = [min(self.ub_rd_latency, time_list[0])]
                else:
                    for idx in range(1, len(time_list)):
                        delta.append(min(self.ub_rd_latency, abs(time_list[idx] - time_list[idx-1])))
                    
                for var, size in folding_size.items():
                    if var not in folding_stride:
                        folding_stride[var] = 0
                    folding_stride[var] = min(delta)
            
        elif len(time_size) == 1:
            
            pattern = {}
            for bankId, logicBankIds in bank_order.items():
                logicBankIdsPattrn = logicBankIds[0:list(time_size.values())[0]]
                pattern[bankId] = check_Pattrn(logicBankIdsPattrn)
                
            assert len(set(pattern.values())) == 1, "The mode of reading data from each port should be consistent, but it is inconsistent at this time, please check the P&R"
            
            if list(set(pattern.values()))[0] == 1: # repeating pattern
                tmp_folding_ratio = {}
                for var, size in time_size.items():
                    tmp_folding_ratio[var] = size
                for var, size in folding_size.items():
                    tmp_folding_ratio[var] = size
                self.folding_ratio = tmp_folding_ratio
                
                for bank_idx, time in bank_order.items():
                    time_list = [item[1] for item in time]
                    folding_start[bank_idx] = min(time_list)

                    delta = []
                    if len(time) == 1:
                        delta = [max(self.ub_rd_latency, time_list[0])]
                    else:
                        for idx in range(1, len(time)):
                            delta.append(min(self.ub_rd_latency, abs(time_list[idx] - time_list[idx-1])))
                    
                    for var, size in folding_size.items():
                        if var not in folding_stride:
                            folding_stride[var] = 0
                        folding_stride[var] = min(delta)
                        
                    for var, size in time_size.items():
                        if var not in folding_stride:
                            folding_stride[var] = 0
                        folding_stride[var] = max(self.ub_rd_latency, abs(min(time_list) - folding_stride[var]))
                    
                    
            elif list(set(pattern.values()))[0] == 2: # traverse folded banks
                tmp_folding_ratio = {}
                for var, size in folding_size.items():
                    tmp_folding_ratio[var] = size
                for var, size in time_size.items():
                    tmp_folding_ratio[var] = size
                self.folding_ratio = tmp_folding_ratio
            
                for bank_idx, time in bank_order.items():
                    time_list = [item[1] for item in time]
                    folding_start[bank_idx] = min(time_list)

                    delta = []
                    if len(time) == 1:
                        delta = [self.ub_rd_latency]
                    else:
                        for idx in range(1, len(time)):
                            delta.append(max(self.ub_rd_latency, abs(time_list[idx] - time_list[idx-1])))
                    
                    for var, size in time_size.items():
                        if var not in folding_stride:
                            folding_stride[var] = 0
                        folding_stride[var] = min(delta)
                        
                    for var, size in folding_size.items():
                        if var not in folding_stride:
                            folding_stride[var] = 0
                        folding_stride[var] = max(self.ub_rd_latency, abs(min(time_list) - folding_stride[var]))

            else:
                LOG.log("error", "Traversing from large to small by bank ID is not supported.")
            
                
        elif len(time_size) == 2: # no floding
            for var, size in time_size.items():
                folding_stride[var] = self.ub_rd_latency
            folding_start[str(0)] = min(list(self.buf_time.values()))
            
        else:
            LOG.log("error", "There are at most two folded vars, and the maximum number of shared banks by buf is 2, but currently it is {}".format(len(self.folding_ratio)-len(time_size)))
        
        self.folding_start = folding_start
        self.folding_stride = folding_stride

        LOG.log("info", "{} \n\tfolding_start: {}\n\tfolding_stride: {}".format(self.buf_name, dict2str(folding_start), dict2str(folding_stride)))
        return 0   
                
                
    def dump(self):
        # LOG.log("subtitle", "Affine Access Module Configure")
        info_ = (
            f'\n\tbuffer name: {self.buf_name}\t adg_port: {self.adg_port}'
            f'\tbuffer type: {"Write" if self.is_write else "Read" if not self.is_preload else "PreLoad"}\n'
            f'{"Range: ":>30}{self.outer_iters_range}\n'
            f'{"tensor iter: ":>30}{self.tensor_iters}\n'
            f'{"reuse vector: ":>30}{self.reuse_vec}\n'
            f'{"buffer iter: ":>30}{list(self.buf_range.keys())}\n'
            f'{"stt tensor iter: ":>30}{self.stt_tensor_iters}\t{self.stt_tensor_iters_range}\n'
            f'{"wr_range: ":>30}{self.wr_range}\n'
            f'{"wr_stride: ":>30}{self.wr_stride}\n'
            f'{"wr_start_addr: ":>30}{self.wr_start_addr}\n'
            f'{"wr_cyc_stride: ":>30}{self.wr_cyc_stride}\n'
            f'{"wr_cyc_start_addr: ":>30}{self.wr_cyc_start_addr}\n'
            f'{"rd_range: ":>30}{self.rd_range}\n'
            f'{"rd_stride: ":>30}{self.rd_stride}\n'
            f'{"rd_start_addr: ":>30}{self.rd_start_addr}\n'
            f'{"rd_cyc_stride: ":>30}{self.rd_cyc_stride}\n'
            f'{"rd_cyc_start_addr: ":>30}{self.rd_cyc_start_addr}\n'
            f'{"instrin_access_ptr: ":>30}{self.port_access_ptr}\n'
            f'{"spm_addr_gen_range: ":>30}{self.spm_addr_gen_range}\n'
            f'{"spm_addr_gen_stride: ":>30}{self.spm_addr_gen_stride}\n'
            f'{"spm_addr_gen_start_addr: ":>30}{self.spm_addr_gen_start_addr}\n'
            f'{"port_sel_rang: ":>30}{self.port_sel_rang}\n'
            f'{"port_sel_stride: ":>30}{self.port_sel_stride}\n'
            f'{"port_sel_start_addr: ":>30}{self.port_sel_start_addr}\n'
        )
        if self.is_write:
            info_ += ( f'{"spm_wr_cyc_stride: ":>30}{self.rd_cyc_spm_stride}\n'
                       f'{"spm_wr_cyc_start_addr: ":>30}{self.rd_cyc_spm_start_addr}\n'
                    )
        elif (not self.is_write) and self.is_preload:
            info_ += ( f'{"spm_rd_cyc_stride: ":>30}{self.wr_cyc_stride}\n'
                       f'{"spm_rd_cyc_start_addr: ":>30}{self.wr_cyc_start_addr}\n'
                    )
        else:
            info_ += ( f'{"spm_rd_cyc_stride: ":>30}{self.rd_cyc_stride}\n'
                       f'{"spm_rd_cyc_start_addr: ":>30}{self.rd_cyc_start_addr}\n'
                    )
        return info_