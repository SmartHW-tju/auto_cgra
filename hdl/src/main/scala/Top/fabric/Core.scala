package rsat.top

import chisel3._
import chisel3.util._
import scala.collection.mutable
import scala.collection.mutable.ListBuffer

import rsat.top.dsl.IRPrintable
import rsat.top.util.Encoding._
import rsat.util.config._
import rsat.axi._
import rsat.ctrl._
import rsat.mem._
import rsat.comp._
import rsat.comp.module._
import rsat.ctrl.bundle._
import rsat.mem.bundle._
import rsat.comp.bundle._
import rsat.ctrl.bundle.me._
import rsat.ctrl.bundle.ctrl._
import rsat.top.config.DefaultConfig

class Core(prop:mutable.Map[String, Any], debug: Boolean = true)(implicit val p: Parameters) extends Module
  with IRPrintable {
  // add the initial property
  apply(prop)

  // Extract External Parameter
  private val nodes = getPropByKey("nodes").asInstanceOf[List[mutable.Map[String,Any]]]
  private val links = getPropByKey("links").asInstanceOf[List[mutable.Map[String,Any]]]
  val adg_row = getPropByKey("numRow").asInstanceOf[Int]
  val adg_col = getPropByKey("numCol").asInstanceOf[Int]

  val portLinks = links.filter(link => ((link("source").asInstanceOf[List[String]](1) != "inpAddrGen") ||
                                        (link("sink").asInstanceOf[List[String]](1) != "outAddrGen_rd") ||
                                        (link("sink").asInstanceOf[List[String]](1) != "outAddrGen_wr")))
  // val inpPortLinks = links.filter(link => ((link("source").asInstanceOf[List[String]](1) != "input port")))
  // val inpAddrtLinks = links.filter(link => ((link("source").asInstanceOf[List[String]](1) != "inpAddrGen")))
  // val outPortLinks = links.filter(link => ((link("sink").asInstanceOf[List[String]](1) != "output port")))
  // val outAddrLinks = links.filter(link => ((link("sink").asInstanceOf[List[String]](1) != "outAddrGen")))

  // Derived Parameter
  // Calculate config width for Nodes who need config input
  private val allAffNodes = nodes
    .filter(node => ((node("nodeType") == "input port") || 
                    (node("nodeType") == "output port") ||
                    (node("nodeType") == "inpAddrGen") ||
                    (node("nodeType") == "outAddrGen_rd") ||
                    (node("nodeType") == "outAddrGen_wr")))
                    
  private val allCompNodes = nodes
    .filter(node => ((node("nodeType") == "switch") || 
                    (node("nodeType") == "processing element")))

  // println("End Parameterize")

  val hasIn1 = if(getPropByKey("hasIn1") != None){ getPropByKey("hasIn1").asInstanceOf[Boolean] }else{ false }
  val hasIn2 = if(getPropByKey("hasIn2") != None){ getPropByKey("hasIn2").asInstanceOf[Boolean] }else{ false }
  val hasIn3 = if(getPropByKey("hasIn3") != None){ getPropByKey("hasIn3").asInstanceOf[Boolean] }else{ false }
  val hasIn4 = if(getPropByKey("hasIn4") != None){ getPropByKey("hasIn4").asInstanceOf[Boolean] }else{ false }

  val hasOut1 = if(getPropByKey("hasOut1") != None){ getPropByKey("hasOut1").asInstanceOf[Boolean] }else{ false }
  val hasOut2 = if(getPropByKey("hasOut2") != None){ getPropByKey("hasOut2").asInstanceOf[Boolean] }else{ false }
  
  val inPort = Seq(hasIn1, hasIn2, hasIn3, hasIn4).count(_ == true)
  val outPort = Seq(hasOut1, hasOut2).count(_ == true)

  require(inPort > 0, "Accelerate must have at least one Input module")
  require(outPort > 0, "Accelerate must have at least one Output module")

  val nRd = 1 + 2 + inPort // fetch + aff + cfg + inPort
  val nWr = outPort
  // ------ Pre-process ------
  for (node <- nodes){
    node += "num_node" -> nodes.size
  }

  // ------ Create Hardware ------

  // Create the I/O port
  val io = IO(new Bundle{
    val ctrl = new CtrlClient(1 + 2 + 4 + 2)//nRd+nWr)
    val rme = new RMEMaster(nRd, nWr)
  })

  val sIdle :: sExe :: Nil = Enum(2)
  val state = RegInit(sIdle)

  // Create the Module
  val fetch = Module(new Fetch(debug))
  val load = Module(new Load(prop, debug))
  val compute = Module(new Compute(prop, debug))
  val store = Module(new Store(prop, debug))
  val ecounters = Module(new EventCounters(prop))

  val affDup = Module(new DuplicatorN(allAffNodes.length, p(MemKey).configBits))
  // val cfgDup = Module(new DuplicatorN(allCompNodes.length, p(CoreKey).configBits))

  // val affDup = Module(new ConfigNetwork(allAffNodes.length, 4, p(CoreKey).configBits))
  // val cfgDup = Module(new ConfigNetwork(allCompNodes.length, 4, p(CoreKey).configBits))

  // Read(rd) and write(wr) from/to memory (i.e. DRAM)
  io.rme.rd(0) <> fetch.io.rme_rd
  io.rme.rd(1) <> load.io.aff_rme_rd
  io.rme.rd(2) <> load.io.cfg_rme_rd

  (hasIn1, hasIn2, hasIn3, hasIn4) match{
    case (true, true, true, true) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                       io.rme.rd(4) <> load.io.rme_rd(1)
                                       io.rme.rd(5) <> load.io.rme_rd(2)
                                       io.rme.rd(6) <> load.io.rme_rd(3)
                                       }
    case (true, true, true, false) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                        io.rme.rd(4) <> load.io.rme_rd(1)
                                        io.rme.rd(5) <> load.io.rme_rd(2)
                                       }
    case (true, true, false, true) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                        io.rme.rd(4) <> load.io.rme_rd(1)
                                        io.rme.rd(5) <> load.io.rme_rd(2)
                                       } 
    case (true, false, true, true) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                        io.rme.rd(4) <> load.io.rme_rd(1)
                                        io.rme.rd(5) <> load.io.rme_rd(2)
                                       }
    case (true, true, false, false) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                         io.rme.rd(4) <> load.io.rme_rd(1)
                                       }       
    case (true, false, false, true) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                         io.rme.rd(4) <> load.io.rme_rd(1)
                                       } 
    case (true, false, true, false) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                         io.rme.rd(4) <> load.io.rme_rd(1)
                                       } 
    case (true, false, false, false) => { io.rme.rd(3) <> load.io.rme_rd(0) }
    case (false, true, true, true) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                        io.rme.rd(4) <> load.io.rme_rd(1)
                                        io.rme.rd(5) <> load.io.rme_rd(2)
                                       }
    case (false, true, true, false) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                         io.rme.rd(4) <> load.io.rme_rd(1)
                                       } 
    case (false, true, false, true) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                         io.rme.rd(4) <> load.io.rme_rd(1)
                                       } 
    case (false, true, false, false) => { io.rme.rd(3) <> load.io.rme_rd(0) } 
    case (false, false, true, true) => { io.rme.rd(3) <> load.io.rme_rd(0)
                                         io.rme.rd(4) <> load.io.rme_rd(1)
                                       } 
    case (false, false, false, true) => { io.rme.rd(3) <> load.io.rme_rd(0) }
    case (false, false, true, false) => { io.rme.rd(3) <> load.io.rme_rd(0) }
  }

  // if(hasIn1 & hasIn2){
  //   io.rme.rd(3) <> load.io.rme_rd(0)
  //   io.rme.rd(4) <> load.io.rme_rd(1)
  // }else{
  //   io.rme.rd(3) <> load.io.rme_rd(0)
  // }


  if(hasOut1 & hasOut2){
    io.rme.wr(0) <> store.io.rme_wr(0)
    io.rme.wr(1) <> store.io.rme_wr(1)
  }else{
    io.rme.wr(0) <> store.io.rme_wr(0)
  }

  // Fetch instructions (tasks) from memory (DRAM) into queues (SRAMs)
  fetch.io.launch := state===sExe
  fetch.io.ins_baddr := io.ctrl.ptrs(0)
  fetch.io.ins_count := io.ctrl.vals(0)

  val ForcedStop = io.ctrl.vals(1)(0)

  // Load inp1, inp2, aff and cfg from memory (DRAM) into scratchpads (SRAMs)
  load.io.i_post := compute.io.o_post(0)
  load.io.inst <> fetch.io.inst.ld
  load.io.aff_baddr := io.ctrl.ptrs(1)
  load.io.cfg_baddr := io.ctrl.ptrs(2)

  if(hasIn1){
    load.io.inp1_baddr.get <> io.ctrl.ptrs(3)
  }
  if(hasIn2){
    load.io.inp2_baddr.get <> io.ctrl.ptrs(4)
  }
  if(hasIn3){
    load.io.inp3_baddr.get <> io.ctrl.ptrs(5)
  }
  if(hasIn4){
    load.io.inp4_baddr.get <> io.ctrl.ptrs(6)
  }

  load.io.aff.wr := DontCare
  load.io.cfg.wr := DontCare

  // The compute module performs the following:
  // - Load affine configure(aff) and compute module configure(cfg)
  compute.io.i_post(0) := load.io.o_post
  compute.io.i_post(1) := store.io.o_post
  compute.io.inst <> fetch.io.inst.co

  if(hasIn1){
    compute.io.inp1.get <> load.io.inp1.get
  }
  if(hasIn2){
    compute.io.inp2.get <> load.io.inp2.get
  }
  if(hasIn3){
    compute.io.inp3.get <> load.io.inp3.get
  }
  if(hasIn4){
    compute.io.inp4.get <> load.io.inp4.get
  }
  
  affDup.io.en := compute.io.affEn
  affDup.io.input_port <> compute.io.affCfg
  // cfgDup.io.en := compute.io.cfgEn
  // cfgDup.io.input_port <> compute.io.compCfg
  compute.io.aff.wr := DontCare
  compute.io.cfg.wr := DontCare

  compute.io.aff.rd <> load.io.aff.rd
  compute.io.cfg.rd <> load.io.cfg.rd

  // The store module performs the following:
  // - Writes results from compute into scratchpads (SRAMs)
  // - Store results from scratchpads (SRAMs) to memory (DRAM)
  store.io.i_post := compute.io.o_post(1)
  store.io.inst <> fetch.io.inst.st
  if(hasOut1){
    store.io.out1_baddr.get <> io.ctrl.ptrs(7)
    store.io.out1.get <> compute.io.out1.get
    // store.io.out1.get.rd := DontCare
    // compute.io.out1.get.rd := DontCare
  }
  if(hasOut2){
    store.io.out2_baddr.get <> io.ctrl.ptrs(8)
    store.io.out2.get <> compute.io.out2.get
    // store.io.out2.get.rd := DontCare
    // compute.io.out2.get.rd := DontCare
  }

// Event counters
  ecounters.io.launch := state===sExe
  ecounters.io.finish := compute.io.finish
  io.ctrl.ecnt <> ecounters.io.ecnt
  io.ctrl.ucnt <> ecounters.io.ucnt
  if(hasOut1) ecounters.io.out1_wr_event.get := compute.io.out1_wr_event.get
  if(hasOut2) ecounters.io.out2_wr_event.get := compute.io.out2_wr_event.get

  // Finish instruction is executed and asserts the contral finish flag
  import rsat.util.RegUtil.RegNextN
  val finish_1 = RegNext(compute.io.finish)
  val finish_2 = RegNextN(compute.io.finish, 2, List(compute.io.finish)).last
  val finish_3 = RegNextN(compute.io.finish, 3, List(compute.io.finish)).last
  val finish = finish_1 | finish_2 | finish_3

  // 
  // val finish = RegNext(compute.io.finish, 20 - 1, List(compute.io.finish)).last
  // val finish_1 = RegNext(finish)

   // control
  switch(state) {
    is(sIdle) {
      when(io.ctrl.start) {
          state := sExe
      }
    }
    is(sExe) {
      when(finish || (ForcedStop===1.U(1.W))) {
        state := sIdle
      }
    }
  }

  val arrayEnable = state===sExe

  io.ctrl.finish := finish
  io.ctrl.idle := state===sIdle

  val update_node = ListBuffer[mutable.Map[String,Any]]()
  val nodes_module : Map[Int,Any] = nodes.map(node => {
    val node_id = node("id").asInstanceOf[Int]
    val nodeType = node("nodeType").toString
    node_id -> {
      val node_module = nodeType match {
        case "switch" => {val tmp = Module(new Switch(node))
                          tmp.postprocess()
                          update_node += tmp.getProps
                          tmp.io}
        case "processing element" => {val tmp = Module(new ProcessingElement(node))
                                      tmp.postprocess()
                                      update_node += tmp.getProps
                                      tmp.io}
        case "input port" => {val tmp = Module(new Transpose(node)).suggestName(s"Transpose_${node_id}")
                              tmp.postprocess()
                              update_node += tmp.getProps
                              tmp.io}
          // Module(new Transpose(node)).io
        case "output port" => {val tmp = Module(new UnifiedBuffer(node)).suggestName(s"UnifiedBuffer_${node_id}")
                              tmp.postprocess()
                              update_node += tmp.getProps
                              tmp.io}
        // Module(new Aggregator(node)).io
        case "inpAddrGen" => {val tmp = Module(new CompGenAddr(node, true, debug)).suggestName(s"CompGenAddr_${node_id}")
                              tmp.postprocess()
                              update_node += tmp.getProps
                              tmp.io}
        case "outAddrGen_wr" =>{val tmp = Module(new CompGenAddr(node, false, debug)).suggestName(s"CompGenAddr_wr_${node_id}")
                              tmp.postprocess()
                              update_node += tmp.getProps
                              tmp.io}
        case "outAddrGen_rd" =>{val tmp = Module(new CompGenAddr(node, true, debug)).suggestName(s"CompGenAddr_rd_${node_id}")
                              tmp.postprocess()
                              update_node += tmp.getProps
                              tmp.io}
      }
      node_module
    }
  }).toMap

  val nodes_Id_type : Map[Int,String] = nodes.map(node => {
    val node_id = node("id").asInstanceOf[Int]
    val nodeType = node("nodeType").toString
    node_id -> nodeType
  }).toMap

  for(i <- 0 until allAffNodes.length){
    val nodeId = allAffNodes(i)("id").asInstanceOf[Int]
    // println(s"nodeId: ${nodeId}, type: ${nodes_Id_type(nodeId)}")
    if((nodes_Id_type(nodeId) == "inpAddrGen") || (nodes_Id_type(nodeId) == "outAddrGen_wr") || (nodes_Id_type(nodeId) == "outAddrGen_rd")){
      nodes_module(nodeId).asInstanceOf[CompGenAddrBundle].config.valid := affDup.io.output_ports(i).valid
      nodes_module(nodeId).asInstanceOf[CompGenAddrBundle].config.bits := affDup.io.output_ports(i).bits
      affDup.io.output_ports(i).ready := true.B
    }else if((nodes_Id_type(nodeId) == "input port")){
      nodes_module(nodeId).asInstanceOf[TransBundle].config.valid := affDup.io.output_ports(i).valid
      nodes_module(nodeId).asInstanceOf[TransBundle].config.bits := affDup.io.output_ports(i).bits
      affDup.io.output_ports(i).ready := true.B
    }else{
      nodes_module(nodeId).asInstanceOf[UnifiedBufferBundle].config.valid := affDup.io.output_ports(i).valid
      nodes_module(nodeId).asInstanceOf[UnifiedBufferBundle].config.bits := affDup.io.output_ports(i).bits
      affDup.io.output_ports(i).ready := true.B
    }
  }

  // Configurations, each row share one config bus

  val col_row_id: Map[(Int, Int), Int] = allCompNodes.map(node =>{
    val col = node("col_idx").asInstanceOf[Int]
    val row = node("row_idx").asInstanceOf[Int]
    val node_id = node("id").asInstanceOf[Int]
    (col, row) -> node_id
  }).toMap

  val cfgRegNum = adg_row
  val cfgRegs = RegInit(VecInit(Seq.fill(cfgRegNum)(0.U((1+p(CompKey).configBits).W))))
  cfgRegs(0) := Cat(compute.io.compCfg.valid, compute.io.compCfg.bits)
  compute.io.compCfg.ready := true.B
  (1 until cfgRegNum).map{ i => cfgRegs(i) := cfgRegs(i-1) }
  var id = 0
  for (row_idx <- 1 until (adg_row-1)){
    for(col_idx <- 1 until (adg_col-1)){
      if(((row_idx%2==0) & (col_idx%2==0)) || (((row_idx%2==0) & (col_idx%2==1)) || ((row_idx%2==1) & (col_idx%2==0)))){
        val nodeId = col_row_id((col_idx, row_idx))
        nodes_module(nodeId).asInstanceOf[VecDecoupledConfBundle].config.valid := cfgRegs(id)(p(CompKey).configBits)
        nodes_module(nodeId).asInstanceOf[VecDecoupledConfBundle].config.bits := cfgRegs(id)(p(CompKey).configBits-1, 0)
        nodes_module(nodeId).asInstanceOf[VecDecoupledConfBundle].en := arrayEnable
      }
    }
    id = id + 1
  }

  // for(i <- 0 until allCompNodes.length){
  //   val nodeId = allCompNodes(i)("id").asInstanceOf[Int]
  //   nodes_module(nodeId).asInstanceOf[VecDecoupledConfBundle].config.valid := cfgDup.io.output_ports(i).valid
  //   nodes_module(nodeId).asInstanceOf[VecDecoupledConfBundle].config.bits := cfgDup.io.output_ports(i).bits
  //   cfgDup.io.output_ports(i).ready := true.B
  //   nodes_module(nodeId).asInstanceOf[VecDecoupledConfBundle].en := arrayEnable
  // }

  if(hasIn1){
    val inp1PortIdx = getPropByKey("In1").asInstanceOf[Int]
    val inp1AddrIdx = getPropByKey("In1AddrGen").asInstanceOf[Int]

    nodes_module(inp1PortIdx).asInstanceOf[TransBundle].en := compute.io.in1En.get 
    nodes_module(inp1PortIdx).asInstanceOf[TransBundle].flush := compute.io.flush
    compute.io.inp1AddrDone.get := nodes_module(inp1PortIdx).asInstanceOf[TransBundle].done
    nodes_module(inp1AddrIdx).asInstanceOf[CompGenAddrBundle].en := compute.io.in1En.get
    nodes_module(inp1AddrIdx).asInstanceOf[CompGenAddrBundle].flush := compute.io.flush
    nodes_module(inp1AddrIdx).asInstanceOf[CompGenAddrBundle].cycleCount := compute.io.cycleCount
    compute.io.inp1Idx.get <> nodes_module(inp1AddrIdx).asInstanceOf[CompGenAddrBundle].idx
    nodes_module(inp1AddrIdx).asInstanceOf[CompGenAddrBundle].input_ports <> compute.io.inp1data.get
    nodes_module(inp1PortIdx).asInstanceOf[TransBundle].input_ports <> nodes_module(inp1AddrIdx).asInstanceOf[CompGenAddrBundle].output_ports
    nodes_module(inp1AddrIdx).asInstanceOf[CompGenAddrBundle].dataValid := true.B
  }

  if(hasIn2){
    val inp2PortIdx = getPropByKey("In2").asInstanceOf[Int]
    val inp2AddrIdx = getPropByKey("In2AddrGen").asInstanceOf[Int]

    nodes_module(inp2PortIdx).asInstanceOf[TransBundle].en := compute.io.in2En.get 
    nodes_module(inp2PortIdx).asInstanceOf[TransBundle].flush := compute.io.flush
    compute.io.inp2AddrDone.get := nodes_module(inp2PortIdx).asInstanceOf[TransBundle].done
    nodes_module(inp2AddrIdx).asInstanceOf[CompGenAddrBundle].en := compute.io.in2En.get
    nodes_module(inp2AddrIdx).asInstanceOf[CompGenAddrBundle].flush := compute.io.flush
    nodes_module(inp2AddrIdx).asInstanceOf[CompGenAddrBundle].cycleCount := compute.io.cycleCount
    compute.io.inp2Idx.get <> nodes_module(inp2AddrIdx).asInstanceOf[CompGenAddrBundle].idx
    nodes_module(inp2AddrIdx).asInstanceOf[CompGenAddrBundle].input_ports <> compute.io.inp2data.get
    nodes_module(inp2PortIdx).asInstanceOf[TransBundle].input_ports <> nodes_module(inp2AddrIdx).asInstanceOf[CompGenAddrBundle].output_ports
    nodes_module(inp2AddrIdx).asInstanceOf[CompGenAddrBundle].dataValid := true.B
  }

  if(hasIn3){
    val inp3PortIdx = getPropByKey("In3").asInstanceOf[Int]
    val inp3AddrIdx = getPropByKey("In3AddrGen").asInstanceOf[Int]

    nodes_module(inp3PortIdx).asInstanceOf[TransBundle].en := compute.io.in1En.get 
    nodes_module(inp3PortIdx).asInstanceOf[TransBundle].flush := compute.io.flush
    compute.io.inp3AddrDone.get := nodes_module(inp3PortIdx).asInstanceOf[TransBundle].done
    nodes_module(inp3AddrIdx).asInstanceOf[CompGenAddrBundle].en := compute.io.in1En.get
    nodes_module(inp3AddrIdx).asInstanceOf[CompGenAddrBundle].flush := compute.io.flush
    nodes_module(inp3AddrIdx).asInstanceOf[CompGenAddrBundle].cycleCount := compute.io.cycleCount
    compute.io.inp3Idx.get <> nodes_module(inp3AddrIdx).asInstanceOf[CompGenAddrBundle].idx
    nodes_module(inp3AddrIdx).asInstanceOf[CompGenAddrBundle].input_ports <> compute.io.inp3data.get
    nodes_module(inp3PortIdx).asInstanceOf[TransBundle].input_ports <> nodes_module(inp3AddrIdx).asInstanceOf[CompGenAddrBundle].output_ports
    nodes_module(inp3AddrIdx).asInstanceOf[CompGenAddrBundle].dataValid := true.B
  }

  if(hasIn4){
    val inp4PortIdx = getPropByKey("In1").asInstanceOf[Int]
    val inp4AddrIdx = getPropByKey("In1AddrGen").asInstanceOf[Int]

    nodes_module(inp4PortIdx).asInstanceOf[TransBundle].en := compute.io.in1En.get 
    nodes_module(inp4PortIdx).asInstanceOf[TransBundle].flush := compute.io.flush
    compute.io.inp4AddrDone.get := nodes_module(inp4PortIdx).asInstanceOf[TransBundle].done
    nodes_module(inp4AddrIdx).asInstanceOf[CompGenAddrBundle].en := compute.io.in1En.get
    nodes_module(inp4AddrIdx).asInstanceOf[CompGenAddrBundle].flush := compute.io.flush
    nodes_module(inp4AddrIdx).asInstanceOf[CompGenAddrBundle].cycleCount := compute.io.cycleCount
    compute.io.inp4Idx.get <> nodes_module(inp4AddrIdx).asInstanceOf[CompGenAddrBundle].idx
    nodes_module(inp4AddrIdx).asInstanceOf[CompGenAddrBundle].input_ports <> compute.io.inp4data.get
    nodes_module(inp4PortIdx).asInstanceOf[TransBundle].input_ports <> nodes_module(inp4AddrIdx).asInstanceOf[CompGenAddrBundle].output_ports
    nodes_module(inp4AddrIdx).asInstanceOf[CompGenAddrBundle].dataValid := true.B
  }


  if(hasOut1){
    val out1PortIdx = getPropByKey("Out1").asInstanceOf[Int]
    val out1Addr_rd_Idx = getPropByKey("Out1AddrGen_rd").asInstanceOf[Int]
    val out1Addr_wr_Idx = getPropByKey("Out1AddrGen_wr").asInstanceOf[Int]

    nodes_module(out1PortIdx).asInstanceOf[UnifiedBufferBundle].gr2l_en := compute.io.out1WrEn.get
    nodes_module(out1PortIdx).asInstanceOf[UnifiedBufferBundle].gl2r_en := compute.io.out1RdEn.get
    nodes_module(out1PortIdx).asInstanceOf[UnifiedBufferBundle].flush := compute.io.flush

    nodes_module(out1Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].en := compute.io.out1WrEn.get
    nodes_module(out1Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].flush := compute.io.flush
    // nodes_module(out1Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].cycleCount := compute.io.cycleCount
    nodes_module(out1Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].cycleCount := nodes_module(out1PortIdx).asInstanceOf[UnifiedBufferBundle].gr2l_cycleCount
    compute.io.out1WrIdx.get <> nodes_module(out1Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].idx
    nodes_module(out1Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].input_ports <> nodes_module(out1PortIdx).asInstanceOf[UnifiedBufferBundle].gr2l_out_ports
    compute.io.out1Wrdata.get <> nodes_module(out1Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].output_ports
    compute.io.out1AddrWrDone.get := nodes_module(out1PortIdx).asInstanceOf[UnifiedBufferBundle].gr2l_done
    val out1data_wr_valid = nodes_module(out1PortIdx).asInstanceOf[UnifiedBufferBundle].gr2l_out_ports.valid
    nodes_module(out1Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].dataValid := out1data_wr_valid

    nodes_module(out1Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].en := compute.io.out1RdEn.get
    nodes_module(out1Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].flush := compute.io.flush
    nodes_module(out1Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].cycleCount := compute.io.cycleCount
    compute.io.out1RdIdx.get <> nodes_module(out1Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].idx
    nodes_module(out1Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].input_ports <> compute.io.out1Rddata.get
    nodes_module(out1PortIdx).asInstanceOf[UnifiedBufferBundle].gl2r_in_ports <> nodes_module(out1Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].output_ports
    compute.io.out1AddrRdDone.get := nodes_module(out1PortIdx).asInstanceOf[UnifiedBufferBundle].gl2r_done
    nodes_module(out1Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].dataValid := true.B
  }

  if(hasOut2){
    val out2PortIdx = getPropByKey("Out2").asInstanceOf[Int]
    val out2Addr_rd_Idx = getPropByKey("Out2AddrGen_rd").asInstanceOf[Int]
    val out2Addr_wr_Idx = getPropByKey("Out2AddrGen_wr").asInstanceOf[Int]

    nodes_module(out2PortIdx).asInstanceOf[UnifiedBufferBundle].gr2l_en := compute.io.out2WrEn.get
    nodes_module(out2PortIdx).asInstanceOf[UnifiedBufferBundle].gl2r_en := compute.io.out2RdEn.get //ShiftRegister(compute.io.out2RdEn.get, p(CoreKey).accessParams.rmeDataDeleay)
    nodes_module(out2PortIdx).asInstanceOf[UnifiedBufferBundle].flush := compute.io.flush


    compute.io.out2AddrWrDone.get := nodes_module(out2PortIdx).asInstanceOf[UnifiedBufferBundle].gr2l_done

    nodes_module(out2Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].en := compute.io.out2WrEn.get
    nodes_module(out2Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].flush := compute.io.flush
    // nodes_module(out2Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].cycleCount := compute.io.cycleCount
    nodes_module(out2Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].cycleCount := nodes_module(out2PortIdx).asInstanceOf[UnifiedBufferBundle].gr2l_cycleCount
    compute.io.out2WrIdx.get <> nodes_module(out2Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].idx
    nodes_module(out2Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].input_ports <> nodes_module(out2PortIdx).asInstanceOf[UnifiedBufferBundle].gr2l_out_ports
    compute.io.out2Wrdata.get <> nodes_module(out2Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].output_ports
    val out2data_wr_valid = nodes_module(out2PortIdx).asInstanceOf[UnifiedBufferBundle].gr2l_out_ports.valid
    nodes_module(out2Addr_wr_Idx).asInstanceOf[CompGenAddrBundle].dataValid := out2data_wr_valid

    nodes_module(out2PortIdx).asInstanceOf[UnifiedBufferBundle].gl2r_in_ports <> nodes_module(out2Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].output_ports
    nodes_module(out2Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].input_ports <> compute.io.out2Rddata.get
    compute.io.out2AddrRdDone.get := nodes_module(out2PortIdx).asInstanceOf[UnifiedBufferBundle].gl2r_done
    nodes_module(out2Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].en := compute.io.out2RdEn.get
    nodes_module(out2Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].flush := compute.io.flush
    nodes_module(out2Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].cycleCount := compute.io.cycleCount
    compute.io.out2RdIdx.get <> nodes_module(out2Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].idx
    nodes_module(out2Addr_rd_Idx).asInstanceOf[CompGenAddrBundle].dataValid := true.B
  }


  // Connect Everything Up
  // compute module 
  for (link <- links){
    // println(link)
    val source_id = link("source").asInstanceOf[List[Int]].head
    val sink_id = link("sink").asInstanceOf[List[Int]].head
    val source_out_idx : Int = link("source_out_idx").asInstanceOf[Int]
    val sink_in_idx : Int = link("sink_in_idx").asInstanceOf[Int]
    if((nodes_Id_type(source_id) == "input port")){
      nodes_module(sink_id).asInstanceOf[VecDecoupledConfBundle].input_ports(sink_in_idx) <>
        nodes_module(source_id).asInstanceOf[TransBundle].output_ports(source_out_idx)     
    }else if((nodes_Id_type(sink_id) == "output port")){
      nodes_module(sink_id).asInstanceOf[UnifiedBufferBundle].gr2l_in_ports(sink_in_idx) <>
        nodes_module(source_id).asInstanceOf[VecDecoupledConfBundle].output_ports(source_out_idx)    
    }else if((nodes_Id_type(source_id) == "output port")){
      nodes_module(sink_id).asInstanceOf[VecDecoupledConfBundle].input_ports(sink_in_idx) <>
        nodes_module(source_id).asInstanceOf[UnifiedBufferBundle].gl2r_out_ports(source_out_idx)  
    }else if(((nodes_Id_type(sink_id) != "outAddrGen_rd") && (nodes_Id_type(sink_id) != "outAddrGen_wr") && ((nodes_Id_type(source_id) == "processing element") || (nodes_Id_type(source_id) == "switch"))) ||
      ((nodes_Id_type(source_id) != "inpAddrGen") && ((nodes_Id_type(sink_id) == "processing element") || (nodes_Id_type(sink_id) == "switch")))
    ){
      nodes_module(sink_id).asInstanceOf[VecDecoupledConfBundle].input_ports(sink_in_idx) <>
        nodes_module(source_id).asInstanceOf[VecDecoupledConfBundle].output_ports(source_out_idx)        
    }

  }
  // // input module -> compute
  // for (link <- inpPortLinks){
  //   println(link)
  //   val source_id = link("source").asInstanceOf[List[Int]].head
  //   val sink_id = link("sink").asInstanceOf[List[Int]].head
  //   val source_out_idx : Int = link("source_out_idx").asInstanceOf[Int]
  //   val sink_in_idx : Int = link("sink_in_idx").asInstanceOf[Int]
  //   nodes_module(sink_id).asInstanceOf[TransBundle].output_ports(sink_in_idx) <>
  //     nodes_module(source_id).asInstanceOf[VecDecoupledConfBundle].input_ports(source_out_idx)
  // }
  // // input module -> compute
  // for (link <- inpAddrtLinks){
  //   println(link)
  //   val source_id = link("source").asInstanceOf[List[Int]].head
  //   val sink_id = link("sink").asInstanceOf[List[Int]].head
  //   val source_out_idx : Int = link("source_out_idx").asInstanceOf[Int]
  //   val sink_in_idx : Int = link("sink_in_idx").asInstanceOf[Int]
  //   nodes_module(sink_id).asInstanceOf[TransBundle].input_ports <>
  //     nodes_module(source_id).asInstanceOf[VecDecoupledConfBundle].output_ports(source_out_idx)
  // }



  // Connect the IO
 // Post process
  // def postprocess(): Unit = {
  //   // println("\n\n -------------- core ----------------\n")
  //   addProp("config_data_width", p(CoreKey).configBits)
  //   addProp("comp_data_width", p(CompKey).data_width)
  //   addProp("mem_data_width", p(CoreKey).memParams.dataBits)
  //   addProp("granularity", p(CompKey).granularity)
  //   addProp("data_buff_size", p(CoreKey).spmMemDepth)
  //   addProp("cfg_buff_size", p(CoreKey).cfgMemDepth)
  //   // addProp("data_width", data_width)
  //   // addProp("max_util", mp.max_util)
  //   // addProp("register_file_size", mp.reg_file_size)
  //   // addProp("instructions", instructions)
  //   // addProp("register_read_latency", mp.RFReadLatency)
  //   // addProp("operation_latency", inst2latency.toList)
  //   // addProp("operation_operands", inst2operands.toList)
  //   // print(this)
  // }
  override def postprocess(): Unit = {
    // println("\n\n -------------- core ----------------\n")
    // println(update_node)
    val granularity = p(CompKey).granularity
    val data_width = p(CompKey).data_width
    val decomposer:Int = data_width / granularity
    prop("nodes") = update_node.toList
    addProp("comp_config_data_width", p(CompKey).configBits)
    addProp("aff_config_data_width", p(MemKey).configBits)
    addProp("comp_data_width", p(CompKey).data_width)
    addProp("mem_data_width", p(CoreKey).memParams.dataBits)
    addProp("granularity", p(CompKey).granularity)
    addProp("data_buff_size", p(CoreKey).spmMemDepth)
    addProp("cfg_buff_size", p(CoreKey).cfgMemDepth)
    addProp("inst_buff_size", p(CoreKey).instMemDepth)
    addProp("ubMaskBits", p(CoreKey).maskBits)
    addProp("ubAddrBits", log2Ceil(p(CoreKey).spmMemDepth) + decomposer)
    addProp("configure", p.getClass.getSimpleName)
    apply(prop)
    // postprocess()
  }
}
