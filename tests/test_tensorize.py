import pytest
import tvm
from tvm import te, tir
from tvm.script import tir as T
from tvm.tir.expr import IntImm
from rsat.generateDFG.data_flow_graph import generate_cfg, BufferTouch, get_buffer_scop, Substitute
from rsat.generateDFG.dfg_build import DFGBuild
from rsat.generateDFG.collector import CollectLoop, CollectBlock
from rsat.generateDFG.affine_generate import AffineBuild
from rsat.pnr import PnR

from rsat.mapping.utils import *
from rsat.mapping.arch import *
import time
import numpy as np
import sys, os
import cProfile

M = 8
N = 8
K = 8
L = 2
dtype = "int32"
arch_file = "/home/mprl/fpga/wzz/auto_cgra/IR/mesh_4x4.json"
start  = time.perf_counter()
arch = Arch(arch_file)
end_1  = time.perf_counter()

@T.prim_func
def matmul(a: T.handle, b: T.handle, c: T.handle):
    A = T.match_buffer(a, (M, K), dtype, scope="shared.inp1", offset_factor=2)
    B = T.match_buffer(b, (N, K), dtype, scope="shared.inp2", offset_factor=2)
    C = T.match_buffer(c, (M, N), dtype, scope="shared.out1", offset_factor=2)
    with T.block("root"):
        T.reads(C[0:M, 0:N], A[0:M, 0:K], B[0:N, 0:K])
        T.writes(C[0:M, 0:N])
        for i, j, k in T.grid(M, N, K):
            with T.block("update"):
                vii, vjj, vkk = T.axis.remap("SSR", [i, j, k])
                T.reads(C[vii, vjj], A[vii, vkk], B[vjj, vkk])
                T.writes(C[vii, vjj])
                C[vii, vjj] = C[vii, vjj] + A[vii, vkk] * B[vkk, vjj]

@T.prim_func
def Conv2d(a: T.handle, b: T.handle, c: T.handle):
    A = T.match_buffer(a, (M, K), dtype, scope="shared.inp1", offset_factor=2)
    B = T.match_buffer(b, (N, K), dtype, scope="shared.inp2", offset_factor=2)
    C = T.match_buffer(c, (M, N), dtype, scope="shared.out1", offset_factor=2)
    with T.block("root"):
        T.reads(C[0:M, 0:N], A[0:M, 0:K], B[0:N, 0:K])
        T.writes(C[0:M, 0:N])
        for i, j, k in T.grid(M, N, K):
            with T.block("update"):
                vii, vjj, vkk = T.axis.remap("SSR", [i, j, k])
                T.reads(C[vii, vjj], A[vii, vkk], B[vjj, vkk])
                T.writes(C[vii, vjj])
                C[vii, vjj] = C[vii, vjj] + A[vii, vkk] * B[vjj, vkk]

@T.prim_func
def ws_matmul(a: T.handle, b: T.handle, c: T.handle):
    A = T.match_buffer(a, (M, K), dtype, scope="shared.inp2", offset_factor=2)
    B = T.match_buffer(b, (N, K), dtype, scope="shared.inp1", offset_factor=2)
    C = T.match_buffer(c, (M, N), dtype, scope="shared.out1", offset_factor=2)
    with T.block("root"):
        T.reads(C[0:M, 0:N], A[0:M, 0:K], B[0:N, 0:K])
        T.writes(C[0:M, 0:N])
        for i, j, k in T.grid(M, N, K):
            with T.block("update"):
                vii, vjj, vkk = T.axis.remap("SSR", [i, j, k])
                T.reads(C[vii, vjj], A[vii, vkk], B[vjj, vkk])
                T.writes(C[vii, vjj])
                C[vii, vjj] = C[vii, vjj] + A[vii, vkk] * B[vjj, vkk]

def space_time_transformace(schedule, block_name, SpaceTime, space_dim):
    block = schedule.get_block(block_name)
    loopRv = schedule.get_loops(block)
    
    st_shape = SpaceTime.shape
    assert st_shape[1] == len(loopRv) 
    
    unroll_RV = [loopRv[loop] for dim in range(st_shape[0]) for loop in range(st_shape[1]) if dim < space_dim and SpaceTime[dim][loop] == 1]
    order_RV_ = [loopRv[loop] for dim in range(st_shape[0]) for loop in range(st_shape[1]) if dim >= space_dim and SpaceTime[dim][loop] == 1]
    
    order_RV = [rv for rv in order_RV_ if rv not in unroll_RV]
    order_RV.extend(unroll_RV)
    
    schedule.reorder(*order_RV)
    for rv in unroll_RV:
        schedule.unroll(rv)
        
    return schedule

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

def _get_block(s: tir.ScheduleState, name_hint: str):
    result = None

    def f_visit(node):
        nonlocal result
        if isinstance(node, tvm.tir.BlockRealize) and node.block.name_hint == name_hint:
            result = node

    func = s.mod["main"]
    tvm.tir.stmt_functor.post_order_visit(func.body, f_visit)
    assert result is not None and isinstance(result, tvm.tir.BlockRealize)
    return result
   
def test_DFG(st, name, is_weight_station=False):

    time_mat = [[1,1,1]]
    
    func = matmul if not is_weight_station else ws_matmul
    sch = tir.Schedule(func, debug_mask="all")
    sch = space_time_transformace(sch, "update", st, 2)
    sch.mod.show()
    mod = sch.mod
    loops_info = CollectLoop(mod["main"].body)
    for loop_type, infos in loops_info.items():
        print("loop_type: {}".format(loop_type))
        for info in infos:
            print("\t{}".format(info.dump()))
    block = _get_block(sch, "update")
    block_info = CollectBlock(block)
    for b in block_info:
        b.dump()
    buf_indces = {}
    for rd, indices in block_info[0].reads_indices.items():
        if not rd in buf_indces:
            buf_indces[rd] = indices
    for wr, indices in block_info[0].reads_indices.items():
        if not wr in buf_indces:
            buf_indces[wr] = indices
    stt_vmap = {}
    stt_range = {}
    for sl in loops_info["space_loops"]:
        stt_vmap[sl.loop_var] = tvm.tir.const(0, "int32")
        stt_range[sl.loop_var] = sl.loop_range.extent
    for tl in loops_info["time_loops"]:
        stt_vmap[tl.loop_var] = tvm.tir.const(0, "int32")
        stt_range[tl.loop_var] = tl.loop_range.extent
    stt_var = [sl.loop_var for sl in loops_info["space_loops"]] + [tl.loop_var for tl in loops_info["time_loops"]]
    time_PrimExpr = []
    time_mat_np = np.array(time_mat) 
    sum_logic_time = []
    for idx in range(time_mat_np.shape[0]):
        tmp = 0
        for idy in range(time_mat_np.shape[1]):
            tmp = tmp + stt_var[idy] * int(time_mat_np[idx, idy])
        time_PrimExpr.append(tmp)
    analyzer = tvm.arith.Analyzer()
    for time_primExpr in time_PrimExpr:
        expr_ = analyzer.const_int_bound(Substitute(time_primExpr, stt_range))
        sum_logic_time.append(expr_.min_value)

    print(mod)
    mod = transformed_Unroll(mod)
    # print(mod)
    # print(mod["main"].params)
    # print(mod["main"].buffer_map)
    buffer_scop = get_buffer_scop(mod)
    cfg = generate_cfg(mod["main"].body)
    print(cfg.axis_var_lookup)
    for block in cfg.control_data_flow:
        print("{}\n".format(block.dump()))
    dfg = DFGBuild(cfg, time_PrimExpr, stt_vmap, buf_indces, sum_logic_time, TimePE=True)
    # # dfg.visualization("/home/mprl/fpga/wzz/DFG")
    for node in dfg.getNode():
        # for i in range(len(node.operads_)):
        #     if type(node.operads_[i]) == auto_cgra.BufferTouch:
        #         node.operads_[i] = node.operads_[i].buffer
        print("id: {} logic_time: {} operation: {}\n\toperads: {}\n\toutputs: {}".format(node.id_, node.logic_time,
                                                                          node.op_, 
                                                                          [operad.dump() if type(operad) == BufferTouch else operad for operad in node.operads_], 
                                                                          [operad.dump() if type(operad) == BufferTouch else operad for operad in node.outputs_]))
        for net in node.netIn_:
            print("\t NetIn: {}->{}".format(net.fr_.dump() if isinstance(net.fr_, BufferTouch) else net.fr_, 
                                            net.to_.dump() if isinstance(net.to_, BufferTouch) else net.to_))
        for net in node.netOut_:
            print("\tNetOut:{}->{}".format(net.fr_.dump() if isinstance(net.fr_, BufferTouch) else net.fr_, 
                                           net.to_.dump() if isinstance(net.to_, BufferTouch) else net.to_))
    dfg.visualization("/home/mprl/fpga/wzz/DFG","dfg")
    
    
    start_1  = time.time()
    aff_gen = AffineBuild(arch, loops_info, block_info[0], 2, 16)
        
    writes_port = aff_gen.getWritePort()
    reads_port = aff_gen.getReadPort()
    pre_load = aff_gen.getPreLoad()
    SpaceRange = aff_gen.getSpaceRange()

    print("writes_port: {},\nreads_port: {},\npre_load: {},\nSpaceRange: {}".format(writes_port,reads_port, pre_load, SpaceRange))
    dfg_info, port_constrints = dfg.generateDot(reads_port, pre_load, SpaceRange, cfg.axis_var_lookup, buffer_scop, arch.get_port_bank())
    print(port_constrints)
    
    schedule = PnR(arch, dfg_info, [], dfg.cluster_ops, use_astar = True, port_constraints=port_constrints)
    
    port_start_time = aff_gen.get_port_logic_start_time(time_mat, port_constrints)
    logic_start_time = dfg.get_logic_time(port_start_time, schedule.compute_dfg_)
    print("logic_time: {}".format(logic_start_time))
    # logic_start_time = dfg.get_logic_time()
    
    end_2  = time.time()
    print(dfg.preload_seq)
    
    sch_result, mapping_info = schedule.pnr(logic_start_time, dfg.output_is_preload, dfg.getSameIterCluster())
    end_3  = time.time()
    # print("Time: %.3fs" % (end-start))
    
    path = os.path.join(os.getcwd(), 'tmp')
    os.makedirs(path, exist_ok=True)
    with open(os.path.join(path, "test_pnr_result_{}.log".format(name)), 'w') as file:
        sys.stdout = file
        for stage, info in sch_result.items():
            print("\n{} \tplacement and routing infomation:".format(stage))
            print(dict2str(info["placement"]))
            print(dict2str(info["routing"]))
                                
        for stage, info in mapping_info.items():
            print("\n{} configure infomation:".format(stage))
            for _, attr in info.items(): 
                attr.dump()
        print(schedule.get_lst_adg())
        print("read arch: {:.2f}, genDFG: {:.2f}, Time: {:.2f}".format(end_1-start, end_2-start_1, end_3-end_2))
        sys.stdout = sys.__stdout__
    print("read arch: {:.2f}, genDFG: {:.2f}, Time: {:.2f}".format(end_1-start, end_2-start_1, end_3-end_2))
    lst = schedule.get_lst_adg()
    print(dict2str(lst))
    
    # config_bit = schedule.generate_config_bit(2,32,16)
    # print(dict2str(config_bit))
    
    
    
    
if __name__ == "__main__":
    # test_BlockInfo_collect()
    # cProfile.run(test_DFG())
    
    test_DFG(np.array([[1,0,0],
                       [0,1,0],
                       [1,1,1]]), "os")
    test_DFG(np.array([[1,0,0],
                       [0,0,1],
                       [1,1,1]]), "is")
    test_DFG(np.array([[0,1,0],
                       [0,0,1],
                       [1,1,1]]), "ws", True)

    # test_dfg_dot()
    