import tvm
import tvm._ffi
from tvm.runtime import Object
from . import _ffi_api
from tvm import tir

@tvm._ffi.register_object("auto_cgra.BlockInfo")
class BlockInfo(Object):
    def __init__(self, name,
                       iter_vars,
                       reads,
                       writes,
                       vmap,
                       reads_indices,
                       writes_indices):

        
        self.__init_handle_by_constructor__(
            _ffi_api.BlockInfo, name, iter_vars, reads, writes, vmap, reads_indices, writes_indices
        )
    
    def dump(self):
        print(self.name)
        print(self.iter_vars)
        print(self.reads)
        print(self.writes)
        print(self.vmap)
        print(self.reads_indices)
        print(self.writes_indices)

def CollectBlock(stmt):
    return _ffi_api.CollectBlock(stmt)

def CollectLoop(stmt):
    return _ffi_api.CollectLoop(stmt)