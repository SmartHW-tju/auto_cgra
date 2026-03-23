#include <tvm/runtime/module.h>
#include <tvm/runtime/ndarray.h>
#include <tvm/runtime/packed_func.h>
#include <tvm/runtime/registry.h>
#include <dlfcn.h>
namespace dpi {

using namespace tvm::runtime;


class DPIModuleNode : public tvm::runtime::ModuleNode {
 public:

  virtual void WriteReg(int addr, uint32_t value) = 0;

  static tvm::runtime::Module Load(std::string dll_name);
};

class DPIModule final : public DPIModuleNode {

 public:
  explicit DPIModule(std::string value) : value_(value) {}

  const char* type_key() const final { return "MyModule"; }

  void WriteReg(int addr, uint32_t value) {
  }

  PackedFunc GetFunction(const String& name, const ObjectPtr<Object>& sptr_to_self) final{
    if (name == "WriteReg") {
      return PackedFunc([sptr_to_self, this](TVMArgs args, TVMRetValue* rv) {
        int addr = args[0];
        int value = args[1];
        this->WriteReg(addr, value); });
    } else {
      LOG(FATAL) << "Member " << name << " does not exist";
      return nullptr;
    }
  }
  void Init(std::string dll_name) {
    ;
  }

 private:
  std::string value_;
};

Module DPIModuleNode::Load(std::string dll_name) {
  auto n = make_object<DPIModule>(dll_name);
  n->Init(dll_name);
  return Module(n);
}

TVM_REGISTER_GLOBAL("runtime.module.loadfile_vta-tsim")
.set_body([](TVMArgs args, TVMRetValue* rv) {
    *rv = DPIModuleNode::Load(args[0]);
  });

}  // namespace dpi
