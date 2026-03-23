from __future__ import absolute_import, print_function
import os

import tvm
import tvm.testing
from tvm.script import tir as T
from tvm import tir
import tvm
from tvm import tir
from tvm.script import tir as T

from rsat.utils import *
from rsat import transform
import numpy as np
from rsat.build_module import *
import rsat
from rsat import intrin
from rsat.environment import get_env
from tvm.contrib import utils
from tvm import rpc
from rsat.testing.utils import transformed
from rsat import program_fpga, reconfig_runtime

N = 1
H = 16
W = 8
C = 32
RC = 32
RH = 3
RW = 3

def get_conv2d():
    @T.prim_func
    def conv2d(InputTensor: T.Buffer((N, RH + H - 1, RW + W - 1, RC), "int32"), 
             Weights: T.Buffer((RH, RW, RC, C), "int32"), 
             compute: T.Buffer((N, H, W, C), "int32")) -> None:
        # function attr dict
        T.func_attr({"global_symbol": "main", "tir.noalias": True})
        # body
        # with T.block("root")
        for i0, i1, i2, i3, i4, i5, i6 in T.grid(N, H, W, C, RC, RH, RW):
            with T.block("compute"):
                n, h, w, c, rc, rh, rw = T.axis.remap("SSSSRRR", [i0, i1, i2, i3, i4, i5, i6])
                T.reads(InputTensor[n, h + rh, w + rw, rc], Weights[rh, rw, rc, c])
                T.writes(compute[n, h, w, c])
                with T.init():
                    compute[n, h, w, c] = T.int32(0)
                compute[n, h, w, c] = compute[n, h, w, c] + InputTensor[n, h + rh, w + rw, rc] * Weights[rh, rw, rc, c]
    return conv2d

def schedule(sch, is_intrin = True):
    
    compute = sch.get_block("compute")
    batch, height, width, channel, reduce_channel, reduce_height, reduce_width = sch.get_loops("compute")
    h_outer, h_inner = sch.split(height, [None, 8])
    w_outer, w_inner = sch.split(width, [None, 4])
    w_inner_outer, w_inner_inner = sch.split(w_inner, [2, 2])
    c_outer, c_inner = sch.split(channel, [None, 32])
    sch.reorder(
        batch,
        h_outer,
        w_outer,
        c_outer,
        h_inner,
        w_inner_outer,
        reduce_height,
        reduce_width,
        reduce_channel,
        c_inner,
        w_inner_inner,
    )
    sch.decompose_reduction(compute, w_outer)
    block_mm = sch.blockize(reduce_height)


    read_cache_input = sch.cache_read(block=block_mm, read_buffer_index=1, storage_scope="shared.inp1")
    sch.compute_at(read_cache_input, w_outer)
    
    read_cache_weight = sch.cache_read(block=block_mm, read_buffer_index=2, storage_scope="shared.inp2")
    sch.compute_at(read_cache_weight, c_outer)
    
    write_cache = sch.cache_write(compute, 0, storage_scope="shared.out1")
    # sch.transform_layout(write_cache, ("write", 0), index_map, pad_value=tvm.tir.const(0, "int32"))
    sch.reverse_compute_at(write_cache, reduce_height)
    # outer0, outer1 = sch.get_loops(block=write_cache)[-2:]
    # f_1, f_2  = sch.split(outer1, factors=[None,2])
    # block_mm = sch.blockize(outer0)
    # sch.annotate(block_mm, "pragma_dma_copy",1)
    # return write_cache
    # ci_wii = s.fuse(ci, wii)
    # s.vectorize(ci_wii)
    return sch

def run_mod():
    func = get_conv2d()
    sch = tir.Schedule(func, debug_mask="all")
    sch = schedule(sch, is_intrin=True)
    mod = sch.mod
    print(mod)
    print(transformed(mod))

if __name__ == "__main__":
    run_mod()

      