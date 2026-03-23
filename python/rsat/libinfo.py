"""Library information."""
from __future__ import absolute_import
import sys
import os

from rsat.environment import get_rsat_hw_path


def _get_lib_name(lib_name):
    """Get lib name with extension

    Returns
    -------
    lib_name_ext : str
        Name of RSAT shared library with extension

    Parameters
    ------------
    lib_name : str
        Name of RSAT shared library
    """
    if sys.platform.startswith("win32"):
        return lib_name + ".dll"
    if sys.platform.startswith("darwin"):
        return lib_name + ".dylib"
    return lib_name + ".so"


def find_librsat(lib_rsat, optional=False):
    """Find RSAT Chisel-based library

    Returns
    -------
    lib_found : str
        Library path

    Parameters
    ------------
    lib_rsat : str
        Name of RSAT shared library

    optional : bool
        Enable error check
    """
    curr_path = os.path.dirname(os.path.abspath(os.path.expanduser(__file__)))
    tvm_library_path = os.environ.get("TVM_LIBRARY_PATH", None)
    if tvm_library_path is None:
        tvm_library_path = os.path.join(
            curr_path,
            os.pardir,
            os.pardir,
            os.pardir,
            "build",
        )
    lib_search = [tvm_library_path, os.path.join(get_rsat_hw_path(), "build"), os.path.join(get_rsat_hw_path(), "../hdl/build")]
    lib_name = _get_lib_name(lib_rsat)
    lib_path = [os.path.join(x, lib_name) for x in lib_search]
    lib_found = [x for x in lib_path if os.path.exists(x)]
    if not lib_found and not optional:
        raise RuntimeError(
            "Cannot find the files.\n" + "List of candidates:\n" + str("\n".join(lib_path))
        )
    return lib_found
