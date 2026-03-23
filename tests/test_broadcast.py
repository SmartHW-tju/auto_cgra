import pytest
import tvm
import tvm.testing
from tvm import te, tir
from tvm.script import tir as T
from tvm.tir.schedule.testing import verify_trace_roundtrip
from tvm.tir.tensor_intrin.x86 import VNNI_DOT_16x4_INTRIN, AVX512_DOT_16x4_INTRIN

def get_matmul_packed(m, n, k, lhs_type, rhs_dtype="int8"):
    X = te.placeholder((m, k), name="X", dtype=lhs_type)
    W = te.placeholder((n, k), name="W", dtype=rhs_dtype)

    ak = te.reduce_axis((0, k), name="k")
    matmul = te.compute(
        (m, n),
        lambda i, j: te.sum(
            X[i, ak].astype("int32") * W[j, ak].astype("int32"),
            axis=ak,
        ),
        name="compute",
    )

    return te.create_prim_func([X, W, matmul])

def tensorize_16x4_test(intrin=VNNI_DOT_16x4_INTRIN):
    m, n, k = 128, 128, 128

    func = get_matmul_packed(m, n, k, "uint8")

    sch = tir.Schedule(func, debug_mask="all")
    block = sch.get_block("compute")
    sch.transform_layout(block, "W", lambda i, j: [i//16, j//4, i%16, j%4])
    _, j, k = sch.get_loops(block)

    _, ji = sch.split(j, factors=[None, 16])
    ko, ki = sch.split(k, factors=[None, 4])
    sch.reorder(ko, ji, ki)

    sch.decompose_reduction(block, ko)
    sch.tensorize(ji, intrin)

    mod = sch.mod
    print(mod)
    print(tvm.lower(mod))
    kernel = tvm.build(mod)

    with open("./tmp/test_llvm.ll", "w") as file:
        import sys
        sys.stdout = file

        print(kernel.get_source())
    sys.stdout = sys.__stdout__

tensorize_16x4_test(intrin=VNNI_DOT_16x4_INTRIN)