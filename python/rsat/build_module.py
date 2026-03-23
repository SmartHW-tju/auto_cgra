"""RSAT specific buildin for runtime."""
import tvm
from tvm.ir import register_intrin_lowering
from . import transform
from rsat.environment import get_env, Environment


def EarlyRewrite():
    """Try to do storage rewrite in early pass."""

    def _transform(mod, ctx):
        try:
            return tvm.tir.transform.StorageRewrite()(mod)
        except tvm.error.TVMError:
            return mod

    return tvm.transform.module_pass(_transform, opt_level=0, name="tir.rsat.EarlyRewrite")


def build_config(debug_flag=0, **kwargs):
    """Build a build config for RSAT.

    Parameters
    ----------
    debug_flag : int
        The dbeug flag to be passed.

    kwargs : dict
        Additional configurations.

    Returns
    -------
    build_config: tvm.transform.PassContext
        The build config that can be used in TVM.

    Example
    --------
    .. code-block:: python

      # build a rsat module.
      with rsat.build_config():
          rsat_module = tvm.build(s, ...)
    """
    env = get_env()

    @tvm.tir.transform.prim_func_pass(opt_level=0)
    def add_debug(f, *_):
        debug = tvm.tir.call_extern("int32", "RSATSetDebugMode", env.dev.command_handle, debug_flag)

        return f.with_body(tvm.tir.stmt_seq(debug, f.body))

    pass_list = [
        (0, transform.AddInitAttrStmt()),
        (0, tvm.tir.transform.ConvertBlocksToOpaque()),
        (0, transform.GetMatchBuffer()),
        (0, tvm.tir.transform.LowerMatchBuffer()),
        (0, tvm.tir.transform.LowerOpaqueBlock()),
        # (0, tvm.tir.transform.FlattenBuffer(2)),
        (0, tvm.tir.transform.FlattenBuffer()),
        (0, tvm.tir.transform.Simplify()),
        (0, transform.InjectDMAIntrin()),
        (0, transform.InjectDMAInitIntrin()),        
        (0, transform.ReplaceIntrin()),
        (1, transform.InjectSkipCopy()),
        (1, tvm.tir.transform.LiftAttrScope("coproc_configure_scope")),
        (1, transform.LiftAllocToScopeBegin()),
        (1, tvm.tir.transform.LiftAttrScope("coproc_scope")),
        (1, transform.InjectCoProcSync()),
        (1, EarlyRewrite()),
    ]
    if debug_flag:
        pass_list.append((1, add_debug))
    pass_list.append((3, tvm.tir.transform.LowerDeviceStorageAccessInfo()))
    pass_list.append((3, transform.CPUAccessRewrite()))
    config = {"tir.add_lower_pass": pass_list}
    if kwargs.get("config"):
        config.update(kwargs[config])
        del kwargs["config"]

    return tvm.transform.PassContext(config=config, **kwargs)


def lower(*args, **kwargs):
    """Thin wrapper of tvm.lower

    This wrapper automatically applies RSAT's build_config
    if there is no user specified build_config in context.

    See Also
    --------
    tvm.lower : The original TVM's lower function
    """
    pass_ctx = tvm.transform.PassContext.current()
    if not pass_ctx.config.get("add_lower_pass"):
        with build_config():
            return tvm.lower(*args, **kwargs)
    return tvm.lower(*args, **kwargs)


def build(*args, **kwargs):
    """Thin wrapper of tvm.build

    This wrapper automatically applies RSAT's build_config
    if there is no user specified build_config in context.

    See Also
    --------
    tvm.build : The original TVM's build function
    """
    transform.MatchBuffer.clear()
    pass_ctx = tvm.transform.PassContext.current()
    if not pass_ctx.config.get("tir.add_lower_pass"):
        with build_config():
            return tvm.build(*args, **kwargs)
    return tvm.build(*args, **kwargs)


# Register key ops
tvm.ir.register_op_attr("tir.rsat.coproc_sync", "TCallEffectKind", tvm.tir.CallEffectKind.Opaque)
tvm.ir.register_op_attr("tir.rsat.coproc_sync", "TScriptPrinterName", "rsat.coproc_sync")

tvm.ir.register_op_attr("tir.rsat.coproc_read_barrier", "TCallEffectKind", tvm.tir.CallEffectKind.Opaque)
tvm.ir.register_op_attr("tir.rsat.coproc_read_barrier", "TScriptPrinterName", "rsat.coproc_read_barrier")

tvm.ir.register_op_attr("tir.rsat.coproc_write_barrier", "TCallEffectKind", tvm.tir.CallEffectKind.Opaque)
tvm.ir.register_op_attr("tir.rsat.coproc_write_barrier", "TScriptPrinterName", "tir.rsat.coproc_write_barrier")

tvm.ir.register_op_attr("tir.rsat.coproc_dep_push", "TCallEffectKind", tvm.tir.CallEffectKind.Opaque)
tvm.ir.register_op_attr("tir.rsat.coproc_dep_push", "TScriptPrinterName", "rsat.coproc_dep_push")

tvm.ir.register_op_attr("tir.rsat.coproc_dep_pop", "TCallEffectKind", tvm.tir.CallEffectKind.Opaque)
tvm.ir.register_op_attr("tir.rsat.coproc_dep_pop", "TScriptPrinterName", "rsat.coproc_dep_pop")

tvm.ir.register_op_attr("tir.rsat.command_handle", "TGlobalSymbol", "RSATTLSCommandHandle")
tvm.ir.register_op_attr("tir.rsat.command_handle", "TScriptPrinterName", "rsat.command_handle")
tvm.ir.register_op_attr("tir.rsat.command_handle", "TCallEffectKind", tvm.tir.CallEffectKind.Opaque)

# The memory information for the compiler
@tvm.register_func("tvm.info.mem.%s" % Environment.inp1_scope)
def mem_info_inp1_buffer():
    spec = get_env()
    return tvm.ir.make_node(
        "MemoryInfo",
        unit_bits=spec.MEM_DATA_WIDTH,
        max_simd_bits=spec.MEM_DATA_WIDTH,
        max_num_bits=spec.INP1_BUFF_SIZE * spec.inp1_PORTS * spec.inp1_WIDTH,
        head_address=None,
    )


@tvm.register_func("tvm.info.mem.%s" % Environment.inp2_scope)
def mem_info_inp2_buffer():
    spec = get_env()
    return tvm.ir.make_node(
        "MemoryInfo",
        unit_bits=spec.MEM_DATA_WIDTH,
        max_simd_bits=spec.MEM_DATA_WIDTH,
        max_num_bits=spec.INP2_BUFF_SIZE * spec.inp2_PORTS * spec.inp2_WIDTH,
        head_address=None,
    )

@tvm.register_func("tvm.info.mem.%s" % Environment.inp3_scope)
def mem_info_inp3_buffer():
    spec = get_env()
    return tvm.ir.make_node(
        "MemoryInfo",
        unit_bits=spec.MEM_DATA_WIDTH,
        max_simd_bits=spec.MEM_DATA_WIDTH,
        max_num_bits=spec.INP3_BUFF_SIZE * spec.inp3_PORTS * spec.inp3_WIDTH,
        head_address=None,
    )
    
@tvm.register_func("tvm.info.mem.%s" % Environment.inp4_scope)
def mem_info_inp4_buffer():
    spec = get_env()
    return tvm.ir.make_node(
        "MemoryInfo",
        unit_bits=spec.MEM_DATA_WIDTH,
        max_simd_bits=spec.MEM_DATA_WIDTH,
        max_num_bits=spec.INP4_BUFF_SIZE * spec.inp4_PORTS * spec.inp4_WIDTH,
        head_address=None,
    )

@tvm.register_func("tvm.info.mem.%s" % Environment.out1_scope)
def mem_info_out1_buffer():
    spec = get_env()
    return tvm.ir.make_node(
        "MemoryInfo",
        unit_bits=spec.MEM_DATA_WIDTH,
        max_simd_bits=spec.MEM_DATA_WIDTH,
        max_num_bits=spec.OUT1_BUFF_SIZE * spec.inp1_PORTS * spec.out1_WIDTH,
        head_address=None,
    )
    

@tvm.register_func("tvm.info.mem.%s" % Environment.out2_scope)
def mem_info_out2_buffer():
    spec = get_env()
    return tvm.ir.make_node(
        "MemoryInfo",
        unit_bits=spec.MEM_DATA_WIDTH,
        max_simd_bits=spec.MEM_DATA_WIDTH,
        max_num_bits=spec.OUT2_BUFF_SIZE * spec.inp2_PORTS * spec.out2_WIDTH,
        head_address=None,
    )

# TVM Op related registration
@register_intrin_lowering("tir.rsat.coproc_sync", "default")
def coproc_sync(op):
    _ = op
    return tvm.tir.call_extern(
        "int32",
        "RSATSynchronize",
        get_env().dev.command_handle,
        tvm.runtime.const(1 << 31, dtype="uint32"),
    )


@register_intrin_lowering("tir.rsat.coproc_dep_push", "default")
def coproc_dep_push(op):
    return tvm.tir.call_extern(
        "int32", "RSATDepPush", get_env().dev.command_handle, op.args[0], op.args[1]
    )


@register_intrin_lowering("tir.rsat.coproc_dep_pop", "default")
def coproc_dep_pop(op):
    return tvm.tir.call_extern(
        "int32", "RSATDepPop", get_env().dev.command_handle, op.args[0], op.args[1]
    )
