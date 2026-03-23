
import tvm
from tvm import tir
from tvm.script import tir as T
from tvm.tir.stmt import ForKind
from tvm.tir.expr import IntImm
from tvm.topi import utils
from rsat.environment import get_env
from rsat.generateDFG.data_flow_graph import generate_cfg, BufferTouch, get_buffer_scop, Substitute
from rsat.generateDFG.dfg_build import DFGBuild
from rsat.generateDFG.collector import CollectLoop, CollectBlock
from rsat.generateDFG.affine_generate import AffineBuild
from rsat.generateDFG.abstract import TIRAbstractTransformer
from rsat.pnr import PnR
from rsat.logger import LOG

from rsat.mapping.utils import *
from rsat.utils import dtype_to_bits

import rsat.utils as ut
import hashlib
import os
import numpy as np
import json
import time
import pickle

class MatchBufferBlock(TIRAbstractTransformer[None]):
    def __init__(self):
        super().__init__()
        self.buf_map = []
        self.buf_offset = {}
        self.buf_offset["rd"] = {}
        self.buf_offset["wr"] = {}

    def clear(self):
        self.buf_map = []
        self.buf_offset = {}
        self.buf_offset["rd"] = {}
        self.buf_offset["wr"] = {}
                
    def visitOps(self, stmt):
        self.corr_for = []
        self.visit(stmt, None)

    def visit_block(self, op: tir.Block, arg=None):
        if isinstance(op.body, tir.stmt.Evaluate):
            match_bufs = op.match_buffers
            buf_map = {}
            
            for buf in match_bufs:
                buffer_name = buf.source.buffer.name
                buf_map[buffer_name] = buf.source.buffer.shape
                # buf_region[buffer_name] = buf.source.region

            self.buf_map.append((self.corr_for, buf_map))
        else:
            self.visit(op.body, arg)
            
    def visit_for(self, op: tir.For, arg) :
        if(op.extent.value != 1):
            self.corr_for.append(op.loop_var)
        self(op.body, arg)
        
    def visit_blockrealize(self, op: tir.BlockRealize, arg):
        self(op.block, arg)

def space_time_transformace(schedule, block_name, SpaceTime, space_dim):
    block = schedule.get_block(block_name)
    loopRv = schedule.get_loops(block)
    
    stt = np.array(SpaceTime)
    st_shape = stt.shape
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

def get_hash(value):
    hash_object = hashlib.sha256(value.encode())
    hash_value = int(hash_object.hexdigest(), 16)
    small_hash_value = hash_value % 1000000
    return int(small_hash_value)

def list_flattern(nested_list):
    flattened_list = []
    for item in nested_list:
        if isinstance(item, list):
            flattened_list.extend(list_flattern(item))
        else:
            flattened_list.append(item)
    return flattened_list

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


def _match_scop(scop, block):
    return scop in block

def _match_pragma(stmt, key):
    """Internal helper to match stmt to pragma stmt.

    Parameters
    ----------
    stmt : Stmt
        The AttrStmt

    key : str
        The pragma key
    """
    return (stmt.attr_key == "pragma_" + key) or (
        stmt.attr_key == "pragma_scope" and stmt.value.value == key
    )

MatchBuffer = MatchBufferBlock()

def GetMatchBuffer():
    def _add_attr_stmt(stmt):
        if isinstance(stmt, tir.Block):
            attr = stmt.annotations
            if "pragma_aff" in attr:
                MatchBuffer.visitOps(stmt)
                return stmt
            return None
        
    def _ftransform(f, mod, ctx):
        return f.with_body(
            tvm.tir.stmt_functor.ir_transform(f.body, _add_attr_stmt, None, ["tir.Block"])
        )
    
    return tvm.tir.transform.prim_func_pass(_ftransform, opt_level=0, name="tir.GetMatchBuffer")

# def GetMatchBuffer():
#     def _add_attr_stmt(stmt):
#         if isinstance(stmt, tir.Block):
#             attr = stmt.annotations
#             if "pragma_aff" in attr:
#                 MatchBuffer.visitOps(stmt)
#                 return stmt
#             return None
        
#     def _ftransform(f, mod, ctx):
#         return f.with_body(
#             tvm.tir.stmt_functor.ir_transform(f.body, _add_attr_stmt, None, ["tir.Block"])
#         )
    
#     return tvm.tir.transform.prim_func_pass(_ftransform, opt_level=0, name="tir.GetMatchBuffer")

def InjectSkipCopy():
    """Pass to inject skip copy stmt, used for debug purpose.

    Returns
    -------
    fpass : tvm.transform.Pass
        The pass
    """

    def _do_fold(stmt):
        if _match_pragma(stmt, "skip_dma_copy"):
            return tvm.tir.Evaluate(0)
        return None

    def _ftransform(f, mod, ctx):
        return f.with_body(
            tvm.tir.stmt_functor.ir_transform(f.body, _do_fold, None, ["tir.AttrStmt"])
        )

    return tvm.tir.transform.prim_func_pass(_ftransform, opt_level=0, name="tir.rsat.InjectSkipCopy")

def AddInitAttrStmt():
    def _add_attr_stmt(stmt):
        if isinstance(stmt, tir.Block):
            if _match_scop("o_init", stmt.name_hint ):
                block = tir.Block(iter_vars= stmt.iter_vars if stmt.iter_vars else [],
                                  reads= stmt.reads if stmt.reads else [],
                                  writes= stmt.writes if stmt.writes else [],
                                  name_hint=stmt.name_hint,
                                  body=stmt.body,
                                  init = stmt.init if stmt.init else None,
                                  alloc_buffers=stmt.alloc_buffers if stmt.alloc_buffers else [],
                                  match_buffers=stmt.match_buffers if stmt.match_buffers else [],
                                  annotations={"pragma_init":1})
                return block
            return None
        
    def _ftransform(f, mod, ctx):
        return f.with_body(
            tvm.tir.stmt_functor.ir_transform(f.body, _add_attr_stmt, None, ["tir.Block"])
        )
    
    return tvm.tir.transform.prim_func_pass(_ftransform, opt_level=0, name="tir.AddInitAttrStmt")


def CPUAccessRewrite():
    """Detect CPU access to RSAT buffer and get address correctly.

    RSAT's buffer is an opaque handle that do not
    correspond to address in CPU.
    This pass detect CPU access and rewrite to use pointer
    returned RSATBufferCPUPtr for CPU access.

    Returns
    -------
    fpass : tvm.transform.Pass
        The pass
    """

    def _ftransform(f, mod, ctx):
        env = get_env()

        var_remap = {}
        buf_remap = {}

        def find_var_remap(old_var):
            if old_var in var_remap:
                return var_remap[old_var]

            new_var = tvm.tir.Var(old_var.name + "_ptr", dtype=old_var.type_annotation)
            var_remap[old_var] = new_var
            return new_var

        def find_buf_remap(old_buf):
            if old_buf in buf_remap:
                return buf_remap[old_buf]

            new_var = find_var_remap(old_buf.data)
            new_buf = tvm.tir.decl_buffer(
                shape=old_buf.shape,
                dtype=old_buf.dtype,
                data=new_var,
                strides=old_buf.strides,
                elem_offset=old_buf.elem_offset,
                scope=old_buf.scope,
                data_alignment=old_buf.data_alignment,
                offset_factor=old_buf.offset_factor,
                buffer_type="auto_broadcast" if (old_buf.buffer_type == 2) else "",
                axis_separators=old_buf.axis_separators,
            )
            buf_remap[old_buf] = new_buf
            return new_buf

        def _post_order(op):
            if isinstance(op, tvm.tir.Allocate):
                buffer_var = op.buffer_var
                if buffer_var not in var_remap:
                    return None
                new_var = var_remap[buffer_var]
                let_stmt = tvm.tir.LetStmt(
                    new_var,
                    tvm.tir.call_extern(
                        "handle", "RSATBufferCPUPtr", env.dev.command_handle, buffer_var
                    ),
                    op.body,
                )
                alloc = tvm.tir.Allocate(buffer_var, op.dtype, op.extents, op.condition, let_stmt)
                del var_remap[buffer_var]
                bufs_to_delete = [
                    old_buf for old_buf in buf_remap if old_buf.data.same_as(buffer_var)
                ]
                for buf in bufs_to_delete:
                    del buf_remap[buf]
                return alloc

            if isinstance(op, tvm.tir.BufferLoad):
                return tvm.tir.BufferLoad(find_buf_remap(op.buffer), op.indices)

            if isinstance(op, tvm.tir.BufferStore):
                return tvm.tir.BufferStore(find_buf_remap(op.buffer), op.value, op.indices)

            raise RuntimeError("not reached")

        stmt_in = f.body
        stmt = tvm.tir.stmt_functor.ir_transform(
            stmt_in, None, _post_order, ["tir.Allocate", "tir.BufferLoad", "tir.BufferStore"]
        )

        for old_var, new_var in var_remap.items():
            stmt = tvm.tir.LetStmt(
                new_var,
                tvm.tir.call_extern("handle", "RSATBufferCPUPtr", env.dev.command_handle, old_var),
                stmt,
            )
        return f.with_body(stmt)

    return tvm.tir.transform.prim_func_pass(
        _ftransform, opt_level=0, name="tir.rsat.CPUAccessRewrite"
    )


def LiftAllocToScopeBegin():
    """Lift allocate to beginning of the current scope.

    Returns
    -------
    fpass : tvm.transform.Pass
        The pass
    """

    def _ftransform(f, mod, ctx):
        lift_stmt = [[]]

        def _merge_block(slist, body):
            for op in slist:
                if op.body == body:
                    body = op
                elif isinstance(op, tvm.tir.Allocate):
                    body = tvm.tir.Allocate(op.buffer_var, op.dtype, op.extents, op.condition, body)
                elif isinstance(op, tvm.tir.AttrStmt):
                    body = tvm.tir.AttrStmt(op.node, op.attr_key, op.value, body)
                elif isinstance(op, tvm.tir.For):
                    body = tvm.tir.For(
                        op.loop_var,
                        op.min,
                        op.extent,
                        op.kind,
                        body,
                        op.thread_binding,
                        op.annotations,
                    )
                else:
                    raise RuntimeError("unexpected op")
            del slist[:]
            return body

        def _pre_order(op):
            if isinstance(op, tvm.tir.For):
                lift_stmt.append([])
            elif isinstance(op, tvm.tir.AttrStmt):
                if op.attr_key == "virtual_thread":
                    lift_stmt.append([])

        def _post_order(op):
            if isinstance(op, tvm.tir.Allocate):
                lift_stmt[-1].append(op)
                return op.body
            if isinstance(op, tvm.tir.AttrStmt):
                if op.attr_key == "storage_scope":
                    lift_stmt[-1].append(op)
                    return op.body
                if op.attr_key == "virtual_thread":
                    return _merge_block(lift_stmt.pop() + [op], op.body)
                return op
            if isinstance(op, tvm.tir.For):
                return _merge_block(lift_stmt.pop() + [op], op.body)
            raise RuntimeError("not reached")

        stmt_in = f.body
        stmt = tvm.tir.stmt_functor.ir_transform(
            stmt_in, _pre_order, _post_order, ["tir.Allocate", "tir.AttrStmt", "tir.For"]
        )
        assert len(lift_stmt) == 1
        return f.with_body(_merge_block(lift_stmt[0], stmt))

    return tvm.tir.transform.prim_func_pass(
        _ftransform, opt_level=0, name="tir.rsat.LiftAllocToScopeBegin"
    )

def InjectSkipCopy():
    """Pass to inject skip copy stmt, used for debug purpose.

    Returns
    -------
    fpass : tvm.transform.Pass
        The pass
    """

    def _do_fold(stmt):
        if _match_pragma(stmt, "skip_dma_copy"):
            return tvm.tir.Evaluate(0)
        return None

    def _ftransform(f, mod, ctx):
        return f.with_body(
            tvm.tir.stmt_functor.ir_transform(f.body, _do_fold, None, ["tir.AttrStmt"])
        )

    return tvm.tir.transform.prim_func_pass(_ftransform, opt_level=0, name="tir.rsat.InjectSkipCopy")

def InjectCoProcSync():
    """Pass inject coproc sync

    Returns
    -------
    fpass : tvm.transform.Pass
        The pass
    """

    def _ftransform(f, *_):
        success = [False]

        def _do_fold(stmt):
            if _match_pragma(stmt, "coproc_sync"):
                success[0] = True
                sync = tvm.tir.Call("int32", "rsat.coproc_sync", [])
                return tvm.tir.SeqStmt([stmt.body, tvm.tir.Evaluate(sync)])
            if _match_pragma(stmt, "trim_loop"):
                op = stmt.body
                assert isinstance(op, tvm.tir.For)
                return tvm.tir.For(
                    op.loop_var, op.min, 2, op.kind, op.body, op.thread_binding, op.annotations
                )
            return None

        return f.with_body(
            tvm.tir.stmt_functor.ir_transform(f.body, None, _do_fold, ["tir.AttrStmt"])
        )

    return tvm.transform.Sequential(
        [
            tvm.tir.transform.prim_func_pass(_ftransform, 0, "tir.rsat.InjectCoProcSync"),
            tvm.tir.transform.CoProcSync(),
        ],
        opt_level=0,
        name="tir.rsat.InjectCoProcSync",
    )

def InjectDMAInitIntrin():
    """Pass to inject DMA init intrinsics.

    Returns
    -------
    fpass : tvm.transform.Pass
        The pass
    """
    idxd = tvm.tir.indexdiv
    idxm = tvm.tir.indexmod

    def _check_compact(buf):
        ndim = len(buf.shape)
        size = tvm.tir.const(1, buf.shape[0].dtype)
        for i in reversed(range(ndim)):
            if not utils.equal_const_int(size - buf.strides[i], 0):
                raise RuntimeError(
                    "Cannot prove compact: shape=%s, strides=%s" % (buf.shape, buf.strides)
                )
            size = size * buf.shape[i]

    def _fold_buffer_dim(buf, scope, elem_block):
        ndim = len(buf.shape)
        x_size = 1
        base = 0
        for i in range(1, ndim + 1):
            if not utils.equal_const_int(buf.strides[ndim - i] - x_size, 0):
                raise RuntimeError("scope %s needs to have block=%d" % (scope, elem_block))
            x_size = x_size * buf.shape[ndim - i]
            if utils.equal_const_int(x_size - elem_block, 0):
                base = i + 1
                break
        if base == 0:
            raise RuntimeError(
                "scope %s need to have block=%d, shape=%s" % (scope, elem_block, buf.shape)
            )
        shape = [elem_block]
        strides = [1]

        if base < ndim + 1 and not utils.equal_const_int(buf.strides[ndim - base], elem_block):
            shape.append(1)
            strides.append(elem_block)

        analyzer = tvm.arith.Analyzer()
        while base < ndim + 1:
            x_size = 1
            x_stride = buf.strides[ndim - base]
            next_base = base
            if not utils.equal_const_int(idxm(x_stride, elem_block), 0):
                raise RuntimeError(
                    "scope %s need to have block=%d, shape=%s, strides=%s"
                    % (scope, elem_block, buf.shape, buf.strides)
                )
            for i in range(base, ndim + 1):
                k = ndim - i
                if not utils.equal_const_int(x_size * x_stride - buf.strides[k], 0):
                    break
                x_size = x_size * buf.shape[k]
                next_base = i + 1
            shape.append(analyzer.simplify(x_size))
            strides.append(x_stride)
            assert next_base != base
            base = next_base

        strides = list(reversed(strides))
        shape = list(reversed(shape))
        return shape, strides
    
    def _get_2d_pattern(buf, elem_width, elem_bytes, dtype, scope, allow_fold):
        elem_block = elem_bytes * 8 // elem_width
        shape, strides = buf.shape, buf.strides
        if not utils.equal_const_int(idxm(buf.elem_offset, elem_block), 0):
            raise RuntimeError("scope %s need to have block=%d" % (scope, elem_block))

        size = 1
        for i in shape:
            size = size * i
        size = int(size // elem_block)
        x_size = size
        y_size = 1
        x_stride = size
        return x_size, y_size, x_stride, idxd(buf.elem_offset, elem_block)
    

    def _ftransform(func, mod, ctx):
        env = get_env()

        loop_ = []
        loop_var = []
        dst = None
        src = None

        def _find_for(body):
            nonlocal dst, src,loop_var,loop_
            while isinstance(body, tvm.tir.For):
                loop_.append(body)
                loop_var.append(body.loop_var)
                body = body.body
            if isinstance(body, tvm.tir.BufferStore):
                dst = body.buffer
                src = body.value.value
                return body

        def _do_fold(op):
            nonlocal dst
            if _match_pragma(op, "init"):
                body = op.body
                op = _find_for(body)
                # print(loop_var)
                strides = tvm.arith.detect_linear_equation(op.indices[0], loop_var)
                dst_shape = []
                if(len(loop_var) == 0):
                    dst_shape.append(tvm.tir.const(1, "int32"))
                else:
                    for i in loop_:
                        dst_shape.append(i.extent)
                dst.shape = dst_shape[0:0+len(loop_var)]
                dst.strides = strides[0:0+len(loop_var)]
                dst.elem_offset = strides[len(loop_var)]
                if dst.scope() == env.out1_scope:
                    elem_width = dtype_to_bits(dst.dtype)
                    elem_bytes = env.OUT1_ELEM_BYTES
                    mem_type = env.dev.MEM_ID_INIT_OUT1
                    data_type = dst.dtype
                    task_qid = env.dev.QID_LOAD_INIT_OUT1
                elif dst.scope() == env.out2_scope:
                    elem_width = dtype_to_bits(dst.dtype)
                    elem_bytes = env.OUT2_ELEM_BYTES
                    mem_type = env.dev.MEM_ID_INIT_OUT2
                    data_type = dst.dtype
                    task_qid = env.dev.QID_LOAD_INIT_OUT2
                else:
                    raise RuntimeError("Do not support initial %s" % (dst.scope()))

                MatchBuffer.buf_offset["rd"][dst.name] = dst.elem_offset
                x_size, y_size, x_stride, offset = _get_2d_pattern(
                    dst, elem_width, elem_bytes, data_type, dst.scope(), allow_fold=True
                )

                # x_pad_0 = min(x_size, 16)
                # x_pad_1 = max(0, x_size - 16)
                # y_pad_0 = min(y_size, 16)
                # y_pad_1 = max(0, y_size - 16)

                irb = tvm.tir.ir_builder.create()
                irb.scope_attr(env.dev.rsat_axis, "coproc_scope", env.dev.get_task_qid(task_qid))

                irb.emit(
                    tvm.tir.call_extern(
                        "int32",
                        "RSATStoreInitBuffer2D",
                        env.dev.command_handle,
                        offset,
                        x_size,
                        y_size,
                        0,
                        0,
                        0,
                        0,
                        0,
                        dst.access_ptr("r", "int32"),
                        mem_type,
                    )
                )
                return irb.get()
            return None
        return func.with_body(
            tvm.tir.stmt_functor.ir_transform(func.body, _do_fold, None, ["tir.AttrStmt"])
        )

    return tvm.tir.transform.prim_func_pass(
        _ftransform, opt_level=0, name="tir.rsta.InjectDMAInitIntrin"
    )

def _create_json(file_name):
    # path = os.path.join(os.getcwd(), 'tmp')
    curr_path = os.path.dirname(os.path.abspath(os.path.expanduser(__file__)))
    rsat_root = os.path.abspath(os.path.join(curr_path, "../../"))
    path = os.path.join(rsat_root, 'rpc_tmp')

    os.makedirs(path, exist_ok=True)
    json_file_path = os.path.join(path, file_name)
    if os.path.isfile(json_file_path):
        os.remove(json_file_path)
    json_file_path = os.path.join(path, file_name)
    with open(json_file_path, 'w') as file:
        json.dump({}, file)
        
def _update_json(file_name, data):
    # path = os.path.join(os.getcwd(), 'tmp')
    curr_path = os.path.dirname(os.path.abspath(os.path.expanduser(__file__)))
    rsat_root = os.path.abspath(os.path.join(curr_path, "../../"))
    path = os.path.join(rsat_root, 'rpc_tmp')
    os.makedirs(path, exist_ok=True)
    json_file_path = os.path.join(path, file_name)
    with open(json_file_path, 'r') as json_file:
        configure_bit = json.load(json_file)
    configure_bit.update(data)
    with open(json_file_path, 'w') as file:
        json.dump(configure_bit, file)

def ReplaceIntrin():
    """Pass to replace intrinsics.

    Returns
    -------
    fpass : tvm.transform.Pass
        The pass
    """
    

    _create_json("cfg_info.json")
    _create_json("ub_info.json")

    def _ftransform(func, mod, ctx):
        env = get_env()

        
        vector_loop_ = []
        loop_ = []
        loop_var = []
        
        instrin_name = None
        access_func = None
        space_dim = None
        time_dim = None
        stt_range = None
        cache_line = None

        def _do_fold(op):
            
            env = get_env()
            
            nonlocal loop_var, loop_, cache_line
            nonlocal instrin_name, access_func, space_dim, time_dim
            
            cfg_bit = {}
            ub_cfg_bit = {}
            
            write_Buffer = {}
            read_Buffer = {}
            
            if _match_pragma(op, "aff"):
                body = op.body
                while isinstance(body, tvm.tir.For):
                    if body.kind == ForKind.VECTORIZED:
                        vector_loop_.append(body)
                    else:
                        loop_.append(body)
                        loop_var.append(body.loop_var)
                    body = body.body
                
                if isinstance(body, tir.Evaluate):
                    body = body.value
                    if isinstance(body, tir.Call):
                        args = body.args
                        instrin_name = args[0]
                        write_Buffer[args[1]] = args[2]
                        idx = 3
                        while idx < len(args):
                            if isinstance(args[idx], tir.expr.Call):
                                read_Buffer[args[idx]] = args[idx+1]
                                idx += 2
                            elif isinstance(args[idx], tir.expr.StringImm):
                                break
                            else:
                                idx += 1
                        space_dim = args[idx]
                        time_dim = args[idx+1]
                        stt_range = args[idx+2]

                        assert len(vector_loop_) <= 1
                        assert instrin_name is not None
                        assert write_Buffer is not None
                        assert read_Buffer is not None
                        assert space_dim is not None
                        assert time_dim is not None
                        assert stt_range is not None
                            
                        space_dim = ut.str2list(space_dim.value)
                        time_dim = ut.str2list(time_dim.value)
                        
                        stt = space_dim + time_dim
                        space_dim = len(space_dim)
                        
                        # get instrin 
                        intrin_desc = tvm.tir.TensorIntrin.get(instrin_name.value).desc
                        sch = tir.Schedule(intrin_desc, debug_mask="all")
                        sch = space_time_transformace(sch, "update", stt, space_dim)
                        
                        mod = sch.mod
                        loops_info = CollectLoop(mod["main"].body)
                        block = _get_block(sch, "update")
                        block_info = CollectBlock(block)
                        mod = transformed_Unroll(mod)

                        # get the indices of buffer. eg. {buf:indices}
                        buf_indces = {}
                        for rd, indices in block_info[0].reads_indices.items():
                            if not rd in buf_indces:
                                buf_indces[rd] = indices
                        for wr, indices in block_info[0].reads_indices.items():
                            if not wr in buf_indces:
                                buf_indces[wr] = indices
                                
                        # the indices of space-time tranceformance. eg. {i:0, j:0, k:0}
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
                        time_mat_np = np.array(time_dim) 
                        
                        for idx in range(time_mat_np.shape[0]):
                            tmp = 0
                            for idy in range(time_mat_np.shape[1]):
                                tmp = tmp + stt_var[idy] * int(time_mat_np[idx, idy])
                            time_PrimExpr.append(tmp)

                        total_logic_time = []    
                        analyzer = tvm.arith.Analyzer()
                        for time_primExpr in time_PrimExpr:
                            expr_ = analyzer.const_int_bound(Substitute(time_primExpr, stt_range))
                            total_logic_time.append(expr_.min_value)


                        buffer_scop = get_buffer_scop(mod)
                        cfg = generate_cfg(mod["main"].body)
                        
                        if len(vector_loop_) == 0:
                            vector_size = 1
                        else:
                            vector_size = vector_loop_[0].extent.value
                        dfg = DFGBuild(cfg, time_PrimExpr, stt_vmap, buf_indces, total_logic_time, vector_size, env.TimePE)

                        path = os.path.join(os.getcwd(), 'tmp')
                        os.makedirs(path, exist_ok=True)
                        with open(os.path.join(path, "dfg.log"), 'w') as file:
                            import sys
                            sys.stdout = file
                            for node in dfg.getNode():
                                print("id: {} logic_time: {} operation: {}\n\toperads: {}\n\toutputs: {}".format(node.id_, 
                                                                                                node.logic_time,
                                                                                                node.op_, 
                                                                                                [operad.dump() if type(operad) == BufferTouch else operad for operad in node.operads_], 
                                                                                                [operad.dump() if type(operad) == BufferTouch else operad for operad in node.outputs_]))
                                for net in node.netIn_:
                                    print("\t NetIn: {}->{}".format(net.fr_.dump() if isinstance(net.fr_, BufferTouch) else net.fr_, 
                                                                    net.to_.dump() if isinstance(net.to_, BufferTouch) else net.to_))
                                for net in node.netOut_:
                                    print("\tNetOut:{}->{}".format(net.fr_.dump() if isinstance(net.fr_, BufferTouch) else net.fr_, 
                                                                net.to_.dump() if isinstance(net.to_, BufferTouch) else net.to_))
                        sys.stdout = sys.__stdout__
                        
                        aff_gen = AffineBuild(env.arch, loops_info, block_info[0], env.Decomposer, env.Granularity)
                            
                        writes_port = aff_gen.getWritePort()
                        reads_port = aff_gen.getReadPort()
                        pre_load = aff_gen.getPreLoad()
                        SpaceRange = aff_gen.getSpaceRange()
                        
                        dfg_info, port_constrints = dfg.generateDot(reads_port, 
                                                                    pre_load, 
                                                                    SpaceRange, 
                                                                    cfg.axis_var_lookup, 
                                                                    buffer_scop,
                                                                    env.arch.get_port_bank())
                        dtype_bits = dfg.dtype_bits  
                        wr_rd_port = dfg.rd_wr_port
                        
                        path = os.path.join(os.getcwd(), 'tmp')
                        os.makedirs(path, exist_ok=True)
                        json_file_path = os.path.join(path, "pnr_result_trace.json")
                        tmp_name = env.RSAT_NAME + "_" + instrin_name.value + "_" + str(vector_size)
                        config_name_ = "cfg_" + tmp_name + "_" + str(dtype_bits) + "_" + str(env.Granularity)
                        lst_adg_name_ = "lst_adg_" + tmp_name + "_" + str(dtype_bits) + "_" + str(env.Granularity)
                        compute_buf_order_name_ = "compute_buf_order_" + tmp_name + "_" + str(dtype_bits) + "_" + str(env.Granularity)
                        mem_port_order_name_ = "mem_port_order_" + tmp_name + "_" + str(dtype_bits) + "_" + str(env.Granularity)
                        input_time_name_ = "input_time_" + tmp_name + "_" + str(dtype_bits) + "_" + str(env.Granularity)
                        output_time_name_ = "output_time_" + tmp_name + "_" + str(dtype_bits) + "_" + str(env.Granularity)
                        
                        need_pnr = True
                        config_bit = None
                        lst_adg = None
                        compute_buf_order = None
                        mem_port_order = None
                        input_time = None
                        output_time = None
                        history = False
                        
                        if os.path.exists(json_file_path):
                            with open(json_file_path, 'r') as file:
                                data = json.load(file)
                                if (config_name_ in data) and (lst_adg_name_ in data) and (compute_buf_order_name_ in data) and (mem_port_order_name_ in data) :
                                    need_pnr = False
                                    config_bit = data[config_name_]
                                    lst_adg = data[lst_adg_name_]
                                    compute_buf_order = data[compute_buf_order_name_]
                                    mem_port_order = data[mem_port_order_name_]
                                    input_time = data[input_time_name_][0]
                                    output_time = data[output_time_name_]
                                    LOG.log("info", "Load configure infomation from {}".format(path+"/pnr_result_trace.json"))

                        schedule = PnR(env.arch, dfg_info, [], dfg.cluster_ops, port_constraints=port_constrints)
                            
                        port_start_time = aff_gen.get_port_logic_start_time(time_dim, port_constrints)
                        logic_start_time = dfg.get_logic_time(port_start_time, schedule.compute_dfg_)

                        if not need_pnr:
                            path = os.path.join(os.getcwd(), 'tmp')
                            os.makedirs(path, exist_ok=True)
                            tmp_name = env.RSAT_NAME + "_" + instrin_name.value + "_" + str(vector_size)
                            sch_name = os.path.join(path, tmp_name + "_sch_result" + ".pickle")
                            with open(sch_name, 'rb') as handle:
                                store_info = pickle.load(handle)
                            handle.close()
                            schedule.recoverResult(store_info)
                            LOG.log("info", "Load configure infomation from {}".format(path + "/" + tmp_name + "_sch_result" + ".pickle"))
                            
                        if need_pnr | env.RePnR:                            
                            iter_place = 0
                            mapping_info = None
                            pnr_start_time  = time.time()
                            sch_result, mapping_info  = schedule.pnr(logic_start_time, dfg.output_is_preload, dfg.getSameIterCluster())
                            while iter_place < env.PNRMAXITER:
                                    sch_result, mapping_info  = schedule.pnr(logic_start_time, dfg.output_is_preload, dfg.getSameIterCluster())
                                    if "compute" in sch_result:
                                        break
                                    else:
                                        print("[Warring] can not find valid placement and route for {}, and try again!".format(instrin_name))
                                        iter_place += 1

                            pnr_end_time = time.time()
                            LOG.log("info", "Placement and routing results successfully obtained in {} seconds.".format(pnr_end_time-pnr_start_time))
                            if mapping_info is None:
                                raise Exception("can not find valid placement and route for {}".format(instrin_name))
                            
                            info_store = schedule.storeResult()
                            path = os.path.join(os.getcwd(), 'tmp')
                            os.makedirs(path, exist_ok=True)
                            tmp_name = env.RSAT_NAME + "_" + instrin_name.value + "_" + str(vector_size)
                            sch_name = os.path.join(path, tmp_name + "_sch_result" + ".pickle")
                            with open(sch_name, 'wb') as handle:
                                pickle.dump(info_store, handle, protocol=pickle.HIGHEST_PROTOCOL)

                        sch_result, mapping_info  = schedule.get_pnr_result()
                        path = os.path.join(os.getcwd(), 'tmp')
                        os.makedirs(path, exist_ok=True)
                        with open(os.path.join(path, "pnr_result.log"), 'w') as file:
                            import sys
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
                        sys.stdout = sys.__stdout__
                        
                        lst_adg = schedule.get_lst_adg()
                            
                        input_time = schedule.input_time
                        config_bit = schedule.generate_config_bit(2, dtype_bits, env.Granularity, dfg_cluster=dfg.getSameIterCluster(),intrin_name=tmp_name, folding_mode=dfg.folding_mode, rewrite=env.RePnR)
                        compute_buf_order = schedule.compute_buf_order
                        mem_port_order = schedule.mem_port_order
                        output_time = schedule.output_time
                            
                        # LOG.log("info", "mem_port_order: \n{}".format(mem_port_order))
                        
                        # generate affine configure infomation
                        ub_cfg = aff_gen.genAffCfg(write_Buffer, 
                                                    read_Buffer, 
                                                    loop_, 
                                                    vector_loop_,
                                                    time_dim,
                                                    port_constrints,
                                                    lst_adg,
                                                    MatchBuffer.buf_map,
                                                    MatchBuffer.buf_offset,
                                                    space_time_matrix = stt,
                                                    output_preload = dfg.output_is_preload,
                                                    compute_buf_order= compute_buf_order, 
                                                    adg_port_bank = env.arch.get_port_bank(),
                                                    mem_bank_order = mem_port_order,
                                                    input_time = input_time,
                                                    output_time = output_time
                                                    )
                        
                        
                task_qid = env.dev.QID_COMPUTE
                irb = tvm.tir.ir_builder.create()
                # irb.scope_attr(env.dev.rsat_axis, "coproc_scope", env.dev.get_task_qid(task_qid))
                # irb.scope_attr(env.dev.rsat_axis, "coproc_configure_scope", env.dev.rsat_push_configure)

                port_access_ptr = aff_gen.get_port_access_ptr()
                
                def get_start_addr(port, access_ptrs):
                    if port in access_ptrs:
                        return access_ptrs[port]
                    return 0
                
                # A.access_ptr("r", "int32")
                
                if "preload" in ub_cfg:
                    pre_load_aff = ub_cfg["preload"]
                    compute_aff = ub_cfg["compute"]
                    assert len(pre_load_aff) == len(compute_aff)
                    for idx in range(len(pre_load_aff)):
                        pre_load_aff_cfg_bit = pre_load_aff[idx]
                        compute_aff_cfg_bit = compute_aff[idx]
                        
                        aff_preload_name = instrin_name.value + "_preload_" + str(idx)
                        aff_compute_name = instrin_name.value + "_compute_" + str(idx)
                        cfg_preload_name = instrin_name.value + "_preload"
                        cfg_compute_name = instrin_name.value + "_compute"
                            
                        ub_cfg_bit[get_hash(aff_preload_name)] = list_flattern([pre_load_aff_cfg_bit])
                        cfg_bit[get_hash(cfg_preload_name)] = list_flattern(config_bit["preload"])
                            
                        phase1_load_inp1 = 1 if "inp1" in wr_rd_port["preload"]["read"] else 0
                        phase1_load_inp2 = 1 if "inp2" in wr_rd_port["preload"]["read"] else 0
                        phase1_load_inp3 = 1 if "inp3" in wr_rd_port["preload"]["read"] else 0
                        phase1_load_inp4 = 1 if "inp4" in wr_rd_port["preload"]["read"] else 0
                        phase1_load_out1 = 1 if "out1" in wr_rd_port["preload"]["read"] else 0
                        phase1_load_out2 = 1 if "out2" in wr_rd_port["preload"]["read"] else 0
                        phase1_store = 0
                            
                        phase2_load_inp1 = 1 if "inp1" in wr_rd_port["compute"]["read"] else 0
                        phase2_load_inp2 = 1 if "inp2" in wr_rd_port["compute"]["read"] else 0
                        phase2_load_inp3 = 1 if "inp3" in wr_rd_port["compute"]["read"] else 0
                        phase2_load_inp4 = 1 if "inp4" in wr_rd_port["compute"]["read"] else 0
                        phase2_load_out1 = 1 if "out1" in wr_rd_port["compute"]["read"] else 0
                        phase2_load_out2 = 1 if "out2" in wr_rd_port["compute"]["read"] else 0
                        phase2_store = 0
                        if "out1" in wr_rd_port["compute"]["write"]:
                            phase2_store = 3
                        elif "out2" in wr_rd_port["compute"]["write"]:
                            phase2_store = 4

                        phase1_inp1_start_addr = get_start_addr("inp1", port_access_ptr["preload"])
                        phase1_inp2_start_addr = get_start_addr("inp2", port_access_ptr["preload"])
                        phase1_inp3_start_addr = get_start_addr("inp3", port_access_ptr["preload"])
                        phase1_inp4_start_addr = get_start_addr("inp4", port_access_ptr["preload"])
                        phase1_out1_start_addr = get_start_addr("out1", port_access_ptr["preload"])
                        phase1_out2_start_addr = get_start_addr("out2", port_access_ptr["preload"])
                            
                        phase2_inp1_start_addr = get_start_addr("inp1", port_access_ptr["compute"])
                        phase2_inp2_start_addr = get_start_addr("inp2", port_access_ptr["compute"])
                        phase2_inp3_start_addr = get_start_addr("inp3", port_access_ptr["compute"])
                        phase2_inp4_start_addr = get_start_addr("inp4", port_access_ptr["compute"])
                        phase2_out1_start_addr = get_start_addr("out1", port_access_ptr["compute"])
                        phase2_out2_start_addr = get_start_addr("out2", port_access_ptr["compute"])

                        ub_cfg_bit[get_hash(aff_compute_name)] = list_flattern([compute_aff_cfg_bit])
                        cfg_bit[get_hash(cfg_compute_name)] = list_flattern(config_bit["compute"])
                            
                        with irb.new_scope():
                            # irb.scope_attr(env.dev.rsat_axis, "coproc_configure_scope", env.dev.rsat_push_configure)
                            irb.scope_attr(env.dev.rsat_axis, "coproc_scope", env.dev.get_task_qid(env.dev.QID_LOAD_CONFIG)) 
                            irb.emit(
                                    tvm.tir.call_extern(
                                        "int32",
                                        "RSATExternAff",
                                        env.dev.command_handle,
                                        get_hash(aff_compute_name),
                                        phase2_inp1_start_addr,
                                        phase2_inp2_start_addr,
                                        phase2_inp3_start_addr,
                                        phase2_inp4_start_addr,
                                        phase2_out1_start_addr,
                                        phase2_out2_start_addr,
                                        get_hash(aff_preload_name),
                                        phase1_inp1_start_addr,
                                        phase1_inp2_start_addr,
                                        phase1_inp3_start_addr,
                                        phase1_inp4_start_addr,
                                        phase1_out1_start_addr,
                                        phase1_out2_start_addr
                                        )
                                    )
                            # irb.scope_attr(env.dev.rsat_axis, "coproc_cfg_scope", env.dev.rsat_push_aff)
                            irb.emit(
                                tvm.tir.call_extern(
                                        "int32",
                                        "RSATExternCfg",
                                        env.dev.command_handle,
                                        get_hash(cfg_compute_name),
                                        get_hash(cfg_preload_name),
                                        )
                                    )
                        with irb.new_scope():  
                            irb.scope_attr(env.dev.rsat_axis, "coproc_scope", env.dev.get_task_qid(task_qid)) 
                            irb.emit(
                                    tvm.tir.call_extern(
                                        "int32",
                                        "RSATCompLoad",
                                        env.dev.command_handle,
                                        phase1_load_inp1,
                                        phase1_load_inp2,
                                        phase1_load_inp3,
                                        phase1_load_inp4,
                                        phase1_load_out1,
                                        phase1_load_out2,
                                        phase1_store,
                                        get_hash(aff_preload_name),
                                        get_hash(cfg_preload_name),
                                        phase1_inp1_start_addr,
                                        phase1_inp2_start_addr,
                                        phase1_inp3_start_addr,
                                        phase1_inp4_start_addr,
                                        phase1_out1_start_addr,
                                        phase1_out2_start_addr
                                        )
                                    )
                            irb.emit(
                                    tvm.tir.call_extern(
                                        "int32",
                                        "RSATComp",
                                        env.dev.command_handle,
                                        phase2_load_inp1,
                                        phase2_load_inp2,
                                        phase2_load_inp3,
                                        phase2_load_inp4,
                                        phase2_load_out1,
                                        phase2_load_out2,
                                        phase2_store,
                                        get_hash(aff_compute_name),
                                        get_hash(cfg_compute_name),
                                        phase2_inp1_start_addr,
                                        phase2_inp2_start_addr,
                                        phase2_inp3_start_addr,
                                        phase2_inp4_start_addr,
                                        phase2_out1_start_addr,
                                        phase2_out2_start_addr
                                        )
                                    )
                else:
                    compute_aff = ub_cfg["compute"]
                    
                    phase2_load_inp1 = 1 if "inp1" in wr_rd_port["compute"]["read"] else 0
                    phase2_load_inp2 = 1 if "inp2" in wr_rd_port["compute"]["read"] else 0
                    phase2_load_inp3 = 1 if "inp3" in wr_rd_port["compute"]["read"] else 0
                    phase2_load_inp4 = 1 if "inp4" in wr_rd_port["compute"]["read"] else 0
                    phase2_load_out1 = 1 if "out1" in wr_rd_port["compute"]["read"] else 0
                    phase2_load_out2 = 1 if "out2" in wr_rd_port["compute"]["read"] else 0
                    phase2_store = 0
                    if "out1" in wr_rd_port["compute"]["write"]:
                        phase2_store = 3
                    elif "out2" in wr_rd_port["compute"]["write"]:
                        phase2_store = 4
                        
                    phase2_inp1_start_addr = get_start_addr("inp1", port_access_ptr["compute"])
                    phase2_inp2_start_addr = get_start_addr("inp2", port_access_ptr["compute"])
                    phase2_inp3_start_addr = get_start_addr("inp3", port_access_ptr["compute"])
                    phase2_inp4_start_addr = get_start_addr("inp4", port_access_ptr["compute"])
                    phase2_out1_start_addr = get_start_addr("out1", port_access_ptr["compute"])
                    phase2_out2_start_addr = get_start_addr("out2", port_access_ptr["compute"])
                    
                    for idx in range(len(compute_aff)):
                        aff_compute_name = instrin_name.value + "_compute_" + str(idx)
                        cfg_compute_name = instrin_name.value + "_compute"
                        
                        
                        ub_cfg_bit[get_hash(aff_compute_name)] = list_flattern([compute_aff_cfg_bit])
                        cfg_bit[get_hash(cfg_compute_name)] = list_flattern(config_bit["compute"])
                        with irb.new_scope():
                            irb.scope_attr(env.dev.rsat_axis, "coproc_configure_scope", env.dev.rsat_push_configure)
                            # irb.scope_attr(env.dev.rsat_axis, "coproc_scope", env.dev.get_task_qid(env.dev.QID_LOAD_CONFIG))
                            irb.emit(
                                tvm.tir.call_extern(
                                    "int32",
                                    "RSATPushAff",
                                    env.dev.command_handle,
                                    get_hash(aff_compute_name),
                                    phase2_inp1_start_addr,
                                    phase2_inp2_start_addr,
                                    phase2_inp3_start_addr,
                                    phase2_inp4_start_addr,
                                    phase2_out1_start_addr,
                                    phase2_out2_start_addr,
                                    0,0,0,0,0
                                    )
                                )
                            irb.emit(
                                tvm.tir.call_extern(
                                    "int32",
                                    "RSATPushCfg",
                                    env.dev.command_handle,
                                    get_hash(cfg_compute_name),
                                    0
                                    )
                                )
                        with irb.new_scope():  
                            irb.scope_attr(env.dev.rsat_axis, "coproc_scope", env.dev.get_task_qid(task_qid)) 
                            irb.emit(
                                tvm.tir.call_extern(
                                    "int32",
                                    "RSATComp",
                                    env.dev.command_handle,
                                    phase2_load_inp1,
                                    phase2_load_inp2,
                                    phase2_load_inp3,
                                    phase2_load_inp4,
                                    phase2_load_out1,
                                    phase2_load_out2,
                                    phase2_store,
                                    get_hash(aff_compute_name),
                                    get_hash(cfg_compute_name),
                                    phase2_inp1_start_addr,
                                    phase2_inp2_start_addr,
                                    phase2_inp3_start_addr,
                                    phase2_inp4_start_addr,
                                    phase2_out1_start_addr,
                                    phase2_out2_start_addr
                                    )
                                )

                _update_json("cfg_info.json", cfg_bit)
                _update_json("ub_info.json", ub_cfg_bit)
                         
                return irb.get()
            return None
        
        return func.with_body(
            tvm.tir.stmt_functor.ir_transform(func.body, _do_fold, None, ["tir.AttrStmt"])
        )

    return tvm.tir.transform.prim_func_pass(
        _ftransform, opt_level=0, name="tir.rsta.ReplaceIntrin"
    )


def InjectDMAIntrin():
    """Pass to inject DMA copy intrinsics.

    Returns
    -------
    fpass : tvm.transform.Pass
        The pass
    """
    idxd = tvm.tir.indexdiv
    idxm = tvm.tir.indexmod

    def _check_compact(buf):
        ndim = len(buf.shape)
        size = tvm.tir.const(1, buf.shape[0].dtype)
        for i in reversed(range(ndim)):
            if not utils.equal_const_int(size - buf.strides[i], 0):
                raise RuntimeError(
                    "Cannot prove compact: shape=%s, strides=%s" % (buf.shape, buf.strides)
                )
            size = size * buf.shape[i]

    def _fold_buffer_dim(buf, scope, elem_block):
        ndim = len(buf.shape)
        x_size = 1
        base = 0
        # print(buf.strides)
        for i in range(1, ndim + 1):
            if not utils.equal_const_int(buf.strides[ndim - i] - x_size, 0):
                raise RuntimeError("scope %s needs to have block=%d" % (scope, elem_block))
            x_size = x_size * buf.shape[ndim - i]
            if utils.equal_const_int(x_size - elem_block, 0):
                base = i + 1
                break
        if base == 0:
            raise RuntimeError(
                "scope %s need to have block=%d, shape=%s" % (scope, elem_block, buf.shape)
            )
        shape = [elem_block]
        strides = [1]

        if base < ndim + 1 and not utils.equal_const_int(buf.strides[ndim - base], elem_block):
            shape.append(1)
            strides.append(elem_block)

        analyzer = tvm.arith.Analyzer()
        while base < ndim + 1:
            x_size = 1
            x_stride = buf.strides[ndim - base]
            next_base = base
            if not utils.equal_const_int(idxm(x_stride, elem_block), 0):
                raise RuntimeError(
                    "scope %s need to have block=%d, shape=%s, strides=%s"
                    % (scope, elem_block, buf.shape, buf.strides)
                )
            for i in range(base, ndim + 1):
                k = ndim - i
                if not utils.equal_const_int(x_size * x_stride - buf.strides[k], 0):
                    break
                x_size = x_size * buf.shape[k]
                next_base = i + 1
            shape.append(analyzer.simplify(x_size))
            strides.append(x_stride)
            assert next_base != base
            base = next_base

        strides = list(reversed(strides))
        shape = list(reversed(shape))
        return shape, strides
    
    def _get_offset(buf, elem_width, elem_bytes):
        elem_block = elem_bytes * 8 // elem_width
        return idxd(buf.elem_offset, elem_block)

    def _get_2d_pattern(buf, elem_width, elem_bytes, dtype, scope, allow_fold):
        elem_block = elem_bytes * 8 // elem_width
        shape, strides = buf.shape, buf.strides
        if not utils.equal_const_int(idxm(buf.elem_offset, elem_block), 0):
            raise RuntimeError("scope %s need to have block=%d" % (scope, elem_block))

        size = 1
        for i in shape:
            size = size * i
        size = int(size // elem_block)
        x_size = size
        y_size = 1
        x_stride = size
        return x_size, y_size, x_stride, idxd(buf.elem_offset, elem_block)
        

    def _inject_copy(src, dst, pad_before, pad_after, pad_value):
        # FIXME: pad_value is ignored...
        env = get_env()
        _ = pad_value
        if dst.scope() == "global":
            # print(src, dst)
            # print(src.strides, dst.strides)
            # print(src.scope(), dst.scope())
            # print(type(dst))
            # Store
            if pad_before or pad_after:
                raise RuntimeError("Do not support copy into DRAM with pad")
            if src.scope() == env.out1_scope:
                elem_width = dtype_to_bits(src.dtype)
                elem_bytes = env.OUT1_ELEM_BYTES
                mem_type = env.dev.MEM_ID_OUT1
                data_type = src.dtype
                task_qid = env.dev.QID_STORE_OUT1
            elif src.scope() == env.out2_scope:
                elem_width = dtype_to_bits(src.dtype)
                elem_bytes = env.OUT2_ELEM_BYTES
                mem_type = env.dev.MEM_ID_OUT2
                data_type = src.dtype
                task_qid = env.dev.QID_STORE_OUT2
            else:
                raise RuntimeError("Do not support copy %s->dram" % (src.scope()))
            
            MatchBuffer.buf_offset["wr"][src.name] = src.elem_offset
            
            # _check_compact(src)
            x_size, y_size, x_stride, offset = _get_2d_pattern(
                dst, elem_width, elem_bytes, data_type, src.scope(), allow_fold=True
            )
            src_offset = _get_offset(src, elem_width, elem_bytes)
            irb = tvm.tir.ir_builder.create()
            irb.scope_attr(env.dev.rsat_axis, "coproc_scope", env.dev.get_task_qid(task_qid))
            irb.emit(
                tvm.tir.call_extern(
                    "int32",
                    "RSATStoreBuffer2D",
                    env.dev.command_handle,
                    src_offset,
                    mem_type,
                    dst.data,
                    offset,
                    x_size,
                    y_size,
                    x_stride,
                )
            )
            return irb.get()
        elif src.scope() == "global":
            # print(src, dst)
            # print(src.strides, dst.strides)
            # print(src.scope(), dst.scope())
            # print(type(dst))
            if dst.scope() == env.out1_scope:
                elem_width = dtype_to_bits(dst.dtype)
                elem_bytes = env.OUT1_ELEM_BYTES
                mem_type = env.dev.MEM_ID_OUT1
                data_type = dst.dtype
                task_qid = env.dev.QID_LOAD_OUT1
            elif dst.scope() == env.out2_scope:
                elem_width = dtype_to_bits(dst.dtype)
                elem_bytes = env.OUT2_ELEM_BYTES
                mem_type = env.dev.MEM_ID_OUT2
                data_type = dst.dtype
                task_qid = env.dev.QID_LOAD_OUT2
            elif dst.scope() == env.inp1_scope:
                elem_width = dtype_to_bits(dst.dtype)
                elem_bytes = env.INP1_ELEM_BYTES
                mem_type = env.dev.MEM_ID_INP1
                data_type = dst.dtype
                task_qid = env.dev.QID_LOAD_INP1
            elif dst.scope() == env.inp2_scope:
                elem_width = dtype_to_bits(dst.dtype)
                elem_bytes = env.INP2_ELEM_BYTES
                mem_type = env.dev.MEM_ID_INP2
                data_type = dst.dtype
                task_qid = env.dev.QID_LOAD_INP2
            elif dst.scope() == env.inp3_scope:
                elem_width = dtype_to_bits(dst.dtype)
                elem_bytes = env.INP3_ELEM_BYTES
                mem_type = env.dev.MEM_ID_INP3
                data_type = dst.dtype
                task_qid = env.dev.QID_LOAD_INP3
            elif dst.scope() == env.inp4_scope:
                elem_width = dtype_to_bits(dst.dtype)
                elem_bytes = env.INP4_ELEM_BYTES
                mem_type = env.dev.MEM_ID_INP4
                data_type = dst.dtype
                task_qid = env.dev.QID_LOAD_INP4
            else:
                raise RuntimeError("Do not support copy dram->%s" % (dst.scope()))
            
            MatchBuffer.buf_offset["rd"][dst.name] = dst.elem_offset
            
            # collect pad statistics
            if pad_before:
                assert pad_after
                ndim = len(pad_before)
                if ndim <= 2 or ndim > 5:
                    raise ValueError("Limitation of 2D pad load forbid ndim=%d" % ndim)
                if ndim == 5:
                    # This case occurs when batch size N > 1
                    y_pad_before = pad_before[1]
                    x_pad_before = pad_before[2]
                    y_pad_after = pad_after[1]
                    x_pad_after = pad_after[2]
                    for dim in range(3, ndim):
                        if not utils.equal_const_int(pad_before[dim], 0):
                            raise ValueError("Do not support pad on the innermost block")
                        if not utils.equal_const_int(pad_after[dim], 0):
                            raise ValueError("Do not support pad on the innermost block")
                else:
                    y_pad_before = pad_before[0]
                    x_pad_before = pad_before[1]
                    y_pad_after = pad_after[0]
                    x_pad_after = pad_after[1]
                    for dim in range(2, ndim):
                        if not utils.equal_const_int(pad_before[dim], 0):
                            raise ValueError("Do not support pad on the innermost block")
                        if not utils.equal_const_int(pad_after[dim], 0):
                            raise ValueError("Do not support pad on the innermost block")
                allow_fold = False
            else:
                x_pad_before = 0
                y_pad_before = 0
                x_pad_after = 0
                y_pad_after = 0
                allow_fold = True

            # _check_compact(dst)
            x_size, y_size, x_stride, src_offset = _get_2d_pattern(
                src, elem_width, elem_bytes, data_type, dst.scope(), allow_fold=allow_fold
            )
            dst_offset = _get_offset(dst, elem_width, elem_bytes)
            # if data_type != src.dtype:
            #     assert data_type == "int%d" % env.ACC_WIDTH and src.dtype == "int%d" % env.INP_WIDTH
            #     mem_type = env.dev.MEM_ID_ACC_8BIT

            irb = tvm.tir.ir_builder.create()
            irb.scope_attr(env.dev.rsat_axis, "coproc_scope", env.dev.get_task_qid(task_qid))

            irb.emit(
                tvm.tir.call_extern(
                    "int32",
                    "RSATLoadBuffer2D",
                    env.dev.command_handle,
                    src.data,
                    src_offset,
                    x_size,
                    y_size,
                    x_stride,
                    x_pad_before,
                    y_pad_before,
                    x_pad_after,
                    y_pad_after,
                    dst_offset, # dst.access_ptr("r", "int32"),
                    mem_type,
                )
            )
            return irb.get()

        else:
            raise RuntimeError("Do not support copy %s->%s" % (src.scope(), dst.scope()))

    return tvm.tir.transform.InjectCopyIntrin("dma_copy", _inject_copy)