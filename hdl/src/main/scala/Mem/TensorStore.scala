package rsat.mem

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.ctrl.CoreKey

import rsat.mem.bundle.store.TensorStoreBundle
import rsat.mem.module.store._
import rsat.comp.CompKey

/** TensorStore.
 *
 * Store 1D and 2D tensors from out-scratchpad (SRAM) to main memory (DRAM).
 */
class TensorStore(vectorSize: Int,
                  tensorElemBits: Int,
                  memDepth: Int,
                  writeDelay: Int,
                  readIdxDelay: Int,
                  rmeDataDeleay: Int,
                  isFPGA: Boolean = false,
                  debug: Boolean = false
                  )(implicit p: Parameters)
    extends Module {

  val mp = p(CoreKey).memParams

  val granularity = p(CompKey).granularity
  val decomposer = (vectorSize*tensorElemBits) / granularity
  val io = IO(new TensorStoreBundle(mp, vectorSize, log2Ceil(memDepth) + decomposer, tensorElemBits))

  // val io = IO(new TensorStoreBundle(mp, vectorSize, log2Ceil(memDepth), tensorElemBits))

  val tensorStore =
    Module( if (mp.dataBits >= vectorSize * tensorElemBits) {
      // cacheline is wider than tensor size,
      // macro memory bitwidth by cache size
      // bank by tansor size
      new TensorStoreWide(vectorSize, 
                          tensorElemBits,
                          memDepth,
                          writeDelay,
                          readIdxDelay,
                          rmeDataDeleay,
                          isFPGA,
                          debug)
    } else {
      println(s"mp.dataBits = ${mp.dataBits}, vectorSize = ${vectorSize}, tensorElemBits = ${tensorElemBits}")
      require(mp.dataBits >= vectorSize * tensorElemBits, "[ERROR] The initialization module and tensor reading module are not added in the TensorStoreNarrow.")
      // tensor is wider than cacheline, bank by
      // macro memory bitwidth by tansor size
      // bank by cacheline size
      new TensorStoreNarrow(vectorSize,
                            tensorElemBits,
                            memDepth,
                            writeDelay,
                            readIdxDelay,
                            rmeDataDeleay,
                            isFPGA,
                            debug)
    })

    io <> tensorStore.io
}
