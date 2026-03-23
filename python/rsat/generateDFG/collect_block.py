import tvm
from tvm import  tir
from tvm.script import tir as T
from rsat.generateDFG.abstract import TIRAbstractTransformer
from rsat.generateDFG.data_flow_graph import DataFlowBlock,AccessKind,BufferTouch
from typing import Dict, List
from rsat.generateDFG.data_flow_graph import Substitute

class BlockInfo():
    def __init__(self, name, iter, reads, writes, vmap):
        self.name = name
        self.iter_var = iter
        self.reads = reads
        self.writes = writes
        self.vmap = vmap
        self.reads_indices = {}
        self.writes_indices = {}
        
class CollectBlock(TIRAbstractTransformer[None]):
    def __init__(self, stmt):
        super().__init__()
        self.stmt_ = stmt
        self.block_info_ = []
        
    def visit_blockrealize(self, op: tir.BlockRealize, arg):
        iter_ver = op.iter_values
        block_node = op.block
        assert len(op.block.iter_vars) == len(op.iter_values)
        vmap = {}
        print(op.block.iter_vars)
        print(op.iter_values)
        for idx in range(len(op.block.iter_vars)):
            vmap[op.block.iter_vars[idx].var] = op.iter_values[idx]
        reads = [buf.buffer for buf in block_node.reads]
        writes = [buf.buffer for buf in block_node.writes]
        self.block_info_.append(BlockInfo(op.block.name_hint, iter_ver, reads, writes, vmap))
        super().visit_blockrealize(op, arg)
        
    def visit_bufferstore(self, op: tir.BufferStore, arg):
        buffer = op.buffer
        vmap = self.block_info_[-1].vmap
        sub_indices = [Substitute(index, vmap) for index in op.indices]
        self.block_info_[-1].reads_indices[buffer] = sub_indices
        super().visit_bufferstore(op, arg)
        
    def visit_bufferload(self, op: tir.BufferLoad, arg):
        buffer = op.buffer
        vmap = self.block_info_[-1].vmap
        sub_indices = [Substitute(index, vmap) for index in op.indices]
        self.block_info_[-1].writes_indices[buffer] = sub_indices  
        super().visit_bufferload(op, arg)
            