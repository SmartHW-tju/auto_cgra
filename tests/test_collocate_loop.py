import pytest
import tvm
from tvm import  tir
from tvm.script import tir as T

from rsat.DataFlowGraph import LoopEntry
from rsat.ColloctorLoops import CollectLoop


@T.prim_func
def matmul(a: T.handle, b: T.handle, c: T.handle) -> None:
    A = T.match_buffer(a, [2, 2])
    B = T.match_buffer(b, [2, 2])
    C = T.match_buffer(c, [2, 2])
    # for i, j in T.grid(2, 2):
    #     C[i, j] = 0.0
    for i, j, k in T.grid(2, 2, 2):
        with T.block("matmul"):
            vi, vj, vk = T.axis.remap("SSR", [i, j, k])
            with T.init():
                C[vi, vj] = T.float32(0)
            C[vi, vj] += A[vi, vk] * B[vj, vk]

def transformed(mod):
    seq = tvm.transform.Sequential([
        tvm.tir.transform.LowerInitBlock(),
        tvm.tir.transform.ConvertBlocksToOpaque(),
        tvm.tir.transform.UnifyThreadBinding(),
        tvm.tir.transform.LowerMatchBuffer(),
        tvm.tir.transform.LowerOpaqueBlock()
        ]
    )
    mod = seq(mod)
    return mod
       
def test_cllcot():
    sch = tir.Schedule(matmul, debug_mask="all")
    block_b = sch.get_block("matmul")
    i, j, k = sch.get_loops(block_b)
    sch.reorder(i,k,j)
    # # sch.unroll(k)
    # sch.parallel(k)
    sch.vectorize(i)
    # sch.parallel(i)
    # # sch.parallel(j)
    # sch.unroll(k)
    sch.unroll(i)
    sch.unroll(k)
    mod = transformed(sch.mod)
    time_loops = CollectLoop(mod["main"].body)
    for loop_type, infos in time_loops.items():
        print("loop_type: {}".format(loop_type))
        for info in infos:
            print("\t{}".format(info.dump()))

if __name__ == "__main__":
    test_cllcot()