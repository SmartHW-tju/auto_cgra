package rsat.top.Xilinx

import chisel3._
import chisel3.util._
import rsat.top.util.SystemUtil.{tclScript, createdIP}

class SinglePortSyncReadRAMBlackBox_IO(
  val unitBits:  Int = 8,
  val widthBits: Int,
  val depth:     Int,
  val maskWrite: Boolean)
    extends Bundle {
  // Clock
  val clka: Bool = Input(Bool())
  // Enable
  val ena: Bool = Input(Bool())
  // Write Enable
  val wea: UInt = if (maskWrite) Input(UInt((widthBits / unitBits).W)) else Input(UInt(1.W))
  // Address
  val addra: UInt = Input(UInt(log2Ceil(depth).W))
  // Data Input (Write)
  val dina: UInt = Input(UInt(widthBits.W))
  // Data Output (Read)
  val douta: UInt = Output(UInt(widthBits.W))
}

class SinglePortSyncReadRAMBlackBox(
  val unitBits:  Int = 8,
  val widthBits: Int,
  val depth:     Int,
  val maskWrite: Boolean,
  val latency:   Int)
    extends BlackBox
    with HasBlackBoxResource {
  val moduleName: String = s"SinglePortSyncReadRAM_u${unitBits}_w${widthBits}_d${depth}_l${latency}"

  override def desiredName: String = moduleName

  val io: SinglePortSyncReadRAMBlackBox_IO = IO(
    new SinglePortSyncReadRAMBlackBox_IO(unitBits, widthBits, depth, maskWrite)
  )
  addResource(blackBoxResource = s"/fpga/$moduleName/sim/$moduleName.v")
  addResource(blackBoxResource = s"/fpga/$moduleName/simulation/blk_mem_gen_v8_4.v")
  if (!createdIP.contains(moduleName)) {
    if(widthBits / unitBits > 1){
      require(unitBits == 8)
    tclScript.println(
    s"""
      ## Integer SinglePortSyncReadRAM
      create_ip -name blk_mem_gen -vendor xilinx.com -library ip -version 8.4 -module_name ${moduleName}
      set_property -dict [list \\
        CONFIG.Byte_Size {8} \\
        CONFIG.Fill_Remaining_Memory_Locations {false} \\
        CONFIG.Use_Byte_Write_Enable {true} \\
        CONFIG.Write_Depth_A ${depth} \\
        CONFIG.Write_Width_A ${widthBits} \\
      ] [get_ips ${moduleName}]
      set_property generate_synth_checkpoint false [get_files $moduleName.xci]    
      generate_target {all} [get_files $moduleName.xci]
    """)  
    }else{
    tclScript.println(
    s"""
      ## Integer SinglePortSyncReadRAM
      create_ip -name blk_mem_gen -vendor xilinx.com -library ip -version 8.4 -module_name ${moduleName}
      set_property -dict [list \\
          CONFIG.Write_Depth_A ${depth} \\
          CONFIG.Write_Width_A ${widthBits} \\
          ] [get_ips ${moduleName}]
      set_property generate_synth_checkpoint false [get_files $moduleName.xci]    
      generate_target {all} [get_files $moduleName.xci]
    """)    
    }

      tclScript.flush()
      createdIP += moduleName
    }
}

class FIFOBlackBox_IO(
  val data_width:  Int,
  val fifo_depth: Int,
  val latency:   Int)
    extends Bundle {
  val clk: Bool = Input(Bool())
  val srst: Bool = Input(Bool())
  val din: UInt = Input(UInt(data_width.W))
  val wr_en: UInt = Input(Bool())
  val rd_en: UInt = Input(Bool())
  val dout: UInt = Output(UInt(data_width.W))
  val full: UInt = Output(Bool())
  val empty: UInt = Output(Bool())
  val wr_rst_busy: UInt = Output(Bool())
  val rd_rst_busy: UInt = Output(Bool())
}

class FIFOBlackBox(
  val data_width:  Int,
  val fifo_depth: Int,
  val latency:   Int) extends BlackBox with HasBlackBoxResource {

  val moduleName: String = s"FIFO_${data_width}w_${fifo_depth}d_${latency}l"

  override def desiredName: String = moduleName

  val io: FIFOBlackBox_IO = IO(
    new FIFOBlackBox_IO(data_width, fifo_depth, latency)
  )
  addResource(blackBoxResource = s"/fpga/$moduleName/sim/$moduleName.v")
  // addResource(blackBoxResource = s"/fpga/$moduleName/simulation/fifo_generator_vlog_beh.v")
  if (!createdIP.contains(moduleName)) {
    tclScript.println(
    s"""
      ## Integer fifo
      create_ip -name fifo_generator -vendor xilinx.com -library ip -version 13.2 -module_name $moduleName
      set_property -dict [list \\
          CONFIG.Fifo_Implementation {Common_Clock_Block_RAM} \\
          CONFIG.Input_Data_Width ${data_width} \\
          CONFIG.Input_Depth ${fifo_depth} \\
          CONFIG.asymmetric_port_width {false} \\
          ] [get_ips $moduleName]
      set_property generate_synth_checkpoint false [get_files $moduleName.xci]    
      generate_target {all} [get_files $moduleName.xci]
    """)
      tclScript.flush()
      createdIP += moduleName
    }
}

class fifo(
  val data_width:  Int,
  val fifo_depth: Int,
  val latency: Int,
  val isFPGA:Boolean)
    extends MultiIOModule {
  // Sanity check
  require(isPow2(data_width) & data_width >= 16, s"data_width should be power of 2 and largest 16, but it is $fifo_depth")
  require(isPow2(fifo_depth), s"Depth should be power of 2, but it is $fifo_depth")
  require(latency > 0, s"Sync Read Mem must have latency larger than 0")
  // Setup name
  suggestName(s"FIFO_${data_width}w_${fifo_depth}d_${latency}l")

  // Parameter Derive
  def depthBits: Int = log2Ceil(fifo_depth)

  // IO
  val io = IO(new Bundle{
    val en = Input(Bool())
    val in = Flipped(DecoupledIO(UInt(data_width.W)))
    val out = DecoupledIO(UInt(data_width.W))
  })
  // Implementation
  if (isFPGA) { // FPGA IP BlackBox implementation
    val blackBox: FIFOBlackBox = Module(new FIFOBlackBox(data_width, fifo_depth, latency))
    blackBox.io.clk := clock.asBool()
    blackBox.io.srst := reset.asBool()
    blackBox.io.din := io.in.bits
    blackBox.io.wr_en := io.in.valid & io.en
    blackBox.io.rd_en := io.out.ready & io.en
    io.out.bits := blackBox.io.dout
    blackBox.io.full := DontCare
    blackBox.io.empty := DontCare 
    blackBox.io.wr_rst_busy := DontCare 
    blackBox.io.rd_rst_busy := DontCare 
    io.in.ready := true.B
    io.out.valid := true.B
  } else {
    val queue_in : DecoupledIO[UInt] = Wire(DecoupledIO(UInt(data_width.W)))
    // connect input
    queue_in.bits := io.in.bits
    queue_in.valid := io.in.valid && io.en
    queue_in.ready <> io.in.ready
    // connect output
    val queue_out = Queue(queue_in,fifo_depth)
    io.out.bits := queue_out.bits
    io.out.valid := queue_out.valid
    io.out.ready <> queue_out.ready
  }
}



object Genfifo extends App{

  (new chisel3.stage.ChiselStage).emitVerilog(new fifo(32,16,2,true))
}