package unittest.util

import java.io.File

import chisel3._
import chisel3.util._
import chisel3.iotesters._
import rsat.top.config._
import rsat.util.config._
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import unittest.configGen

class GenericTest[T <: Module, P <: PeekPokeTester[T], C <: Parameters]( tag : String, dutFactory : (Parameters) => T, testerFactory : (T) => P) extends AnyFlatSpec with Matchers{

  def getConfig(config: String): Config = { config match {
      case "Config_512_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg" => new Config_512_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg
      case "Config_512_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg" => new Config_512_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg
      case "Config_512_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg" => new Config_512_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg
      case "Config_512_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg" => new Config_512_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg
      case "Config_512_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg" => new Config_512_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg
      case "Config_512_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg" => new Config_512_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg
      case "Config_512_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg" => new Config_512_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg
      case "Config_512_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg" => new Config_512_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg
      case "Config_512_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg" => new Config_512_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg
      case "Config_512_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg" => new Config_512_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg
      case "Config_512_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg" => new Config_512_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg
      case "Config_1024_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg" => new Config_1024_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg
      case "Config_1024_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg" => new Config_1024_Mem_64_Data_64_AffCfg_16_UB_64_ComCfg
      case "Config_1024_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg" => new Config_1024_Mem_64_Data_64_AffCfg_32_UB_64_ComCfg
      case "Config_1024_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg" => new Config_1024_Mem_64_Data_128_AffCfg_8_UB_64_ComCfg
      case "Config_1024_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg" => new Config_1024_Mem_64_Data_128_AffCfg_16_UB_64_ComCfg
      case "Config_1024_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg" => new Config_1024_Mem_64_Data_128_AffCfg_32_UB_64_ComCfg
      case "Config_1024_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg" => new Config_1024_Mem_128_Data_64_AffCfg_8_UB_64_ComCfg
      case "Config_1024_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg" => new Config_1024_Mem_128_Data_64_AffCfg_16_UB_64_ComCfg
      case "Config_1024_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg" => new Config_1024_Mem_128_Data_64_AffCfg_32_UB_64_ComCfg
      case "Config_1024_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg" => new Config_1024_Mem_128_Data_128_AffCfg_8_UB_64_ComCfg
      case "Config_1024_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg" => new Config_1024_Mem_128_Data_128_AffCfg_16_UB_64_ComCfg
      case _ => new Config_512_Mem_64_Data_64_AffCfg_8_UB_64_ComCfg
    }
  }

  implicit val p: Parameters = getConfig(System.getProperty("hdl_config"))


  // implicit val p: Parameters = new DefaultConfig

  val simBaseDirectory = "/home/mprl/fpga/wzz/auto_cgra/hdl/src/main/resources/fpga"
  val verilogFiles = getVerilogFiles(simBaseDirectory)
  // println(s"Verilog Files: ${verilogFiles.mkString(", ")}")
  // Include other Verilog files in Verilator command
  val verilogIncludeArgs = verilogFiles.map(file => s"+incdir+$file")

  def getVerilogFiles(baseDirectory: String): Seq[String] = {
    val baseDirFile = new File(baseDirectory)
    if (baseDirFile.exists() && baseDirFile.isDirectory) {
      baseDirFile.listFiles().flatMap { subDir =>
        val simDir = new File(subDir, "simulation")
        if (simDir.exists() && simDir.isDirectory) {
          simDir.listFiles()
            .filter(_.isFile)
            .filter(_.getName.toLowerCase.endsWith(".v"))
            .map(_.getAbsolutePath)
        } else {
          Seq.empty[String]
        }
      }.toSeq
    } else {
      Seq.empty[String]
    }
  }

  val arguments = Array(
    // "--backend-name", "treadle",
    "--backend-name", "verilator",
    // "--is-verbose",
    "--generate-vcd-output","on",
    "--test-seed", "0",
    ) //++ verilogIncludeArgs

  behavior of tag
  it should "not have expect violations" in {
    chisel3.iotesters.Driver.execute(arguments, ()=> dutFactory(p))(testerFactory)    should be (true)
  }
  // behavior of tag
  // it should "not have expect violations" in {
  //   // Use verilator command with verilogIncludeArgs
  //   val verilatorCmd = s"verilator ${arguments.mkString(" ")}"
  //   chisel3.iotesters.Driver.execute(verilatorCmd, () => dutFactory(p))(testerFactory) should be (true)
  // }
}
