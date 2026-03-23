package rsat.ctrl

import rsat.top.dsl.IRPrintable
import rsat.util.config._
import rsat.ctrl.bundle.ctrl._
import rsat.axi.AXIMaster
import rsat.ctrl.bundle.me._
import chisel3.util._
import chisel3._
import scala.collection.mutable


/** Memory Engine (RME).
 *
 * This unit multiplexes the memory controller interface for the Core. Currently,
 * it supports single-writer and multiple-reader mode and it is also based on AXI.
 */
class MemEngine(
  prop:mutable.Map[String,Any], 
  debug: Boolean = false
  )(implicit val p: Parameters) extends Module with IRPrintable{

  apply(prop)

  val hasIn1 = if(getPropByKey("hasIn1") != None){ getPropByKey("hasIn1").asInstanceOf[Boolean] }else{ false }
  val hasIn2 = if(getPropByKey("hasIn2") != None){ getPropByKey("hasIn2").asInstanceOf[Boolean] }else{ false }
  val hasIn3 = if(getPropByKey("hasIn3") != None){ getPropByKey("hasIn3").asInstanceOf[Boolean] }else{ false }
  val hasIn4 = if(getPropByKey("hasIn4") != None){ getPropByKey("hasIn4").asInstanceOf[Boolean] }else{ false }

  val nInput: Int = Seq(hasIn1, hasIn2, hasIn3, hasIn4).count(_ == true)
  require(nInput > 0, "Accelerate must have at least one Input module")

  val hasOut1 = if(getPropByKey("hasOut1") != None){ getPropByKey("hasOut1").asInstanceOf[Boolean] }else{ false }
  val hasOut2 = if(getPropByKey("hasOut2") != None){ getPropByKey("hasOut2").asInstanceOf[Boolean] }else{ false }

  val nOutput: Int = Seq(hasOut1, hasOut2).count(_ == true)
  require(nOutput > 0, "Accelerate must have at least one Output module")


  val nRd = 1 /* fetch */ + /* aff cfg load */ 2 + nInput
  val nWr = nOutput

  val io = IO(new Bundle {
    val mem = new AXIMaster(p(CoreKey).memParams)
    val rme = new RMEClient(nRd, nWr)
  })
  val clientCmdQueueDepth = p(CoreKey).rmeParams.clientCmdQueueDepth
  val clientDataQueueDepth = p(CoreKey).rmeParams.clientDataQueueDepth
  val RequestQueueDepth = p(CoreKey).rmeParams.RequestQueueDepth
  val RequestQueueAddrWidth = log2Ceil(RequestQueueDepth.toInt)
  val dataBits = p(CoreKey).memParams.dataBits
  val nReadClients = nRd //p(CoreKey).rmeParams.nReadClients
  val addrBits = p(CoreKey).memParams.addrBits
  val lenBits = p(CoreKey).memParams.lenBits
  val idBits = p(CoreKey).memParams.idBits
  val rmeTag_array =  SyncReadMem(RequestQueueDepth,(new(clientTag))) // Reg(Vec(RequestQueueDepth, (new(clientTag))))//
  val rmeTag_array_wr_data = Wire(new(clientTag))
  val rmeTag_array_wr_addr = Wire(UInt(RequestQueueAddrWidth.W))
  val rmeTag_array_rd_addr = Wire(UInt(RequestQueueAddrWidth.W))
  val rmeTag_array_wr_en  = Wire(Bool())
  val localTag_out  = Wire(new(clientTag))
  val availableEntriesEn = Wire(Bool())
  val availableEntriesNext = Wire(UInt(RequestQueueDepth.W))
  val availableEntries     = RegInit(availableEntriesNext.cloneType, VecInit(Seq.fill(RequestQueueDepth)(true.B)).asUInt)
  val freeTagLocation  = Wire(UInt(RequestQueueDepth.W))
  val (resetEntry,newEntry,firstPostn) = firstOneOH(availableEntries.asUInt)
  val updateEntry = WireInit(0.U(RequestQueueDepth.W))
  when(io.mem.r.bits.last & io.mem.r.valid){
    availableEntriesNext := updateEntry | availableEntries
  }.elsewhen(availableEntriesEn && availableEntries =/= 0.U && !(io.mem.r.bits.last & io.mem.r.valid)){
    availableEntriesNext:= newEntry
  }.otherwise{
    availableEntriesNext:= availableEntries
  }
  // when(reset.toBool){
  //   availableEntries := VecInit(Seq.fill(RequestQueueDepth)(true.B)).asUInt
  //   updateEntry := 0.U
  // }.otherwise{
    availableEntries := availableEntriesNext
    updateEntry := VecInit(IndexedSeq.tabulate(RequestQueueDepth){ i => i.U === 0.U }).asUInt // VecInit(IndexedSeq.tabulate(RequestQueueDepth){ i => i.U === (io.mem.r.bits.id).asUInt }).asUInt
  // }
  // Cmd Queues for eaach RME client
  val RMEcmd_Qs = IndexedSeq.fill(nRd){ Module(new Queue(new RMECmd, clientCmdQueueDepth))}

  //---------------------------------------
  //--- Find available buffer entries -----
  //---------------------------------------
  def firstOneOH (in: UInt) = {
    val oneHotIdx = for(bitIdx <- 0 until in.getWidth) yield {
      if (bitIdx == 0){
        in(0)
      }
      else{
        in(bitIdx) && ~in(bitIdx-1,0).orR
      }
    }
    val oHot = VecInit(oneHotIdx).asUInt
    val newVec = in&(~oHot) // turn bit to 0
    val bitPostn = PriorityEncoder(oneHotIdx)
    (oHot, newVec,bitPostn)
  }
  val default_tag = Wire(new(clientTag))
  default_tag.client_tag  := 0.U
  default_tag.client_id  := 0.U
  default_tag.client_mask := 0.U

  val cmd_valids = for { q <- RMEcmd_Qs } yield q.io.deq.valid

  val rme_select = PriorityEncoder(cmd_valids :+ true.B)
  val any_cmd_valid = cmd_valids.foldLeft(false.B){ case (x,y) => x || y}
  availableEntriesEn := io.mem.ar.ready & any_cmd_valid

  for { i <- 0 until nRd} {
    RMEcmd_Qs(i).io.enq.valid := io.rme.rd(i).cmd.valid  & RMEcmd_Qs(i).io.enq.ready
    RMEcmd_Qs(i).io.enq.bits  := io.rme.rd(i).cmd.bits
    RMEcmd_Qs(i).io.deq.ready := io.mem.ar.ready &
    (rme_select === i.U) & (availableEntries.asUInt =/= 0.U) &
    !(io.mem.r.bits.last & io.mem.r.valid)
    io.rme.rd(i).cmd.ready := RMEcmd_Qs(i).io.enq.ready
  }

  rmeTag_array_wr_addr := firstPostn.asUInt


  val cmd_readys = for { q <- RMEcmd_Qs} yield q.io.deq.ready
  val any_cmd_ready = cmd_readys.foldLeft(false.B){ case (x,y) => x || y}

  rmeTag_array_wr_en := any_cmd_ready

  when(rmeTag_array_wr_en){
    rmeTag_array(rmeTag_array_wr_addr) := rmeTag_array_wr_data
    // val rdwrPort = rmeTag_array(rmeTag_array_wr_addr)
    // rdwrPort  := rmeTag_array_wr_data
  }

  io.mem.ar.bits.addr := 0.U
  io.mem.ar.bits.len  := 0.U
  io.mem.ar.valid     := 0.U
  io.mem.ar.bits.id   := 0.U
  rmeTag_array_wr_data := default_tag

  // Last assign wins so do this in reverse order
  for { i <- (nRd-1) to 0 by -1} {
    when(RMEcmd_Qs(i).io.deq.ready){
      io.mem.ar.bits.addr := RMEcmd_Qs(i).io.deq.bits.addr
      io.mem.ar.bits.len  := RMEcmd_Qs(i).io.deq.bits.len
      io.mem.ar.valid     := RMEcmd_Qs(i).io.deq.valid
      io.mem.ar.bits.id   := rmeTag_array_wr_addr
      rmeTag_array_wr_data.client_id  := i.U
      rmeTag_array_wr_data.client_tag := RMEcmd_Qs(i).io.deq.bits.tag
      rmeTag_array_wr_data.client_mask := resetEntry
    }
  }

  // We need one clock cycle to look up the local tag from the
  // centralized tag buffer rmeTag_array
  // Adding a flop stage for mem.r.data, mem.r.last, mem.r.valid
  // till local tag lookup is performed.
  io.mem.r.ready  := true.B
  rmeTag_array_rd_addr :=  0.U //io.mem.r.bits.id
  localTag_out         :=  rmeTag_array(rmeTag_array_rd_addr)
  freeTagLocation      :=  localTag_out.client_mask

  for (i <- 0 until nReadClients) {
    io.rme.rd(i).data.valid := ((RegNext(io.mem.r.valid, init = false.B)) && ((localTag_out.client_id) === i.U)
    && io.rme.rd(i).data.ready)
    //RME doesnt stop on not ready
    assert(io.rme.rd(i).data.ready || ~io.rme.rd(i).data.valid)
    io.rme.rd(i).data.bits.data := RegNext(io.mem.r.bits.data, init = false.B)
    io.rme.rd(i).data.bits.last := RegNext(io.mem.r.bits.last, init = false.B)
    io.rme.rd(i).data.bits.tag  := localTag_out.client_tag
  }

  // TODO multi write
  // RME <-> AXI write interface
  val wr_len = RegInit(0.U(lenBits.W))
  val wr_addr = RegInit(0.U(addrBits.W))
  val sWriteIdle :: sWriteAddr :: sWriteData :: sWriteResp :: Nil = Enum(4)
  val wstate = RegInit(sWriteIdle)
  val wr_cnt = RegInit(0.U(lenBits.W))
  if(nWr == 1){
    io.rme.wr(0).cmd.ready := wstate === sWriteIdle
    io.rme.wr(0).ack := io.mem.b.fire()
    io.rme.wr(0).data.ready := wstate === sWriteData & io.mem.w.ready
    io.mem.aw.valid := wstate === sWriteAddr
    io.mem.aw.bits.addr := wr_addr
    io.mem.aw.bits.len := wr_len
    io.mem.aw.bits.id  := p(CoreKey).memParams.idConst.U // no support for multiple writes
    io.mem.w.valid := wstate === sWriteData & io.rme.wr(0).data.valid
    io.mem.w.bits.data := io.rme.wr(0).data.bits.data
    io.mem.w.bits.strb := io.rme.wr(0).data.bits.strb
    io.mem.w.bits.last := wr_cnt === wr_len
    io.mem.w.bits.id   := p(CoreKey).memParams.idConst.U // no support for multiple writes
    io.mem.b.ready := wstate === sWriteResp
    when(io.rme.wr(0).cmd.fire()) {
      wr_len := io.rme.wr(0).cmd.bits.len
      wr_addr := io.rme.wr(0).cmd.bits.addr
    }
    when(wstate === sWriteIdle) {
      wr_cnt := 0.U
    }
    .elsewhen(io.mem.w.fire()){
      wr_cnt := wr_cnt + 1.U
    }
    switch(wstate){
      is(sWriteIdle){
        when(io.rme.wr(0).cmd.valid){
          wstate := sWriteAddr
        }
      }
      is(sWriteAddr){
        when(io.mem.aw.ready){
          wstate := sWriteData
        }
      }
      is(sWriteData){
        when(io.rme.wr(0).data.valid && io.mem.w.ready && wr_cnt === wr_len) {
          wstate := sWriteResp
        }
      }
      is(sWriteResp) {
        when(io.mem.b.valid) {
          wstate := sWriteIdle
        }
      }
    }
  }else if(nWr == 2){
    io.rme.wr(0).cmd.ready := wstate === sWriteIdle
    io.rme.wr(0).ack := io.mem.b.fire()
    io.rme.wr(0).data.ready := wstate === sWriteData & io.mem.w.ready    
    io.rme.wr(1).cmd.ready := wstate === sWriteIdle
    io.rme.wr(1).ack := io.mem.b.fire()
    io.rme.wr(1).data.ready := wstate === sWriteData & io.mem.w.ready  
    io.mem.aw.valid := wstate === sWriteAddr
    io.mem.aw.bits.addr := wr_addr
    io.mem.aw.bits.len := wr_len
    io.mem.aw.bits.id  := p(CoreKey).memParams.idConst.U // no support for multiple writes
    io.mem.w.valid := wstate === sWriteData & (io.rme.wr(0).data.valid | io.rme.wr(1).data.valid) 
    when(io.rme.wr(0).data.valid){
      io.mem.w.bits.data := io.rme.wr(0).data.bits.data
    }.elsewhen(io.rme.wr(1).data.valid){
      io.mem.w.bits.data := io.rme.wr(1).data.bits.data
    }.otherwise{
      io.mem.w.bits.data := 0.U
    }
    when(io.rme.wr(0).data.valid){
      io.mem.w.bits.strb := io.rme.wr(0).data.bits.strb
    }.elsewhen(io.rme.wr(1).data.valid){
      io.mem.w.bits.strb := io.rme.wr(1).data.bits.strb
    }.otherwise{
      io.mem.w.bits.strb := 0.U
    }
    io.mem.w.bits.last := wr_cnt === wr_len
    io.mem.w.bits.id   := p(CoreKey).memParams.idConst.U // no support for multiple writes
    io.mem.b.ready := wstate === sWriteResp
    when(io.rme.wr(0).cmd.fire()) {
      wr_len := io.rme.wr(0).cmd.bits.len
      wr_addr := io.rme.wr(0).cmd.bits.addr
    }.elsewhen(io.rme.wr(1).cmd.fire()) {
      wr_len := io.rme.wr(1).cmd.bits.len
      wr_addr := io.rme.wr(1).cmd.bits.addr
    }

    when(wstate === sWriteIdle) {
      wr_cnt := 0.U
    }
    .elsewhen(io.mem.w.fire()){
      wr_cnt := wr_cnt + 1.U
    }
    switch(wstate){
      is(sWriteIdle){
        when(io.rme.wr(0).cmd.valid | io.rme.wr(1).cmd.valid){
          wstate := sWriteAddr
        }
      }
      is(sWriteAddr){
        when(io.mem.aw.ready){
          wstate := sWriteData
        }
      }
      is(sWriteData){
        when((io.rme.wr(0).cmd.valid | io.rme.wr(1).cmd.valid) && io.mem.w.ready && wr_cnt === wr_len) {
          wstate := sWriteResp
        }
      }
      is(sWriteResp) {
        when(io.mem.b.valid) {
          wstate := sWriteIdle
        }
      }
    }
  }
  // AXI constants - statically define
  io.mem.setConst()

  // Post process
  def postprocess(): Unit = {
    print(this)
  }
}

// /** RSAT Memory Engine (RME).
//  *
//  * This unit multiplexes the memory controller interface for the Core. Currently,
//  * it supports single-writer and multiple-reader mode and it is also based on AXI.
//  */
// class RMETop(implicit p: Parameters) extends Module {
//   val io = IO(new Bundle {
//     val mem = new AXIMaster(p(CoreKey).memParams)
//     val rme = new RMEClient
//   })
//     val rme = Module(new RME)
//     io <> rme.io
// }
