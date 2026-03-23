"""Test Utilities"""
from __future__ import absolute_import as _abs

import os
from tvm import rpc, autotvm
from rsat.environment import get_env
from . import simulator
from rsat import transform
import tvm

def run(run_func):
    """Run test function on all available env.

    Parameters
    ----------
    run_func : function(env, remote)
    """
    env = get_env()

    if env.TARGET in ["sim", "tsim", "intelfocl"]:
        # Talk to local RPC if necessary to debug RPC server.
        # Compile rsat on your host with make at the root.
        # Make sure TARGET is set to "sim" in the config.json file.
        # Then launch the RPC server on the host machine
        # with ./apps/rsat_rpc/start_rpc_server.sh
        # Set your RSAT_LOCAL_SIM_RPC environment variable to
        # the port it's listening to, e.g. 9090
        local_rpc = int(os.environ.get("RSAT_LOCAL_SIM_RPC", "0"))
        if local_rpc:
            remote = rpc.connect("127.0.0.1", local_rpc)
            run_func(env, remote)
        else:
            # Make sure simulation library exists
            # If this fails, build rsat on host (make)
            # with TARGET="sim" in the json.config file.
            if env.TARGET == "sim":
                assert simulator.enabled()
            run_func(env, rpc.LocalSession())

    elif env.TARGET in ["pynq", "ultra96", "de10nano"]:
        # The environment variables below should be set if we are using
        # a tracker to obtain a remote for a test device
        tracker_host = os.environ.get("TVM_TRACKER_HOST", None)
        tracker_port = os.environ.get("TVM_TRACKER_PORT", None)
        # Otherwise, we can set the variables below to directly
        # obtain a remote from a test device
        pynq_host = os.environ.get("RSAT_RPC_HOST", None)
        pynq_port = os.environ.get("RSAT_RPC_PORT", None)
        # Run device from fleet node if env variables are defined
        if tracker_host and tracker_port:
            remote = autotvm.measure.request_remote(
                env.TARGET, tracker_host, int(tracker_port), timeout=10000
            )
            run_func(env, remote)
        else:
            # Next, run on PYNQ if env variables are defined
            if pynq_host and pynq_port:
                remote = rpc.connect(pynq_host, int(pynq_port))
                run_func(env, remote)
            else:
                raise RuntimeError(
                    "Please set the RSAT_RPC_HOST and RSAT_RPC_PORT environment variables"
                )

    else:
        raise RuntimeError("Unknown target %s" % env.TARGET)

def transformed(mod):
    seq = tvm.transform.Sequential(
        [
            transform.AddInitAttrStmt(),
            # tvm.tir.transform.LowerMatchBuffer(),
            tvm.tir.transform.ConvertBlocksToOpaque(),
            transform.GetMatchBuffer(),
            tvm.tir.transform.LowerMatchBuffer(),
            tvm.tir.transform.LowerOpaqueBlock(),
            tvm.tir.transform.FlattenBuffer(),
            tvm.tir.transform.Simplify(),

        ]
    )
    mod = seq(mod)
    return mod