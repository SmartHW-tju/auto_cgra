import pytest
from typing import Dict, List
from typing import Any, List
import tvm
from tvm import  tir
from tvm.script import tir as T
from collections import deque
from pyvis.network import Network
import math
import networkx as nx
import os

from rsat.mapping.protocols import FullInst
from rsat.generateDFG.block_dfg import BlockDFGBuild, edge
from rsat.generateDFG.data_flow_graph import *
from rsat.logger import LOG, LOGA

class DFGBuild():
    def __init__(self, ControlFlowGraph, time_PrimExpr, stt_vmap, buf_indces, total_logic_time, vector = 1, TimePE=False):
        self.cfg_ = ControlFlowGraph
        self.node_ = []
        self.edge_ = []
        self.block_dfg_ = []
        self.free_predicate_parameters_ = ControlFlowGraph.free_predicate_parameters
        self.iterator_ranges_ = ControlFlowGraph.iterator_ranges
        self.preload_seq = None
        self.comput_seq = None
        self.dtype_bits = 0
        self.vector = vector
        
        self.TimePE=TimePE
        
        self.time_PrimExpr = time_PrimExpr
        self.stt_vmap = stt_vmap
        self.buf_indces = buf_indces
        self.total_logic_time = total_logic_time
        
        self.bfs_build(0)
        self.BackwardPropagate(len(self.cfg_.control_data_flow)-1)
        self.output_is_preload = False
        # self.sameIterationCluster()
    
    def bfs_build(self, node_idx):
        
        live_write = {}
        queue = deque([node_idx])
        visited = set()
        while queue:
            cur_node_idx = queue.popleft()
            block_dfg = self.getBlockDFGByBlockIdx(cur_node_idx)
            block = self.cfg_.control_data_flow[cur_node_idx]
            if block_dfg is None:
                block_dfg = BlockDFGBuild(cur_node_idx, block, self.time_PrimExpr, self.stt_vmap, self.buf_indces, self.total_logic_time,
                                          self.vector, self.node_, self.edge_)
                self.block_dfg_.append(block_dfg)
                self.node_ = block_dfg.getNode()
                self.edge_ = block_dfg.getEdge()
            # print("{} node: \n{}\n".format(cur_node_idx, self.node_))
            curr_write = block_dfg.getStoreBuffer()
            curr_read = block_dfg.getLoadBuffer()
            self.dtype_bits = max(self.dtype_bits, block_dfg.dtype_bits)
            
            for read_buf, to in curr_read.items():
                if isinstance(read_buf, BufferTouch):
                    for write_buf, fr in live_write.items():
                        res = read_buf.IsSubsetOf(write_buf, self.iterator_ranges_, self.free_predicate_parameters_)
                        # print("{}->{}  IsSubsetOf: {}".format(fr, to, res))
                        if res:
                            net = edge(fr, to)
                            self.addNodeNet(net)
                            
            new_live_write = {}
            for success_write, to in curr_write.items():
                if isinstance(success_write, BufferTouch):
                    for write_buf, fr in live_write.copy().items():
                        if isinstance(success_write, BufferTouch):
                            res = write_buf.IsSubsetOf(success_write, self.iterator_ranges_, self.free_predicate_parameters_)
                            # print("{}->{}  isOverWrite: {}".format(fr, to, res))
                            if res :
                                new_live_write[write_buf] = to
                    new_live_write[success_write] = to
            live_write.update(new_live_write) 
            
            if cur_node_idx not in visited:
                visited.add(cur_node_idx)
                node_success = []
                for successors_block in block.successors:
                    dep_block_idxs = successors_block.index
                    iter_range = {i.loop_var: i.loop_range for i in block.active_loop_iterators}
                    condition = tvm.tir.all(successors_block.post_condition)
                    if condition is None:
                        condition = tvm.tir.IntImm("bool", 1)
                    pre = Predicate(condition, iter_range, {})
                    # print("{}->{}   condition: {} ".format(cur_node_idx, dep_block_idxs, pre))
                    if isinstance(pre, tir.IntImm):
                        if  pre.value == 1:
                            node_success.append(dep_block_idxs)
                queue.extend(set(node_success) - visited)
                            
    def BackwardPropagate(self, node_idx):
        queue = deque([node_idx])
        visited = set()
        while queue:
            cur_node_idx = queue.popleft()
            block_dfg = self.getBlockDFGByBlockIdx(cur_node_idx)
            block = self.cfg_.control_data_flow[cur_node_idx]
            if block_dfg is None:
                block_dfg = BlockDFGBuild(cur_node_idx, block, self.time_PrimExpr, self.stt_vmap, self.buf_indces, self.total_logic_time, 
                                          self.vector, self.node_, self.edge_)
                self.node_ = block_dfg.getNode()
                self.edge_ = block_dfg.getEdge()
            # print("{} node: \n{}\n".format(cur_node_idx, self.node_))
            curr_write = block_dfg.getStoreBuffer()
            # curr_read = block_dfg.getLoadBuffer()
            curr_block_nodes = block_dfg.getBlockNodes()
            
            hasNoNetOut = True
            for wr_buf, to in curr_write.items():
                for node in curr_block_nodes:
                    nodeOut = node.netOut_
                    for net in nodeOut:
                        if to == net.fr_:
                            hasNoNetOut = False
                            continue
                    if(hasNoNetOut):
                        hasNoNetOut = False
                        net = edge(to, wr_buf)
                        self.node_[node.id_].netOut_.append(net)
                        
            if cur_node_idx not in visited:
                visited.add(cur_node_idx)
                node_predecessors = []
                for predecessors_block in block.predecessors:
                    dep_block_idxs = predecessors_block.index
                    iter_range = {i.loop_var: i.loop_range for i in block.active_loop_iterators}
                    condition = tvm.tir.all(predecessors_block.post_condition)
                    if condition is None:
                        condition = tvm.tir.IntImm("bool", 1)
                    pre = Predicate(condition, iter_range, {})
                    # print("{}->{}   condition: {} ".format(cur_node_idx, dep_block_idxs, pre))
                    if isinstance(pre, tir.IntImm):
                        if  pre.value == 1:
                            node_predecessors.append(dep_block_idxs)
                queue.extend(set(node_predecessors) - visited)
    
    # def sameIterationCluster(self):
    #     cluster = {}
    #     for node in self.node_:
    #         # if node.block_id_ not in cluster:
    #         #     cluster[node.block_id_] = ["op".join(str(node.id_))]
    #         # else:
    #         #     cluster[node.block_id_].append("op".join(str(node.id_)))
    #         cluster["op".join(str(node.id_))] = node.block_id_
    #     self.iter_cluster = cluster
    
    # def getIterCluster(self):
    #     return self.iter_cluster
    
    def getBlockDFGByBlockIdx(self, idx):
        for block in self.block_dfg_:
            if block.block_idx_ == idx:
                return block  
        return None             
                   
    def addNodeNet(self, edge):
        (nodeIdx, portIdx) = edge.to_     
        node = self.GetNodeByIdx(nodeIdx)
        net_in = node.netIn_
        find = False
        for net in net_in:
            if net.to_ == (nodeIdx, portIdx):
                self.node_[nodeIdx].netIn_.remove(net)
                self.node_[nodeIdx].netIn_.append(edge)
                find = True
        if not find:
            self.node_[nodeIdx].netIn_.append(edge)
        
        find = False
        (nodeIdx, portIdx) = edge.fr_     
        node = self.GetNodeByIdx(nodeIdx)
        net_out = node.netOut_
        for net in net_out:
            if net.fr_ == (nodeIdx, portIdx):
                self.node_[nodeIdx].netOut_.remove(net)
                self.node_[nodeIdx].netOut_.append(edge)
        if not find:
            self.node_[nodeIdx].netOut_.append(edge)
      
    def GetNodeByIdx(self, idx):
        try:
            node = self.node_[idx]
            return node
        except Exception as e:
            # Handle the exception here
            print("An error occurred:", str(e))
    
    def getBlockDFGidx(self, idx_block):
        for idx in range(len(self.block_dfg_)):
            if idx_block == self.block_dfg_[idx].getBlockIdx():
                return idx
      
    def getNode(self):
        return self.node_
    
    def getEdge(self):
        return self.edge_
            
    def visualization(self, graph_folder, graph_name = "dfg_result"):
        input_buf = set()
        input_buf_map = {}
        output_buf = set()
        output_buf_map = {}
        start_id = len(self.node_)
        
        network = Network(directed=True, width='100%', notebook=True, cdn_resources='remote')
        physics = True
        lineStyle = {'type': 'dynamic'}
        
        for node in self.node_:
            id = node.id_
            title = node.op_
            network.add_node(id, label=str(id) + "_" + node.op_, title=title, size=25, shape='circle', color='#f46049')
            
            for rd_buf in node.operads_:
                if isinstance(rd_buf, BufferTouch):
                    if not rd_buf.buffer in input_buf:
                        input_buf.add(rd_buf.buffer)
                        input_buf_map[rd_buf.buffer] = start_id
                        network.add_node(start_id, label="rd_"+rd_buf.buffer.name, size=25, shape='square', color='#ADF7B6')
                        start_id += 1
            
            for wr_buf in node.outputs_:
                if isinstance(wr_buf, BufferTouch):
                    if not wr_buf.buffer in output_buf:
                        output_buf.add(wr_buf.buffer)
                        output_buf_map[wr_buf.buffer] = start_id
                        network.add_node(start_id, label="wr_"+wr_buf.buffer.name, size=25, shape='square', color='#D7FFF1')
                        start_id += 1
        
        edge_visit = {}
        for node in self.node_:
            for net in node.netIn_:
                if isinstance(net.fr_, BufferTouch):
                    network.add_edge(input_buf_map[net.fr_.buffer], net.to_[0], smooth=lineStyle, color={'color': '#000000 ', 'opacity': .1}, dashes=True, physics=physics, weight=5)
                else:
                    if(net.fr_ not in edge_visit.keys()):
                        edge_visit[net.fr_] = net.to_
                        network.add_edge(net.fr_[0], net.to_[0], smooth=lineStyle, color={'color': '#000000 ', 'opacity': .1}, dashes=True, physics=physics, weight=5)
                        
            for net in node.netOut_:
                if isinstance(net.to_, BufferTouch):
                    network.add_edge(net.fr_[0], output_buf_map[net.to_.buffer], smooth=lineStyle, color={'color': '#000000 ', 'opacity': .1}, dashes=True, physics=physics, weight=5)
                else:
                    if(net.fr_ not in edge_visit.keys()):
                        edge_visit[net.fr_] = net.to_
                        network.add_edge(net.fr_[0], net.to_[0], smooth=lineStyle, color={'color': '#000000 ', 'opacity': .1}, dashes=True, physics=physics, weight=5)
        
        network.set_template
        network.show(graph_folder + '/' + graph_name + '.html')
        # print('Finished: ' + graph_folder + '/' + graph_name)

    def generateDot(self, flatten, pre_load, SpaceRange, axis_var_lookup, buffer_scop = {}, adg_port_bank={}):
        
        self.rd_wr_port = {}

        self.cluster_ops = []
        
        self.folding_mode = False
        
        full_insts = FullInst()
        
        def isPreLoad(buf):
            for i in pre_load:
                if i.same_as(buf):
                    return True
            return False
        
        def indicesToStr(indices):
            res = ""
            for i in indices:
                if isinstance(i, tir.Var):
                    res += i.name + "_"
                elif isinstance(i, tir.IntImm):
                    res += str(i.value) + "_"
                else:
                    res += str(i) + "_"
            return res[0:len(res)-1]
        
        def getPortIdx(buffer_touch):
            buf = buffer_touch.buffer
            predicate = buffer_touch.predicate
            index = -1
            if isPreLoad(buf):
                for idx in range(len(pre_load[buf])):
                    for space_node in pre_load[buf][idx]:
                        buf_value = get_vmap(buf, space_node, axis_var_lookup)
                        predicate = tvm.runtime.convert(predicate)
                        res = tvm.ir.structural_equal(Predicate(buf_value, SpaceRange, {}), Predicate(predicate, SpaceRange,{}))
                        if res:
                            index = idx
                            break
            else:  
                flatten_buf = flatten[buf]
                for idx, value in enumerate(flatten_buf):
                    buf_value = get_vmap(buf, value, axis_var_lookup)
                    predicate = tvm.runtime.convert(predicate)
                    res = tvm.ir.structural_equal(Predicate(buf_value, SpaceRange, {}), Predicate(predicate, SpaceRange,{}))
                    if res:
                        index = idx
                        break
            if index != -1:
                return index
            else:
                LOG.log("error", "Not found {}".format(buf))
                exit(1)
        
        def get_vmap(buf, indices, axis_var_lookup):
            vmap = []
            buf_axis = axis_var_lookup[buf]
            assert len(indices) == len(buf_axis)
            for i in range(len(indices)):
                axi = buf_axis[i]
                vmap.append(tir.EQ(tir.Sub(indices[i], axi), tir.const(0, "int32")))
            if len(vmap) > 1:
                res = vmap[0]
                for i in range(1,len(vmap)):
                    res = tir.And(res, vmap[i])
            else:
                res = vmap[0]
            analyzer = tvm.arith.Analyzer()
            res = analyzer.canonical_simplify(res)
            return res
        
        def gen_dot_file(ops:dict, inputs:dict, outputs:dict, edges:list, consts:list, name:str):
            path = os.path.join(os.getcwd(), 'tmp')
            # dot_name = path + "./" + name + ".dot"
            dot_name = path + "/" + name + ".dot"
            dot_file = open(dot_name, "w")
            dot_file.write("digraph{\n")
            for idx, op_name in ops.items():
                opds = full_insts.max_num_operand([op_name])
                assert opds != None, "CGRA does not support {}".format(op_name)
                dot_file.write("\"op{}\" [type=op,opcode={},operand={}]\n".format(str(idx), op_name, str(opds)))
                
            for idx, in_port in inputs.items():
                dot_file.write("\"{}\" [type=input,port={}]\n".format(str(idx), str(in_port)))
            
            for idx, out_port in outputs.items():
                dot_file.write("\"{}\" [type=output,port={}]\n".format(str(idx), str(out_port)))
                
            for const in consts:
                 dot_file.write("\"{}\" [type=const, datatype=int, value=1]\n".format(const))
            
            for edge in edges:
                ((fr_idx, fr_port, fr_bank_id), (to_idx, to_port, to_bank_id)) = edge
                dot_file.write("\"{}\" -> \"{}\" [source_idx={},sink_idx={},src_bank_id={},dst_bank_id={}]\n".format(str(fr_idx), str(to_idx), str(fr_port), str(to_port), str(fr_bank_id), str(to_bank_id)))
            
            dot_file.write('}\n')
            dot_file.close()
        
        def get_seq(ops:dict, inputs:dict, outputs:dict, edges:list, consts:list, cluster_ops:dict):
            seq = []

            tmp = []
            for idx, _ in inputs.items():
                seq.append(str(idx))
                
            for idx, _ in ops.items():
                if ("op" + str(idx)) in seq:
                    continue
                if not cluster_ops:
                    seq.append("op"+str(idx))
                else:
                    for _, inst_id in cluster_ops.items():
                        if idx in inst_id:
                            tmp = []
                            for op_id in inst_id:
                                tmp.append("op"+str(op_id))
                                seq.append("op"+str(op_id))
                            self.cluster_ops.append(tmp)
                                
            for idx, _ in outputs.items():
                seq.append(str(idx))
                
            for const in consts:
                seq.append(const)
                
            return seq
        
        port_constraint = {}
        preload_input = []
        compute_output = []
        self.sameIterationCluster = {}
        self.share_port = {}
        
        ### Generate preload dot file
        port_relation = {"out1":"inp1","out2":"inp2"}
        
        self.rd_wr_port["preload"] = {}
        self.rd_wr_port["preload"]["read"] = set()
        self.sameIterationCluster["preload"] = {}
        self.share_port["preload"] = {}

        ops = {}
        inputs = {}
        consts = []
        port_constraint_tmp = {}
        edges = set()
        op_id = len(pre_load.keys())
        for buf in pre_load.keys():
            nodes = pre_load[buf]
            
            if buf.name in buffer_scop:
                self.rd_wr_port["preload"]["read"].add(buffer_scop[buf.name].split(".")[1])
                
                if buffer_scop[buf.name].split(".")[1][0:3] == "out":
                    port_constraint_tmp["INPUT_" + buf.name] = buffer_scop[buf.name].split(".")[1]
                else:
                    port_constraint_tmp["INPUT_" + buf.name] = buffer_scop[buf.name].split(".")[1]
            
            folding = 1
            if self.TimePE:
                assert buffer_scop[buf.name].split(".")[1] in adg_port_bank,"{} not in adg port bank".format(buffer_scop[buf.name].split(".")[1])
                folding = math.ceil(len(nodes) // adg_port_bank[buffer_scop[buf.name].split(".")[1]])
                if folding > 1:
                    self.folding_mode = True
                    LOG.log("info", "PreLoad phase - PEs are executed sequentially, meaning that each PE may encompass multiple iterative operations that are executed in sequence.")
            
            preload_input.append(buf.name)
            inputs["INPUT_" + buf.name] = len(nodes)
            for port_idx in range(len(nodes)):
                port = port_idx
                if self.TimePE:
                    port = math.floor(port_idx // folding)
                
                name = "INPUT_" + buf.name
                # self.share_port["preload"][name] = {}
                # self.share_port["preload"][name][port_idx] = []
                for i in range(len(nodes[port_idx])):
                    
                    consts.append(buf.name + "_" + indicesToStr(nodes[port_idx][i]))

                    ops[op_id] = "Pass"

                    if i != 0:
                        fr = ("op"+str(op_id-1), 0, 0)
                        to = ("op"+str(op_id), 0, 0)
                        edges.add((fr, to))
                    else:
                        fr = (name, str(port), port_idx)    
                        to = ("op"+str(op_id), 0, 0)
                        edges.add((fr, to))
                    
                    if self.TimePE:
                        self.sameIterationCluster["preload"]["op"+str(op_id)] = str(math.floor(port_idx // folding)) + str(math.floor(i // folding))
                        # if port_idx not in self.share_port["preload"][name]:
                        #     self.share_port["preload"][port_idx] = []
                    else:
                        self.sameIterationCluster["preload"]["op"+str(op_id)] = op_id
                    
                    fr = ("op"+str(op_id), 0, 0)
                    op_id += 1
                    to = (buf.name + "_" + indicesToStr(nodes[port_idx][i]), 0, 0)
                    edges.add((fr, to))
                    
                    # self.sameIterationCluster["preload"]["op"+str(op_id)] = op_id
                       
        self.preload_seq = get_seq(ops=ops, inputs=inputs, outputs={}, edges=edges, consts=consts, cluster_ops={})
        LOG.log("info", "preload_seq: {}".format(self.preload_seq))
        
        gen_dot_file(ops=ops, 
                     inputs=inputs, 
                     outputs={}, 
                     edges=edges, 
                     consts=consts, 
                     name="preload")
        res = {}
        
        res["preLoad"] = {"ops":ops, "inputs":inputs, "outputs":{}, "consts":consts, "edges":edges}
        port_constraint["preload"] = port_constraint_tmp
        
        ### Generate compute dot file
        ops = {}
        inputs = {}
        outputs = {}
        consts = []
        port_constraint_tmp = {}
        edges = set()
        cluster_ops = {}
        
        self.rd_wr_port["compute"] = {}
        self.rd_wr_port["compute"]["read"] = set()
        self.rd_wr_port["compute"]["write"] = set()
        self.sameIterationCluster["compute"] = {}
        
        sameIter = {}
        op_mem_cluster = {}
        
        for node in self.node_:
            if not self.TimePE:
                self.sameIterationCluster["compute"]["op"+str(node.id_)] = node.block_id_
            else:
                if str(node.block_id_) not in sameIter:
                    sameIter[str(node.block_id_)] = []
                sameIter[str(node.block_id_)].append("op"+str(node.id_))
                # self.sameIterationCluster["compute"]["op"+str(node.id_)] = node.block_id_
                for opd in node.operads_:
                    if isinstance(opd, BufferTouch):
                        name = opd.buffer.name
                        if isPreLoad(opd.buffer):
                            continue
                        if ("op"+str(node.id_)) not in op_mem_cluster:
                            op_mem_cluster["op"+str(node.id_)] = {}
                        adg_port = buffer_scop[name].split(".")[1]
                        folding = math.ceil(len(nodes) // adg_port_bank[adg_port])
                        op_mem_cluster["op"+str(node.id_)][name] = math.floor(getPortIdx(opd) // folding)
                    if folding > 1:
                        self.folding_mode = True
                        LOG.log("info", "Compute phase - PEs are executed sequentially, meaning that each PE may encompass multiple iterative operations that are executed in sequence.")
                        
            if node.block_id_ in cluster_ops.keys():
                cluster_ops[node.block_id_].append(node.id_)
            else:
                cluster_ops[node.block_id_] = [node.id_]
            ops[node.id_] = node.op_
            for net in node.netIn_:
                if isinstance(net.fr_, BufferTouch):
                    buf = net.fr_
                    name = buf.buffer.name
                    if isPreLoad(buf.buffer):
                        consts.append(name + "_" + indicesToStr(buf.value.indices))
                        fr = (name + "_" + indicesToStr(buf.value.indices), 0, 0)
                    else:
                        adg_port = buffer_scop[name].split(".")[1]
                        port_constraint_tmp["INPUT_" + name] = adg_port
                        self.rd_wr_port["compute"]["read"].add(adg_port)
                        
                        in_name = "INPUT_" + name
                        if in_name not in inputs.keys():
                            inputs[in_name] = set()
                        inputs[in_name].add(getPortIdx(buf))
                        fr = (in_name, getPortIdx(buf))
                        
                        if self.TimePE:
                            assert adg_port ,"{} not in adg port bank".format(adg_port)
                            folding = math.ceil(len(nodes) // adg_port_bank[adg_port])
                            fr = (in_name, math.floor(getPortIdx(buf) // folding), getPortIdx(buf))
                        
                    to = ("op"+str(net.to_[0]), net.to_[1], 0)
                    edges.add((fr, to))
                else:
                    fr = ("op"+str(net.fr_[0]), net.fr_[1], 0)
                    to = ("op"+str(net.to_[0]), net.to_[1], 0)
                    edges.add((fr, to))
            for net in node.netOut_:
                if isinstance(net.to_, BufferTouch):
                    buf = net.to_
                    name = buf.buffer.name
                    if isPreLoad(net.to_.buffer):
                        fr = ("op"+str(net.fr_[0]), net.fr_[1], 0)
                        for net_ in node.netIn_:
                            if isinstance(net_.fr_, BufferTouch):
                                in_buf = net_.fr_
                                if in_buf.IsSubsetOf(buf,self.iterator_ranges_, self.free_predicate_parameters_):
                                    to = (name + "_" + indicesToStr(in_buf.value.indices), 0, 0)
                                    edges.add((fr, to))
                    adg_port = None
                    if name in buffer_scop:
                        adg_port = buffer_scop[name].split(".")[1]
                        port_constraint_tmp["OUTPUT_" + name] = buffer_scop[name].split(".")[1]
                        
                        self.rd_wr_port["compute"]["write"].add(buffer_scop[name].split(".")[1])
                        compute_output.append(name)
                        
                        if self.TimePE:
                            assert adg_port ,"{} not in adg port bank".format(adg_port)
                            folding = math.ceil(len(nodes) // adg_port_bank[adg_port])
                            
                    out_name = "OUTPUT_" + name
                    if out_name not in outputs.keys():
                        outputs[out_name] = set()
                    outputs[out_name].add(getPortIdx(buf))
                    to = (out_name, getPortIdx(buf), 0)
                    
                    if self.TimePE:
                        to = (out_name, math.floor(getPortIdx(buf) // folding), getPortIdx(buf))
                    
                    fr = ("op"+str(net.fr_[0]), net.fr_[1], 0)
                    edges.add((fr, to))
                else:
                    fr = ("op"+str(net.fr_[0]), net.fr_[1], 0)
                    to = ("op"+str(net.to_[0]), net.to_[1], 0)
                    edges.add((fr, to))
        tmp = inputs.copy()
        inputs.clear()
        for buf, port_num in tmp.items():
            inputs[buf] = len(port_num)
        tmp = outputs.copy()
        outputs.clear()
        for buf, port_num in tmp.items():
            outputs[buf] = len(port_num)
            
        self.comput_seq = get_seq(ops=ops, inputs=inputs, outputs=outputs, edges=edges, consts=consts, cluster_ops=cluster_ops)

        for _, cl_ in sameIter.items():
            block_input_ouput = {}
            for op_ in cl_:
                if op_ not in op_mem_cluster:
                    continue
                block_input_ouput.update(op_mem_cluster[op_]) 
            for op_ in cl_:
                code_ = ''.join(key + str(value) for key, value in block_input_ouput.items())
                self.sameIterationCluster["compute"][op_] = code_

        
        LOG.log("info", "sameIterationCluster:\n\t{}".format(self.sameIterationCluster))                        
                                


        gen_dot_file(ops=ops, 
                     inputs=inputs, 
                     outputs=outputs, 
                     edges=edges, 
                     consts=consts, 
                     name="compute")
        
        # g = nx.nx_pydot.read_dot(r"./compute.dot")
                
        
        res["compute"] = {"ops":ops, "inputs":inputs, "outputs":outputs, "consts":consts, "edges":edges}
        port_constraint["compute"] = port_constraint_tmp
        
        for tmp in preload_input:
            if tmp in compute_output:
                self.output_is_preload = True
        return res, port_constraint

    def getSameIterCluster(self):
        return self.sameIterationCluster

    def get_logic_time(self, port_start_time, dfg):
        logic_time = {}
        for node in self.node_:
            logic_time["op"+str(node.id_)] = node.logic_time
        
        from rsat.mapping.utils import reoderDictByList
        _topoSeq = reoderDictByList(dfg.topologic(), self.cluster_ops)
        
        LOG.log("info", "_topoSeq: {}".format(_topoSeq))
        LOG.log("info", "op logic time: {}".format(logic_time))
        LOG.log("info", "cluster ops: {}".format(self.cluster_ops))

        
        # init logic starting time
        logic_start_time_for_all = {}
        for name, _ in dfg.vertices().items(): 
            logic_start_time_for_all[name] = 0
        
        for name in _topoSeq: 
            for net in dfg.netsOut(name):
                sink = net.to()[0]
                if name[0:2] == "IN": # is input port
                    port = net.attrs()["source_idx"]
                    if name+"."+str(port) in port_start_time:
                        tmp_time = port_start_time[name+"."+str(port)]
                    else:
                        tmp_time = 0
                else:
                    if name in logic_start_time_for_all:
                        tmp_time = logic_start_time_for_all[name]
                    else:
                        tmp_time = 0
                logic_start_time_for_all[sink] = max(logic_start_time_for_all[sink], tmp_time)
        # for pair in self.cluster_ops:
        #     max_logic_time = 0
        #     for op in pair:
        #         max_logic_time = max(max_logic_time, logic_start_time_for_all[op])
        #     for op in pair:
        #         logic_start_time_for_all[op] = max_logic_time
                
        # for name in _topoSeq: 
        #     for net in dfg.netsOut(name):
        #         sink = net.to()[0]
        #         if name[0:2] == "IN" : # is input port
        #             port = net.attrs()["source_idx"]
        #             if name+"."+str(port) in port_start_time:
        #                 tmp_time = port_start_time[name+"."+str(port)]
        #                 logic_time[sink] = tmp_time
        # for pair in self.cluster_ops:
        #     max_logic_time = 0
        #     for op in pair:
        #         max_logic_time = max(max_logic_time, logic_time[op])
        #     for op in pair:
        #         logic_time[op] = max_logic_time
        return logic_start_time_for_all
        