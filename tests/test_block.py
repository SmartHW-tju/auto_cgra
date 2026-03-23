import tvm
from tvm import te
from tvm.driver.build_module import schedule_to_module
import pytest
import tvm
import tvm.testing
from tvm.meta_schedule.testing import te_workload
from tvm.script import tir as T
from tvm import tir
from rsat import transform
import numpy as np

@T.prim_func
def tmm16_desc(a: T.handle, b: T.handle, c: T.handle) -> None:
    A = T.match_buffer(a, (16, 16), "float32", offset_factor=16, scope="shared")
    B = T.match_buffer(b, (16, 16), "float32", offset_factor=16, scope="shared")
    C = T.match_buffer(c, (16, 16), "float32", offset_factor=16,  scope="local")

    with T.block("root"):
        T.reads(C[0:16, 0:16], A[0:16, 0:16], B[0:16, 0:16])
        T.writes(C[0:16, 0:16])
        for i, j, k in T.grid(16, 16, 16):
            with T.block(""):
                vii, vjj, vkk = T.axis.remap("SSR", [i, j, k])
                C[vii, vjj] = C[vii, vjj] + A[vii, vkk] * B[vjj, vkk]


@T.prim_func
def tmm16_impl(a: T.handle, b: T.handle, c: T.handle) -> None:
    sa = T.int32()
    sb = T.int32()
    sc = T.int32()
    A = T.match_buffer(a, (16, 16), "float32", offset_factor=16, strides=[sa, 1], scope="shared")
    B = T.match_buffer(b, (16, 16), "float32", offset_factor=16, strides=[sb, 1], scope="shared")
    C = T.match_buffer(c, (16, 16), "float32", offset_factor=16, strides=[sc, 1], scope="local")

    with T.block("root"):
        T.reads(C[0:16, 0:16], A[0:16, 0:16], B[0:16, 0:16])
        T.writes(C[0:16, 0:16])
        T.evaluate(
            T.call_extern(
                "tmm16",
                C.access_ptr("w"),
                A.access_ptr("r"),
                B.access_ptr("r"),
                sa,
                sb,
                sc,
                dtype="int32",
            )
        )
    # with T.block("root"):
    #     T.reads(C[0:16, 0:16], A[0:16, 0:16], B[0:16, 0:16])
    #     T.writes(C[0:16, 0:16])
    #     for i, j, k in T.grid(16, 16, 16):
    #         with T.block(""):
    #             vii, vjj, vkk = T.axis.remap("SSR", [i, j, k])
    #             C[vii, vjj] = C[vii, vjj] + A[vii, vkk] * B[vjj, vkk]
                
                
tvm.tir.TensorIntrin.register("tmm16", tmm16_desc, tmm16_impl)

def transformed(mod):
    seq = tvm.transform.Sequential(
        [
            # tvm.tir.transform.LowerInitBlock(),
            tvm.tir.transform.ConvertBlocksToOpaque(),
            # tvm.tir.transform.UnifyThreadBinding(),
            tvm.tir.transform.LowerMatchBuffer(),
            tvm.tir.transform.LowerOpaqueBlock()
        ]
    )
    mod = seq(mod)
    return mod

@T.prim_func
def matmul(
    A: T.Buffer((128, 128), "float32"),
    B: T.Buffer((128, 128), "float32"),
    C: T.Buffer((128, 128), "float32"),
) -> None:
    T.func_attr({"global_symbol": "main", "tir.noalias": True})
    for i, j, k in T.grid(128, 128, 128):
        with T.block("C"):
            vi, vj, vk = T.axis.remap("SSR", [i, j, k])
            with T.init():
                C[vi, vj] = T.float32(0)
            C[vi, vj] = C[vi, vj] + A[vi, vk] * B[vj, vk]

def blocking(sch,
             tile_local_y,
             tile_local_x,
             tile_block_y,
             tile_block_x,
             tile_k):
    block_C = sch.get_block("C")
    C_local = sch.cache_write(block_C, 0, "local")

    i, j, k = sch.get_loops(block=block_C)

    i0, i1, i2 = sch.split(loop=i, factors=[None, tile_block_y, tile_local_y])
    j0, j1, j2 = sch.split(loop=j, factors=[None, tile_block_x, tile_local_x])
    k0, k1 = sch.split(loop=k, factors=[None, tile_k])
    sch.unroll(k1)
    sch.reorder(i0, j0, i1, j1, k0, k1, i2, j2)
    sch.reverse_compute_at(C_local, j1)

    sch.decompose_reduction(block_C, k0)

    return sch

def single_tile_block(sch,
                tile_local_y,
                tile_local_x,
                tile_k):
    i, j, k = sch.get_loops("C")
    i0, i1 = sch.split(i, factors=[None, tile_local_y])
    j0, j1 = sch.split(j, factors=[None, tile_local_x])
    k0, k1 = sch.split(k, factors=[None, tile_k])
    sch.reorder(i0, j0, k0, i1, j1, k1)
    block_mm = sch.blockize(i1)
    nthread = tile_local_y * tile_local_x
    cache_read_and_coop_fetch(sch, block_mm, nthread, 0, i0)
    cache_read_and_coop_fetch(sch, block_mm, nthread, 1, i0)
    cache_write_and_coop(sch, block_mm, 0, j0)
    sch.decompose_reduction(block_mm, k0)
    sch.tensorize(block_mm, "tmm16")
    return sch

def cache_write_and_coop(sch, block, write_idx, write_loc):
    write_cache = sch.cache_write(block, write_idx, storage_scope="local")
    sch.reverse_compute_at(write_cache, write_loc)
    outer0, outer1 = sch.get_loops(block=write_cache)[-2:]
    block_mm = sch.blockize(outer0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    return sch

def cache_read_and_coop_fetch(sch, block, nthread, read_idx, read_loc):
    read_cache = sch.cache_read(block=block, read_buffer_index=read_idx, storage_scope="shared")
    sch.compute_at(block=read_cache, loop=read_loc)
    inner0, inner1 = sch.get_loops(block=read_cache)[-2:]
    block_mm = sch.blockize(inner0)
    sch.annotate(block_mm, "pragma_dma_copy",1)
    return sch

def blocking_with_shared(
    sch,
    tile_local_y,
    tile_local_x,
    tile_block_y,
    tile_block_x,
    tile_k):
    i, j, k = sch.get_loops("C")
    i0, i1, i2 = sch.split(i, factors=[None, tile_block_y, tile_local_y])
    j0, j1,j2 = sch.split(j, factors=[None, tile_block_x, tile_local_x])
    k0, k1 = sch.split(k, factors=[None, tile_k])
    sch.reorder(i0, j0, i1, j1, k0, i2, j2, k1)
    block_mm = sch.blockize(i2)
    nthread = tile_block_y * tile_block_x
    cache_read_and_coop_fetch(sch, block_mm, nthread, 0, k0)
    cache_read_and_coop_fetch(sch, block_mm, nthread, 1, k0)
    write_back_block = sch.cache_write(block_mm, 0, storage_scope="local")
    sch.annotate(write_back_block, "pragma_dma_copy",1)
    sch.reverse_compute_at(write_back_block, j1)
    sch.tensorize(block_mm, "tmm16")
    return sch

def test_add():
    func = matmul
    sch = tir.Schedule(func, debug_mask="all")
    i, j, k = sch.get_loops("C")
    buffer = sch.get_block_buffers("C")[0]
    attr = tir.attr_key("buffer_bind_scope")
    attr_stmt = tir.AttrStmt(buffer, attr, buffer.name, None)  
    sch.insert_after(i, attr_stmt, "block")
    sch.mod()

def test_single_tile_block():
    func = matmul
    sch = tir.Schedule(func, debug_mask="all")
    sch = single_tile_block(sch, 16,16,16)
    sch.mod.show()
    mod = transform.AddInitAttrStmt()(sch.mod)
    mod = transformed(mod)
    print(mod)

def test_share_local():
    func = matmul
    sch = tir.Schedule(func, debug_mask="all")
    sch = blocking_with_shared(sch, 16, 16, 8, 8, 16)
    sch.mod.show()


def test_tensorize():
    func = matmul
    # schedule
    sch = tir.Schedule(func, debug_mask="all")
    sch = blocking_with_shared(sch, 16, 16, 4, 4, 16)
    sch.mod.show()    

    # mod = transform.AddAttrStmt()(sch.mod)
    # print(mod)
    mod = transformed(sch.mod)
    # mod = tvm.tir.transform.StorageRewrite()(mod)
    print(mod)
    # rt_mod = tvm.build(sch.mod, target="llvm")
    # dev = tvm.cpu()
    # A_np = np.random.uniform(size=(128, 128)).astype("float32")
    # B_np = np.random.uniform(size=(128, 128)).astype("float32")
    # A_nd = tvm.nd.array(A_np, dev)
    # B_nd = tvm.nd.array(B_np, dev)
    # C_nd = tvm.nd.array(np.zeros((128, 128), dtype="float32"), dev)

    # num_flop = 2 * 128 * 128 * 128
    # evaluator = rt_mod.time_evaluator("main", dev, number=10)

    # print("GEMM-Blocking: %f GFLOPS" % (num_flop / evaluator(A_nd, B_nd, C_nd).mean / 1e9))



if __name__ == "__main__":
    # test_local()
    # test_share_local()
    # test_tensorize()
    # test_add()
    test_single_tile_block()