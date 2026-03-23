	Buffer:C, indices:[i, j], flatten:[[0, 1], [0, 1]]
	Buffer:A, indices:[i, k], flatten:[[0, 1], [k]]
	Buffer:B, indices:[j, k], flatten:[[0, 1], [k]]
self.preload_seq:  ['INPUT_C', 'op1', 'op2', 'op3', 'op4', 'C_0_0', 'C_0_1', 'C_1_0', 'C_1_1']
self.comput_seq:  ['INPUT_A', 'INPUT_B', 'op0', 'op1', 'op2', 'op3', 'op4', 'op5', 'op6', 'op7', 'OUTPUT_C', 'C_0_0', 'C_0_1', 'C_1_0', 'C_1_1']
{'OUTPUT_C': 'out1', 'INPUT_A': 'inp1', 'INPUT_B': 'inp2'}
[Warring] can not find valid placement and route for "GEMM_2x2X2_f32_OS", and try again!
get_lst_adg:  {'preLoad': {'op1': 9, 'op2': 17, 'op3': 9, 'op4': 17, 'C_0_0': 10, 'C_0_1': 18, 'C_1_0': 10, 'C_1_1': 18, 'INPUT_C': 7}, 'compute': {'op0': 16, 'op1': 12, 'op2': 18, 'op3': 14, 'op4': 16, 'op5': 12, 'op6': 16, 'op7': 12, 'C_0_0': 0, 'C_0_1': 0, 'C_1_0': 0, 'C_1_1': 0, 'INPUT_A': 8, 'INPUT_B': 8, 'OUTPUT_C': 20}}
[i, j, k]
[i, k]
var:i, var_range:T.Range(0, 2)
var:k, var_range:T.Range(0, 2)
time_map: T.Add(0, 0) + k
min_value:0, max_value:2
var:i, var_range:T.Range(0, 2)
var:k, var_range:T.Range(0, 2)
time_map: T.Add(1, 0) + k
min_value:1, max_value:3
[i, j, k]
[j, k]
var:j, var_range:T.Range(0, 2)
var:k, var_range:T.Range(0, 2)
time_map: T.Add(0, 0) + k
min_value:0, max_value:2
var:j, var_range:T.Range(0, 2)
var:k, var_range:T.Range(0, 2)
time_map: T.Add(0, 1) + k
min_value:1, max_value:3
[i, j, k]
[i, j]
var:i, var_range:T.Range(0, 2)
var:j, var_range:T.Range(0, 2)
time_map: T.Add(T.Add(0, 0), 0)
min_value:0, max_value:0
var:i, var_range:T.Range(0, 2)
var:j, var_range:T.Range(0, 2)
time_map: T.Add(T.Add(0, 1), 0)
min_value:1, max_value:1
var:i, var_range:T.Range(0, 2)
var:j, var_range:T.Range(0, 2)
time_map: T.Add(T.Add(1, 0), 0)
min_value:1, max_value:1
var:i, var_range:T.Range(0, 2)
var:j, var_range:T.Range(0, 2)
time_map: T.Add(T.Add(1, 1), 0)
min_value:2, max_value:2
preload:

Ub 17
port_sel affine infomation: 
range: [2, 2]
stride: [1, 0]
start_addr: 0
dim: 2
cycle_stride: [2, 2]
cycle_start_addr: 0
cycle_dim: 2
write port affine infomation
0 
range: [2, 2]
stride: [1, 1]
start_addr: 0
dim: 2
cycle_stride: [2, 2]
cycle_start_addr: 0
cycle_dim: 2
read port affine infomation
spm_addr_gen affine infomation
range: [2, 2]
stride: [1, 1]
start_addr: 0
dim: 2
cycle_stride: [2, 2]
cycle_start_addr: 0
cycle_dim: 2


compute:

Ub 17
port_sel affine infomation: 
range: [2, 2, 4]
stride: [1, 0, 0]
start_addr: 0
dim: 3
cycle_stride: [2, 2, 2]
cycle_start_addr: 0
cycle_dim: 3
write port affine infomation
0 
range: [2, 2, 4]
stride: [1, 1, 1]
start_addr: 0
dim: 3
cycle_stride: [2, 2, 2]
cycle_start_addr: 0
cycle_dim: 3
read port affine infomation
0 
range: [2, 2, 4]
stride: [0, 1, 1]
start_addr: 0
dim: 3
cycle_stride: [40, 40, 40]
cycle_start_addr: 0
cycle_dim: 3
1 
range: [2, 2, 4]
stride: [0, 1, 1]
start_addr: 0
dim: 3
cycle_stride: [40, 40, 40]
cycle_start_addr: 40
cycle_dim: 3
spm_addr_gen affine infomation
range: [2, 2, 4]
stride: [1, 1, 1]
start_addr: 0
dim: 3
cycle_stride: [2, 2, 2]
cycle_start_addr: 0
cycle_dim: 3



Ub 18
port_sel affine infomation: 
range: [2, 2, 4]
stride: [1, 0, 0]
start_addr: 0
dim: 3
cycle_stride: [2, 2, 2]
cycle_start_addr: 0
cycle_dim: 3
write port affine infomation
0 
range: [2, 2, 4]
stride: [1, 1, 1]
start_addr: 0
dim: 3
cycle_stride: [2, 2, 2]
cycle_start_addr: 0
cycle_dim: 3
read port affine infomation
0 
range: [2, 2, 4]
stride: [0, 1, 1]
start_addr: 0
dim: 3
cycle_stride: [40, 40, 40]
cycle_start_addr: 0
cycle_dim: 3
1 
range: [2, 2, 4]
stride: [0, 1, 1]
start_addr: 0
dim: 3
cycle_stride: [40, 40, 40]
cycle_start_addr: 40
cycle_dim: 3
spm_addr_gen affine infomation
range: [2, 2, 4]
stride: [1, 1, 1]
start_addr: 0
dim: 3
cycle_stride: [2, 2, 2]
cycle_start_addr: 0
cycle_dim: 3



Ub 19
port_sel affine infomation: 
range: [2, 2]
stride: [0, 0]
start_addr: 0
dim: 2
cycle_stride: [120, 120]
cycle_start_addr: 120
cycle_dim: 2
write port affine infomation
0 
range: [2, 0, 4]
stride: [0, 1, 0]
start_addr: 0
dim: 3
cycle_stride: [2, 2, 2]
cycle_start_addr: 20
cycle_dim: 3
1 
range: [2, 0, 4]
stride: [0, 1, 0]
start_addr: 0
dim: 3
cycle_stride: [2, 2, 2]
cycle_start_addr: 40
cycle_dim: 3
2 
range: [2, 0, 4]
stride: [0, 1, 0]
start_addr: 0
dim: 3
cycle_stride: [2, 2, 2]
cycle_start_addr: 40
cycle_dim: 3
3 
range: [2, 0, 4]
stride: [0, 1, 0]
start_addr: 0
dim: 3
cycle_stride: [2, 2, 2]
cycle_start_addr: 60
cycle_dim: 3
read port affine infomation
0 
range: [2, 2]
stride: [1, 1]
start_addr: 60
dim: 2
cycle_stride: [120, 120]
cycle_start_addr: 120
cycle_dim: 2
spm_addr_gen affine infomation
range: [2, 2]
stride: [1, 1]
start_addr: 0
dim: 2
cycle_stride: [120, 120]
cycle_start_addr: 120
cycle_dim: 2


A A_shared_inp1
global shared.inp1
<class 'tvm.tir.buffer.Buffer'>
buf:A, shape: [2, 16, 2], strides: [32, 2, 1], elem_offset: i_0_0 * 128 + i_0_1 * 64
[2, 16, 2]
B B_shared_inp2
global shared.inp2
<class 'tvm.tir.buffer.Buffer'>
buf:B, shape: [4, 16, 2], strides: [32, 2, 1], elem_offset: j_0_0 * 128
[4, 16, 2]
buf:C, shape: [4, 16, 2], strides: [32, 2, 1], elem_offset: i_0_0 * 128
[4, 16, 2]
[i_1, j_1]
buf:C_shared_out1, shape: [2, 2], strides: [32, 1], elem_offset: i_0_0 * 128 + i_0_1 * 64 + j_0_0 * 4 + j_0_1 * 2
[2, 2]
# from tvm.script import ir as I
# from tvm.script import tir as T

@I.ir_module
class Module:
    @T.prim_func
    def main(A: T.Buffer((16, 2, 16, 2), "float32"), B: T.Buffer((16, 2, 16, 2), "float32"), C: T.Buffer((32, 32), "float32")):
        T.func_attr({"global_symbol": "main", "tir.noalias": T.bool(True)})
        T.rsat.coproc_dep_push(3, 1)
        for i_0_0 in range(8):
            T.rsat.coproc_dep_pop(3, 1)
            T.rsat.coproc_dep_push(2, 1)
            for j_0_0, i_0_1 in T.grid(8, 2):
                rsat = T.int32()
                with T.attr(T.iter_var(rsat, None, "ThreadIndex", "rsat"), "coproc_scope", 1):
                    T.rsat.coproc_dep_pop(2, 1)
                    T.call_extern("int32", "RSATLoadBuffer2D", T.tvm_thread_context(T.rsat.command_handle()), A.data, i_0_0 * 64 + i_0_1 * 32, 32, 1, 32, 0, 0, 0, 0, i_0_0 * 8 + i_0_1 * 4, 0)
                    T.call_extern("int32", "RSATLoadBuffer2D", T.tvm_thread_context(T.rsat.command_handle()), B.data, j_0_0 * 64, 64, 1, 64, 0, 0, 0, 0, j_0_0 * 8, 1)
                    T.rsat.coproc_dep_push(1, 3)
                T.rsat.coproc_dep_pop(1, 3)
                T.rsat.coproc_dep_push(2, 3)
                for j_0_1 in range(2):
                    with T.attr(T.iter_var(rsat, None, "ThreadIndex", "rsat"), "coproc_scope", 3):
                        T.rsat.coproc_dep_pop(2, 3)
                        T.call_extern("int32", "RSATLoadInitBuffer2D", T.tvm_thread_context(T.rsat.command_handle()), i_0_0 * 64 + i_0_1 * 32 + j_0_0 * 2 + j_0_1, 1, 2, 16, 0, 0, 0, 0, 2)
                        T.rsat.coproc_dep_push(3, 2)
                    T.attr(T.iter_var(rsat, None, "ThreadIndex", "rsat"), "coproc_scope", 2)
                    T.rsat.coproc_dep_pop(3, 2)
                    with T.attr(T.iter_var(rsat, None, "ThreadIndex", "rsat"), "coproc_configure_scope", "RSATPushConfigure"):
                        T.call_extern("int32", "RSATExternAff", T.tvm_thread_context(T.rsat.command_handle()), 387511)
                        T.call_extern("int32", "RSATExternCfg", T.tvm_thread_context(T.rsat.command_handle()), 326358)
                        T.call_extern("int32", "RSATComp", T.tvm_thread_context(T.rsat.command_handle()), 1, 0, 0, 387511, 326358)
                        T.call_extern("int32", "RSATExternAff", T.tvm_thread_context(T.rsat.command_handle()), 304521)
                        T.call_extern("int32", "RSATExternCfg", T.tvm_thread_context(T.rsat.command_handle()), 883552)
                        T.call_extern("int32", "RSATComp", T.tvm_thread_context(T.rsat.command_handle()), 1, 1, 3, 304521, 883552)
                    T.rsat.coproc_dep_push(2, 3)
                T.rsat.coproc_dep_push(2, 1)
                T.rsat.coproc_dep_pop(2, 3)
            T.rsat.coproc_dep_push(2, 3)
            T.rsat.coproc_dep_pop(2, 1)
            rsat = T.int32()
            T.attr(T.iter_var(rsat, None, "ThreadIndex", "rsat"), "coproc_scope", 3)
            T.rsat.coproc_dep_pop(2, 3)
            T.call_extern("int32", "RSATStoreBuffer2D", T.tvm_thread_context(T.rsat.command_handle()), i_0_0 * 8, 2, C.data, i_0_0 * 64, 64, 1, 64)
            T.rsat.coproc_dep_push(3, 1)
        T.rsat.coproc_dep_pop(3, 1)
        T.rsat.coproc_sync()
