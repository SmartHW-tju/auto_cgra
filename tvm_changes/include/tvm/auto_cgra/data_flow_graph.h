/*!
 * \file control_flow_graph.h
 * \brief Utility for extracting and interacting with buffer touch points
 */

#include <tvm/arith/analyzer.h>
#include <tvm/arith/int_solver.h>
#include <tvm/tir/buffer.h>
#include <tvm/tir/stmt.h>
#include <tvm/tir/var.h>
#include <tvm/arith/analyzer.h>
#include <tvm/arith/int_solver.h>
#include <tvm/runtime/container/array.h>
#include <tvm/runtime/c_runtime_api.h>

#include "../../../src/tir/analysis/control_flow_graph.h"

#include <optional>
#include <unordered_map>
#include <utility>
#include <vector>

#ifndef TVM_AUTO_CGRA_DATA_FLOW_GRAPH_H_
#define TVM_AUTO_CGRA_DATA_FLOW_GRAPH_H_

namespace tvm {

using namespace tir;

namespace auto_cgra{

enum class AccessKind : int {
    /*! \brief Buffer access occurs in BufferLoad */
    Read = 0,

    /*! \brief Buffer access occurs in BufferStore */
    Write = 1,

    /*! \brief Buffer access occurs in tir::builtin::assume() */
    Assume = 2,
};


class BufferTouchNode: public Object {
    public:
    /*! \brief The buffer being touched */
    Buffer buffer;

    /*! \brief A predicate that is true when this touch applies
    *
    * May be in terms of axis variables to indicate touches that impact
    * only a portion of a buffer.
    */
    PrimExpr predicate;

    /*! \brief The value in this buffer after the touch
    *
    * May be in terms of axis variables to indicate a known
    * non-constant value.  May be in terms of a BufferLoad to indicate
    * an unknown value.
    */
    PrimExpr value;

    /*! \brief Active loops during the buffer touch
    *
    * The vector contains one entry for each loop that contains the
    * buffer touch.  The `Var` item in each entry is the loop variable
    * itself.  The `PrimExpr` item is an expression for the loop
    * variable in terms of the buffer axis variables in
    * `ControlFlowGraph::axis_var_lookup_`.
    *
    * Used to construct boolean expressions indicating whether the loop
    * iteration that performs this touch has been reached.
    */
    Map<Var, PrimExpr> loop_var_expressions;

    /*! \brief How the buffer was interacted with
    *
    * When used as a constraint (e.g. in BufferState), should use
    * Assume.
    */
    AccessKind touch_type;

    void VisitAttrs(tvm::AttrVisitor* v) {
        v->Visit("buffer", &buffer);
        v->Visit("predicate", &predicate);
        v->Visit("value", &value);
        v->Visit("loop_var_expressions", &loop_var_expressions);
        v->Visit("touch_type", &touch_type);
    }

  static constexpr const char* _type_key = "auto_cgra.BufferTouch";
  TVM_DECLARE_FINAL_OBJECT_INFO(BufferTouchNode, Object);
};

class BufferTouch: public ObjectRef {
    public:
    /*!
    * \brief The constructor.
    */
    TVM_DLL BufferTouch(
        Buffer buffer_,
        PrimExpr predicate_,
        PrimExpr value_,
        Map<Var, PrimExpr> loop_var_expressions_,
        AccessKind touch_type_);

    bool IsSubsetOf(const BufferTouch& other, const Map<Var, Range>& iterator_ranges, const Map<Var, Range>& free_predicate_parameters) const;

    TVM_DEFINE_OBJECT_REF_METHODS(BufferTouch, ObjectRef, BufferTouchNode);
    TVM_DEFINE_OBJECT_REF_COW_METHOD(BufferTouchNode);
};

class DataFlowEdgeNode: public Object {
    public:
    /* \brief The source block of the control flow edge
     *
     * Lookup index into `control_flow_`
     */
    size_t index;

    /*! \brief Variable remaps
     *
     * e.g. Replacing loop iterator `i` with `i-1` when following an
     * edge from the end of a loop to the beginning of the loop.
     */
    Map<Var, PrimExpr> var_remap;

    /*! \brief Condition that must to true after following this edge
     *
     * This is applied after variable remapping.  For example, `i >
     * loop_min` when following the an edge from the end of a loop to
     * the beginning of the loop.
     */
    PrimExpr post_condition;
    void VisitAttrs(tvm::AttrVisitor* v) {
        v->Visit("index", &index);
        v->Visit("var_remap", &var_remap);
        v->Visit("post_condition", &post_condition);
    }

// static DataFlowEdge create(size_t block_index, const Map<Var, PrimExpr>& var_remap, const PrimExpr& post_condition) {
//     return DataFlowEdge(block_index, var_remap, post_condition);
// }

  static constexpr const char* _type_key = "auto_cgra.DataFlowEdge";
  TVM_DECLARE_FINAL_OBJECT_INFO(DataFlowEdgeNode, Object);
};


class DataFlowEdge : public ObjectRef {
    public:
    TVM_DLL DataFlowEdge(
        size_t index_,
        Map<Var, PrimExpr> var_remap_,
        PrimExpr post_condition_);
    
    TVM_DEFINE_OBJECT_REF_METHODS(DataFlowEdge, ObjectRef, DataFlowEdgeNode);
    TVM_DEFINE_OBJECT_REF_COW_METHOD(DataFlowEdgeNode);
};

class LoopEntryNode: public Object {
    public:
    Var loop_var;
    PrimExpr loop_min;
    PrimExpr loop_max;
    Range loop_range;
    ForKind kind;

    void VisitAttrs(tvm::AttrVisitor* v) {
        v->Visit("loop_var", &loop_var);
        v->Visit("loop_min", &loop_min);
        v->Visit("loop_max", &loop_max);
        v->Visit("loop_range", &loop_range);
        v->Visit("kind", &kind);
    }

    static constexpr const char* _type_key = "auto_cgra.LoopEntry";
    TVM_DECLARE_FINAL_OBJECT_INFO(LoopEntryNode, Object);
};

class LoopEntry: public ObjectRef {
    public:
    TVM_DLL LoopEntry(
        Var loop_var_,
        PrimExpr loop_min_,
        PrimExpr loop_max_,
        Range loop_range_,
        ForKind kind_);

    TVM_DEFINE_OBJECT_REF_METHODS(LoopEntry, ObjectRef, LoopEntryNode);
    TVM_DEFINE_OBJECT_REF_COW_METHOD(LoopEntryNode);

};

class DataFlowBlockNode: public Object {

    public:
     /*! \brief Loop iterators that are active during this block */
    Array<LoopEntry> active_loop_iterators;

    /*! \brief Loop-dependent Let bindings that may appear within the block */
    Map<Var, PrimExpr> let_bindings_using_loop;

     /*! \brief All known values prior to executing the block */
    Array<BufferTouch> known_at_block_start;


    /*! \brief All known values after executing the block */
    Array<BufferTouch> known_at_block_end;

    /*! \brief Indices whose value at the start of the block is known to be unused */
    Array<BufferTouch> unused_at_block_start;

    /*! \brief Indices whose value at the end of the block is known to be unused */
    Array<BufferTouch> unused_at_block_end;

    /* \brief Buffer touches that occur within the block
    *
    * All buffer touches within a block can be treated as occurring
    * simultaneously.
    */
    Array<BufferTouch> touch_points;

    /* \brief The blocks that occur after this block
    *
    * Lookup index into `control_flow_`
    */
    Array<DataFlowEdge> successors;

    /* \brief The blocks that occur before this block */
    Array<DataFlowEdge> predecessors;

    void VisitAttrs(tvm::AttrVisitor* v) {
        v->Visit("active_loop_iterators", &active_loop_iterators);
        v->Visit("let_bindings_using_loop", &let_bindings_using_loop);
        v->Visit("known_at_block_start", &known_at_block_start);
        v->Visit("known_at_block_end", &known_at_block_end);
        v->Visit("unused_at_block_start", &unused_at_block_start);
        v->Visit("unused_at_block_end", &unused_at_block_end);
        v->Visit("touch_points", &touch_points);
        v->Visit("successors", &successors);
        v->Visit("predecessors", &predecessors);
    }

    static constexpr const char* _type_key = "auto_cgra.DataFlowBlock";
    TVM_DECLARE_FINAL_OBJECT_INFO(DataFlowBlockNode, Object);

};

class DataFlowBlock : public ObjectRef {
    public:
    TVM_DLL DataFlowBlock(
        Array<LoopEntry> active_loop_iterators_,
        Map<Var, PrimExpr> let_bindings_using_loop_,
        Array<BufferTouch> known_at_block_start_,
        Array<BufferTouch> known_at_block_end_,
        Array<BufferTouch> unused_at_block_start_,
        Array<BufferTouch> unused_at_block_end_,
        Array<BufferTouch> touch_points_,
        Array<DataFlowEdge> successors_,
        Array<DataFlowEdge> predecessors_);
    
    TVM_DEFINE_OBJECT_REF_METHODS(DataFlowBlock, ObjectRef, DataFlowBlockNode);
    TVM_DEFINE_OBJECT_REF_COW_METHOD(DataFlowBlockNode);
};

class DataFlowGraphNode: public Object {
    public:
    /* \brief The control flow that occurs within the analyzed statement */
    Array<DataFlowBlock> control_data_flow;

    // /* \brief A lookup into control_data_flow_
    // *
    // * A map to look up the control data flow block that contains the
    // * statement.
    // */
    // std::unordered_map<const StmtNode*, size_t> control_flow_lookup;

    /*! \brief A map from free parameters to their range
    *
    * A BufferStore/BufferLoad has indices in terms of loop iterators,
    * while the internal BufferTouch must have predicate in terms of
    * the buffer's axes.  While converting to the internal BufferTouch,
    * reduction axes show up as free parameters.  Tracking the range of
    * the free parameters allows them to be removed later, by requiring
    * a predicate to be true for all values of the free parameters.
    */
    Map<Var, Range> free_predicate_parameters;

    /*! \brief Ranges of iterators found in the analyzed statement */
    Map<Var, Range> iterator_ranges;

    /* \brief A map from buffer to the variables representing positions
    * along the buffer's axes.
    *
    * This is stored here, rather than as part of the BufferState or
    * BufferTouch, to ensure that all access of a buffer use the same
    * variables to represent the buffer's axes, reducing the amount of
    * variable substitution required.
    */
    Map<Buffer, Array<Var>> axis_var_lookup;

    /* \brief Assumptions that do not depend on buffer values
    *
    * These may be collected as part of the handling of `builtin::assume()`, and do not depend on any
    * buffer.  Since TIR only allows mutable values as part of buffers, these assumptions may be used
    * anywhere the
    */
    Array<PrimExpr> non_buffer_assumptions;


    void VisitAttrs(tvm::AttrVisitor* v) {
        v->Visit("control_data_flow", &control_data_flow);
        // v->Visit("control_flow_lookup", &control_flow_lookup);
        v->Visit("free_predicate_parameters", &free_predicate_parameters);
        v->Visit("iterator_ranges", &iterator_ranges);
        v->Visit("axis_var_lookup", &axis_var_lookup);
        v->Visit("non_buffer_assumptions", &non_buffer_assumptions);
    }

    static constexpr const char* _type_key = "auto_cgra.DataFlowGraph";
    TVM_DECLARE_FINAL_OBJECT_INFO(DataFlowGraphNode, Object);

};

class DataFlowGraph : public ObjectRef {
    public:
    TVM_DLL DataFlowGraph(
        Array<DataFlowBlock> control_data_flow_,
        // Map<const StmtNode*, size_t>  control_flow_lookup_,
        Map<Var, Range> free_predicate_parameters_,
        Map<Var, Range> iterator_ranges_,
        Map<Buffer, Array<Var>> axis_var_lookup_,
        Array<PrimExpr> non_buffer_assumptions_);

    

    TVM_DEFINE_OBJECT_REF_METHODS(DataFlowGraph, ObjectRef, DataFlowGraphNode);
    TVM_DEFINE_OBJECT_REF_COW_METHOD(DataFlowGraphNode);
};

PrimExpr Predicate(const PrimExpr& predicate, 
                const Map<Var, Range>& iterator_ranges, 
                const Map<Var, Range>& free_predicate_parameters);

PrimExpr SubstituteValues(const Map<Var, PrimExpr>& vmap, const PrimExpr& expr);

/*! \brief Generate a DataFlowGraph from a statement
 *
 * \param stmt The statement to analyze
 * \param max_revisits The maximum number of times to revisit a statement
 */
DataFlowGraph GenerateDFG(const Stmt& stmt, size_t max_revisits);

Array<LoopEntry> GetSpaceLoop(const Stmt& stmt);
Array<LoopEntry> GetTimeLoop(const Stmt& stmt);

}   // namespace auto_cgra

} // namespace tvm

#endif // TVM_AUTO_CGRA_DATA_FLOW_GRAPH_H