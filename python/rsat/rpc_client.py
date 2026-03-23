"""RSAT RPC client function"""
import os
import logging

from tvm import rpc
from rsat import program_bitstream
from rsat.environment import get_env
from rsat.bitstream import  get_bitstream_path


def reconfig_runtime(remote):
    """Reconfigure remote runtime based on current hardware spec.

    Parameters
    ----------
    remote : RPCSession
        The TVM RPC session
    """
    env = get_env()
    freconfig = remote.get_function("tvm.contrib.rsat.reconfig_runtime")
    freconfig(env.pkg.cfg_json)


def program_fpga(remote, bitstream=None):
    """Upload and program bistream

    Parameters
    ----------
    remote : RPCSession
        The TVM RPC session

    bitstream : str, optional
        Path to a local bistream file. If unset, tries to download from cache server.
    """
    env = get_env()
    if not bitstream:
        # assert os.path.isfile(bitstream)
    # else:
        path = os.environ.get("RSAT_PATH")
        bitstream = path + "/hw/cgra.xclbin"
        # raise RuntimeError("{} not found".format(bitstream))
    logging.info("the path of xclbin is: %s", bitstream)
    assert os.path.isfile(bitstream)
    
    if isinstance(remote, rpc.LocalSession):
        program_bitstream.bitstream_program(env.TARGET, bitstream)
    else:
        fprogram = remote.get_function("tvm.contrib.rsat.init")
        remote.upload(bitstream)
        fprogram(os.path.basename(bitstream))
