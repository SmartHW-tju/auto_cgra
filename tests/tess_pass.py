from __future__ import absolute_import, print_function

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

intrin = "PASS_2x2X2_32"
intrin_i = 2
intrin_j = 2
intrin_k = 2

# processing element data_width = 64
# dtype is int32 
cache_line = 2 # 64 // 32

rsat_size_i = 2
rsat_size_j = 2

def index_share_inp1(m,n):
    return m // rsat_size_i, m % rsat_size_i, n // rsat_size_j, n % rsat_size_j
    # return m,n

def index_share_out1(m,n):
    return m // rsat_size_i, m % rsat_size_i, n // rsat_size_j, n % rsat_size_j
    # return m,n


@T.prim_func
def matmul(
    A: T.Buffer((4, 4), "int32"),
    C: T.Buffer((4, 4), "int32"),
) -> None:
    T.func_attr({"global_symbol": "main", "tir.noalias": True})
    for i, j in T.grid(4, 4):
        with T.block("C"):
            vi, vj = T.axis.remap("SS", [i, j])
            C[vi, vj] = A[vi, vj]

def cache_write_and_coop(sch, block, write_idx, write_loc, storage_scope, index_map):
    write_cache = sch.cache_write(block, write_idx, storage_scope=storage_scope)
    sch.transform_layout(write_cache, ("write", 0), index_map, pad_value=tvm.tir.const(0, "int32"))
    sch.reverse_compute_at(write_cache, write_loc)
    outer0, outer1 = sch.get_loops(block=write_cache)[-2:]
    f_1, f_2  = sch.split(outer1, factors=[None,2])
    block_mm = sch.blockize(outer0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    return write_cache

def cache_read_and_coop_fetch(sch, block, read_idx, read_loc, storage_scope, index_map):
    read_cache = sch.cache_read(block=block, read_buffer_index=read_idx, storage_scope=storage_scope)
    sch.transform_layout(read_cache, ("read", 0), index_map, pad_value=tvm.tir.const(0, "int32"))
    sch.compute_at(block=read_cache, loop=read_loc)
    inner0, inner1 = sch.get_loops(block=read_cache)[-2:]
    f_1, f_2  = sch.split(inner1, factors=[None,2])
    block_mm = sch.blockize(inner0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    return sch


def single_block(sch,
                tile_cache_k,
                tile_local_y,
                tile_local_x,
                tile_local_k):
    i, j = sch.get_loops("C")
    i0, i_c = sch.split(i, factors=[None, tile_local_y])
    j0, j_c = sch.split(j, factors=[None, tile_local_x])
    sch.reorder(i0, j0, i_c, j_c)
    block_mm = sch.blockize(i_c)
    # # k0, k1 = sch.split(k0, factors=[None, tile_cache_k])
    # # sch.annotate(k1, "cache_line", 1)
    # # sch.reorder(i0, j0, k0, k1)
    cache_write_and_coop(sch, block_mm, 0, i0, "shared.out1", index_share_out1)
    
    read_cache_1 = sch.cache_read(block=block_mm, read_buffer_index=0, storage_scope="shared.inp1")
    sch.transform_layout(read_cache_1, ("read", 0), index_share_inp1, pad_value=tvm.tir.const(0, "int32"))
    
    sch.tensorize(block_mm, "PASS_2x2_32")
    block_kk = sch.blockize(j0)
    sch.annotate(block_kk, "pragma_aff",1)   
    inner0, inner1 = sch.get_loops(block=read_cache_1)[-2:]
    inner1_0, inner1_1 = sch.split(inner1, factors=[None, 2])
    # sch.reorder(inner0, inner1_0, inner1_1)
    block_mm = sch.blockize(inner0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    return sch

def transformed(mod):
    seq = tvm.transform.Sequential(
        [
            tvm.tir.transform.ConvertBlocksToOpaque(),
            tvm.tir.transform.LowerMatchBuffer(),
            tvm.tir.transform.LowerOpaqueBlock(),
            tvm.tir.transform.FlattenBuffer(),
            # transform.InjectDMAIntrin(),
            # transform.InjectDMAInitIntrin(),
        ]
    )
    mod = seq(mod)
    return mod

def test_single_block():
    func = matmul
    sch = tir.Schedule(func, debug_mask="all")
    sch = single_block(sch, cache_line, intrin_i, intrin_j, intrin_k)
    sch.mod.show()
    mod = transform.AddInitAttrStmt()(sch.mod)
    # mod = transformed(mod)
    return mod

def test():
    func = matmul
    sch = tir.Schedule(func, debug_mask="all")
    sch = single_block(sch, cache_line, intrin_i, intrin_j, intrin_k)
    sch.mod.show()
    mod = transform.AddInitAttrStmt()(sch.mod)
    mod = transformed(mod)
    print(mod)
    mod = tvm.tir.transform.StorageFlatten(64)(mod._move())
test()

env = rsat.get_env()

if env.TARGET == "pynq" or env.TARGET == "de10nano":
    pass
# In simulation mode, host the RPC server locally.
elif env.TARGET in ["tsim"]:
    remote = rpc.LocalSession()

mod = test_single_block()
print(mod)
print(rsat.lower(mod))

my_gemm = rsat.build(
    mod, target=tvm.target.Target("ext_dev", host=env.target_host), name="my_gemm"
)
# print(my_gemm.get_source())
with open("./tmp/test_llvm.ll", "w") as file:
    import sys
    sys.stdout = file

    print(my_gemm.get_source())
sys.stdout = sys.__stdout__

temp = utils.tempdir()
my_gemm.save(temp.relpath("gemm.o"))

# Send the executable over RPC
remote.upload(temp.relpath("gemm.o"))

# Load the compiled module
f = remote.load_module("gemm.o")

ctx = remote.ext_dev(0)

# Initialize the A and B arrays randomly in the int range of (-128, 128]
A_orig = np.random.randint(-1000, 1000, size=(4, 4)).astype("int32")

# # Apply packing to the A and B arrays from a 2D to a 4D packed layout
A_packed = A_orig.reshape(2,2,2,2).transpose((0, 2, 3, 3))

# # Format the input/output arrays with tvm.nd.array to the DLPack standard
A_nd = tvm.nd.array(A_packed, ctx)
C_nd = tvm.nd.array(np.zeros((2,2,2,2)).astype("int32"), ctx)

print(A_packed)
# Invoke the module to perform the computation
f(A_nd, C_nd)
# print("refernence: ")
# print(C_ref)
# print("output: ")
# print(C_nd.numpy())
# # ######################################################################
# # # Verifying Correctness
# # # ---------------------
# # # Compute the reference result with numpy and assert that the output of the
# # # matrix multiplication indeed is correct

# # # Compute reference result with numpy
# # C_ref = np.dot(A_orig.astype(env.acc_dtype), B_orig.T.astype(env.acc_dtype)).astype(C.dtype)
# # C_ref = C_ref.reshape(o, env.BATCH, m, env.BLOCK_OUT).transpose((0, 2, 1, 3))
# # np.testing.assert_equal(C_ref, C_nd.numpy())

# # # Print stats
# # if env.TARGET in ["sim", "tsim"]:
# #     sim_stats = simulator.stats()
# #     print("Execution statistics:")
# #     for k, v in sim_stats.items():
# #         print("\t{:<16}: {:>16}".format(k, v))

# # print("Successful matrix multiply test!")
