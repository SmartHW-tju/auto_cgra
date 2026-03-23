#include <tvm/arith/analyzer.h>
#include <tvm/runtime/registry.h>
#include <tvm/tir/analysis.h>
#include <tvm/tir/builtin.h>
#include <tvm/tir/expr.h>
#include <tvm/tir/op.h>
#include <tvm/tir/transform.h>
#include <tvm/tir/stmt_functor.h>

#include <optional>
#include <tvm/auto_cgra/data_flow_graph.h>
#include "../tir/analysis/control_flow_graph.h"
#include <utility>

#include "../arith/conjunctive_normal_form.h"
#include "../arith/constraint_extract.h"
#include "../arith/ir_mutator_with_analyzer.h"
#include "../arith/ir_visitor_with_analyzer.h"
#include "../arith/narrow_predicate_expression.h"
#include "../arith/unwrap_vector_expr.h"

namespace tvm { 
using namespace tir;
using namespace arith;

namespace auto_cgra  {

    TVM_REGISTER_NODE_TYPE(BufferTouchNode);
    TVM_REGISTER_NODE_TYPE(DataFlowEdgeNode);
    TVM_REGISTER_NODE_TYPE(LoopEntryNode);
    TVM_REGISTER_NODE_TYPE(DataFlowBlockNode);
    TVM_REGISTER_NODE_TYPE(DataFlowGraphNode);

    AccessKind convertAccessType(tvm::tir::BufferTouch::AccessType accessType) {
        switch (accessType) {
            case tvm::tir::BufferTouch::AccessType::Read:
            return AccessKind::Read;
            case tvm::tir::BufferTouch::AccessType::Write:
            return AccessKind::Write;
            case tvm::tir::BufferTouch::AccessType::Assume:
            return AccessKind::Assume;
            default:
            return AccessKind::Assume;
        }
    }

    BufferTouch::BufferTouch(
        Buffer buffer_,
        PrimExpr predicate_,
        PrimExpr value_,
        Map<Var, PrimExpr> loop_var_expressions_,
        AccessKind touch_type_ ) {
            auto node = make_object<BufferTouchNode>();
            node->buffer = buffer_;
            node->predicate = predicate_;
            node->value = value_;
            node->loop_var_expressions = loop_var_expressions_;
            node->touch_type = touch_type_;
            data_ = node;
        }

    DataFlowEdge::DataFlowEdge(
        size_t index_,
        Map<Var, PrimExpr> var_remap_,
        PrimExpr post_condition_){
            auto node = make_object<DataFlowEdgeNode>();
            node->index = index_;
            node->var_remap = var_remap_;
            node->post_condition = post_condition_;
            data_ = std::move(node);
    }

    LoopEntry::LoopEntry(
        Var loop_var_,
        PrimExpr loop_min_,
        PrimExpr loop_max_,
        Range loop_range_,
        ForKind kind_){
            auto node = make_object<LoopEntryNode>();
            node->loop_var = loop_var_;
            node->loop_min = loop_min_;
            node->loop_max = loop_max_;
            node->loop_range = loop_range_;
            node->kind = kind_;
            data_ = std::move(node);
        }

    DataFlowBlock::DataFlowBlock(
        Array<LoopEntry> active_loop_iterators_,
        Map<Var, PrimExpr> let_bindings_using_loop_,
        Array<BufferTouch> known_at_block_start_,
        Array<BufferTouch> known_at_block_end_,
        Array<BufferTouch> unused_at_block_start_,
        Array<BufferTouch> unused_at_block_end_,
        Array<BufferTouch> touch_points_,
        Array<DataFlowEdge> successors_,
        Array<DataFlowEdge> predecessors_){
            auto node = make_object<DataFlowBlockNode>();
            node->active_loop_iterators = active_loop_iterators_;
            node->let_bindings_using_loop = let_bindings_using_loop_;
            node->known_at_block_start = known_at_block_start_;
            node->known_at_block_end = known_at_block_end_;
            node->unused_at_block_start = unused_at_block_start_;
            node->unused_at_block_end = unused_at_block_end_;
            node->touch_points = touch_points_;
            node->successors = successors_;
            node->predecessors = predecessors_;
            data_ = std::move(node);
        }

    DataFlowGraph::DataFlowGraph(
        Array<DataFlowBlock> control_data_flow_,
        // Map<const StmtNode*, size_t>  control_flow_lookup_,
        Map<Var, Range> free_predicate_parameters_,
        Map<Var, Range> iterator_ranges_,
        Map<Buffer, Array<Var>> axis_var_lookup_,
        Array<PrimExpr> non_buffer_assumptions_) {
            auto node = make_object<DataFlowGraphNode>();
            node->control_data_flow = control_data_flow_;
            node->free_predicate_parameters = free_predicate_parameters_;
            node->iterator_ranges = iterator_ranges_;
            node->axis_var_lookup = axis_var_lookup_;
            node->non_buffer_assumptions = non_buffer_assumptions_;
            data_ = std::move(node);
    }
    

    bool BufferTouch::IsSubsetOf(const BufferTouch& other, 
                                 const Map<Var, Range>& iterator_ranges, 
                                 const Map<Var, Range>& free_predicate_parameters) const {
        Analyzer analyzer;

        analyzer.rewrite_simplify.SetMaximumRewriteSteps(0);
        analyzer.rewrite_simplify.SetEnabledExtensions(arith::RewriteSimplifier::Extension(
            arith::RewriteSimplifier::kTransitivelyProveInequalities |
            arith::RewriteSimplifier::kConvertBooleanToAndOfOrs |
            arith::RewriteSimplifier::kApplyConstraintsToBooleanBranches));

        analyzer.Bind(iterator_ranges);
        analyzer.Bind(free_predicate_parameters);
        BufferTouch buffer = *this;

        if (buffer->buffer.same_as(other->buffer)) {
            PrimExpr predicate = SimplifyAsAndOfOrs(buffer->predicate, &analyzer);
            With<ConstraintContext> context(&analyzer, predicate);
            bool isSubset = analyzer.CanProve(other->predicate);
            return isSubset;
        } else {
            return false;
        }
    };

    PrimExpr Predicate(const PrimExpr& predicate, 
                   const Map<Var, Range>& iterator_ranges, 
                   const Map<Var, Range>& free_predicate_parameters) {
        Analyzer analyzer;

        analyzer.rewrite_simplify.SetMaximumRewriteSteps(0);
        analyzer.rewrite_simplify.SetEnabledExtensions(arith::RewriteSimplifier::Extension(
            arith::RewriteSimplifier::kTransitivelyProveInequalities |
            arith::RewriteSimplifier::kConvertBooleanToAndOfOrs |
            arith::RewriteSimplifier::kApplyConstraintsToBooleanBranches));

        analyzer.Bind(iterator_ranges);
        analyzer.Bind(free_predicate_parameters);
        PrimExpr sim_predicate = SimplifyAsAndOfOrs(predicate, &analyzer);
        return sim_predicate;
    };

    PrimExpr SubstituteValues(const Map<Var, PrimExpr>& vmap,
                              const PrimExpr& expr) {
        if(vmap.size()){
            return Substitute(expr, vmap);
        }
        return expr; 
    }

    // ControlFlowGraph SimplifyCFG(const Stmt& stmt, size_t max_revisits){
    //     std::optional<ControlFlowGraph> touch_pattern = std::nullopt;
    //     touch_pattern = ControlFlowGraph(stmt, max_revisits);
    //     auto& cfg = touch_pattern.value().getControlFlow();

    // }

    DataFlowGraph GenerateDFG(const Stmt& stmt, size_t max_revisits){
        std::optional<ControlFlowGraph> touch_pattern = std::nullopt;
        touch_pattern = ControlFlowGraph(stmt, max_revisits);
        auto& cfg = touch_pattern.value().getControlFlow();
        Array<DataFlowBlock> control_flow;
        control_flow.reserve(cfg.size()); 

        auto loop_var_pair = [&](const std::vector<std::pair<Var, PrimExpr>>& loop_var_expressions) {
            Map<Var, PrimExpr> result;
            for (const auto& pair : loop_var_expressions) {
                result.Set(pair.first, pair.second);
            }
            return result;
        };

        auto bindings_block = [&](const Map<IterVar, PrimExpr>& bindings_vars_using_block) {
            Map<Var, PrimExpr> result;
            for (const auto& pair : bindings_vars_using_block) {
                result.Set(pair.first->var, pair.second);
            }
            return result;
        };

        auto transe = [&](const std::vector<tvm::tir::BufferTouch>& constraints, const Map<Var, PrimExpr>& binds_var_pair){  
            Array<BufferTouch> res;
            res.reserve(constraints.size());
            for(const auto& buf : constraints){ 
                PrimExpr predicate = SubstituteValues(binds_var_pair, buf.predicate);
                PrimExpr value = SubstituteValues(binds_var_pair, buf.value);
                BufferTouch touch(buf.buffer,
                                predicate,
                                value,
                                loop_var_pair(buf.loop_var_expressions),
                                convertAccessType(buf.touch_type));
                res.push_back(std::move(touch));
            }
            return res;
        };

        if(touch_pattern.has_value()) {
            // LOG(INFO) <<  touch_pattern.value();
            // ControlFlowGraph new_touch_pattern;
            // for(const auto& dfg_block : cfg){
                
            // }


            for (const auto& dfg_block : cfg) { 

                Map<Var, PrimExpr> let_bindings_using_loop = dfg_block.let_bindings_using_loop;

                Array<LoopEntry> active_loop_iterators;
                active_loop_iterators.reserve(dfg_block.active_loop_iterators.size());
                for(const auto& loop_iterator : dfg_block.active_loop_iterators){  
                    LoopEntry loop_entry(loop_iterator.loop_var,
                                        loop_iterator.loop_min,
                                        loop_iterator.loop_max,
                                        loop_iterator.loop_range,
                                        loop_iterator.kind);
                    active_loop_iterators.push_back(std::move(loop_entry));
                }
                
                auto binds_var_pair = bindings_block(dfg_block.bindings_vars_using_block);

                Array<BufferTouch> known_at_block_start = transe(dfg_block.known_at_block_start.getConstraints(), binds_var_pair);
                Array<BufferTouch> known_at_block_end = transe(dfg_block.known_at_block_end.getConstraints(), binds_var_pair);
                Array<BufferTouch> unused_at_block_start = transe(dfg_block.unused_at_block_start.getConstraints(), binds_var_pair);
                Array<BufferTouch> unused_at_block_end = transe(dfg_block.unused_at_block_end.getConstraints(), binds_var_pair);

                Array<BufferTouch> touch_points;
                touch_points.reserve(dfg_block.touch_points.size());
        
                for(const auto& buf : dfg_block.touch_points){ 
                    PrimExpr predicate = SubstituteValues(binds_var_pair, buf.predicate);
                    PrimExpr value = SubstituteValues(binds_var_pair, buf.value);
                    BufferTouch touch(buf.buffer,
                                    predicate,
                                    value,
                                    loop_var_pair(buf.loop_var_expressions),
                                    convertAccessType(buf.touch_type));
                    touch_points.push_back(std::move(touch));
                }        

                Array<DataFlowEdge> successors;
                successors.reserve(dfg_block.successors.size());
                for(const auto& successor : dfg_block.successors){ 
                    PrimExpr post_condition; 
                    if (successor.post_condition) {
                        post_condition = successor.post_condition.value();
                    } else{
                        post_condition = PrimExpr();
                    };
                    DataFlowEdge successor_edge(successor.index,
                                            successor.var_remap,
                                            post_condition);
                    successors.push_back(std::move(successor_edge));
                }

                Array<DataFlowEdge> predecessors;
                predecessors.reserve(dfg_block.predecessors.size());
                for(const auto& predecessor : dfg_block.predecessors){
                    PrimExpr post_condition; 
                    if (predecessor.post_condition) {
                        post_condition = predecessor.post_condition.value();
                    } else{
                        post_condition = PrimExpr();
                    };
                    DataFlowEdge predecessor_edge(predecessor.index,
                                            predecessor.var_remap,
                                            post_condition);
                    predecessors.push_back(std::move(predecessor_edge));
                }

                control_flow.push_back(DataFlowBlock(active_loop_iterators,
                                                        let_bindings_using_loop,
                                                        known_at_block_start,
                                                        known_at_block_end,
                                                        unused_at_block_start,
                                                        unused_at_block_end,
                                                        touch_points,
                                                        successors,
                                                        predecessors));
            }

            return DataFlowGraph(control_flow, 
                                // touch_pattern.control_flow_lookup_,
                                touch_pattern.value().getFreePredicateParameters(),
                                touch_pattern.value().getIteratorRanges(),
                                touch_pattern.value().getAxisVarLookup(),
                                touch_pattern.value().getNonBufferAssumptions());
            }
            return DataFlowGraph(Array<DataFlowBlock>(), 
                                Map<Var, Range>(), 
                                Map<Var, Range>(),
                                Map<Buffer, Array<Var>>(), 
                                Array<PrimExpr>());
        };

    TVM_REGISTER_GLOBAL("auto_cgra.BufferTouch").set_body_typed(
        [](Buffer buffer, 
           PrimExpr predicate, 
           PrimExpr value, 
           Map<Var, PrimExpr> loop_var_expressions, 
           int touch_type) {
            return BufferTouch(buffer, 
                               predicate, 
                               value, 
                               loop_var_expressions, 
                               static_cast<AccessKind>(touch_type));
        });

    TVM_REGISTER_GLOBAL("auto_cgra.IsSubsetOf").set_body_typed(
        [](BufferTouch buffer_touch,
            BufferTouch other,
           Map<Var, Range> iterator_ranges, 
           Map<Var, Range> free_predicate_parameters) {
            return buffer_touch.IsSubsetOf(other,
                                           iterator_ranges,
                                           free_predicate_parameters);
        });

    TVM_REGISTER_GLOBAL("auto_cgra.DataFlowEdge").set_body_typed(
        [](size_t index,
           Map<Var, PrimExpr> var_remap,
           PrimExpr post_condition) {
            return DataFlowEdge(index, var_remap, post_condition);
        });

    TVM_REGISTER_GLOBAL("auto_cgra.LoopEntry").set_body_typed(
        [](Var loop_var,
           PrimExpr loop_min,
           PrimExpr loop_max,
           Range loop_range,
           int for_kind) {
            return LoopEntry(loop_var, loop_min, loop_max, loop_range, static_cast<ForKind>(for_kind));
        });

    TVM_REGISTER_GLOBAL("auto_cgra.DataFlowBlock").set_body_typed(
        [](Array<LoopEntry> active_loop_iterators,
           Map<Var, PrimExpr> let_bindings_using_loop,
           Array<BufferTouch> known_at_block_start,
           Array<BufferTouch> known_at_block_end,
           Array<BufferTouch> unused_at_block_start,
           Array<BufferTouch> unused_at_block_end,
           Array<BufferTouch> touch_points,
           Array<DataFlowEdge> successors,
           Array<DataFlowEdge> predecessors) {
            return DataFlowBlock(active_loop_iterators,
                                 let_bindings_using_loop,
                                 known_at_block_start,
                                 known_at_block_end,
                                 unused_at_block_start,
                                 unused_at_block_end,
                                 touch_points,
                                 successors,
                                 predecessors);
        });     

    TVM_REGISTER_GLOBAL("auto_cgra.DataFlowGraph").set_body_typed(
        [](Array<DataFlowBlock> control_data_flow,
            Map<Var, Range> free_predicate_parameters,
            Map<Var, Range> iterator_ranges,
            Map<Buffer, Array<Var>> axis_var_lookup,
            Array<PrimExpr> non_buffer_assumptions) {
                return DataFlowGraph(control_data_flow,
                                     free_predicate_parameters,
                                     iterator_ranges,
                                     axis_var_lookup,
                                     non_buffer_assumptions);
        });

    TVM_REGISTER_GLOBAL("auto_cgra.GenerateDFG").set_body_typed(
        [](Stmt stmt, size_t max_iterations){
            return GenerateDFG(stmt, max_iterations);
        });

    TVM_REGISTER_GLOBAL("auto_cgra.Predicate").set_body_typed(
        [](PrimExpr predicate,
           Map<Var, Range> iterator_ranges, 
           Map<Var, Range> free_predicate_parameters){
            return Predicate(predicate, iterator_ranges, free_predicate_parameters);
        });

    TVM_REGISTER_GLOBAL("auto_cgra.Substitute").set_body_typed(
        [](PrimExpr expr,
           Map<Var, PrimExpr> vmap){
            return SubstituteValues(vmap, expr);
        });
}   // namespace auto_scheduler

} // namespace tvm
