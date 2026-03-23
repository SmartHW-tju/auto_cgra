""" Register FFI APIs from C++ for the namespace tvm.auto_cgra. """
import tvm._ffi


tvm._ffi._init_api("auto_cgra", __name__)