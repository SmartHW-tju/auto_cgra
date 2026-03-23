from __future__ import absolute_import, print_function
import os

import tvm
import tvm.testing
from tvm.script import tir as T
from tvm import tir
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

intrin = "MMc_2x2x2x2_32_OS"
intrin_m = 2
intrin_n = 2
intrin_k = 2
intrin_l = 2
dtype = "int32"

# processing element data_width = 64
cache_line = 2 # 64 // 32

rsat_size_i = 2
rsat_size_j = 2

# Load RSAT parameters from the rsat/IR/rsat_config.json file
# env = rsat.get_env()
env = rsat.reset_env("/home/mprl/fpga/wzz/auto_cgra/IR/rsat_config_2x2.json")

env.RePnR = False

# We read the RSAT RPC host IP address and port number from the OS environment
host = os.environ.get("RSAT_RPC_HOST", "192.168.1.114")
port = int(os.environ.get("RSAT_RPC_PORT", "9091"))

# We read the RSAT RPC host IP address and port number from the OS environment
host = os.environ.get("RSAT_RPC_HOST", "192.168.1.114")
port = int(os.environ.get("RSAT_RPC_PORT", "9091"))

# We configure both the bitstream and the runtime system on the fpga boards
# to match the RSAT configuration specified by the rsat_config.json file.
if env.TARGET == "rsat":

    # Make sure that TVM was compiled with RPC=1
    assert tvm.runtime.enabled("rpc")
    remote = rpc.connect(host, port)

    # Reconfigure the JIT runtime
    # rsat.reconfig_runtime(remote)

    # Program the FPGA with a pre-compiled RSAT bitstream.
    # You can program the FPGA with your own custom bitstream
    # by passing the path to the bitstream file instead of None.
    rsat.program_fpga(remote, bitstream=None)

# In simulation mode, host the RPC server locally.
elif env.TARGET in ["tsim", "sim"]:
    remote = rpc.LocalSession()

def index_share_inp1(m,n):
    return m // rsat_size_i,  m % rsat_size_j, n
    # return m,n

def index_share_inp2(m,n):
    # return m // rsat_size_j, n // rsat_size_i, m % rsat_size_j, n % rsat_size_i
    return m,n

def index_share_inp3(m,n):
    return m, n // rsat_size_i, n % rsat_size_i
    # return m,n

def index_share_out1(m,n,l):
    return m // rsat_size_i, m % rsat_size_i, n // rsat_size_j, n % rsat_size_j, l
    # return m,n

def get_MMc(M,N,K,L):
    @T.prim_func
    def MMc(C: T.Buffer((L, N), dtype),
            A: T.Buffer((M, K), dtype),
            B: T.Buffer((K, N), dtype),
            D: T.Buffer((M, N, K), dtype)
        ) -> None:
        T.func_attr({"global_symbol": "main", "tir.noalias": True})
        for i, j, k, l in T.grid(M, N, K, L):
            with T.block("D"):
                vii, vjj, vkk, vll = T.axis.remap("SSSR", [i, j, k, l])
                with T.init():
                    D[vii, vjj, vkk] = T.int32(0)
                D[vii, vjj, vkk] = D[vii, vjj, vkk] + A[vii, vkk] * B[vkk, vll] * C[vll, vjj]
    return MMc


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

def schedule(sch,  
             tile_local_y, 
             tile_local_x,
             tile_local_k,
             tile_local_n,
             is_intrin=True):
    i, j, k, l = sch.get_loops("D")
    i0, i_c = sch.split(i, factors=[None, tile_local_y])
    j0, j_c = sch.split(j, factors=[None, tile_local_x])
    k0, k_c = sch.split(k, factors=[None, tile_local_k])
    l0, l_c = sch.split(l, factors=[None, tile_local_n])

    sch.reorder(i0, j0, k0, l0, i_c, j_c, k_c, l_c)
    block_mm = sch.blockize(i_c)

    # vectorize    
    # j0, j1 = sch.split(j0, factors=[None, tile_cache_k])
    # sch.reorder(i0, j0, k0, j1)
    # sch.vectorize(j1)
    
    cache_write_and_coop(sch, block_mm, 0, i0, "shared.out1", index_share_out1)
    sch.decompose_reduction(block_mm, l0) 

    # inp3, inp1, inp2
    read_cache_1 = sch.cache_read(block=block_mm, read_buffer_index=1, storage_scope="shared.inp1")
    sch.compute_at(read_cache_1, i0)
    sch.transform_layout(read_cache_1, ("read", 0), index_share_inp1, pad_value=tvm.tir.const(0, "int32"))

    read_cache_2 = sch.cache_read(block=block_mm, read_buffer_index=2, storage_scope="shared.inp2")
    sch.compute_at(read_cache_2, i0)
    sch.transform_layout(read_cache_2, ("read", 0), index_share_inp2, pad_value=tvm.tir.const(0, "int32"))
    
    read_cache_3 = sch.cache_read(block=block_mm, read_buffer_index=3, storage_scope="shared.inp3") 
    sch.compute_at(read_cache_3, i0)
    sch.transform_layout(read_cache_3, ("read", 0), index_share_inp3, pad_value=tvm.tir.const(0, "int32"))
    
    if is_intrin:
        sch.tensorize(block_mm, "MMc_2x2x2x2_32_OS")
        
    block_kk = sch.blockize(l0)
    sch.annotate(block_kk, "pragma_aff",1)   
    inner0, inner1 = sch.get_loops(block=read_cache_1)[-2:]
    inner1_0, inner1_1 = sch.split(inner1, factors=[None, 2])
    # sch.reorder(inner0, inner1_0, inner1_1)
    block_mm = sch.blockize(inner0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    inner0, inner1 = sch.get_loops(block=read_cache_2)[-2:]
    inner1_0, inner1_1 = sch.split(inner1, factors=[None, 2])
    block_mm = sch.blockize(inner0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    inner0, inner1 = sch.get_loops(block=read_cache_3)[-2:]
    inner1_0, inner1_1 = sch.split(inner1, factors=[None, 2])
    block_mm = sch.blockize(inner0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    return sch


def run_4x4x4x4():
    func = get_MMc(4,4,4,4)
    sch = tir.Schedule(func, debug_mask="all")
    sch = schedule(sch, intrin_m, intrin_n, intrin_k, intrin_n)
    mod = sch.mod
    print(mod)
    # print(rsat.lower(mod))
    kernel = rsat.build(mod, target=tvm.target.Target("ext_dev", host=env.target_host), name="my_gemm")

    with open("./tmp/test_llvm.ll", "w") as file:
        import sys
        sys.stdout = file

        print(kernel.get_source())
    sys.stdout = sys.__stdout__

    temp = utils.tempdir()
    kernel.save(temp.relpath("mmc.o"))

    # Send the executable over RPC
    remote.upload(temp.relpath("mmc.o"))

    # Load the compiled module
    f = remote.load_module("mmc.o")

    ctx = remote.ext_dev(0)

    # Initialize the A and B arrays randomly in the int range of (-128, 128]
    test_data = np.array([i+1 for i in range(16)]).reshape(4, 4).astype("int32")


    # Apply packing to the A and B arrays from a 2D to a 4D packed layout
    A_packed = test_data.reshape(4,2,2)# .transpose((0, 3, 2, 1))
    B_packed = test_data.reshape(2,2,4)# .transpose((0, 3, 2, 1))
    C_packed = test_data.reshape(4,4)# .transpose((0, 3, 2, 1))

    # Format the input/output arrays with tvm.nd.array to the DLPack standard
    A_nd = tvm.nd.array(A_packed, ctx)
    B_nd = tvm.nd.array(B_packed, ctx)
    C_nd = tvm.nd.array(C_packed, ctx)

    D_nd = tvm.nd.array(np.zeros((2,2,2,2,4)).astype("int32"), ctx)

    print("A_packed: {}".format(A_packed))
    print("B_packed: {}".format(B_packed))
    print("C_packed: {}".format(C_packed))

    # Invoke the module to perform the computation
    f(A_nd, B_nd, C_nd, D_nd)
    # ######################################################################
    # # Verifying Correctness
    # # ---------------------
    # # Compute the reference result with numpy and assert that the output of the
    # # matrix multiplication indeed is correct

    # # Compute reference result with numpy
    D_ref = np.zeros((4, 4, 4))
    for i in range(4):
        for j in range(4):
            for k in range(4):
                for l in range(2):
                    D_ref[i, j, k] = D_ref[i, j, k] + test_data[i, k] * test_data[k, l] * test_data[l, j]
    print("\nreference result:")
    print(D_ref)
    print("\n--------------------\n simulation result:")
    D_res = np.reshape(D_nd.numpy(), (4, 4, 4))
    print(D_res)
    np.testing.assert_equal(D_ref, D_res)
    print("Successful matrix multiply test!")

 
def run_mod(m,n,k,l):
    func = get_MMc(m,n,k,l)
    sch = tir.Schedule(func, debug_mask="all")
    sch = schedule(sch, intrin_m, intrin_n, intrin_k, intrin_n, is_intrin=True)
    mod = sch.mod
    print(mod)
    print(transformed(mod))
    
if __name__ == "__main__":
    run_mod(4,4,4,4)
    run_4x4x4x4()
      