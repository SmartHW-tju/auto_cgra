package rsat.ctrl.bundle.me
import chisel3._
import chisel3.util._
import rsat.util.config._
import rsat.axi._
import rsat.ctrl.config._
import rsat.ctrl.CoreKey

/** RMECmd.
 *
 * This interface is used for creating write and read requests to memory.
 */
class clientTag(implicit p:Parameters) extends Bundle{
  val clientBits = p(CoreKey).rmeParams.clientBits
  val RequestQueueDepth = p(CoreKey).rmeParams.RequestQueueDepth
  val RequestQueueMaskBits = p(CoreKey).rmeParams.RequestQueueMaskBits
  val client_id  = UInt(clientBits.W)
  val client_tag = UInt(p(CoreKey).rmeParams.clientTagBitWidth.W)
  val client_mask = UInt(RequestQueueMaskBits.W)
  override def cloneType =
  new clientTag().asInstanceOf[this.type]
}

class RMECmd(implicit p: Parameters) extends RMEBase {
  val addrBits = p(CoreKey).memParams.addrBits
  val lenBits = p(CoreKey).memParams.lenBits
  val tagBits  = p(CoreKey).rmeParams.clientTagBitWidth
  val addr = UInt(addrBits.W)
  val len = UInt(lenBits.W)
  val tag = UInt(tagBits.W)
}
class RMECmdData(implicit p: Parameters) extends RMEBase {
  val data = UInt(p(CoreKey).memParams.dataBits.W)
  val last = Bool()
}

class RMEData(implicit p: Parameters) extends RMEBase {
  val dataBits = p(CoreKey).memParams.dataBits
  val data = UInt(dataBits.W)
  val tag = UInt(p(CoreKey).rmeParams.clientTagBitWidth.W)
  val last = Bool()
  override def cloneType =
  new RMEData().asInstanceOf[this.type]
}

/** RMEReadMaster.
 *
 * This interface is used by modules inside the core to generate read requests
 * and receive responses from RME.
 */
class RMEReadMaster(implicit p: Parameters) extends Bundle {
  val dataBits = p(CoreKey).memParams.dataBits
  val cmd = Decoupled(new RMECmd)
  val data = Flipped(Decoupled(new RMEData))
  override def cloneType =
  new RMEReadMaster().asInstanceOf[this.type]
}

/** RMEReadClient.
 *
 * This interface is used by the RME to receive read requests and generate
 * responses to modules inside the core.
 */
class RMEReadClient(implicit p: Parameters) extends Bundle {
  val dataBits = p(CoreKey).memParams.dataBits
  val cmd = Flipped(Decoupled(new RMECmd))
  val data = Decoupled(new RMEData)
  override def cloneType =
  new RMEReadClient().asInstanceOf[this.type]
}

/** RMEWriteData.
 *
 * This interface is used by the RME to handle write requests from modules inside
 * the core.
 */
class RMEWriteData(implicit p: Parameters) extends Bundle {
  val dataBits = p(CoreKey).memParams.dataBits
  val strbBits = dataBits/8

  val data = UInt(dataBits.W)
  val strb = UInt(strbBits.W)

  override def cloneType =
  new RMEWriteData().asInstanceOf[this.type]
}

/** RMEWriteMaster.
 *
 * This interface is used by modules inside the core to generate write requests
 * to the RME.
 */
class RMEWriteMaster(implicit p: Parameters) extends Bundle {
  val dataBits = p(CoreKey).memParams.dataBits
  val cmd = Decoupled(new RMECmd)
  val data = Decoupled(new RMEWriteData)
  val ack = Input(Bool())
  override def cloneType =
  new RMEWriteMaster().asInstanceOf[this.type]
}

/** RMEWriteClient.
 *
 * This interface is used by the RME to handle write requests from modules inside
 * the core.
 */
class RMEWriteClient(implicit p: Parameters) extends Bundle {
  val dataBits = p(CoreKey).memParams.dataBits
  val cmd = Flipped(Decoupled(new RMECmd))
  val data = Flipped(Decoupled(new RMEWriteData))
  val ack = Output(Bool())
  override def cloneType =
  new RMEWriteClient().asInstanceOf[this.type]
}

/** RMEMaster.
 *
 * Pack nRd number of RMEReadMaster interfaces and nWr number of RMEWriteMaster
 * interfaces.
 */
class RMEMaster(nRd:Int, nWr:Int)(implicit p: Parameters) extends Bundle {
  val rd = Vec(nRd, new RMEReadMaster)
  val wr = Vec(nWr, new RMEWriteMaster)
}

/** RMEClient.
 *
 * Pack nRd number of RMEReadClient interfaces and nWr number of RMEWriteClient
 * interfaces.
 */
class RMEClient(nRd:Int, nWr:Int)(implicit p: Parameters) extends Bundle {
  val rd = Vec(nRd, new RMEReadClient)
  val wr = Vec(nWr, new RMEWriteClient)
}
