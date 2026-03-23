"""Configurable RSAT Hareware Environment scope."""
# pylint: disable=invalid-name, exec-used
from __future__ import absolute_import as _abs

import os
import json
import copy
import tvm
from tvm import te
# from . import intrin
from rsat.pkg_config import PkgConfig
from rsat.mapping.arch import *
import platform

import math
import shutil

def get_rsat_hw_path():
    """Get the RSAT HW path."""
    curr_path = os.path.dirname(os.path.abspath(os.path.expanduser(__file__)))
    rsat_hw_default = os.path.abspath(os.path.join(curr_path, "../../IR"))
    RSAT_HW_PATH = os.getenv("RSAT_HW_PATH", rsat_hw_default)
    return os.path.abspath(RSAT_HW_PATH)


class DevContext(object):
    """Internal development context

    This contains all the non-user facing compiler
    internal context that is hold by the Environment.

    Parameters
    ----------
    env : Environment
        The environment hosting the DevContext

    Note
    ----
    This class is introduced so we have a clear separation
    of developer related, and user facing attributes.
    """

    # Memory id for DMA
    MEM_ID_INP1 = 0
    MEM_ID_INP2 = 1
    MEM_ID_OUT1 = 2
    MEM_ID_OUT2 = 3
    MEM_ID_AFF = 4
    MEM_ID_CFG = 5
    MEM_ID_INIT_OUT1 = 6
    MEM_ID_INIT_OUT2 = 7 
    MEM_ID_INP3 = 8
    MEM_ID_INP4 = 9
    # Task queue id (pipeline stage)
    # enum PipelineStage : int { kNoneStage = 0, kLoadStage = 1, kComputeStage = 2, kStoreStage = 3, KConfigureStage = 4};

    QID_LOAD_INP1 = 1
    QID_LOAD_INP2 = 1
    QID_LOAD_INP3 = 1
    QID_LOAD_INP4 = 1
    QID_LOAD_CONFIG = 4
    QID_LOAD_OUT1 = 2
    QID_LOAD_OUT2 = 2
    QID_LOAD_INIT_OUT1 = 3
    QID_LOAD_INIT_OUT2 = 3
    QID_STORE_OUT1 = 3
    QID_STORE_OUT2 = 3
    QID_COMPUTE = 2

    def __init__(self, env):
        self.rsat_axis = te.thread_axis("rsat")
        self.rsat_push_configure = tvm.tir.StringImm("RSATPushConfigure")

        ctx = tvm.tir.call_intrin("handle", "tir.rsat.command_handle")
        self.command_handle = tvm.tir.Call("handle", "tir.tvm_thread_context", [ctx])
        self.DEBUG_NO_SYNC = False
        env._dev_ctx = self

    def get_task_qid(self, qid):
        """Get transformed queue index."""
        return 1 if self.DEBUG_NO_SYNC else qid


class Environment(object):
    """Hardware configuration object.

    This object contains all the information
    needed for compiling to a specific RSAT backend.

    Parameters
    ----------
    cfg : dict of str to value.
        The configuration parameters.

    Example
    --------
    .. code-block:: python

      # the following code reconfigures the environment
      # temporarily to attributes specified in new_cfg.json
      new_cfg = json.load(json.load(open("new_cfg.json")))
      with rsat.Environment(new_cfg):
          # env works on the new environment
          env = rsat.get_env()
    """

    current = None
    # constants
    MAX_XFER = 1 << 22
    # debug flags
    DEBUG_DUMP_INSN = 1 << 1
    DEBUG_DUMP_UOP = 1 << 2
    DEBUG_SKIP_READ_BARRIER = 1 << 3
    DEBUG_SKIP_WRITE_BARRIER = 1 << 4
    # memory scopes
    inp1_scope = "shared.inp1"
    inp2_scope = "shared.inp2"
    inp3_scope = "shared.inp3"
    inp4_scope = "shared.inp4"
    out1_scope = "shared.out1"
    out2_scope = "shared.out2"

    local_inp1_scope = "local.inp1"
    local_inp2_scope = "local.inp2"
    local_inp3_scope = "local.inp3"
    local_inp4_scope = "local.inp4"
    local_out1_scope = "local.out1"
    local_out2_scope = "local.out2"

    Simulation = True
    isVIP = False
    
    TimePE = True
    
    RePnR = False 
    
    curr_arch = platform.machine()
    if curr_arch in ["arm32", "aarch64"]:
        Simulation = False

    # initialization function
    def __init__(self, config_path):
        # self.arch = config_path
        cfg = json.load(open(config_path))
        self.config_path = config_path

        dst_config_path = os.path.join(get_rsat_hw_path(), "../IR/rsat_config.json")
        if dst_config_path != config_path:
            shutil.copy(config_path, dst_config_path)

        self.arch = Arch(config_path)
        # Produce the derived parameters and update dict
        self.pkg = PkgConfig(cfg, Environment.Simulation, Environment.isVIP)
        self.__dict__.update(self.pkg.cfg_dict)
        # data type width
        self.inp1_WIDTH = self.COM_DATA_WIDTH
        self.inp2_WIDTH = self.COM_DATA_WIDTH
        self.inp3_WIDTH = self.COM_DATA_WIDTH
        self.inp4_WIDTH = self.COM_DATA_WIDTH
        self.out1_WIDTH = self.COM_DATA_WIDTH
        self.out2_WIDTH = self.COM_DATA_WIDTH
        self.inp1_PORTS = self.INP1_PORT
        self.inp2_PORTS = self.INP2_PORT
        self.inp3_PORTS = self.INP3_PORT
        self.inp4_PORTS = self.INP4_PORT
        self.Granularity = self.GRANULARITY
        self.Decomposer = self.DECOMPOSER
        
        
        # buffer size
        # self.UOP_BUFF_SIZE = 1 << self.LOG_UOP_BUFF_SIZE
        self.INP1_BUFF_SIZE = self.DATA_BUFF_SIZE
        self.INP2_BUFF_SIZE = self.DATA_BUFF_SIZE
        self.INP3_BUFF_SIZE = self.DATA_BUFF_SIZE
        self.INP4_BUFF_SIZE = self.DATA_BUFF_SIZE
        self.OUT1_BUFF_SIZE = self.DATA_BUFF_SIZE
        self.OUT2_BUFF_SIZE = self.DATA_BUFF_SIZE
        
        # # bytes per buffer
        self.INP1_ELEM_BYTES = self.COM_DATA_WIDTH // 8
        self.INP2_ELEM_BYTES = self.COM_DATA_WIDTH // 8
        self.INP3_ELEM_BYTES = self.COM_DATA_WIDTH // 8
        self.INP4_ELEM_BYTES = self.COM_DATA_WIDTH // 8
        self.OUT1_ELEM_BYTES = self.COM_DATA_WIDTH // 8
        self.OUT2_ELEM_BYTES = self.COM_DATA_WIDTH // 8

        self.INP1_BUFF_ADDR_WIDTH = math.ceil(math.log2(self.INP1_BUFF_SIZE))
        self.INP2_BUFF_ADDR_WIDTH = math.ceil(math.log2(self.INP2_BUFF_SIZE))
        self.INP3_BUFF_ADDR_WIDTH = math.ceil(math.log2(self.INP3_BUFF_SIZE))
        self.INP4_BUFF_ADDR_WIDTH = math.ceil(math.log2(self.INP4_BUFF_SIZE))
        self.OUT1_BUFF_ADDR_WIDTH = math.ceil(math.log2(self.OUT1_BUFF_SIZE))
        self.OUT2_BUFF_ADDR_WIDTH = math.ceil(math.log2(self.OUT2_BUFF_SIZE))
        
        # bistream name
        self.BITSTREAM = self.pkg.bitstream
        # model string
        self.MODEL = self.TARGET + "_" + self.BITSTREAM
        # lazy cached members
        self.mock_mode = False
        self._mock_env = None
        self._dev_ctx = None
        self._last_env = None

        # Maximum attempts after layout and placement failures
        self.PNRMAXITER = 5
    
    def __enter__(self):
        self._last_env = Environment.current
        Environment.current = self
        return self

    def __exit__(self, ptype, value, trace):
        Environment.current = self._last_env

    @property
    def cfg_dict(self):
        return self.pkg.cfg_dict

    @property
    def dev(self):
        """Developer context"""
        if self._dev_ctx is None:
            self._dev_ctx = DevContext(self)
        return self._dev_ctx

    @property
    def mock(self):
        """A mock version of the Environment

        The ALU, dma_copy and intrinsics will be
        mocked to be nop.
        """
        if self.mock_mode:
            return self
        if self._mock_env is None:
            self._mock_env = copy.copy(self)
            self._mock_env._dev_ctx = None
            self._mock_env.mock_mode = True
        return self._mock_env

    @property
    def dma_copy(self):
        """DMA copy pragma"""
        return "dma_copy" if not self.mock_mode else "skip_dma_copy"

    @property
    def target(self):
        return tvm.target.rsat(model=self.MODEL)

    @property
    def target_host(self):
        """The target host"""
        # if self.TARGET in ["pynq", "de10nano"]:
        #     return "llvm -mtriple=armv7-none-linux-gnueabihf"
        if self.TARGET == "rsat":
            return "llvm -device=arm_cpu -model=UltraScale+ -mtriple=aarch64-linux-gnu -mattr=+neon"
        if self.TARGET in ["sim", "tsim"]:
            return "llvm"
        raise ValueError("Unknown target %s" % self.TARGET)

    @property
    def target_rsat_cpu(self):
        return tvm.target.arm_cpu(model=self.TARGET)

    # def reset_env(self, path):
        

def get_env():
    """Get the current RSAT Environment.

    Returns
    -------
    env : Environment
        The current environment.
    """
    return Environment.current

def reset_env(path):
    """Reset the current RSAT Environment with a new configuration.

    Parameters
    ----------
    path : str
        The path to the new configuration file.

    Returns
    -------
    env : Environment
        The updated environment.
    """
    env = Environment(path) 
    Environment.current = env
    return env

def _init_env():
    """Initialize the default global env"""
    config_path = os.path.join(get_rsat_hw_path(), "../IR/rsat_config.json")
    if not os.path.exists(config_path):
        raise RuntimeError("Cannot find config in %s" % str(config_path))
    # cfg = json.load(open(config_path))
    return Environment(config_path)

Environment.current = _init_env()
