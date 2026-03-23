from __future__ import absolute_import, print_function

import os
import tvm
from tvm import te

import numpy as np
from tvm import rpc
import numpy as np
import tvm
from tvm.ir.module import IRModule
from tvm.script import tir as T
from rsat import transform
from rsat.build_module import *
import rsat
from rsat import intrin
from rsat.environment import get_env
import rsat

# Load RSAT parameters from the rsat/IR/rsat_config.json file
env = rsat.get_env()

# We read the RSAT RPC host IP address and port number from the OS environment
host = os.environ.get("RSAT_RPC_HOST", "192.168.1.114")
port = int(os.environ.get("RSAT_RPC_PORT", "9091"))

# We read the RSAT RPC host IP address and port number from the OS environment
host = os.environ.get("RSAT_RPC_HOST", "192.168.1.114")
port = int(os.environ.get("RSAT_RPC_PORT", "9091"))

# We configure both the bitstream and the runtime system on the fpga boards
# to match the RSAT configuration specified by the rsat_config.json file.
if env.TARGET == "rsat":

    # Make sure that TVM was compiled with RPC=1
    assert tvm.runtime.enabled("rpc")
    remote = rpc.connect(host, port)

    # Reconfigure the JIT runtime
    # rsat.reconfig_runtime(remote)

    # Program the FPGA with a pre-compiled RSAT bitstream.
    # You can program the FPGA with your own custom bitstream
    # by passing the path to the bitstream file instead of None.
    rsat.program_fpga(remote, bitstream=None)

# In simulation mode, host the RPC server locally.
elif env.TARGET in ["tsim", "sim"]:
    remote = rpc.LocalSession()


m = 4
n = 4
k = 4
l = 4
dtype = "int32"

# A placeholder tensor in tiled data format
A = te.placeholder((m, k), name="A", dtype=dtype)
# B placeholder tensor in tiled data format
B = te.placeholder((k, l), name="B", dtype=dtype)
# C placeholder tensor in tiled data format
C = te.placeholder((l, n), name="C", dtype=dtype)

# A copy buffer
A_buf = te.compute((m, k), lambda *i: A(*i), "A_buf")
# B copy buffer
B_buf = te.compute((k, l), lambda *i: B(*i), "B_buf")
# C copy buffer
C_buf = te.compute((l, n), lambda *i: C(*i), "C_buf")


# Outer input feature reduction axis
li = te.reduce_axis((0, l), name="ko")
# Describe the in-VTA matrix multiplication
D_buf = te.compute(
    (m, n, k),
    lambda mi, ni, ki, li: te.sum(
        A_buf[mi, ki] * B_buf[ki, li] * C_buf[li, ni],
        axis=[mi, ni, ki],
    ),
    name="D_buf",
)

######################################################################
# Casting the Results
D = te.compute(
    (m,n,k), lambda *i: C_buf(*i).astype(dtype), name="D"
)

# Default Schedule
s = te.create_schedule(D.op)
print(tvm.lower(s, [A, B, C, D], simple_mode=True))

# ######################################################################
# # Although this schedule makes sense, it won't compile to VTA.
# # In order to obtain correct code generation, we need to apply scheduling
# # primitives and code annotation that will transform the schedule into
# # one that can be directly lowered onto VTA hardware intrinsics.
# # Those include:
# #
# #  - DMA copy operations which will take globally-scoped tensors and copy
# #    those into locally-scoped tensors.
# #  - Tensor operations that will perform the matrix multiplication.

# ######################################################################
# # Buffer Scopes
# # ~~~~~~~~~~~~~
# # First, we set the scope of the buffers to tell TVM that these buffers
# # will be living in the VTA's on-chip SRAM caches.
# # Below, we tell TVM that :code:`A_buf`, :code:`B_buf`, :code:`C_buf`
# # will respectively live in VTA's on-chip input, weight and accumulator
# # memory.

# ######################################################################
# # .. note::
# #
# #   **VTA's On-Chip SRAMs**
# #
# #   VTA has three different memory scopes, each corresponding to different
# #   on-chip SRAM buffers.
# #
# #    - :code:`env.inp_scope`: Input buffer, which is a read-only SRAM buffer
# #      that stores input matrices of shape :code:`(env.BATCH, env.BLOCK_IN)`
# #      of type :code:`env.inp_dtype`. The input buffer contains
# #      `2 ^ LOG_INP_BUFF_SIZE` matrix elements (as specified in the
# #      :code:`vta_config.json` file).
# #    - :code:`env.wgt_scope`: Weight buffer, which is a read-only SRAM buffer
# #      that stores weight matrices of shape :code:`(env.BLOCK_OUT, env.BLOCK_IN)`
# #      of type :code:`env.wgt_dtype`. The weight buffer contains
# #      `2 ^ LOG_WGT_BUFF_SIZE` matrix elements.
# #    - :code:`env.acc_scope`: Accumulator buffer, which is a read/write SRAM
# #      buffer that stores accumulator matrices of shape
# #      :code:`(env.BATCH, env.BLOCK_OUT)` of type :code:`env.acc_dtype`.
# #      The accumulator buffer is VTA's general purpose register file: it holds
# #      both intermediate results of convolutions and matrix multiplications
# #      as well as intermediate results of pooling, batch normalization, and
# #      activation layers. The accumulator buffer contains
# #      `2 ^ LOG_ACC_BUFF_SIZE` matrix elements.

# # Set the intermediate tensor's scope to VTA's on-chip buffers
# s[A_buf].set_scope(env.inp_scope)
# s[B_buf].set_scope(env.wgt_scope)
# s[C_buf].set_scope(env.acc_scope)

# ######################################################################
# # DMA Transfers
# # ~~~~~~~~~~~~~
# # We need to schedule DMA transfers to move data living in DRAM to
# # and from the VTA on-chip buffers.
# # This can be achieved using the :code:`compute_at` schedule primitive
# # which nests the copying of the buffers into the computation loop
# # that performs the matrix multiplication.
# #
# # We insert :code:`dma_copy` pragmas to indicate to the compiler
# # that the copy operations will be performed in bulk via DMA,
# # which is common in hardware accelerators.
# # Finally, we print the temporary schedule to observe the effects of
# # moving the copy operations into the matrix multiplication loop.

# # Move buffer copy into matrix multiply loop
# s[A_buf].compute_at(s[C_buf], ko)
# s[B_buf].compute_at(s[C_buf], ko)

# # Tag the buffer copies with the DMA pragma to insert a DMA transfer
# s[A_buf].pragma(s[A_buf].op.axis[0], env.dma_copy)
# s[B_buf].pragma(s[B_buf].op.axis[0], env.dma_copy)
# s[C].pragma(s[C].op.axis[0], env.dma_copy)

# # Let's take a look at the transformed schedule
# print(tvm.lower(s, [A, B, C], simple_mode=True))

# ######################################################################
# # Tensorization
# # ~~~~~~~~~~~~~
# # The last step of the schedule transformation consists in applying
# # *tensorization* to our schedule.
# # Tensorization is analogous to vectorization, but extends the concept
# # to a higher-dimensional unit of computation.
# # Consequently, tensorization imposes data layout constraints as discussed
# # earlier when declaring the data layout input placeholders.
# # We've already arranged our tensors in a tiled format, so the next thing
# # we need to perform is loop reordering to accommodate for tensorization.
# #
# # Here we choose to move the outermost reduction axis all the way out.
# # This dictates that we first iterate over input channels, then batch
# # dimensions, and finally output channels.
# # Lastly, we apply the tensorization scheduling primitive :code:`tensorize`
# # along the outer axis of the inner-most matrix matrix multiplication tensor
# # block.
# # We print the finalized schedule that is ready for code-generation
# # by the VTA runtime JIT compiler.

# s[C_buf].reorder(
#     ko, s[C_buf].op.axis[0], s[C_buf].op.axis[1], s[C_buf].op.axis[2], s[C_buf].op.axis[3], ki
# )
# s[C_buf].tensorize(s[C_buf].op.axis[2], env.gemm)

# # Let's take a look at the finalized schedule
# print(vta.lower(s, [A, B, C], simple_mode=True))

# ######################################################################
# # This concludes the scheduling portion of this tutorial.

# ######################################################################
# # TVM Compilation
# # ---------------
# # After we have finished specifying the schedule, we can compile it
# # into a TVM function.

# # Build GEMM VTA kernel
# my_gemm = vta.build(
#     s, [A, B, C], tvm.target.Target("ext_dev", host=env.target_host), name="my_gemm"
# )
# print(my_gemm.get_source())

# # Write the compiled module into an object file.
# temp = utils.tempdir()
# my_gemm.save(temp.relpath("gemm.o"))

# # Send the executable over RPC
# remote.upload(temp.relpath("gemm.o"))

# # Load the compiled module
# f = remote.load_module("gemm.o")

# ######################################################################
# # Running the Function
# # --------------------
# # The compiled TVM function uses a concise C API and can be invoked from
# # code language.
# #
# # TVM provides an array API in python to aid quick testing and prototyping.
# # The array API is based on `DLPack <https://github.com/dmlc/dlpack>`_ standard.
# #
# # - We first create a remote context (for remote execution on the Pynq).
# # - Then :code:`tvm.nd.array` formats the data accordingly.
# # - :code:`f()` runs the actual computation.
# # - :code:`numpy()` copies the result array back in a format that can be
# #   interpreted.
# #

# # Get the remote device context
# ctx = remote.ext_dev(0)

# # Initialize the A and B arrays randomly in the int range of (-128, 128]
# A_orig = np.random.randint(-128, 128, size=(o * env.BATCH, n * env.BLOCK_IN)).astype(A.dtype)
# B_orig = np.random.randint(-128, 128, size=(m * env.BLOCK_OUT, n * env.BLOCK_IN)).astype(B.dtype)

# # Apply packing to the A and B arrays from a 2D to a 4D packed layout
# A_packed = A_orig.reshape(o, env.BATCH, n, env.BLOCK_IN).transpose((0, 2, 1, 3))
# B_packed = B_orig.reshape(m, env.BLOCK_OUT, n, env.BLOCK_IN).transpose((0, 2, 1, 3))

# # Format the input/output arrays with tvm.nd.array to the DLPack standard
# A_nd = tvm.nd.array(A_packed, ctx)
# B_nd = tvm.nd.array(B_packed, ctx)
# C_nd = tvm.nd.array(np.zeros((o, m, env.BATCH, env.BLOCK_OUT)).astype(C.dtype), ctx)

# # Clear stats
# if env.TARGET in ["sim", "tsim"]:
#     simulator.clear_stats()

# # Invoke the module to perform the computation
# f(A_nd, B_nd, C_nd)

# ######################################################################
# # Verifying Correctness
# # ---------------------
# # Compute the reference result with numpy and assert that the output of the
# # matrix multiplication indeed is correct

# # Compute reference result with numpy
# C_ref = np.dot(A_orig.astype(env.acc_dtype), B_orig.T.astype(env.acc_dtype)).astype(C.dtype)
# C_ref = C_ref.reshape(o, env.BATCH, m, env.BLOCK_OUT).transpose((0, 2, 1, 3))
# np.testing.assert_equal(C_ref, C_nd.numpy())

# # Print stats
# if env.TARGET in ["sim", "tsim"]:
#     sim_stats = simulator.stats()
#     print("Execution statistics:")
#     for k, v in sim_stats.items():
#         print("\t{:<16}: {:>16}".format(k, v))

# print("Successful matrix multiply test!")

# ######################################################################
# # Summary
# # -------
# # This tutorial showcases the TVM workflow to implement a simple matrix
# # multiplication example on VTA.
# # The general workflow includes:
# #
# # - Programming the FPGA with the VTA bitstream over RPC.
# # - Describing matrix multiplication via a series of computations.
# # - Describing how we want to perform the computation using schedule primitives.
# # - Compiling the function to the VTA target.
# # - Running the compiled module and verifying it against a numpy implementation.
# #
