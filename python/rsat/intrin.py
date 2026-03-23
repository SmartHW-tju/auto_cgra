"""RSAT related intrinsics"""
from __future__ import absolute_import as _abs

import tvm
from tvm import tir
from tvm.script import tir as T

from rsat.utils import *

def get_gemm_intrin(name, M, N, K, dtype, STT, space_dim):


    @T.prim_func
    def GEMM_desc(a: T.handle, b: T.handle, c: T.handle) -> None:
        A = T.match_buffer(a, (M, K), dtype, offset_factor=1, scope="shared.inp1")
        B = T.match_buffer(b, (K, N), dtype, offset_factor=1, scope="shared.inp2")
        C = T.match_buffer(c, (M, N), dtype, offset_factor=1,  scope="shared.out1")

        with T.block("root"):
            T.reads(C[0:M, 0:N], A[0:M, 0:K], B[0:K, 0:N])
            T.writes(C[0:M, 0:N])
            for i, j, k in T.grid(M, N, K):
                with T.block("update"):
                    vii, vjj, vkk = T.axis.remap("SSR", [i, j, k])
                    C[vii, vjj] = C[vii, vjj] + A[vii, vkk] * B[vkk, vjj]

    acc_func = {}
    acc_func["rd.0"] = [[1,0,0],[0,0,1]]
    acc_func["rd.1"] = [[0,1,0],[0,0,1]]
    acc_func["wr.0"] = [[1,0,0],[0,1,0]]
    
    
    space_ = STT[:space_dim]
    time_ = STT[space_dim:]
    range_ = [M, N, K]

    @T.prim_func
    def GEMM_impl(a: T.handle, b: T.handle, c: T.handle) -> None:
        A = T.match_buffer(a, (M, K), dtype, offset_factor=1, scope="shared.inp1")
        B = T.match_buffer(b, (K, N), dtype, offset_factor=1, scope="shared.inp2")
        C = T.match_buffer(c, (M, N), dtype, offset_factor=1,  scope="shared.out1")

        # vec_b = A.vload([0, 0], dtype=dtype)
        # vec_b = B.vload([0, 0], dtype=dtype)
        # vec_c = C.vload([0, 0], dtype=dtype)


        with T.block("root"):
            T.reads(C[0:M, 0:N], A[0:M, 0:K], B[0:K, 0:N])
            T.writes(C[0:M, 0:N])
            T.evaluate(
                T.call_extern(
                    name,
                    C.access_ptr("w"),
                    list2str([[1,0,0],[0,1,0]]),
                    A.access_ptr("r"),
                    list2str([[1,0,0],[0,0,1]]),
                    B.access_ptr("r"),
                    list2str([[0,0,1],[0,1,0]]),
                    C.access_ptr("r"),
                    list2str([[1,0,0],[0,1,0]]),
                    list2str(space_),
                    list2str(time_),
                    list2str(range_),
                    dtype="int32",
                )
            )
    return GEMM_desc, GEMM_impl

def get_gemm_ws_intrin(name, M, N, K, dtype, STT, space_dim, output_transpose=False):

    @T.prim_func
    def GEMM_desc(a: T.handle, b: T.handle, c: T.handle) -> None:
        A = T.match_buffer(a, (M, K), dtype, offset_factor=1, scope="shared.inp2")
        B = T.match_buffer(b, (K, N), dtype, offset_factor=1, scope="shared.inp1")
        C = T.match_buffer(c, (M, N), dtype, offset_factor=1,  scope="shared.out1")

        with T.block("root"):
            T.reads(C[0:M, 0:N], A[0:M, 0:K], B[0:K, 0:N])
            T.writes(C[0:M, 0:N])
            for i, j, k in T.grid(M, N, K):
                with T.block("update"):
                    vii, vjj, vkk = T.axis.remap("SSR", [i, j, k])
                    C[vii, vjj] = C[vii, vjj] + A[vii, vkk] * B[vkk, vjj]


    @T.prim_func
    def GEMM_desc_transpose(a: T.handle, b: T.handle, c: T.handle) -> None:
        A = T.match_buffer(a, (M, K), dtype, offset_factor=1, scope="shared.inp2")
        B = T.match_buffer(b, (K, N), dtype, offset_factor=1, scope="shared.inp1")
        C = T.match_buffer(c, (N, M), dtype, offset_factor=1,  scope="shared.out1")

        with T.block("root"):
            T.reads(C[0:N, 0:M], A[0:M, 0:K], B[0:K, 0:N])
            T.writes(C[0:N, 0:M])
            for i, j, k in T.grid(M, N, K):
                with T.block("update"):
                    vii, vjj, vkk = T.axis.remap("SSR", [i, j, k])
                    C[vjj, vii] = C[vjj, vii] + A[vii, vkk] * B[vkk, vjj ]

    acc_func = {}
    acc_func["rd.0"] = [[1,0,0],[0,0,1]]
    acc_func["rd.1"] = [[0,1,0],[0,0,1]]
    
    if output_transpose:
        acc_func["wr.0"] = [[0,1,0],[1,0,0]]
    else:
        acc_func["wr.0"] = [[1,0,0],[0,1,0]]
    
    
    space_ = STT[:space_dim]
    time_ = STT[space_dim:]
    range_ = [M, N, K]

    @T.prim_func
    def GEMM_impl(a: T.handle, b: T.handle, c: T.handle) -> None:
        A = T.match_buffer(a, (M, K), dtype, offset_factor=1, scope="shared.inp2")
        B = T.match_buffer(b, (K, N), dtype, offset_factor=1, scope="shared.inp1")
        C = T.match_buffer(c, (M, N), dtype, offset_factor=1,  scope="shared.out1")

        # vec_b = A.vload([0, 0], dtype=dtype)
        # vec_b = B.vload([0, 0], dtype=dtype)
        # vec_c = C.vload([0, 0], dtype=dtype)


        with T.block("root"):
            T.reads(C[0:M, 0:N], A[0:M, 0:K], B[0:K, 0:N])
            T.writes(C[0:M, 0:N])
            T.evaluate(
                T.call_extern(
                    name,
                    C.access_ptr("w"),
                    list2str([[1,0,0],[0,1,0]]),
                    A.access_ptr("r"),
                    list2str([[1,0,0],[0,0,1]]),
                    B.access_ptr("r"),
                    list2str([[0,1,0],[0,0,1]]),
                    C.access_ptr("r"),
                    list2str([[1,0,0],[0,1,0]]),
                    list2str(space_),
                    list2str(time_),
                    list2str(range_),
                    dtype="int32",
                )
            )
    
    @T.prim_func
    def GEMM_impl_transpose(a: T.handle, b: T.handle, c: T.handle) -> None:
        A = T.match_buffer(a, (M, K), dtype, offset_factor=1, scope="shared.inp2")
        B = T.match_buffer(b, (K, N), dtype, offset_factor=1, scope="shared.inp1")
        C = T.match_buffer(c, (N, M), dtype, offset_factor=1,  scope="shared.out1")

        # vec_b = A.vload([0, 0], dtype=dtype)
        # vec_b = B.vload([0, 0], dtype=dtype)
        # vec_c = C.vload([0, 0], dtype=dtype)


        with T.block("root"):
            T.reads(C[0:N, 0:M], A[0:M, 0:K], B[0:K, 0:N])
            T.writes(C[0:N, 0:M])
            T.evaluate(
                T.call_extern(
                    name,
                    C.access_ptr("w"),
                    list2str([[1,0,0],[0,1,0]]),
                    A.access_ptr("r"),
                    list2str([[1,0,0],[0,0,1]]),
                    B.access_ptr("r"),
                    list2str([[0,1,0],[0,0,1]]),
                    C.access_ptr("r"),
                    list2str([[1,0,0],[0,1,0]]),
                    list2str(space_),
                    list2str(time_),
                    list2str(range_),
                    dtype="int32",
                )
            )
    
    if output_transpose:
        return GEMM_desc_transpose, GEMM_impl_transpose
            
    return GEMM_desc, GEMM_impl


def get_MMC_intrin(name, M, N, K, L, dtype, STT, space_dim):

    @T.prim_func
    def MMc_desc(a: T.handle, b: T.handle, c: T.handle, d: T.handle):
        A = T.match_buffer(a, (M, K), dtype, scope="shared.inp1", offset_factor=2)
        B = T.match_buffer(b, (K, L), dtype, scope="shared.inp2", offset_factor=2)
        C = T.match_buffer(c, (L, N), dtype, scope="shared.inp3", offset_factor=2)
        D = T.match_buffer(d, (M, N, K), dtype, scope="shared.out1", offset_factor=2)
        with T.block("root"):
            T.reads(D[0:M, 0:N, 0:K], A[0:M, 0:K], B[0:K, 0:L], C[0:L, 0:N])
            T.writes(D[0:M, 0:N, 0:K])
            for i, j, k, l in T.grid(M, N, K, L):
                with T.block("update"):
                    vii, vjj, vkk, vll = T.axis.remap("SSSR", [i, j, k, l])
                    D[vii, vjj, vkk] = D[vii, vjj, vkk] + A[vii, vkk] * B[vkk, vll] * C[vll, vjj]

    acc_func = {}
    acc_func["rd.0"] = [[1,0,0,0],[0,0,1,0]]
    acc_func["rd.1"] = [[0,0,1,0],[0,0,0,1]]
    acc_func["rd.3"] = [[0,1,0,0],[0,0,0,1]]
    acc_func["wr.0"] = [[1,0,0,0],[0,1,0,0],[0,0,1,0]]
    
    
    space_ = STT[:space_dim]
    time_ = STT[space_dim:]
    range_ = [M, N, K, L]

    @T.prim_func
    def MMc_impl(a: T.handle, b: T.handle, c: T.handle, d: T.handle) -> None:
        A = T.match_buffer(a, (M, K), dtype, scope="shared.inp1", offset_factor=2)
        B = T.match_buffer(b, (K, L), dtype, scope="shared.inp2", offset_factor=2)
        C = T.match_buffer(c, (L, N), dtype, scope="shared.inp3", offset_factor=2)
        D = T.match_buffer(d, (M, N, K), dtype, scope="shared.out1", offset_factor=2)


        with T.block("root"):
            T.reads(D[0:M, 0:N, 0:K], A[0:M, 0:K], B[0:K, 0:L], C[0:L, 0:N])
            T.writes(D[0:M, 0:N, 0:K])
            T.evaluate(
                T.call_extern(
                    name,
                    D.access_ptr("w"),
                    list2str([[1,0,0,0],[0,1,0,0],[0,0,1,0]]),
                    A.access_ptr("r"),
                    list2str([[1,0,0,0],[0,0,1,0]]),
                    B.access_ptr("r"),
                    list2str([[0,0,1,0],[0,0,0,1]]),
                    C.access_ptr("r"),
                    list2str([[0,1,0,0],[0,0,0,1]]),
                    D.access_ptr("r"),
                    list2str([[1,0,0,0],[0,1,0,0],[0,0,1,0]]),
                    list2str(space_),
                    list2str(time_),
                    list2str(range_),
                    dtype="int32",
                )
            )
    return MMc_desc, MMc_impl

def get_Conv2d_intrin(name, M, N, K, dtype, STT, space_dim):


    @T.prim_func
    def conv2d_desc(a: T.handle, b: T.handle, c: T.handle) -> None:
        A = T.match_buffer(a, (M, K), dtype, offset_factor=1, scope="shared.inp1")
        B = T.match_buffer(b, (K, N), dtype, offset_factor=1, scope="shared.inp2")
        C = T.match_buffer(c, (M, N), dtype, offset_factor=1,  scope="shared.out1")

        with T.block("root"):
            T.reads(C[0:M, 0:N], A[0:M, 0:K], B[0:K, 0:N])
            T.writes(C[0:M, 0:N])
            for i, j, k in T.grid(M, N, K):
                with T.block("update"):
                    vii, vjj, vkk = T.axis.remap("SSR", [i, j, k])
                    C[vii, vjj] = C[vii, vjj] + A[vii, vkk] * B[vkk, vjj]

    acc_func = {}
    acc_func["rd.0"] = [[1,0,0],[0,0,1]]
    acc_func["rd.1"] = [[0,1,0],[0,0,1]]
    acc_func["wr.0"] = [[1,0,0],[0,1,0]]
    
    
    space_ = STT[:space_dim]
    time_ = STT[space_dim:]
    range_ = [M, N, K]

    @T.prim_func
    def conv2d_impl(a: T.handle, b: T.handle, c: T.handle) -> None:
        A = T.match_buffer(a, (M, K), dtype, offset_factor=1, scope="shared.inp1")
        B = T.match_buffer(b, (K, N), dtype, offset_factor=1, scope="shared.inp2")
        C = T.match_buffer(c, (M, N), dtype, offset_factor=1,  scope="shared.out1")

        # vec_b = A.vload([0, 0], dtype=dtype)
        # vec_b = B.vload([0, 0], dtype=dtype)
        # vec_c = C.vload([0, 0], dtype=dtype)


        with T.block("root"):
            T.reads(C[0:M, 0:N], A[0:M, 0:K], B[0:K, 0:N])
            T.writes(C[0:M, 0:N])
            T.evaluate(
                T.call_extern(
                    name,
                    C.access_ptr("w"),
                    list2str([[1,0,0],[0,1,0]]),
                    A.access_ptr("r"),
                    list2str([[1,0,0],[0,0,1]]),
                    B.access_ptr("r"),
                    list2str([[0,0,1],[0,1,0]]),
                    C.access_ptr("r"),
                    list2str([[1,0,0],[0,1,0]]),
                    list2str(space_),
                    list2str(time_),
                    list2str(range_),
                    dtype="int32",
                )
            )
    return conv2d_desc, conv2d_impl


GEMM_16X16X16_OS_INTRIN = "GEMM_16x16X16_f32_OS"
tvm.tir.TensorIntrin.register(GEMM_16X16X16_OS_INTRIN, *get_gemm_intrin(GEMM_16X16X16_OS_INTRIN, 16, 16, 16, "float32", [[1,0,0],[0,1,0],[1,1,1]], 2))

GEMM_16X16X16_WS_INTRIN = "GEMM_16x16X16_f32_WS"
tvm.tir.TensorIntrin.register(GEMM_16X16X16_WS_INTRIN, *get_gemm_ws_intrin(GEMM_16X16X16_WS_INTRIN, 16, 16, 16, "float32", [[0,1,0],[0,0,1],[1,1,1]], 2))

GEMM_2x2X2_OS_INTRIN = "GEMM_2x2X2_f32_OS"
tvm.tir.TensorIntrin.register(GEMM_2x2X2_OS_INTRIN, *get_gemm_intrin(GEMM_2x2X2_OS_INTRIN, 2, 2, 2, "float32", [[1,0,0],[0,1,0],[1,1,1]], 2))

GEMM_2x2X2_WS_INTRIN = "GEMM_2x2X2_f32_WS"
tvm.tir.TensorIntrin.register(GEMM_2x2X2_WS_INTRIN, *get_gemm_ws_intrin(GEMM_2x2X2_WS_INTRIN, 2, 2, 2, "float32", [[0,1,0],[0,0,1],[1,1,1]], 2))



GEMM_2x2X2_int32_OS_INTRIN = "GEMM_2x2X2_32_OS"
tvm.tir.TensorIntrin.register(GEMM_2x2X2_int32_OS_INTRIN, *get_gemm_intrin(GEMM_2x2X2_int32_OS_INTRIN, 2, 2, 2, "int32", [[1,0,0],[0,1,0],[1,1,1]], 2))

GEMM_2x2X2_int32_WS_INTRIN = "GEMM_2x2X2_32_WS"
tvm.tir.TensorIntrin.register(GEMM_2x2X2_int32_WS_INTRIN, *get_gemm_ws_intrin(GEMM_2x2X2_int32_WS_INTRIN, 2, 2, 2, "int32", [[0,1,0],[0,0,1],[1,1,1]], 2))

GEMM_2x2X2_int32_WS_INTRIN_T = "GEMM_2x2X2_32_WS_T"
tvm.tir.TensorIntrin.register(GEMM_2x2X2_int32_WS_INTRIN_T, *get_gemm_ws_intrin(GEMM_2x2X2_int32_WS_INTRIN_T, 2, 2, 2, "int32", [[0,1,0],[0,0,1],[1,1,1]], 2, True))

GEMM_2x2X2_int32_IS_INTRIN = "GEMM_2x2X2_32_IS"
tvm.tir.TensorIntrin.register(GEMM_2x2X2_int32_IS_INTRIN, *get_gemm_intrin(GEMM_2x2X2_int32_IS_INTRIN, 2, 2, 2, "int32", [[1,0,0],[0,0,1],[1,1,1]], 2))

GEMM_4x4X4_int32_OS_INTRIN = "GEMM_4x4X4_32_OS"
tvm.tir.TensorIntrin.register(GEMM_4x4X4_int32_OS_INTRIN, *get_gemm_intrin(GEMM_4x4X4_int32_OS_INTRIN, 4, 4, 4, "int32", [[1,0,0],[0,1,0],[1,1,1]], 2))

GEMM_4x4X4_int32_INTRIN = "GEMM_4x4X4_32_WS"
tvm.tir.TensorIntrin.register(GEMM_4x4X4_int32_INTRIN, *get_gemm_ws_intrin(GEMM_4x4X4_int32_INTRIN, 4, 4, 4, "int32", [[0,1,0],[0,0,1],[1,1,1]], 2))

GEMM_4x4X4_int32_WS_INTRIN_T = "GEMM_4x4X4_32_WS_T"
tvm.tir.TensorIntrin.register(GEMM_4x4X4_int32_WS_INTRIN_T, *get_gemm_ws_intrin(GEMM_4x4X4_int32_WS_INTRIN_T, 4, 4, 4, "int32", [[0,1,0],[0,0,1],[1,1,1]], 2, True))

GEMM_4x4X4_int32_IS_INTRIN = "GEMM_4x4X4_32_IS"
tvm.tir.TensorIntrin.register(GEMM_4x4X4_int32_IS_INTRIN, *get_gemm_intrin(GEMM_4x4X4_int32_IS_INTRIN, 4, 4, 4, "int32", [[1,0,0],[0,0,1],[1,1,1]], 2))

GEMM_8x8X8_int32_OS_INTRIN = "GEMM_8x8X8_32_OS"
tvm.tir.TensorIntrin.register(GEMM_8x8X8_int32_OS_INTRIN, *get_gemm_intrin(GEMM_8x8X8_int32_OS_INTRIN, 8, 8, 8, "int32", [[1,0,0],[0,1,0],[1,1,1]], 2))

GEMM_8x8X8_int32_INTRIN = "GEMM_8x8X8_32_WS"
tvm.tir.TensorIntrin.register(GEMM_8x8X8_int32_INTRIN, *get_gemm_ws_intrin(GEMM_8x8X8_int32_INTRIN, 8, 8, 8, "int32", [[0,1,0],[0,0,1],[1,1,1]], 2))

GEMM_8x8X8_int32_WS_INTRIN_T = "GEMM_8x8X8_32_WS_T"
tvm.tir.TensorIntrin.register(GEMM_8x8X8_int32_WS_INTRIN_T, *get_gemm_ws_intrin(GEMM_8x8X8_int32_WS_INTRIN_T, 8, 8, 8, "int32", [[0,1,0],[0,0,1],[1,1,1]], 2, True))

GEMM_8x8X8_int32_IS_INTRIN = "GEMM_8x8X8_32_IS"
tvm.tir.TensorIntrin.register(GEMM_8x8X8_int32_IS_INTRIN, *get_gemm_intrin(GEMM_8x8X8_int32_IS_INTRIN, 8, 8, 8, "int32", [[1,0,0],[0,0,1],[1,1,1]], 2))


MMc_2x2X2x2_int32_OS_INTRIN = "MMc_2x2x2x2_32_OS"
# tvm.tir.TensorIntrin.register(MMc_2x2X2x2_int32_OS_INTRIN, *get_MMC_intrin(MMc_2x2X2x2_int32_OS_INTRIN, 2, 2, 2, 2, "int32", [[1,0,0,0],[0,1,0,0],[1,1,1,0],[0,0,0,1]], 2))
tvm.tir.TensorIntrin.register(MMc_2x2X2x2_int32_OS_INTRIN, *get_MMC_intrin(MMc_2x2X2x2_int32_OS_INTRIN, 2, 2, 2, 2, "int32", [[1,0,0,0],[0,1,0,0],[1,1,1,0],[0,0,0,1]], 2))

MMc_2x2X2x2_int32_WS_INTRIN = "MMc_2x2x2x2_32_WS"
tvm.tir.TensorIntrin.register(MMc_2x2X2x2_int32_WS_INTRIN, *get_MMC_intrin(MMc_2x2X2x2_int32_WS_INTRIN, 2, 2, 2, 2, "int32", [[0,1,0,0],[0,0,1,0],[1,1,1,0],[0,0,0,1]], 2))

