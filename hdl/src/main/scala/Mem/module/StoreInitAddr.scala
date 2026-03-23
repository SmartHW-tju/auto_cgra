package rsat.mem.module.store

import scala.math.pow

import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.ctrl.CoreKey
import rsat.verif.VerifKey
import rsat.verif.{TraceMgr => trace_mgr}
import rsat.ctrl.decode.MemDecode
import rsat.mem.bundle.store.TensorStoreBundle
import rsat.mem.module.SinglePortSyncReadRAM
import rsat.ctrl.ISAConstants._
import rsat.ctrl.{GenRMECmdWide, ZeroPadding}

class StoreInitAddrWide(clSizeRatio: Int, decomposer:Int, debug: Boolean = false) extends Module {

    val io = IO(new Bundle {
        val start = Input(Bool())
        val done = Output(Bool())
        val mask = Output(Vec(clSizeRatio, Bool()))
        val wrIdx = Output(UInt(M_SRAM_OFFSET_BITS.W))
        val ysize = Input(UInt(M_SIZE_BITS.W))
        val xsize = Input(UInt(M_SIZE_BITS.W))
        val sramOffset = Input(UInt(M_SRAM_OFFSET_BITS.W))
    })

    val writeIndex = RegInit(0.U(M_SRAM_OFFSET_BITS.W))
    val xIndex = RegInit(0.U(M_SIZE_BITS.W))
    val yIndex = RegInit(0.U(M_SIZE_BITS.W))
    val yDone = RegInit(false.B)

    val ClAddrAlignNotMask = ((BigInt(1) << log2Ceil(clSizeRatio)) - 1).U.asTypeOf(writeIndex)

    val xStart = RegInit(false.B)

    val stride = WireInit(false.B)
    when(io.start){
        xStart := true.B
        when(xIndex === io.xsize - 1.U){
            xIndex := 0.U
            stride := true.B
        }.otherwise{
            xIndex := xIndex + 1.U
        }

        when(stride){
            yIndex := yIndex + 1.U
        }
        writeIndex := writeIndex + 1.U
    }.otherwise{
        stride := false.B
        writeIndex := 0.U
        xIndex := 0.U
        yIndex := false.B
        xStart := false.B
    }

    when(yIndex === io.ysize & xStart){
        yDone := true.B
    }

    io.done := yDone
    val writeAddress = writeIndex + io.sramOffset
    io.wrIdx := (writeAddress & ClAddrAlignNotMask) << decomposer.U

    val shiftAmount = log2Ceil(clSizeRatio)
    for(i <- 0 until clSizeRatio) {
        io.mask(i) := io.start && ((writeAddress >> shiftAmount)(M_SRAM_OFFSET_BITS - shiftAmount -1, 0) === i.U((M_SRAM_OFFSET_BITS - shiftAmount).W))
    }
}

class StoreInitAddrNarrow(tsSizeRatio: Int, debug: Boolean = false) extends Module {

    val io = IO(new Bundle {
        val start = Input(Bool())
        val done = Output(Bool())
        val wrValide = Output(Bool())
        val wrIdx = Output(UInt(M_SRAM_OFFSET_BITS.W))
        val ysize = Input(UInt(M_SIZE_BITS.W))
        val xsize = Input(UInt(M_SIZE_BITS.W))
        val sramOffset = Input(UInt(M_SRAM_OFFSET_BITS.W))
    })

    val writeIndex = RegInit(0.U(M_SRAM_OFFSET_BITS.W))
    val xIndex = RegInit(0.U(M_SIZE_BITS.W))
    val yIndex = RegInit(0.U(M_SIZE_BITS.W))
    val yDone = RegInit(false.B)


    val xStart = RegInit(false.B)

    val stride = WireInit(false.B)
    when(io.start){
        xStart := true.B
        when(xIndex === io.xsize - 1.U){
            xIndex := 0.U
            stride := true.B
        }.otherwise{
            xIndex := xIndex + 1.U
        }

        when(stride){
            yIndex := yIndex + 1.U
        }
        writeIndex := writeIndex + 1.U
    }.otherwise{
        stride := false.B
        writeIndex := 0.U
        xIndex := 0.U
        yIndex := false.B
        xStart := false.B
    }

    when(yIndex === io.ysize & xStart){
        yDone := true.B
    }

    io.done := yDone
    val writeAddress = writeIndex + io.sramOffset
    io.wrIdx := writeAddress
    io.wrValide := io.start

}