import tvm
import tvm._ffi
from tvm.runtime import Object
from . import _ffi_api
from enum import IntEnum

class AccessKind(IntEnum):
    """
    AccessType
    """
    Read = 0
    Write = 1
    Assume = 2

def _match_AccessKind(kind):
    if kind == 0:
        return "Read"
    elif kind == 1:
        return "Write"
    elif kind == 2:
        return "Assume"
    else:
        raise RuntimeError("unexpected kind")

@tvm._ffi.register_object("auto_cgra.BufferTouch")
class BufferTouch(Object):
    def __init__(self, buffer, 
                       predicate,
                       value,
                       loop_var_expressions,
                       touch_type):
        """
        Parameters
        ----------
        buffer : Buffer
            The buffer to be touched
        predicate : Expr
            The predicate of the touch
        value : Expr
            The value of the touch
        loop_var_expressions : List[Expr]
            The loop variable expressions
        touch_type : string
            The touch type. "read", "write", "assume".
        """
        self.__init_handle_by_constructor__(
            _ffi_api.BufferTouch, buffer, predicate, value, loop_var_expressions, touch_type
        )
    
    def dump(self):
        """
        dump
        """
        return "BufferTouch({}, {}, {}, {}, {})".format(self.buffer.name, _match_AccessKind(self.touch_type), self.predicate, self.value, self.loop_var_expressions)

    def IsSubsetOf(self, other, iterator_ranges, free_predicate_parameters):
        """
        IsSubsetOf
        """

        return _ffi_api.IsSubsetOf(self, other, iterator_ranges, free_predicate_parameters)

@tvm._ffi.register_object("auto_cgra.DataFlowEdge")
class DataFlowEdge(Object):
    def __init__(self, index,
                       var_remap,
                       post_condition):
        """
        Parameters
        ----------
        index : int
            The index of the edge
        var_remap : Dict[Var, Var]
            The remapping of the variables.
        post_condition : Expr
            The post condition of the edge.
        """
        self.__init_handle_by_constructor__(
            _ffi_api.DataFlowEdge, index, var_remap, post_condition
        )
        
    def dump(self):
        """
        dump
        """
        return "{} with remap {} with post_condition {}".format(self.index, self.var_remap, self.post_condition)

@tvm._ffi.register_object("auto_cgra.LoopEntry")
class LoopEntry(Object):
    def __init__(self, loop_var, 
                       loop_min,
                       loop_max,
                       loop_range,
                       kind):
        """
        Parameters
        ----------
        loop_var : Var
            The loop variable
        loop_min : Expr
            The loop min
        loop_max : Expr
            The loop max
        loop_range : Expr
            The loop range
        loop_kind : forkind
        """
        self.__init_handle_by_constructor__(
            _ffi_api.LoopEntry, loop_var, loop_min, loop_max, loop_range, kind
        )
    
    def dump(self):
        return "{}, {}, {}, {}, {}".format(self.loop_var, self.loop_min, self.loop_max, self.loop_range, self.kind)
    
        
@tvm._ffi.register_object("auto_cgra.DataFlowBlock")
class DataFlowBlock(Object):
    def __init__(self, active_loop_iterators,
                        let_bindings_using_loop,
                        known_at_block_start,
                        known_at_block_end,
                        unused_at_block_start,
                        unused_at_block_end,
                        touch_points,
                        successors,
                        predecessors):
        """
        Parameters
        ----------
        active_loop_iterators : List[LoopEntry]
            The active loop iterators
        let_bindings_using_loop : List[LoopEntry]
            The let bindings using loop
        known_at_block_start : Expr
            The known at block start
        known_at_block_end : Expr
            The known at block end
        unused_at_block_start : Expr
            The unused at block start
        unused_at_block_end : Expr
            The unused at block end
        touch_points : List[BufferTouch]
            The touch points
        successors : List[DataFlowEdge]
            The successors
        predecessors : List[DataFlowEdge]
            The predecessors
        
        Notes
        -----
        The active_loop_iterators and let_bindings_using_loop are the same as the loop_var_expressions in the BufferTouch.
        The loop_var_expressions are the loop variables in the loop.
        The loop_min and loop_max are the loop variables in the loop.
        The loop_range is the loop variables in the loop.
        """
        self.__init_handle_by_constructor__(
            _ffi_api.DataFlowBlock, active_loop_iterators, let_bindings_using_loop, known_at_block_start, 
                                    known_at_block_end, unused_at_block_start, unused_at_block_end, 
                                    touch_points, successors, predecessors
        )
    
    def dump(self):
        str = "Predecessors ["
        for i in range(len(self.predecessors)):
            str +=  "    {}\n".format(self.predecessors[i].dump())
        str += "] \n"
        str += "Let bindings using loop: ["
        for i in range(len(self.let_bindings_using_loop)):
            str +=  "    {}\n".format(self.let_bindings_using_loop[i].dump())
        str += "] \n"
        str += "activate loop iterators: ["
        for i in range(len(self.active_loop_iterators)):
            str +=  "    {}\n".format(self.active_loop_iterators[i].dump())
        str += "] \n"
        str += "Before block knows: \n"
        for i in range(len(self.known_at_block_start)):
            str += "    {}\n".format(self.known_at_block_start[i].dump())
        str += "Before block unsed: \n"
        for i in range(len(self.unused_at_block_start)):
            str += "    {}\n".format(self.unused_at_block_start[i].dump())
        str += "Touch points: \n"
        for i in range(len(self.touch_points)):
            str = str + "    " + self.touch_points[i].dump() + "\n"
        str += "After block knows: \n"
        for i in range(len(self.known_at_block_end)):
            str += "    {}\n".format(self.known_at_block_end[i].dump())
        str += "After block unsed: \n"
        for i in range(len(self.unused_at_block_end)):
            str += "    {}\n".format(self.unused_at_block_end[i].dump())
        str += "Successors ["
        for i in range(len(self.successors)):
            str += "    {}\n".format(self.successors[i].dump())
        str += "]\n"
        str += "predecessors ["
        for i in range(len(self.predecessors)):
            str += "    {}\n".format(self.predecessors[i].dump())
        str += "]\n"
        return str

@tvm._ffi.register_object("auto_cgra.DataFlowGraph")
class DataFlowGraph(Object):
    def __init__(self, control_data_flow, 
                       free_predicate_parameters, 
                       iterator_ranges, 
                       axis_var_lookup, 
                       non_buffer_assumptions):
        """
        Parameters
        ----------
        control_data_flow : List[DataFlowBlock]
            The control data flow
        free_predicate_parameters : List[Var]
            The free predicate parameters
        iterator_ranges : List[LoopEntry]
            The iterator ranges
        axis_var_lookup : Dict[Var, Var]
            The axis var lookup
        non_buffer_assumptions : List[Expr]
            The non buffer assumptions
        
        Notes
        -----
        The free_predicate_parameters are the loop variables in the loop.
        The loop_min and loop_max are the loop variables in the loop.
        The loop_range is the loop variables in the loop.
        
        The axis_var_lookup is the loop variables in the loop.
        The loop_min and loop_max are the loop variables in the loop.
        The loop_range is the loop variables in the loop.
        
        The non_buffer_assumptions are the loop variables in the loop.
        The loop_min and loop_max are the loop variables in the loop.
        """
        self.__init_handle_by_constructor__(
            _ffi_api.DataFlowGraph, control_data_flow, free_predicate_parameters, iterator_ranges, axis_var_lookup, non_buffer_assumptions
        )
        
    def dump(self):
        str = "Touch pattern contains {} dataflow blocks \n".format(len(self.control_data_flow))
        for i in range(len(self.control_data_flow)):
            str += str + "DataFlowBlock[{}]\n{} \n".format(i, self.control_data_flow[i].dump()) 
        str += self.axis_var_lookup
        return str

def get_buffer_scop(mod):
    """
    Get the buffer scope.

    Parameters
    ----------
    mod : IRModule
        The IRModule.

    Returns
    -------
    buffer_scope : Dict[Buffer_name, BufferScope]
        The buffer scope.
    """
    buffer_map_ = mod["main"].buffer_map
    buffer_scope = {}
    for buff in buffer_map_:
        buffer_name = buffer_map_[buff].name
        scop = buffer_map_[buff].data.type_annotation.storage_scope
        buffer_scope[buffer_name] = scop
    return buffer_scope


def generate_cfg(stmt, max_iterations=0):
    """
    Generate an ADG from a TIR statement.

    Parameters
    ----------
    stmt : Stmt
        The TIR statement.
    max_iterations : int
        The maximum number of iterations to run.

    Returns
    -------
    adg : ADG
        The generated ADG.
    """
    return _ffi_api.GenerateDFG(stmt, max_iterations)

def Predicate(predicate, iterator_ranges, free_predicate_parameters):
    """
    A predicate that is true or false under iterator_ranges and free_predicate_parameters
    
    Parameters
    ----------
    predicate : Expr
        The predicate expression
    iterator_ranges : List[LoopEntry]
        The iterator ranges
    free_predicate_parameters : List[Var]
        The free predicate parameters
    
    Returns
    -------
    predicate : Bool
    
    Notes
    -----
    The free_predicate_parameters are the loop variables in the loop.
    The loop_min and loop_max are the loop variables in the loop.
    The loop_range is the loop variables in the loop.
    
    The axis_var_lookup is the loop variables in the loop.
    The loop_min and loop_max are the loop variables in the loop.
    The loop_range is the loop variables in the loop.
    
    The non_buffer_assumptions are the loop variables in the loop.
    The loop_min and loop_max are the loop variables in the loop.
    The loop_range is the loop variables in the loop.
    
    Examples
    --------
    .. code-block:: python
    
        Predicate(x > 0, ...)
    
    """
    return _ffi_api.Predicate(predicate, iterator_ranges, free_predicate_parameters)

def Substitute(expr, vmap):
    return _ffi_api.Substitute(expr, vmap)
