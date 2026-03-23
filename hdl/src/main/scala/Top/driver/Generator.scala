package rsat.top

import rsat.IR.IRinstantiator.instantiateCgra
import rsat.IR.IRmerger.mergeIRwithCgra
import rsat.IR.IRreader.readIR
import rsat.top.dsl.IRPrintable
import rsat.top.util.Encoding._
import rsat.util.config._
import rsat.top.config._
import rsat.IR.IRreader.readIR
import rsat.top._
import scala.collection.mutable

object Generator extends App{

  val cgra = readIR(args(0))

  val isFPGA: Boolean = if (args.length > 1) args(1).toBoolean else false

  val Mem_DataBits: Int = if (args.length > 2) args(2).toInt else 512

  val Comp_DataBits: Int = if (args.length > 3) args(3).toInt else 64

  val Comp_CfgBits: Int = if (args.length > 4) args(4).toInt else 64

  val Aff_CfgBits: Int = if (args.length > 5) args(5).toInt else 64

  val UB_depth: Int = if (args.length > 6) args(6).toInt else 8

  val debug: Boolean = false

  val outputDir = "generated"

  def getConfig(isFPGA:Boolean, Mem_DataBits: Int, Comp_DataBits: Int, Comp_CfgBits: Int, Aff_CfgBits: Int, UB_depth: Int): Config = {
    (isFPGA, Mem_DataBits, Comp_DataBits, Comp_CfgBits, Aff_CfgBits, UB_depth) match {
      case (false, 512, 64, 64, 64, 8) => new Config_512_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg
      case (false, 512, 64, 64, 64, 16) => new Config_512_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg
      case (false, 512, 64, 64, 64, 32) => new Config_512_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg
      case (false, 512, 64, 64, 128, 8) => new Config_512_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg
      case (false, 512, 64, 64, 128, 16) => new Config_512_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg
      case (false, 512, 64, 64, 128, 32) => new Config_512_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg
      case (false, 512, 64, 128, 64, 8) => new Config_512_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg
      case (false, 512, 64, 128, 64, 16) => new Config_512_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg
      case (false, 512, 64, 128, 64, 32) => new Config_512_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg
      case (false, 512, 64, 128, 128, 8) => new Config_512_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg
      case (false, 512, 64, 128, 128, 16) => new Config_512_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg
      case (true, 512, 64, 64, 64, 8) => new FPGA_Config_512_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg
      case (true, 512, 64, 64, 64, 16) => new FPGA_Config_512_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg
      case (true, 512, 64, 64, 64, 32) => new FPGA_Config_512_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg
      case (true, 512, 64, 64, 128, 8) => new FPGA_Config_512_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg
      case (true, 512, 64, 64, 128, 16) => new FPGA_Config_512_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg
      case (true, 512, 64, 64, 128, 32) => new FPGA_Config_512_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg
      case (true, 512, 64, 128, 64, 8) => new FPGA_Config_512_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg
      case (true, 512, 64, 128, 64, 16) => new FPGA_Config_512_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg
      case (true, 512, 64, 128, 64, 32) => new FPGA_Config_512_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg
      case (true, 512, 64, 128, 128, 8) => new FPGA_Config_512_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg
      case (true, 512, 64, 128, 128, 16) => new FPGA_Config_512_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg
      case (false, 1024, 64, 64, 64, 8) => new Config_1024_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg
      case (false, 1024, 64, 64, 64, 16) => new Config_1024_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg
      case (false, 1024, 64, 64, 64, 32) => new Config_1024_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg
      case (false, 1024, 64, 64, 128, 8) => new Config_1024_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg
      case (false, 1024, 64, 64, 128, 16) => new Config_1024_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg
      case (false, 1024, 64, 64, 128, 32) => new Config_1024_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg
      case (false, 1024, 64, 128, 64, 8) => new Config_1024_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg
      case (false, 1024, 64, 128, 64, 16) => new Config_1024_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg
      case (false, 1024, 64, 128, 64, 32) => new Config_1024_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg
      case (false, 1024, 64, 128, 128, 8) => new Config_1024_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg
      case (false, 1024, 64, 128, 128, 16) => new Config_1024_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg
      case (true, 1024, 64, 64, 64, 8) => new FPGA_Config_1024_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg
      case (true, 1024, 64, 64, 64, 16) => new FPGA_Config_1024_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg
      case (true, 1024, 64, 64, 64, 32) => new FPGA_Config_1024_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg
      case (true, 1024, 64, 64, 128, 8) => new FPGA_Config_1024_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg
      case (true, 1024, 64, 64, 128, 16) => new FPGA_Config_1024_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg
      case (true, 1024, 64, 64, 128, 32) => new FPGA_Config_1024_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg
      case (true, 1024, 64, 128, 64, 8) => new FPGA_Config_1024_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg
      case (true, 1024, 64, 128, 64, 16) => new FPGA_Config_1024_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg
      case (true, 1024, 64, 128, 64, 32) => new FPGA_Config_1024_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg
      case (true, 1024, 64, 128, 128, 8) => new FPGA_Config_1024_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg
      case (true, 1024, 64, 128, 128, 16) => new FPGA_Config_1024_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg
      
      case _ => throw new IllegalArgumentException(s"Not supported configuration")
    }
  }

  implicit val p: Parameters = getConfig(isFPGA, Mem_DataBits, Comp_DataBits, Comp_CfgBits, Aff_CfgBits, UB_depth)

  if(cgra("target") == "Xilinx"){
    (new chisel3.stage.ChiselStage).emitVerilog(new XilinxCGRAFabric(cgra, debug), Array("--target-dir", outputDir))
  }else if(cgra("target") == "Intel"){
    (new chisel3.stage.ChiselStage).emitVerilog(new IntelCGRAFabric(cgra, debug), Array("--target-dir", outputDir))
  }else{
    (new chisel3.stage.ChiselStage).emitVerilog(new DefualtCGRAFabric(cgra, debug), Array("--target-dir", outputDir))
  }      
}
