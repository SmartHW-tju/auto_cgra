package rsat.top.bundle.tensor

import chisel3._
import chisel3.util._

/** TensorMaster.
 *
 * This interface issue read and write tensor-requests to scratchpads. For example,
 * The TensorGemm unit uses this interface for managing the inputs (inp), weights (wgt),
 * biases (acc), and outputs (out).
 *
 */
class TensorMaster(vectorSize:Int, memAddrBits:Int, tensorElemBits:Int) extends Bundle {
  val rd = new Bundle {
    val idx = ValidIO(UInt(memAddrBits.W))
    val data = Flipped(ValidIO(Vec(vectorSize, UInt(tensorElemBits.W))))
  }
  val wr = ValidIO(new Bundle {
    val idx = UInt(memAddrBits.W)
    val data = Vec(vectorSize, UInt(tensorElemBits.W))
  })
  def tieoffRead() {
      rd.idx.valid := false.B
      rd.idx.bits := 0.U
  }

  def tieoffWrite() {
      wr.valid := false.B
      wr.bits.idx := 0.U
      wr.bits.data.foreach { b =>
          b := 0.U
      }
  }
  override def cloneType =
    new TensorMaster(vectorSize, memAddrBits, tensorElemBits).asInstanceOf[this.type]
}

/** TensorClient.
 *
 * This interface receives read and write tensor-requests to scratchpads. For example,
 * The TensorLoad unit uses this interface for receiving read and write requests from
 * the TensorGemm unit.
 */
class TensorClient(vectorSize:Int, memAddrBits:Int, tensorElemBits:Int) extends Bundle {
  val rd = new Bundle {
    val idx = Flipped(ValidIO(UInt(memAddrBits.W)))
    val data = ValidIO(Vec(vectorSize, UInt(tensorElemBits.W)))
  }
  val wr = Flipped(ValidIO(new Bundle {
    val idx = UInt(memAddrBits.W)
    val data = Vec(vectorSize, UInt(tensorElemBits.W))
  }))

  def tieoffRead() {
    rd.data.valid := false.B
    rd.data.bits.foreach { b =>
        b := 0.U
      }
  }
  def tieoffWrite() {
      wr.valid := false.B
      wr.bits.idx := 0.U
      wr.bits.data.foreach { b =>
        b := 0.U
      }
  }
  override def cloneType =
    new TensorClient(vectorSize, memAddrBits, tensorElemBits).asInstanceOf[this.type]
}


class TensorWriteMaster(vectorSize:Int, memAddrBits:Int, tensorElemBits:Int) extends Bundle {
  val wr = ValidIO(new Bundle {
    val idx = UInt(memAddrBits.W)
    val data = Vec(vectorSize, UInt(tensorElemBits.W))
  })
  def tieoffWrite() {
      wr.valid := false.B
      wr.bits.idx := 0.U
      wr.bits.data.foreach { b =>
          b := 0.U
      }
  }
  override def cloneType =
    new TensorWriteMaster(vectorSize, memAddrBits, tensorElemBits).asInstanceOf[this.type]
}

class TensorWriteClient(vectorSize:Int, memAddrBits:Int, tensorElemBits:Int) extends Bundle {
  val wr = Flipped(ValidIO(new Bundle {
    val idx = UInt(memAddrBits.W)
    val data = Vec(vectorSize, UInt(tensorElemBits.W))
  }))
  def tieoffWrite() {
      wr.valid := false.B
      wr.bits.idx := 0.U
      wr.bits.data.foreach { b =>
        b := 0.U
      }
  }
  override def cloneType =
    new TensorWriteClient(vectorSize, memAddrBits, tensorElemBits).asInstanceOf[this.type]
}