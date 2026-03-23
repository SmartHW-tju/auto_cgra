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
#include <tvm/auto_cgra/colloctor.h>
#include <utility>


namespace tvm {

namespace auto_cgra{

using namespace tir;

    TVM_REGISTER_NODE_TYPE(BlockInfoNode);


    BlockInfo::BlockInfo(
        String name_,
        Array<IterVar> iter_vars_,
        Array<Buffer> reads_,
        Array<Buffer> writes_,
        Map<Var, PrimExpr> vmap_,
        Map<Buffer, Array<PrimExpr>> reads_indices_,
        Map<Buffer, Array<PrimExpr>> writes_indices_) {
            auto node = make_object<BlockInfoNode>();
            node->name = name_;
            node->iter_vars = iter_vars_;
            node->reads = reads_;
            node->writes = writes_;
            node->vmap = vmap_;
            node->reads_indices = reads_indices_;
            node->writes_indices = writes_indices_;
            data_ = node;
        }

    class CollectLoops : public StmtExprVisitor {

        public:

            CollectLoops(Array<LoopEntry>& space_loops, Array<LoopEntry>& time_loops) : space_loops(space_loops), time_loops(time_loops) {};
            void Analyze(const Stmt& stmt){ operator()(stmt); };

            void VisitStmt_(const ForNode* op) final;

            using StmtExprVisitor::VisitExpr_;
            using StmtExprVisitor::VisitStmt_;

        private:
            Array<LoopEntry>& space_loops;
            Array<LoopEntry>& time_loops;

    };


    void CollectLoops::VisitStmt_(const ForNode* op) {
        PrimExpr loop_max = op->min + (op->extent - 1);
        auto loop_range = Range::FromMinExtent(op->min, op->extent);
        LoopEntry loop_entry(op->loop_var, op->min, loop_max, loop_range, op->kind);

        if(op->kind == ForKind::kUnrolled){
            this->space_loops.push_back(loop_entry);
        }else{
            this->time_loops.push_back(loop_entry);
            }
        StmtExprVisitor::VisitStmt_(op);
    }

    Array<PrimExpr> SubstituteIndices(const Map<Var, PrimExpr>& vmap,
                                    const Array<PrimExpr>& indices) {
        if(vmap.size()){
            Array<PrimExpr> new_indices;
            for (auto& index : indices) {
                new_indices.push_back(Substitute(index, vmap));
                }
                return new_indices;
        }
        return indices; 
    }

    class CollectBlockInfo : public StmtExprVisitor {
        public:
            CollectBlockInfo(Array<BlockInfo>& blockinfo) : blockinfo_(blockinfo) {}
            void Analyze(const Stmt& stmt) { operator()(stmt); }

            void VisitStmt_(const BlockRealizeNode* op) final;
            void VisitExpr_(const BufferLoadNode* op) final;
            void VisitStmt_(const BufferStoreNode* op) final;

            using StmtExprVisitor::VisitExpr_;
            using StmtExprVisitor::VisitStmt_;

        private:
            Array<BlockInfo>& blockinfo_;
    };


    void CollectBlockInfo::VisitStmt_(const BlockRealizeNode* op) {
        Array<Buffer> buf_reads;
        Array<Buffer> buf_writes;     
        Map<Var, PrimExpr> vmap;

        Array<PrimExpr> bing_vars = op->iter_values;
        Array<BufferRegion> reads = op->block->reads;
        Array<BufferRegion> writes = op->block->writes;

        for(auto& read : reads){
            buf_reads.push_back(read->buffer);
        };

        for(auto& write : writes){
            buf_writes.push_back(write->buffer);
        };

        Array<IterVar> iter_vars = op->block->iter_vars;

        ICHECK_EQ(iter_vars.size(), bing_vars.size());
        for (size_t i = 0; i < iter_vars.size(); i++) {
            vmap.Set(iter_vars[i]->var, bing_vars[i]);
        }

        Map<Buffer, Array<PrimExpr>> reads_indices;
        Map<Buffer, Array<PrimExpr>> writes_indices;

        BlockInfo info(op->block->name_hint, iter_vars, buf_reads, buf_writes, vmap, reads_indices, writes_indices);

        this->blockinfo_.push_back(info);
        StmtExprVisitor::VisitStmt_(op);
    };

    void CollectBlockInfo::VisitExpr_(const BufferLoadNode* op){
        BlockInfo info;
        if (!this->blockinfo_.empty()) {
            info = std::move(this->blockinfo_.back());
            this->blockinfo_.pop_back();
        }

        Array<PrimExpr> indices = op->indices;

        Map<Var, PrimExpr> vmap = info->vmap;
        Map<Buffer, Array<PrimExpr>> reads_indices = info->reads_indices;
        reads_indices.Set(op->buffer, SubstituteIndices(vmap, indices));
    
        BlockInfo new_info(info->name, info->iter_vars, 
                            info->reads, info->writes, 
                            info->vmap, reads_indices, info->writes_indices);

        this->blockinfo_.push_back(new_info);
        StmtExprVisitor::VisitExpr_(op);
    }


    void CollectBlockInfo::VisitStmt_(const BufferStoreNode* op){
        BlockInfo info;
        if (!this->blockinfo_.empty()) {
            info = std::move(this->blockinfo_.back());
            this->blockinfo_.pop_back();
        }

        Array<PrimExpr> indices = op->indices;

        Map<Var, PrimExpr> vmap = info->vmap;
        Map<Buffer, Array<PrimExpr>> writes_indices = info->writes_indices;
        writes_indices.Set(op->buffer, SubstituteIndices(vmap, indices));

        BlockInfo new_info(info->name, info->iter_vars, 
                            info->reads, info->writes, 
                            info->vmap, info->reads_indices, writes_indices);

        this->blockinfo_.push_back(new_info);
        StmtExprVisitor::VisitStmt_(op);
    }

    Array<BlockInfo> CollectBlock(const Stmt& stmt){
        Array<BlockInfo> blockinfo;
        CollectBlockInfo collector(blockinfo);
        collector.Analyze(stmt);
        return blockinfo;
    }

    Map<String,Array<LoopEntry>> CollectLoop(const Stmt& stmt){
        Map<String,Array<LoopEntry>> loops;
        Array<LoopEntry> space_loops;
        Array<LoopEntry> time_loops;
        CollectLoops collector(space_loops, time_loops);
        collector.Analyze(stmt);
        loops.Set("time_loops", time_loops);
        loops.Set("space_loops", space_loops);
        return loops;
    }


    TVM_REGISTER_GLOBAL("auto_cgra.CollectLoop").set_body_typed(
        [](Stmt stmt){
            return CollectLoop(stmt);
        });

    TVM_REGISTER_GLOBAL("auto_cgra.CollectBlock").set_body_typed(
        [](Stmt stmt){
            return CollectBlock(stmt);
        });

} // namespace auto_cgra

} // namespace tvm