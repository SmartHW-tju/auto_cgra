# under the License.
"""RSAT Package configuration module

This module is dependency free and can be used to configure package.
"""
from __future__ import absolute_import as _abs

import json
import glob
import os

def get_rsat_hw_path():
    """Get the RSAT HW path."""
    curr_path = os.path.dirname(os.path.abspath(os.path.expanduser(__file__)))
    rsat_hw_default = os.path.abspath(os.path.join(curr_path, "../.."))
    RSAT_HW_PATH = os.getenv('RSAT_HW_PATH', rsat_hw_default)
    return RSAT_HW_PATH

def get_tvm_path():
    """Get the TVM path."""
    curr_path = os.path.dirname(os.path.abspath(os.path.expanduser(__file__)))
    tvm_default = os.path.abspath(os.path.join(curr_path, "../../.."))
    TVM_PATH = os.getenv('TVM_PATH', tvm_default)
    return TVM_PATH

class PkgConfig(object):
    """Simple package config tool for RSAT.

    This is used to provide runtime specific configurations.

    Parameters
    ----------
    cfg : dict
        The config dictionary
    """
    cfg_keys = [
        "TARGET",
        "RSAT_HDL_CONFIGURAL",
        "COMP_CONFIG_WIDTH",
        "AFF_CONFIG_WIDTH",
        "COM_DATA_WIDTH",
        "MEM_DATA_WIDTH",
        "INP1_PORT",
        "INP2_PORT",
        "INP3_PORT",
        "INP4_PORT",
        "CONFIG_BUFF_SIZE",
        "DATA_BUFF_SIZE",
        "GRANULARITY",
        "DECOMPOSER"
    ]

    def __init__(self, cfg, sim, vip=False):

        # Derived parameters
        cfg["COMP_CONFIG_WIDTH"] = cfg["comp_config_data_width"]
        cfg["RSAT_HDL_CONFIGURAL"] = cfg["configure"]
        cfg["AFF_CONFIG_WIDTH"] = cfg["aff_config_data_width"]
        cfg["COM_DATA_WIDTH"] = cfg["comp_data_width"]
        cfg["MEM_DATA_WIDTH"] = cfg["mem_data_width"]
        cfg["INP1_PORT"] = cfg["In1Port"] if cfg["hasIn1"] else 0 
        cfg["INP2_PORT"] = cfg["In2Port"] if cfg["hasIn2"] else 0 
        cfg["INP3_PORT"] = cfg["In3Port"] if cfg["hasIn3"] else 0 
        cfg["INP4_PORT"] = cfg["In4Port"] if cfg["hasIn4"] else 0 
        cfg["CONFIG_BUFF_SIZE"] = cfg["cfg_buff_size"]
        cfg["DATA_BUFF_SIZE"] = cfg["data_buff_size"]
        cfg["TARGET"] = "rsat"
        cfg["RSAT_NAME"] = cfg["name"] + str(len(cfg["nodes"]))
        if sim:
            if vip:
                cfg["TARGET"] = "sim"
            else:
                cfg["TARGET"] = "tsim"
        # cfg["TARGET"] = "rsat" if (cfg["target"] == "Xilinx" and (not sim)) else "tsim"
        cfg["GRANULARITY"] = cfg["granularity"]
        cfg["DECOMPOSER"] = cfg["comp_data_width"] // cfg["granularity"]
        cfg["cfg_dict"] = cfg
        # Update cfg now that we've extended it
        self.__dict__.update(cfg)

        # RSAT_HW path and TVM_PATH
        rsat_hw_path = get_rsat_hw_path()
        tvm_path = get_tvm_path()

        # Include path
        self.include_path = [
            "-I%s/include" % tvm_path,
            "-I%s/include" % rsat_hw_path,
            "-I%s/3rdparty/dlpack/include" % tvm_path,
            "-I%s/3rdparty/dmlc-core/include" % tvm_path,
            "-I/usr/include/xrt"
        ]

        # List of source files that can be used to build standalone library.
        self.lib_source = []
        # add xrt drivers for any board that uses xrt native api
        self.lib_source += glob.glob("%s/src/xrt/*.cc" % rsat_hw_path)

        self.ldflags = [
                "-L/usr/lib",
                "-lxrt_coreutil"]

        os.environ["RSAT_HDL_CONFIGURAL"] = cfg["RSAT_HDL_CONFIGURAL"]
        # Derive bitstream config string.
        self.bitstream = "cgra"


    @property
    def cflags(self):
        return self.include_path

    @property
    def cfg_json(self):
        return json.dumps(self.cfg_dict)

    def same_config(self, cfg):
        """Compare if cfg is same as current config.

        Parameters
        ----------
        cfg : the configuration
            The configuration

        Returns
        -------
        equal : bool
            Whether the configuration is the same.
        """
        for k, v in self.cfg_dict.items():
            if k not in cfg:
                return False
            if cfg[k] != v:
                return False
        return True
