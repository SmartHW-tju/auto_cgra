#include <tvm/arith/analyzer.h>
#include <tvm/runtime/registry.h>
#include <tvm/tir/analysis.h>
#include <tvm/tir/builtin.h>
#include <tvm/tir/expr.h>
#include <tvm/tir/op.h>
#include <tvm/tir/transform.h>

#include <optional>
#include <tvm/auto_cgra/data_flow_graph.h>
#include <utility>

#ifndef TVM_AUTO_CGRA_CPLLPCTOR_H_
#define TVM_AUTO_CGRA_CPLLPCTOR_H_

namespace tvm {

using namespace tir;

namespace auto_cgra{

class BlockInfoNode: public Object {
    public:

    String name;
    Array<IterVar> iter_vars;
    Array<Buffer> reads;
    Array<Buffer> writes;
    Map<Var, PrimExpr> vmap;
    Map<Buffer, Array<PrimExpr>> reads_indices;
    Map<Buffer, Array<PrimExpr>> writes_indices;

    void VisitAttrs(tvm::AttrVisitor* v) {
        v->Visit("name", &name);
        v->Visit("iter_vars", &iter_vars);
        v->Visit("reads", &reads);
        v->Visit("writes", &writes);
        v->Visit("vmap", &vmap);
        v->Visit("reads_indices", &reads_indices);
        v->Visit("writes_indices", &writes_indices);
    }

  static constexpr const char* _type_key = "auto_cgra.BlockInfo";
  TVM_DECLARE_FINAL_OBJECT_INFO(BlockInfoNode, Object);
};

class BlockInfo: public ObjectRef {
    public:
    /*!
    * \brief The constructor.
    */
    TVM_DLL BlockInfo(
        String name_,
        Array<IterVar> iter_vars_,
        Array<Buffer> reads_,
        Array<Buffer> writes_,
        Map<Var, PrimExpr> vmap_,
        Map<Buffer, Array<PrimExpr>> reads_indices_,
        Map<Buffer, Array<PrimExpr>> writes_indices_);

    TVM_DEFINE_OBJECT_REF_METHODS(BlockInfo, ObjectRef, BlockInfoNode);
    TVM_DEFINE_OBJECT_REF_COW_METHOD(BlockInfoNode);
};

// Array<BlockInfo> GetBlockInfo(const Stmt& stmt);

Array<LoopEntry> GetSpaceLoop(const Stmt& stmt);
    
Array<LoopEntry> GetTimeLoop(const Stmt& stmt);


} // namespace auto_cgra

} // namespace tvm

#endif // TVM_AUTO_CGRA_CPLLPCTOR_H_