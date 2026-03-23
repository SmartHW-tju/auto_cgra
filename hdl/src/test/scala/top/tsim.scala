package unittest.top

import chisel3._
import chisel3.util._
import chiseltest._
import chisel3.iotesters.PeekPokeTester
import scala.math._
import scala.util.Random._
import rsat.top._
import rsat.util.config._
import rsat.mem.module._
import rsat.mem._
import rsat.comp._
import rsat.ctrl._
import unittest.util._
import unittest.util.CgraTestUtil._
import unittest.configGen
import rsat.top._
import rsat.IR.IRreader.readIR
import rsat.ctrl.ISAConstants._
import scala.collection.mutable.ArrayBuffer
import scala.collection.mutable.Map

import play.api.libs.json._
import java.io._
import scala.io.Source
import java.io.PrintWriter
import java.nio.file.{Files, Paths}
// import scala.compiletime.ops.string


class tsim_top_test(c: DefualtCGRAFabric,
                    data_path: String,
                    inst_addr: Int,
                    instCount: Int, 
                    wait_cycles : Int) extends PeekPokeTester(c) {

  implicit val p = c.p 

  val vp = c.p(CoreKey).ctrlParams
  val mp = c.p(CoreKey).memParams

  // def loadData(path:String): ArrayBuffer[Int]= {
  //   val lines = Source.fromFile(path).getLines()
  //   val data: Seq[BigInt] = lines.map(line => if (line.trim.isEmpty) BigInt(1) else BigInt(line.trim)).toSeq
  //   val DataByte = ArrayBuffer[Int]()
  //   for(idx <- 0 until data.toArray.length){
  //     val tmpInt = ArrayBuffer[Int]()
  //     if(data(idx)==0){
  //       val tmpByte = ArrayBuffer.fill(8){0}
  //       for(idx <- 0 until tmpByte.toArray.length){tmpInt += tmpByte(idx).toInt} 
  //     }else{
  //       val tmpByte = BigIntUtil(data(idx)).decompose(8)//.reverse cfg(idx).toByteArray.reverse
  //       for(idx <- 0 until tmpByte.toArray.length){tmpInt += tmpByte(idx).toInt} 
  //     }
  //     DataByte ++= tmpInt
  //     println(s" cfgByte length = ${DataByte.length}")
  //   }
  //   DataByte
  // }

  def loadData(path:String): ArrayBuffer[Int]= {
    val lines = Source.fromFile(path+"/vmem_byte.txt").getLines()
    val data: Seq[Int] = lines.map(line => if (line.trim.isEmpty) 0 else Integer.parseInt(line.trim, 16)).toSeq
    val DataByte = ArrayBuffer[Int]()
    DataByte ++= data
    DataByte
  }

  val bitSize =  mp.addrBits // data bitwidth, just for smaller numbers to print
  val cmdNb = vp.nCtrl + vp.nECnt + vp.nVals + (if (mp.addrBits == 32 ) vp.nPtrs else 2 * vp.nPtrs)
  val cmdSizeByte = vp.regBits / 8

  val cmdStrb = Array.fill(cmdNb*cmdSizeByte){1}
  
  val memManager = new GeneralMemRead (tester = this, s"MemTrace.json")

  val mem_data = loadData(data_path)
  val cmdBeginDram = mem_data.length

  val cmd_mem = ArrayBuffer.fill(cmdNb*cmdSizeByte + cmdBeginDram){0}
  mem_data ++= cmd_mem

  val memory = mem_data.toArray

  val ptrBaseAddr = List(inst_addr, 0, 0, 0, 0, 0, 0)
  memManager.genRSATCommands(memory, cmdBeginDram, instCount, ptrBaseAddr)



  val readerState = new  DRAMReadStateData (name = "axi",   /* memory name for printing */ 
                                        validDataSignal = c.io.mem.r.valid, /* chisel name to poke data valid */
                                        readyDataSignal = c.io.mem.r.ready, /* chisel name to poke data valid */
                                        dataSignal = c.io.mem.r.bits.data, /* chisel name to poke data */
                                        dataTagSignal = c.io.mem.r.bits.id, /* chisel name to poke data */
                                        dataLstSignal = c.io.mem.r.bits.last, /* chisel name to peek index*/
                                        validIdxSignal = c.io.mem.ar.valid, /* chisel name to peek index valid */
                                        readyIdxSignal = c.io.mem.ar.ready, /* chisel name to poke data valid */
                                        idxSignal = c.io.mem.ar.bits.addr, /* chisel name to peek index*/
                                        lenSignal = c.io.mem.ar.bits.len, /* chisel name to peek index*/
                                        tagSignal = c.io.mem.ar.bits.id, /* chisel name to peek index*/
                                        latency = () => 7 /* chisel name to peek index*/
                                        )  
  val writerState = new  DRAMWriteStateData (name = "axi",   /* memory name for printing */ 
                                        validDataSignal = c.io.mem.w.valid, /* chisel name to poke data valid */
                                        readyDataSignal = c.io.mem.w.ready, /* chisel name to poke data valid */
                                        dataSignal = c.io.mem.w.bits.data, /* chisel name to poke data */
                                        strbSignal = c.io.mem.w.bits.strb, /* chisel name to poke data */
                                        validCmdSignal = c.io.mem.aw.valid, /* chisel name to peek index valid */
                                        readyCmdSignal = c.io.mem.aw.ready, /* chisel name to poke data valid */
                                        dataCmdSignal = c.io.mem.aw.bits.addr, /* chisel name to peek index*/
                                        lenSignal = c.io.mem.aw.bits.len, /* chisel name to peek index*/
                                        ackSignal = c.io.mem.b.valid, /* chisel name to poke ack*/
                                        latency = () => 7 /* chisel name to peek index*/
                                        )  
  val commandsState = new  RSATWriteStateData ( 
                                        validDataSignal = c.io.host.w.valid, /* chisel name to poke data valid */
                                        readyDataSignal = c.io.host.w.ready, /* chisel name to poke data valid */
                                        dataSignal = c.io.host.w.bits.data, /* chisel name to poke data */
                                        strbSignal = c.io.host.w.bits.strb, /* chisel name to poke data */
                                        validCmdSignal = c.io.host.aw.valid, /* chisel name to peek index valid */
                                        readyCmdSignal = c.io.host.aw.ready, /* chisel name to poke data valid */
                                        dataCmdSignal = c.io.host.aw.bits.addr, /* chisel name to peek index*/
                                        latency = () => 7 /* chisel name to peek index*/
                                        )  
  val executionState = new  RSATCommStateData ( 
                                        validDataSignal = c.io.host.r.valid, /* chisel name to poke data valid */
                                        readyDataSignal = c.io.host.r.ready, /* chisel name to poke data valid */
                                        dataSignal = c.io.host.r.bits.data, /* chisel name to poke data */
                                        validCmdSignal = c.io.host.ar.valid, /* chisel name to peek index valid */
                                        readyCmdSignal = c.io.host.ar.ready, /* chisel name to poke data valid */
                                        dataCmdSignal = c.io.host.ar.bits.addr, /* chisel name to peek index*/
                                        latency = () => 7 /* chisel name to peek index*/
                                        )  
  
  runCompute()
  // writeDataToFile(data_path, memory, 0)
  // writeDataToFile(data_path, memory, cmdNb*bitSize)

  memManager.end()
  writeDataToFile(data_path, memory, 0)
  // writeDataByteToFile(data_path, memory, 0)
  def runCompute () = {

    poke(c.io.host.b.ready, 1) // wr baddr store
    step(1)
    var clk = 1
    var doCycle = true 
    while (doCycle) {
      clk += 1
      step(1)
      //println(s"Step $clk")
      memManager.readDram(memory, readerState) 
      memManager.writeDram(memory, writerState) 
      memManager.writeRSAT(memory, cmdStrb, cmdBeginDram, cmdNb, cmdSizeByte, commandsState)
      
      val reg0Data = memManager.checkHost(0, executionState)
      val mask: Int = 0x3
      if(((reg0Data & mask) == 2)) {
        doCycle = false
        println(s"RSAT Execution Done")
      }
      if (clk > wait_cycles) {
        memManager.end()
        doCycle = false
        // require(false, "-F- Too many iterations")
      }
      // if (clk > wait_cycles) {
      //  doCycle = false
      // }
    }
  }

def writeDataToFile(file_path: String, memory: Array[Int], offset: Int): Unit = {
  val file_name = Paths.get(file_path, "vmem_out.txt").toString
  try {
    Files.createDirectories(Paths.get(file_path)) // 创建目录（如果不存在）
    val writer = new PrintWriter(file_name)
    for (i <- offset until memory.length) {
      writer.println("%02x".format(memory(i)))
    }
    writer.close()
  } catch {
    case e: Exception => 
      println(s"Error writing data to file: ${e.getMessage}")
  }
}

}


class tsim() extends GenericTest(
  "tsim_top", (p:Parameters) => new DefualtCGRAFabric(readIR("/home/mprl/fpga/wzz/auto_cgra/IR/rsat_config.json"), false)(p),
(c:DefualtCGRAFabric) => {
  val data_path = System.getProperty("data_path")
  val inst_addr = System.getProperty("mem_addr").toInt
  val instCount = System.getProperty("instCount").toInt
  val wait_cycles = System.getProperty("wait_cycles").toInt

  new tsim_top_test(c,
    data_path = data_path,
    inst_addr = inst_addr,
    instCount = instCount,
    wait_cycles = wait_cycles)
  }
)

// class tsim() extends GenericTest(
//   "tsim_top", (p:Parameters) => new DefualtCGRAFabric(readIR(System.getProperty("RSAT_HW_CONFIG_FILE_TSIM_PATH")), false)(p),
// (c:DefualtCGRAFabric) => {
//   val data_path = System.getProperty("data_path")
//   val inst_addr = System.getProperty("mem_addr").toInt
//   val instCount = System.getProperty("instCount").toInt
//   val wait_cycles = System.getProperty("wait_cycles").toInt

//   new tsim_top_test(c,
//     data_path = data_path,
//     inst_addr = inst_addr,
//     instCount = instCount,
//     wait_cycles = wait_cycles)
//   }
// )


// class tsim(data_path: String, inst_addr: Int, instCount: Int, wait_cycles : Int) extends GenericTest( 
//   "tsim_top", (p:Parameters) => new DefualtCGRAFabric(readIR("/home/mprl/fpga/wzz/auto_cgra/IR/rsat_config.json"))(p), 
//   (c:DefualtCGRAFabric) => new tsim_top_test(c, 
//                                         data_path = data_path, 
//                                         inst_addr = inst_addr, 
//                                         instCount = instCount, 
//                                         wait_cycles=wait_cycles)
//                                         )

// class tsim() extends GenericTest( 
//   "tsim_top", (p:Parameters) => new DefualtCGRAFabric(readIR("/home/mprl/fpga/wzz/auto_cgra/IR/rsat_config.json"))(p), 
//   (c:DefualtCGRAFabric) => new tsim_top_test(c, 
//                                         data_path = "/home/mprl/fpga/wzz/auto_cgra/tests/temp_tsim", 
//                                         inst_addr = 20480, 
//                                         instCount = 57, 
//                                         wait_cycles=6000)
//                                         )