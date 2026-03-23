import tvm
import tvm.testing
from tvm.script import tir as T
from tvm import tir
from rsat import transform
import numpy as np
from rsat.build_module import *
import rsat
from rsat.environment import get_env
from tvm.contrib import utils
from tvm import rpc
from rsat.testing import simulator

intrin = "GEMM_2x2X2_f32_OS"
intrin_i = 2
intrin_j = 2
intrin_k = 2

# processing element data_width = 64
# dtype is float32 
cache_line = 2 # 64 // 32

rsat_size_i = 2
rsat_size_j = 2

def index_share_inp1(m,n):
    return m // rsat_size_i, m % rsat_size_i, n // rsat_size_j, n % rsat_size_j
    # return m,n

def index_share_inp2(m,n):
    return m // rsat_size_i, m % rsat_size_i, n // rsat_size_j, n % rsat_size_j
    # return m,n

def index_share_out1(m,n):
    return m // rsat_size_i, m % rsat_size_i, n // rsat_size_j, n % rsat_size_j
    # return m,n


@T.prim_func
def matmul(
    A: T.Buffer((32, 32), "float32"),
    B: T.Buffer((32, 32), "float32"),
    C: T.Buffer((32, 32), "float32"),
) -> None:
    T.func_attr({"global_symbol": "main", "tir.noalias": True})
    for i, j, k in T.grid(32, 32, 32):
        with T.block("C"):
            vi, vj, vk = T.axis.remap("SSR", [i, j, k])
            with T.init():
                C[vi, vj] = T.float32(0)
            C[vi, vj] = C[vi, vj] + A[vi, vk] * B[vj, vk]

def cache_write_and_coop(sch, block, write_idx, write_loc, storage_scope, index_map):
    write_cache = sch.cache_write(block, write_idx, storage_scope=storage_scope)
    # sch.transform_layout(write_cache, ("write", 0), index_map, pad_value=tvm.tir.const(0, "float32"))
    sch.reverse_compute_at(write_cache, write_loc)
    outer0, outer1 = sch.get_loops(block=write_cache)[-2:]
    f_1, f_2  = sch.split(outer1, factors=[None,2])
    block_mm = sch.blockize(outer0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    return write_cache

def cache_read_and_coop_fetch(sch, block, read_idx, read_loc, storage_scope, index_map):
    read_cache = sch.cache_read(block=block, read_buffer_index=read_idx, storage_scope=storage_scope)
    sch.transform_layout(read_cache, ("read", 0), index_map, pad_value=tvm.tir.const(0, "float32"))
    sch.compute_at(block=read_cache, loop=read_loc)
    inner0, inner1 = sch.get_loops(block=read_cache)[-2:]
    f_1, f_2  = sch.split(inner1, factors=[None,2])
    block_mm = sch.blockize(inner0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    return sch

def single_tile_block(sch,
                tile_share_x,
                tile_share_y,
                tile_cache_k,
                tile_local_y,
                tile_local_x,
                tile_k):
    i, j, k = sch.get_loops("C")
    i0, i_c = sch.split(i, factors=[None, tile_local_y])
    j0, j_c = sch.split(j, factors=[None, tile_local_x])
    k0, k_c = sch.split(k, factors=[None, tile_k])
    sch.reorder(i0, j0, k0, i_c, j_c, k_c)
    block_mm = sch.blockize(i_c)
    # nthread = tile_local_y * tile_local_x
    i0, i1 = sch.split(i0, factors=[None, tile_share_x])
    j0, j1 = sch.split(j0, factors=[None, tile_share_y])
    k0, k1 = sch.split(k0, factors=[None, tile_cache_k])
    sch.annotate(k1, "cache_line", 1)
    # # sch.vectorize(k1)
    sch.reorder(i0, j0, i1, j1, k0, k1)
    # sch.annotate(i0, "pragma_trim_loop", "1")
    # sch.annotate(j0, "pragma_trim_loop", "1")
    cache_read_and_coop_fetch(sch, block_mm, 0, i1, "shared.inp1", index_share_inp1)
    cache_read_and_coop_fetch(sch, block_mm, 1, i1, "shared.inp2", index_share_inp2)
    cache_write_and_coop(sch, block_mm, 0, i0, "shared.out1", index_share_out1)
    
    sch.decompose_reduction(block_mm, k0)
    sch.tensorize(block_mm, "GEMM_2x2X2_f32_OS")
    block_kk = sch.blockize(k0)
    # outer0 = sch.get_loops(block=block_kk)
    # block_mm = sch.blockize(outer0[0])
    sch.annotate(block_kk, "pragma_aff",1)
    return sch

    
def transformed(mod):
    seq = tvm.transform.Sequential(
        [
            tvm.tir.transform.ConvertBlocksToOpaque(),
            tvm.tir.transform.LowerMatchBuffer(),
            tvm.tir.transform.LowerOpaqueBlock()
        ]
    )
    mod = seq(mod)
    return mod

def test_single_tile_block():
    func = matmul
    sch = tir.Schedule(func, debug_mask="all")
    sch = single_tile_block(sch, 2, 2, cache_line, intrin_i, intrin_j, intrin_k)
    sch.mod.show()
    mod = transform.AddInitAttrStmt()(sch.mod)
    print(mod)
    mod1 = transformed(mod)
    print(mod1)  


if __name__ == "__main__":
    # test_local()
    # test_share_local()
    # test_tensorize()
    # test_add()
    test_single_tile_block()