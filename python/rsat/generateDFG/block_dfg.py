import tvm
from tvm import  tir
from tvm.script import tir as T
from rsat.generateDFG.abstract import TIRAbstractTransformer
from rsat.generateDFG.data_flow_graph import DataFlowBlock,AccessKind, Substitute
from rsat.generateDFG.op_visitor import OpVisitor
from rsat.utils import dtype_to_bits
from rsat.logger import LOG

def error_exit(message):
    print(message)
    exit(1)

class edge():
    def __init__(self, fr, to):
        self.fr_ = fr
        self.to_ = to
    
        # def isSame(self, other):
        #     if self.fr_ == other.fr_ and self.to_ == other.to_:
        #         return True
        #     return False    
    
class node:
    def __init__(self, id, logic_time):
        self.block_id_ = None
        self.id_ = id
        self.op_ = None
        self.operads_ = list()
        self.outputs_ = list()
        self.netIn_ = list()
        self.netOut_ = list()
        self.dataBits_ = 1
        self.logic_time = logic_time
    
    def setBlockID(self, id):
        self.block_id_ = id
    
    def addNetIn(self, net):
        self.netIn_.append(net)
        
    def addNetOut(self, net):
        self.netOut_.append(net)

    def deletNetIn(self, net):
        self.netIn_.remove(net)
    
    def deletNetOut(self, net):
        self.netOut_.remove(net)

class BlockDFGBuild(TIRAbstractTransformer[None]):
    def __init__(self, block_idx, DataFlowBlock, time_PrimExpr, stt_vmap, buf_indces, total_logic_time, vector=1, node:list = [], edge:list = []):
        super().__init__()
        self.lable_ = DataFlowBlock
        self.block_idx_ = block_idx
        self.node_ = node.copy()
        self.edge_ = edge.copy()
        self.load_buffer_ = []
        self.store_buffer_ = []  
        self.dtype_bits = 0
        
        self.logic_time = 0
        
        self.vectorSize_ = ""
        if vector > 1:
            self.vectorSize_ = "x"+str(vector)
        
        curr_stt_vamp = stt_vmap.copy()
        
        activate_loop = [lp.loop_var for lp in DataFlowBlock.active_loop_iterators]
        for touch in DataFlowBlock.touch_points:
            if touch.touch_type == AccessKind.Read:
                self.load_buffer_.append(touch)
            elif touch.touch_type == AccessKind.Write:
                self.store_buffer_.append(touch)
                
            indices = buf_indces[touch.buffer]
            
            if isinstance(touch.value, tir.BufferLoad) or isinstance(touch.value, tir.BufferStore):
                buf_value_indices = touch.value.indices
                for idx in range(len(indices)):
                    if indices[idx] in activate_loop:
                        continue
                    curr_stt_vamp[indices[idx]] = buf_value_indices[idx]
        
        tmp_logic_time = []

        analyzer = tvm.arith.Analyzer()
        for tmp in time_PrimExpr:
            expr_ = analyzer.const_int_bound(Substitute(tmp, curr_stt_vamp))
            tmp_logic_time.append(expr_.min_value)
        
        # LOG.log("info", "logic_time = {}".format(tmp_logic_time))
        
        if len(time_PrimExpr) > 1:
            total_time = 0
            for idx in range(len(time_PrimExpr)):
                total_time = total_time + tmp_logic_time[idx]
                # if idx == 0:
                #     total_time = tmp_logic_time[0]
                # else:
                #     # TODO:fix bug
                #     if tmp_logic_time == 0:
                #         total_time = total_time * tmp_logic_time[idx]
                #     else:
                #         total_time = total_time * tmp_logic_time[idx]
            self.logic_time = total_time
        else:
            self.logic_time = tmp_logic_time[0]
            
        
        for wr in self.store_buffer_:
            self.visit(wr.value, [wr, None])
            
        self.proProcessing()
        self.block_node_ = self.node_[len(node):-1]

    def getStoreBuffer(self):
        res = {}
        for node_idx in range(len(self.block_node_)):
            for out_idx in range(len(self.block_node_[node_idx].outputs_)):
                res[self.block_node_[node_idx].outputs_[out_idx]] = (self.block_node_[node_idx].id_, out_idx)
        return res
    
    def getLoadBuffer(self):
        res = {}
        for node_idx in range(len(self.block_node_)):
            for in_idx in range(len(self.block_node_[node_idx].operads_)):
                res[self.block_node_[node_idx].operads_[in_idx]] = (self.block_node_[node_idx].id_, in_idx)
        return res
    
    def getBlockNodes(self):
        return self.block_node_
    
    def proProcessing(self):
        lenth_node = len(self.node_)
        for node_idx in range(lenth_node):
            node = self.node_[node_idx]
            for idx in range(len(node.operads_)):
                if isinstance(node.operads_[idx], tir.BufferLoad):
                    buf = next((item for item in self.load_buffer_ if item.buffer == node.operads_[idx].buffer), None) or error_exit("Error: node not found")
                    self.node_[node_idx].operads_[idx] = buf
        
        for node_idx in range(lenth_node):
            node = self.node_[node_idx]
            for netIdx in range(len(node.netIn_)):
                net = node.netIn_[netIdx]
                (fr, to) = (net.fr_, net.to_)
                if isinstance(fr, tir.BufferLoad):
                    buf = next((item for item in self.load_buffer_ if item.buffer == fr.buffer), None)
                    if buf != None:
                        self.node_[node_idx].netIn_[netIdx] = edge(buf, to)
                
    def getNodeIdxByRdBuffer(self, RdBuf):
        for node_idx in range(len(self.node_)):
            for in_idx in range(len(self.node_[node_idx].operads_)):
                if self.node_[node_idx].operads_[in_idx] == RdBuf:
                    return (node_idx, in_idx)
        return None
    
    def getNodeIdxByWrBuffer(self, WrBuf):
        for node_idx in range(len(self.node_)):
            for out_idx in range(len(self.node_[node_idx].outputs_)):
                if self.node_[node_idx].outputs_[out_idx] == WrBuf:
                    return (node_idx, out_idx)
        return None
    
    def getBlockIdx(self):
        return self.block_idx_
    
    def getNode(self):
        return self.node_
    
    def getEdge(self):
        return self.edge_
    
    def addNode(self, id):
        self.node_.append(node(id, self.logic_time))
    
    def addEdge(self, edge):
        self.edge_.append(edge)
    
    def currentNode(self):
        return self.node_[-1]
    
    def appendNode(self):
        if len(self.node_) == 0:
            self.addNode(0)
            self.node_[-1].setBlockID(self.block_idx_)
            return self.node_[-1]
        cur_id = self.currentNode().id_
        self.addNode(cur_id+1)
        self.node_[-1].setBlockID(self.block_idx_)
        return self.node_[-1]
    
    def findNode(self, id):
        return next((node for node in self.node_ if node.id_ == id), None) or error_exit("Error: node not found")
        
    def visit_bufferload(self, op: tir.BufferLoad, arg):
        cur_node = self.currentNode()
        cur_node.operads_.append(op)
        op_visitor = OpVisitor(op)
        _, res_bits = op_visitor.get_res()
        cur_node.dataBits_ = res_bits        
        net = edge(op, arg[1])
        self.addEdge(net)
        cur_node.addNetIn(net)

    def apply(self, op, cur_node, arg):
        op_a_is_buf = False
        op_b_is_buf = False
        if isinstance(op.a, tir.BufferLoad):
            op_a_is_buf = True
            self.visit_bufferload(op.a, [op, (cur_node.id_, 0)])
        if isinstance(op.b, tir.BufferLoad):
            op_b_is_buf = True
            self.visit_bufferload(op.b, [op, (cur_node.id_, 1)])
        if not op_a_is_buf:
            cur_node.operads_.append(op.a)
            self(op.a, [None, (cur_node.id_, 0)])
        if not op_b_is_buf:
            cur_node.operads_.append(op.b)
            self(op.b, [None, (cur_node.id_, 1)])
        if not arg[1] is None:
            net = edge((cur_node.id_, 0), arg[1])
            self.addEdge(net)
            cur_node.addNetOut(net)
            arg_node = self.findNode(arg[1][0])
            arg_node.addNetIn(net)
        if arg[0] is None:
            cur_node.outputs_.append(op)
        else:
            cur_node.outputs_.append(arg[0])
        
    def applyConstant(self, op, cur_node, arg):
        cur_node.operads_.append(op.value)
        cur_node.outputs_.append(arg[0])
        if not arg[1] is None:
            net = edge((cur_node.id_, 0), arg[1])
            self.addEdge(net)
            cur_node.addNetOut(net)
            arg_node = self.findNode(arg[1][0])
            arg_node.addNetIn(net)
            
        
    def visit_add(self, op: tir.Add, arg):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "Add" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_sub(self, op: tir.Sub, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "Sub" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)

    def visit_mul(self, op: tir.Mul, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "Mul" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_div(self, op: tir.Div, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "Div" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_mod(self, op: tir.Mod, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "Mod" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_floordiv(self, op: tir.FloorDiv, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "FloorDiv" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_floormod(self, op: tir.FloorMod, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "FloorMod" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)

    def visit_min(self, op: tir.Min, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "Min" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_max(self, op: tir.Max, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "Max" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_eq(self, op: tir.EQ, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "EQ"  + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_ne(self, op: tir.NE, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "Ne" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_lt(self, op: tir.LT, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "LT" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_le(self, op: tir.LE, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "LE" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)

    def visit_gt(self, op: tir.GT, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "GT" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)



    def visit_ge(self, op: tir.GE, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "GE" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_and(self, op: tir.And, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "AND" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_or(self, op: tir.Or, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "OR" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        self.apply(op, cur_node, arg)


    def visit_not(self, op: tir.Not, arg=None):
        cur_node = self.appendNode()
        op_visitor = OpVisitor(op)
        res_dtype, res_bits = op_visitor.get_res()
        self.dtype_bits = max(self.dtype_bits, int(res_bits))
        cur_node.op_ = res_dtype + "NOT" + res_bits + self.vectorSize_
        cur_node.dataBits_ = res_bits
        if isinstance(op.a, tir.BufferLoad):
            self.visit_bufferload(op.a, [None, (cur_node.id_, 0)])
        else:
            self(op.a, [None, (cur_node.id_, 0)])
        if not arg[1] is None:
            net = edge((cur_node.id_, 0), arg[1])
            self.addEdge(net)
            cur_node.addNetOut(net)
            arg_node = self.findNode(arg[1][0])
            arg_node.addNetIn(net)
        if arg[0] is None:
            cur_node.outputs_.append(op)
        else:
            cur_node.outputs_.append(arg[0])
            
    def visit_intimm(self, op: tir.IntImm, arg=None):
        cur_node = self.appendNode()
        cur_node.op_ = "IntImm"
        self.applyConstant(op, cur_node, arg)

    def visit_floatimm(self, op: tir.FloatImm, arg=None):
        cur_node = self.appendNode()
        cur_node.op_ = "floatimm"
        self.applyConstant(op, cur_node, arg)

    def visit_stringimm(self, op: tir.StringImm, arg=None):
        cur_node = self.appendNode()
        cur_node.op_ = "stringimm"
        self.applyConstant(op, cur_node, arg)

    # @abstractmethod
    # def visit_any(self, op: tir.Any, arg=None):
    #     ...

    # @abstractmethod
    # def visit_attrstmt(self, op: tir.AttrStmt, arg=None):
    #     ...

    # @abstractmethod
    # def visit_ifthenelse(self, op: tir.IfThenElse, arg=None):
    #     ...

