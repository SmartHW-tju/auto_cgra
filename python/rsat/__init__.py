import sys
import tvm._ffi.base

from .bitstream import get_bitstream_path
from .environment import get_env, reset_env, Environment
from .rpc_client import reconfig_runtime, program_fpga

__version__ = "0.1.0"

# do not from tvm import topi when running vta.exec.rpc_server
# in lib tvm runtime only mode
if not tvm._ffi.base._RUNTIME_ONLY:
    # from . import top
    from .build_module import build_config, lower, build