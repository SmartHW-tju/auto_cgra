package rsat.mem

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.ctrl.CoreKey

import rsat.mem.bundle.load.TensorLoadBundle
import rsat.mem.module.load._

/** TensorLoad.
 *
 * Load 1D and 2D tensors from main memory (DRAM) to input/weight
 * scratchpads (SRAM). Also, there is support for zero padding, while
 * doing the load. Zero-padding works on the y and x axis, and it is
 * managed by TensorPadCtrl. The TensorDataCtrl is in charge of
 * handling the way tensors are stored on the scratchpads.
 */
class TensorLoad(
  vectorSize: Int,
  tensorElemBits: Int,
  memDepth: Int,
  writeDelay: Int,
  readIdxDelay: Int,
  rmeDataDeleay: Int,
  isFPGA: Boolean = false,
  debug: Boolean = false
  )(implicit p: Parameters)extends Module {

  val mp = p(CoreKey).memParams
  val io = IO(new TensorLoadBundle(mp, vectorSize, log2Ceil(memDepth), tensorElemBits))

  val tensorLoad =
    Module(
        if (mp.dataBits >= vectorSize * tensorElemBits) {
        // cacheline is wider than tensor size,
        // macro memory bitwidth by cache size
        // bank by tansor size
        new TensorLoadWide(vectorSize, 
                           tensorElemBits,
                           memDepth,
                           writeDelay,
                           readIdxDelay,
                           rmeDataDeleay,
                           isFPGA,
                           debug)
      } else {
        // tensor is wider than cacheline, bank by
        // macro memory bitwidth by tansor size
        // bank by cacheline size
        new TensorLoadNarrow(vectorSize, 
                              tensorElemBits,
                              memDepth,
                              writeDelay,
                              readIdxDelay,
                              rmeDataDeleay,
                              isFPGA,
                              debug)
      })
    io <> tensorLoad.io

}

