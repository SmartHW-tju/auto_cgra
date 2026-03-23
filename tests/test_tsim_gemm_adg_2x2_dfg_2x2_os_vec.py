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
from rsat.environment import get_env
from tvm.contrib import utils
from tvm import rpc
from rsat.testing.utils import transformed
from rsat import intrin

intrin = "GEMM_2x2X2_f32_OS"
intrin_i = 2
intrin_j = 2
intrin_k = 2

# processing element data_width = 64
cache_line = 2 # 64 // 32

rsat_size_i = 2
rsat_size_j = 2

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
    return m // rsat_size_i, m % rsat_size_i, n // rsat_size_j, n % rsat_size_j
    # return m,n

def index_share_inp2(n,m):
    return m // rsat_size_j, m % rsat_size_j, n // rsat_size_i, n % rsat_size_i
    # return m,n

def index_share_out1(m,n):
    return m // rsat_size_i, m % rsat_size_i, n // rsat_size_j, n % rsat_size_j
    # return m,n

def index_share_inp2_wr(m,n):
    return n,m

def get_matmul(M,N,K):
    @T.prim_func
    def matmul(
        A: T.Buffer((M, K), "int32"),
        B: T.Buffer((N, K), "int32"),
        C: T.Buffer((M, N), "int32"),
    ) -> None:
        T.func_attr({"global_symbol": "main", "tir.noalias": True})
        for i, j, k in T.grid(M, N, K):
            with T.block("C"):
                vi, vj, vk = T.axis.remap("SSR", [i, j, k])
                with T.init():
                    C[vi, vj] = T.int32(0)
                C[vi, vj] = C[vi, vj] + A[vi, vk] * B[vk, vj]
    return matmul

def cache_write_and_coop(sch, block, write_idx, write_loc, storage_scope, index_map):
    write_cache = sch.cache_write(block, write_idx, storage_scope=storage_scope)
    sch.transform_layout(write_cache, ("write", 0), index_map, pad_value=tvm.tir.const(0, "int32"))
    sch.reverse_compute_at(write_cache, write_loc)
    outer0, outer1 = sch.get_loops(block=write_cache)[-2:]
    outer0_0, outer0_1 = sch.split(outer0, factors=[None, 2])
    outer1_0, outer1_1 = sch.split(outer1, factors=[None, 2])
    sch.reorder(outer0_0, outer0_1, outer1_1, outer1_0)
    
    # f_1, f_2  = sch.split(outer1, factors=[None,2])
    block_mm = sch.blockize(outer0_0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    return write_cache

def schedule(sch,
                tile_cache_k,
                tile_local_y,
                tile_local_x,
                tile_local_k,
                is_intrin = True):
    i, j, k = sch.get_loops("C")
    i0, i_c = sch.split(i, factors=[None, tile_local_y])
    j0, j_c = sch.split(j, factors=[None, tile_local_x])
    k0, k_c = sch.split(k, factors=[None, tile_local_k])
    sch.reorder(i0, j0, k0, i_c, j_c, k_c)
    block_mm = sch.blockize(i_c)

    # vectorize    
    j0, j1 = sch.split(j0, factors=[None, tile_cache_k])
    sch.reorder(i0, j0, k0, j1)
    sch.vectorize(j1)
    
    cache_write_and_coop(sch, block_mm, 0, i0, "shared.out1", index_share_out1)
    sch.decompose_reduction(block_mm, k0) 
    
    
    read_cache_1 = sch.cache_read(block=block_mm, read_buffer_index=1, storage_scope="shared.inp1")
    sch.compute_at(read_cache_1, i0)
    sch.transform_layout(read_cache_1, ("read", 0), index_share_inp1, pad_value=tvm.tir.const(0, "int32"))
    
    read_cache_2 = sch.cache_read(block=block_mm, read_buffer_index=2, storage_scope="shared.inp2") 
    sch.compute_at(read_cache_1, j0)
    sch.transform_layout(read_cache_2, ("read", 0), index_share_inp2, pad_value=tvm.tir.const(0, "int32"))
    
    if is_intrin:
        sch.tensorize(block_mm, "GEMM_2x2X2_32_OS")
    block_kk = sch.blockize(k0)
    sch.annotate(block_kk, "pragma_aff",1)   
    sch.transform_layout(block_kk, ("read", 2), index_share_inp2_wr, pad_value=tvm.tir.const(0, "int32"))

    inner0, inner1 = sch.get_loops(block=read_cache_1)[-2:]
    inner0_0, inner0_1 = sch.split(inner0, factors=[None, 2])
    inner1_0, inner1_1 = sch.split(inner1, factors=[None, 2])
    sch.reorder(inner0_1, inner1_1, inner0_0, inner1_0)
    # sch.reorder(inner0_0, inner0_1, inner1_0, inner1_1)
    block_mm = sch.blockize(inner0_1)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    
    inner0, inner1 = sch.get_loops(block=read_cache_2)[-2:]
    inner0_0, inner0_1 = sch.split(inner0, factors=[None, 2])
    inner1_0, inner1_1 = sch.split(inner1, factors=[None, 2])  
    sch.reorder(inner0_0, inner0_1, inner1_0, inner1_1)
    block_mm = sch.blockize(inner0_0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    return sch


def run_4x4x4():
    func = get_matmul(4,4,4)
    sch = tir.Schedule(func, debug_mask="all")
    
    sch = schedule(sch, cache_line, intrin_i, intrin_j, intrin_k)
    mod = sch.mod
    print(mod)
    print(rsat.lower(mod))
    kernel = rsat.build(mod, target=tvm.target.Target("ext_dev", host=env.target_host), name="my_gemm")

    with open("./tmp/test_llvm.ll", "w") as file:
        import sys
        sys.stdout = file

        print(kernel.get_source())
    sys.stdout = sys.__stdout__

    temp = utils.tempdir()
    kernel.save(temp.relpath("gemm.o"))

    # Send the executable over RPC
    remote.upload(temp.relpath("gemm.o"))

    # Load the compiled module
    f = remote.load_module("gemm.o")

    ctx = remote.ext_dev(0)

    # Initialize the A and B arrays randomly in the int range of (-128, 128]
    # A_orig = np.random.randint(-1000, 1000, size=(4, 4)).astype("int32")
    # B_orig = np.random.randint(-1000, 1000, size=(4, 4)).astype("int32")

    test_data = np.array([i+1 for i in range(16)]).reshape(4, 4).astype("int32")


    # Apply packing to the A and B arrays from a 2D to a 4D packed layout
    # A_packed = test_data.reshape(2,2,2,2).transpose((0, 2, 3, 1))
    # B_packed = np.transpose(test_data).reshape(2,2,2,2).transpose((0, 1, 3, 2))

    # pass
    A_packed = test_data.reshape(2,2,2,2).transpose((1, 2, 3, 0))
    B_packed = test_data.reshape(2,2,2,2).transpose((3, 1, 0, 2))
    

    # Format the input/output arrays with tvm.nd.array to the DLPack standard
    A_nd = tvm.nd.array(A_packed, ctx)
    B_nd = tvm.nd.array(B_packed, ctx)
    C_nd = tvm.nd.array(np.zeros((2,2,2,2)).astype("int32"), ctx)


    # Invoke the module to perform the computation
    f(A_nd, B_nd, C_nd)
    # ######################################################################
    # # Verifying Correctness
    # # ---------------------
    # # Compute the reference result with numpy and assert that the output of the
    # # matrix multiplication indeed is correct

    # # Compute reference result with numpy
    C_ref = np.dot(test_data, test_data)
    print("\nreference result:")
    print(C_ref)
    print("\n--------------------\n simulation result:")
    C_res = C_nd.numpy().transpose((0, 1, 3, 2))
    C_res = np.reshape(C_res, (4, 4))
    print(C_res)
    np.testing.assert_equal(C_ref, C_res)
    print("Successful matrix multiply test!")

 
def run_8x8x8():
    func = get_matmul(8,8,8)
    sch = tir.Schedule(func, debug_mask="all")
    sch = schedule(sch, cache_line, intrin_i, intrin_j, intrin_k)
    mod = sch.mod
    
    sch.mod.show()
    print(rsat.lower(sch.mod))
    kernel = rsat.build(mod, target=tvm.target.Target("ext_dev", host=env.target_host), name="my_gemm")

    with open("./tmp/test_llvm.ll", "w") as file:
        import sys
        sys.stdout = file

        print(kernel.get_source())
    sys.stdout = sys.__stdout__

    temp = utils.tempdir()
    kernel.save(temp.relpath("gemm.o"))
    print(rsat.lower(mod))
    # Send the executable over RPC
    remote.upload(temp.relpath("gemm.o"))

    # Load the compiled module
    f = remote.load_module("gemm.o")

    ctx = remote.ext_dev(0)

    # Initialize the A and B arrays randomly in the int range of (-128, 128]
    # A_orig = np.random.randint(-1000, 1000, size=(8, 8)).astype("int32")
    # B_orig = np.random.randint(-1000, 1000, size=(8, 8)).astype("int32")

    test_data = np.array([i+1 for i in range(64)]).reshape(8, 8).astype("int32")


    # Apply packing to the A and B arrays from a 2D to a 4D packed layout
    
    # pass
    A_packed = test_data.reshape(4,2,4,2).transpose((0, 3, 2, 1))
    B_packed = np.transpose(test_data).reshape(4,2,2,4).transpose((3, 0, 1, 2))
    
    # Format the input/output arrays with tvm.nd.array to the DLPack standard
    A_nd = tvm.nd.array(A_packed, ctx)
    B_nd = tvm.nd.array(B_packed, ctx)
    C_nd = tvm.nd.array(np.zeros((4,2,4,2)).astype("int32"), ctx)


    # Invoke the module to perform the computation
    f(A_nd, B_nd, C_nd)
    # ######################################################################
    # # Verifying Correctness
    # # ---------------------
    # # Compute the reference result with numpy and assert that the output of the
    # # matrix multiplication indeed is correct

    # # Compute reference result with numpy
    C_ref = np.dot(test_data, np.transpose(test_data))
    print("\nreference result:")
    print(C_ref)
    print("\n--------------------\n simulation result:")
    C_res = C_nd.numpy().transpose((3, 2, 0, 1))
    C_res = np.reshape(C_res, (8, 8))
    print(C_res)
    np.testing.assert_equal(C_ref, C_res)
    print("Successful matrix multiply test!")

def run_16x16x16():
    func = get_matmul(16,16,16)
    sch = tir.Schedule(func, debug_mask="all")
    sch = schedule(sch, cache_line, intrin_i, intrin_j, intrin_k)
    mod = sch.mod
    
    sch.mod.show()
    print(rsat.lower(sch.mod))
    kernel = rsat.build(mod, target=tvm.target.Target("ext_dev", host=env.target_host), name="my_gemm")

    with open("./tmp/test_llvm.ll", "w") as file:
        import sys
        sys.stdout = file

        print(kernel.get_source())
    sys.stdout = sys.__stdout__

    temp = utils.tempdir()
    kernel.save(temp.relpath("gemm.o"))
    print(rsat.lower(mod))
    # Send the executable over RPC
    remote.upload(temp.relpath("gemm.o"))

    # Load the compiled module
    f = remote.load_module("gemm.o")

    ctx = remote.ext_dev(0)

    # Initialize the A and B arrays randomly in the int range of (-128, 128]
    # A_orig = np.random.randint(-1000, 1000, size=(8, 8)).astype("int32")
    # B_orig = np.random.randint(-1000, 1000, size=(8, 8)).astype("int32")

    test_data = np.array([i+1 for i in range(16*16)]).reshape(16, 16).astype("int32")


    # Apply packing to the A and B arrays from a 2D to a 4D packed layout
    
    # pass
    A_packed = test_data.reshape(8,2,8,2).transpose((0, 3, 2, 1))
    B_packed = np.transpose(test_data).reshape(8,2,2,8).transpose((3, 0, 1, 2))
    
    # Format the input/output arrays with tvm.nd.array to the DLPack standard
    A_nd = tvm.nd.array(A_packed, ctx)
    B_nd = tvm.nd.array(B_packed, ctx)
    C_nd = tvm.nd.array(np.zeros((8,2,8,2)).astype("int32"), ctx)


    # Invoke the module to perform the computation
    f(A_nd, B_nd, C_nd)
    # ######################################################################
    # # Verifying Correctness
    # # ---------------------
    # # Compute the reference result with numpy and assert that the output of the
    # # matrix multiplication indeed is correct

    # # Compute reference result with numpy
    C_ref = np.dot(test_data, np.transpose(test_data))
    # print("\nreference result:")
    # print(C_ref)
    # print("\n--------------------\n simulation result:")
    C_res = C_nd.numpy().transpose((3, 2, 0, 1))
    C_res = np.reshape(C_res, (16, 16))
    # print(C_res)
    np.testing.assert_equal(C_ref, C_res)
    print("Successful matrix multiply test!")

def run_mod(m,n,k):
    func = get_matmul(m,n,k)
    sch = tir.Schedule(func, debug_mask="all")
    sch = schedule(sch, cache_line, intrin_i, intrin_j, intrin_k, is_intrin=True)
    sch.mod.show()
    mod = sch.mod
    # print(transformed(mod))

if __name__ == "__main__":
    run_mod(4,4,4)
    run_4x4x4()
    # run_8x8x8()
    # run_16x16x16()