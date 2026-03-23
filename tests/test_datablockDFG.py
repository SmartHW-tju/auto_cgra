import pytest
import tvm
# import tvm.testing
from tvm import te, tir
from tvm.script import tir as T
from tvm.tir.expr import IntImm
from rsat.abstract import TIRAbstractTransformer
from rsat.data_flow_graph import generate_cfg, BufferTouch, Substitute
from rsat.dfg_build import DFGBuild
from rsat.collector import CollectLoop

class TIRBlockAccess(TIRAbstractTransformer[None]):
    def __init__(self):
        super().__init__()
        self.iter_values_=[]

    def result(self):
        return self.iter_values_

    def visit_for(self, op: tir.For, arg):
        # self.iter_values_.append(op.iter_values)
        super().visit(op.body, arg)
        
    def visit_blockrealize(self, op: tir.BufferStore, arg):
        bind_iter = op.iter_values
        block_iter = op.block.iter_vars
        self.iter_values_.append({k:v for k,v in zip(block_iter, bind_iter)})
        super().visit(op.block, arg)

@T.prim_func
def elementwise(a: T.handle, b: T.handle) -> None:
    A = T.match_buffer(a, (128, 128, 128))
    B = T.match_buffer(b, (128, 128, 128))
    for i, j, k in T.grid(128, 128, 128):
        with T.block("B"):
            vi, vj, vk = T.axis.remap("SSS", [i, j, k])
            B[vi, vj, vk] = A[vi, vj, vk] * 2.0

@T.prim_func
def before_parallel(a: T.handle, b: T.handle) -> None:
    A = T.match_buffer(a, (128, 128))
    B = T.match_buffer(b, (128, 128))
    for i, j in T.grid(128, 128):
        with T.block("B"):
            vi, vj = T.axis.remap("SS", [i, j])
            B[vi, vj] = A[vi, vj] * 2.0

@T.prim_func
def matmul(a: T.handle, b: T.handle, c: T.handle) -> None:
    A = T.match_buffer(a, [2, 2])
    B = T.match_buffer(b, [2, 2])
    C = T.match_buffer(c, [2, 2])
    with T.block():
        T.reads(A[2, 2], B[2, 2])
        T.writes(C[2, 2])
        for i, j, k in T.grid(2, 2, 2):
            with T.block("matmul"):
                vi, vj, vk = T.axis.remap("SSR", [i, j, k])
                with T.init():
                    C[vi, vj] = T.float32(0)
                C[vi, vj] += A[vi, vk] * B[vk, vj]

@T.prim_func
def matmul_Vec(
    A: T.Buffer((512, 512), "float32"),
    B: T.Buffer((512, 512), "float32"),
    C: T.Buffer((512, 512), "float32"),
) -> None:
    # function attr dict
    T.func_attr({"global_symbol": "main", "tir.noalias": True})
    # body
    # with T.block("root")
    for i0, i1, i2 in T.grid(512, 512, 512):
        with T.block("C"):
            i, j, k = T.axis.remap("SSR", [i0, i1, i2])
            T.reads(C[i, j], A[i, k], B[k, j])
            T.writes(C[i, j])
            with T.init():
                C[i, j] = T.float32(0)
            C[i, j] = C[i, j] + A[i, k] * B[k, j]

def transformed(mod):
    seq = tvm.transform.Sequential(
        [
            tvm.tir.transform.LowerInitBlock(),
            tvm.tir.transform.ConvertBlocksToOpaque(),
            tvm.tir.transform.UnifyThreadBinding(),
            tvm.tir.transform.LowerMatchBuffer(),
            tvm.tir.transform.LowerOpaqueBlock()
        ]
    )
    mod = seq(mod)
    return mod

def transformed_Unroll(mod):
    with tvm.transform.PassContext(
        config={"tir.UnrollLoop": {"auto_max_depth": 32, "explicit_unroll": True}}
    ):
        seq = tvm.transform.Sequential(
            [
                tvm.tir.transform.UnrollLoop(),
            ]
        )
        mod = seq(mod)
    return mod


def test_block_access():
    sch = tir.Schedule(matmul, debug_mask="all")
    block_b = sch.get_block("matmul")
    i, j, k = sch.get_loops(block_b)
    sch.unroll(j)
    mod = transformed_Unroll(sch.mod)
    block_access = TIRBlockAccess()
    block_access.visit(mod["main"].body, None)
    print(mod)
    print(block_access.result())


def test_fuse():
    sch = tir.Schedule(matmul, debug_mask="all")
    # visualizer.visualize(sch.mod,"./normal_stmt.prototxt")
    block_b = sch.get_block("matmul")
    i, j, k = sch.get_loops(block_b)
    # sch.decompose_reduction(block_b, k)
    # i0, i1 = sch.split(i, factors=[None, 2])
    # j0, j1 = sch.split(j, factors=[None, 2])
    sch.reorder(i, j, k)
    # # sch.unroll(k)
    # sch.parallel(k)
    # sch.vectorize(i)
    # # sch.parallel(i)
    # # # sch.parallel(j)
    # sch.unroll(i)
    # sch.unroll(j)
    sch.unroll(k)
    # sch.fuse(k,i1, j1)
    mod = sch.mod
    # mod = transformed(sch.mod)
    loops_info = CollectLoop(mod["main"].body)
    for loop_type, infos in loops_info.items():
        print("loop_type: {}".format(loop_type))
        for info in infos:
            print("\t{}".format(info.dump()))
    mod = transformed_Unroll(mod)
    
    # block = mod["main"].body.block
    # print(block)
    # alloc_buffers = mod["main"].body.alloc_buffers
    # print(alloc_buffers)
    # buffer_var_map = {buf.data: buf for buf in alloc_buffers}
    # ret = tir.analysis.get_block_access_region(block, buffer_var_map)
    # print(ret)
    print(mod["main"].body)
    print(type(mod["main"].body.block.body))
    cfg = generate_cfg(mod["main"].body)
    for block in cfg.control_data_flow:
        print("{}\n".format(block.dump()))
    dfg = DFGBuild(cfg)
    # # dfg.visualization("/home/mprl/fpga/wzz/DFG")
    for node in dfg.getNode():
        # for i in range(len(node.operads_)):
        #     if type(node.operads_[i]) == auto_cgra.BufferTouch:
        #         node.operads_[i] = node.operads_[i].buffer
        print("id: {} operation: {}\n\toperads: {}\n\toutputs: {}".format(node.id_, 
                                                                          node.op_, 
                                                                          [operad.dump() if type(operad) == BufferTouch else operad for operad in node.operads_], 
                                                                          [operad.dump() if type(operad) == BufferTouch else operad for operad in node.outputs_]))
        for net in node.netIn_:
            print("\t NetIn: {}->{}".format(net.fr_, net.to_))
        for net in node.netOut_:
            print("\tNetOut:{}->{}".format(net.fr_, net.to_))
    dfg.visualization("/home/mprl/fpga/wzz/DFG")
    print(mod)

if __name__ == "__main__":
    test_fuse()
    # test_block_access()
    # vec()