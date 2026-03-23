from tvm import te, tir
from tvm.script import tir as T
from tvm.tir.expr import IntImm
from rsat.generateDFG.abstract import TIRAbstractTransformer
from rsat.utils import dtype_to_bits, dtype_to_type

def dtype_to_bits_type(dtype):
    return dtype_to_bits(dtype), dtype_to_type(dtype)

class OpVisitor(TIRAbstractTransformer[None]):
    def __init__(self, stmt):
        super().__init__()
        self.dtype_ = None
        self.bits_ = None
        self.visit(stmt, None)
    
    def get_res(self):
        res_dtype = ""
        res_bits = str(self.bits_)
        if self.dtype_ == "float":
            res_dtype = "F"
        return res_dtype, res_bits
      
    def visit_bufferload(self, op: tir.BufferLoad, arg):
        bits, dtype = dtype_to_bits_type(op.buffer.dtype)
        if not self.dtype_:
            self.dtype_ = dtype
            self.bits_ = bits
        else:
            assert self.dtype_ == dtype, f"{self.dtype_} != {dtype}"
            if bits > self.bits_:
                self.bits_ = bits
                
    def visit_bufferstore(self, op: tir.BufferStore, arg):
        bits, dtype = dtype_to_bits_type(op.buffer.dtype)
        if not self.dtype_:
            self.dtype_ = dtype
            self.bits_ = bits
        else:
            assert self.dtype_ == dtype, f"{self.dtype_} != {dtype}"
            if bits > self.bits_:
                self.bits_ = bits

    def visit_add(self, op: tir.Add, arg):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_sub(self, op: tir.Sub, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_mul(self, op: tir.Mul, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_div(self, op: tir.Div, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_mod(self, op: tir.Mod, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_floordiv(self, op: tir.FloorDiv, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_floormod(self, op: tir.FloorMod, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_min(self, op: tir.Min, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_max(self, op: tir.Max, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_eq(self, op: tir.EQ, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_ne(self, op: tir.NE, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_lt(self, op: tir.LT, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_le(self, op: tir.LE, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_gt(self, op: tir.GT, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_ge(self, op: tir.GE, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_and(self, op: tir.And, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_or(self, op: tir.Or, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_not(self, op: tir.Not, arg=None):
        self.visit(op.a, arg)

class DetectStrides(TIRAbstractTransformer[None]):
    def __init__(self, stmt):
        super().__init__()
        self.strides_ = []
        # if isinstance(stmt, tir.PrimFunc):
        #     self.visit(stmt, None)
        self.var_strides_ = {}
        
        self.visit(stmt, None)
        
    def get_strides(self):
        return self.strides_
    
    def get_var_stride(self):
        return self.var_strides_
    
    def visit_var(self, op: tir.Var, arg=None):
        self.var_strides_[op] = arg
    
    def visit_intimm(self, op: tir.IntImm, arg=None):
        self.strides_.append(op.value)
    
    def visit_floatimm(self, op: tir.FloatImm, arg=None):
        self.strides_.append(op.value)

    def visit_add(self, op: tir.Add, arg):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_sub(self, op: tir.Sub, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_mul(self, op: tir.Mul, arg=None):
        if isinstance(op.a, tir.Var) & isinstance(op.b, tir.IntImm):
            self.visit(op.a, op.b.value)
            self.visit(op.b, arg)
        elif isinstance(op.b, tir.Var) & isinstance(op.a, tir.IntImm):
            self.visit(op.b, op.a.value)
            self.visit(op.a, arg)
        else:
            self.visit(op.a, arg)
            self.visit(op.b, arg)


    def visit_div(self, op: tir.Div, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_mod(self, op: tir.Mod, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_floordiv(self, op: tir.FloorDiv, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_floormod(self, op: tir.FloorMod, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_min(self, op: tir.Min, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_max(self, op: tir.Max, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_eq(self, op: tir.EQ, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_ne(self, op: tir.NE, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_lt(self, op: tir.LT, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_le(self, op: tir.LE, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)

    def visit_gt(self, op: tir.GT, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_ge(self, op: tir.GE, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_and(self, op: tir.And, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_or(self, op: tir.Or, arg=None):
        self.visit(op.a, arg)
        self.visit(op.b, arg)


    def visit_not(self, op: tir.Not, arg=None):
        self.visit(op.a, arg)


class DetectRangeVar(TIRAbstractTransformer[None]):
    def __init__(self, stmt):
        super().__init__()
        self.var_ = []
        
        self.visit(stmt, None)
        
    def get_var(self):
        return self.var_
    
    def visit_var(self, op: tir.Var, arg=None):
        self.var_.append(op)
    
    # def visit_add(self, op: tir.Add, arg):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)

    # def visit_sub(self, op: tir.Sub, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)

    # def visit_mul(self, op: tir.Mul, arg=None):
    #     if isinstance(op.a, tir.Var) & isinstance(op.b, tir.IntImm):
    #         self.visit(op.a, op.b.value)
    #     elif isinstance(op.b, tir.Var) & isinstance(op.a, tir.IntImm):
    #         self.visit(op.b, op.a.value)
    #     else:
    #         self.visit(op.a, arg)
    #         self.visit(op.b, arg)


    # def visit_div(self, op: tir.Div, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)


    # def visit_mod(self, op: tir.Mod, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)

    # def visit_floordiv(self, op: tir.FloorDiv, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)

    # def visit_floormod(self, op: tir.FloorMod, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)

    # def visit_min(self, op: tir.Min, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)


    # def visit_max(self, op: tir.Max, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)


    # def visit_eq(self, op: tir.EQ, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)


    # def visit_ne(self, op: tir.NE, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)


    # def visit_lt(self, op: tir.LT, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)

    # def visit_le(self, op: tir.LE, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)

    # def visit_gt(self, op: tir.GT, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)


    # def visit_ge(self, op: tir.GE, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)


    # def visit_and(self, op: tir.And, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)


    # def visit_or(self, op: tir.Or, arg=None):
    #     self.visit(op.a, arg)
    #     self.visit(op.b, arg)


    # def visit_not(self, op: tir.Not, arg=None):
    #     self.visit(op.a, arg)