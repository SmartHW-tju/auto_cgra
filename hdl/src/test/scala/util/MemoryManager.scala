package unittest.util

import java.io._

import scala.math._
import scala.collection.mutable.HashMap
import scala.collection.mutable.ListBuffer

import scala.io.Source
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.scala.DefaultScalaModule
import com.fasterxml.jackson.module.scala.experimental.ScalaObjectMapper

import chisel3._
import chisel3.util._
import chisel3.iotesters.{ChiselFlatSpec, Driver, PeekPokeTester}

import rsat.comp._
import rsat.mem._
import rsat.util.config._
import rsat.ctrl._
import rsat.top._
import unittest.util.CgraTestUtil._
import rsat.top.util.FullInst.insts_prop
import rsat.ctrl.ISAConstants._
import scala.collection.mutable.ArrayBuffer

// dram memory read request state data
class DRAMReadStateData (val validIndices: scala.collection.mutable.ListBuffer[(Int,Int,Int,BigInt,Boolean)] = new scala.collection.mutable.ListBuffer[(Int,Int,Int,BigInt,Boolean)], /* read requests (wait,index,len,tag,last) */ 
                     var pushData: Boolean = true, /* push a new data and set to valid */
                     var reads: Int = 0,  /* initial value of total reads number */
                     val name: String = "mem",   /* memory name for printing */ 
                     val validDataSignal: Bits, /* chisel name to poke data valid */
                     val readyDataSignal: Bits, /* chisel name to peek ready data */
                     val dataSignal: Bits, /* chisel name to poke data */
                     val dataTagSignal: Bits, /* chisel name to poke data dest*/
                     val dataLstSignal: Bits = Bits(1.W), /* chisel name to poke ack index */
                     val validIdxSignal: Bits, /* chisel name to peek index valid */
                     val readyIdxSignal: Bits, /* chisel name to poke ready index */
                     val idxSignal: Bits, /* chisel name to peek index*/
                     val lenSignal: Bits, /* chisel name to peek len */
                     val tagSignal: Bits, /* chisel name to peek tag */
                     val latency: () => Int /* function to return read request latency*/
                    ) {}
class DRAMWriteStateData (val validIndices: scala.collection.mutable.ListBuffer[(Int,Int,Boolean)] = new scala.collection.mutable.ListBuffer[(Int,Int,Boolean)], /* read requests (wait,index,ack) */ 
                     var pushData: Boolean = true, /* push a new data and set to valid */
                     var sendAck: Int = 0,  /* 0 - dont send,  1 - send, > 1 wait */
                     var reads: Int = 0,  /* initial value of total reads number */
                     val name: String = "mem",   /* memory name for printing */ 
                     val validDataSignal: Bits, /* chisel name to poke data valid */
                     val readyDataSignal: Bits, /* chisel name to peek ready data */
                     val dataSignal: Bits, /* chisel name to peek data */
                     val strbSignal: Bits, /* chisel name to peek data */
                     val validCmdSignal: Bits, /* chisel name to peek index valid */
                     val readyCmdSignal: Bits, /* chisel name to poke ready index */
                     val dataCmdSignal: Bits, /* chisel name to peek index*/
                     val lenSignal: Bits, /* chisel name to peek len */
                     val ackSignal: Bits =  Bits(0.W), /* chisel name to poke ack index */
                     val latency: () => Int /* function to return read request latency*/
                    ) {}
class RSATWriteStateData (
                     var sentCmds: Int = 0,  /* initial value of total reads number */
                     var sentDats: Int = 0,  /* initial value of total reads number */
                     val validDataSignal: Bits, /* chisel name to poke data valid */
                     val readyDataSignal: Bits, /* chisel name to peek ready data */
                     val dataSignal: Bits, /* chisel name to poke data */
                     val strbSignal: Bits, /* chisel name to peek data */
                     val validCmdSignal: Bits, /* chisel name to peek index valid */
                     val readyCmdSignal: Bits, /* chisel name to poke ready index */
                     val dataCmdSignal: Bits, /* chisel name to peek index*/
                     val latency: () => Int /* function to return read request latency*/
                    ) {}
class RSATCommStateData (
                     val validDataSignal: Bits, /* chisel name to poke data valid */
                     val readyDataSignal: Bits, /* chisel name to peek ready data */
                     val dataSignal: Bits, /* chisel name to poke data */
                     val validCmdSignal: Bits, /* chisel name to peek index valid */
                     val readyCmdSignal: Bits, /* chisel name to poke ready index */
                     val dataCmdSignal: Bits, /* chisel name to peek index*/
                     val latency: () => Int /* function to return read request latency*/
                    ) {}
class SRAMReadStateData (var valid: Boolean = false, /* initial value of data valid */ 
                    var index: Int = 0,     /* initial vlaue of tensor data index*/
                    var lastIndex: Int = -1, /* The previous value of index, used to track same address reads*/ 
                    var reads: Int = 0, /*  reads counter */
                    val tensorOuterSize: Int,  /* tensor outer size */
                    val tensorInnerSize: Int,  /* tensor inner size */
                    val alwaysRead: Boolean,  /* flags cout all read requests */
                    val name: String,    /* tensor name, used in pritouts */
                    val idxBegin: () => Int, /* function to get scratchpad index offset of tensor data*/
                    val validDataSig: Bits,  /* chisel signal name for tensor data valid */
                    val validIdxSig: Bits, /* chisel signal name for tensor index valid */
                    val dataSig: Vec[Vec[UInt]],  /* chisel signal name for tensor data*/
                    val idxSig: Bits /* chisel signal name for tensor index*/
                    ) {}
// class TestUOP(val accRef:Int, val inpRef:Int, val wgtRef:Int) {
// }
// class UOPReadStateData (var valid: Boolean = false, /* initial value of data valid */ 
//                     var index: Int = 0,     /* initial value of index*/
//                     var lastIndex: Int = -1, /* The previous value of index, used to track same address reads*/ 
//                     var reads: Int = 0, /*  reads counter */
//                     val alwaysRead: Boolean,  /* flags cout all read requests */
//                     val idxBegin: () => Int, /* function to get scratchpad index offset of tensor data*/
//                     val validIdxSig: Bits,  /* chisel signal name for index valid */
//                     val dataIdxSig: Bits, /* chisel signal name for index */
//                     val dataU0Sig: Bits, /* chisel signal name for uop u0 field */
//                     val dataU1Sig: Bits, /* chisel signal name for uop u1 field */
//                     val dataU2Sig: Bits, /* chisel signal name for uop u2 field */
//                     val dataValidSig: Bits /* chisel signal name for uop u fields valid */
//                     ) {}

class GeneralMemRead [T <: Module] (tester: PeekPokeTester[T], dumpMemoryFileName: String = "")(implicit val p: Parameters) {
    
  
  val vp = p(CoreKey).ctrlParams
  val mp = p(CoreKey).memParams
  //--------------------------------------------------------------------
  // memory dump functionality allows storing and loading memory state
  //--------------------------------------------------------------------
 
  val dumpMemory = dumpMemoryFileName != "" // dump memory transactions into dumpMemoryFileName
  val dumpWrites = true // dump memory writes
  val loadInstructions = false // load instructions form instructions dump file (dtill can be in the RawMemory)
  private var dumpMemSize = 0 // updated by read/writes
  private var memStr =  new scala.collection.mutable.ListBuffer[String] // updated by read/writes
  private val memInstrStr = new scala.collection.mutable.ListBuffer[String] // updated by read/writes
  private var memInstrStart = 0 // updated explicitly
  private var memInstrNb = 0 // updated explicitly
  private var assertWrites = false // assert destination is the same as source data.Canbe used if a memory dump is loaded
   
  val inp1MemBits = log2Ceil(p(CoreKey).spmMemDepth)
  val inp2MemBits = log2Ceil(p(CoreKey).spmMemDepth)
  val out1MemBits = log2Ceil(p(CoreKey).spmMemDepth)
  val out2MemBits = log2Ceil(p(CoreKey).spmMemDepth)

  // val inpFactorBits = p(CoreKey).inpFactorBits
  // val wgtFactorBits = p(CoreKey).wgtFactorBits
  // val accFactorBits = p(CoreKey).accFactorBits

  //-----------------//
  //--- Read DRAM ---//
  //-----------------//
  
  // a single memory transaction data size bytes
  val readBlockBytes = mp.dataBits/8

  //emulate RMEMaster response
  def readDram (memory: Array[Int], readState: DRAMReadStateData) = {

    val validDataSignal = readState.validDataSignal
    val readyDataSignal = readState.readyDataSignal
    val bitsSignal      = readState.dataSignal
    val bitsTagSignal   = readState.dataTagSignal
    val bitsLstSignal   = readState.dataLstSignal
    val validIdxSignal  = readState.validIdxSignal
    val readyIdxSignal  = readState.readyIdxSignal
    val cmdIdxSignal    = readState.idxSignal
    val cmdLenSignal    = readState.lenSignal
    val cmdTagSignal    = readState.tagSignal
    
    
    // one request
    var readyToReadCmd = true
    if (readState.validIndices.length > 256) { // changing from 0 to 256 to support buffering requests
      readyToReadCmd = false
      tester.poke( readyIdxSignal, 0)
    } else {
      tester.poke( readyIdxSignal, 1)
    }

    // load the first index data that is loaded
    // get ready to receive
    val clientReadyToReceiveData = tester.peek(readyDataSignal).toInt > 0
    if (clientReadyToReceiveData) readState.pushData = true
    
    var doRead = readState.pushData /* no data yet read*/
    var idx = 0
    //println(s"-D- Mem Read debug  clientReadyToReceiveData=$clientReadyToReceiveData readState.pushData=${readState.pushData} requestrs to send=${readState.validIndices.length}")
    
    if(bitsLstSignal.getWidth > 0) {
      tester.poke(bitsLstSignal, 0)
    }
    while (idx < readState.validIndices.length) {
      val (wait, memIdx, lenData, tagData, last) =  readState.validIndices(idx)
      require(wait >= 0)
      if (wait == 0 && doRead) {
        // expect memory idx in bytes
        val readSize = readBlockBytes
        require(memIdx <= memory.length - readSize, s"-F- Read out of memory ${readState.name} ${memIdx} ${memory.length}-$readSize ")
        var memData = BigInt(0)
        val dataList = new scala.collection.mutable.ListBuffer[String]
        // read readSize bytes
        for(idx_byte <- 0 until readSize) {
          // println(s"-D- Mem Read data idx=$memIdx addr=${memIdx+ idx_byte} data=${BigInt(memory(memIdx+ idx_byte)).toString(16)}")
          memData += BigInt(memory(memIdx+ idx_byte))<< idx_byte * 8
          dataList.append(BigInt(memory(memIdx+ idx_byte)).toString(16))
        }
        tester.poke( bitsSignal, memData)
        tester.poke( bitsTagSignal, tagData)
        if(bitsLstSignal.getWidth > 0) {
          if (last) {
            tester.poke(bitsLstSignal, 1)
          } else {
            tester.poke(bitsLstSignal, 0)
          }
        }
        tester.poke( validDataSignal, 1)
        readState.validIndices.remove(idx)
        doRead = false // stop reading
        println(s"-D- Mem Read name=${readState.name} data peek idx=$memIdx readSize=${readSize} data=${memData.toString(16)} strb=${tagData.toString(16)}")
        if(!clientReadyToReceiveData) readState.pushData = false 
					  //println(s"-D- Mem Read response name=${readState.name} mem idx=$memIdx last=$last bytes=${readSize} data=${memData.toString(16)}::${dataList.reverse.mkString(":")}")
      } else {
        // decrement wait counter
        //require(wait > 0, "-F- Not expected multiple data valid events. TODO: expand behavior to handle request completion")
        readState.validIndices(idx) = (if (wait == 0) 0 else wait - 1, memIdx, lenData, tagData, last)
        idx += 1
      }
    }
    // nothing was read
    if (doRead) {
      //println(s"-D- Mem Read data not valid")
      readState.pushData = true 
      tester.poke( validDataSignal, 0)
    }
    
    // read new index to load
    if (tester.peek(validIdxSignal).toInt > 0 && readyToReadCmd) {
      val delay = readState.latency()
      val idxData = tester.peek(cmdIdxSignal).toInt
      val lenData = tester.peek(cmdLenSignal).toInt
      val tagData = tester.peek(cmdTagSignal)
      for(idx <- 0 to lenData) {
        readState.validIndices.append((delay, idxData + (idx * readBlockBytes), lenData, tagData, if(idx == lenData) true else false))
      }
      println(s"-D- Mem Read request name=${readState.name} mem idx=$idxData len=$lenData tag=${tagData.toString(16)} delay=$delay")
      // println(s"-D- Mem Read data peek idx=$memIdx addr=$memAddr data=${memData.toString(16)} strb=${memStrb.toString(16)}")
      if (dumpMemory) {
        val prefix = if (memStr.length == 0) """  "RawMemory" :[""" else "," 
        // memStr.append(prefix + "\n" + s"""{ "Offset" : ${idxData} , "Data" : [${dumpMem4Byte(memory.slice(idxData, idxData + (lenData+1)*readBlockBytes)).mkString("\n")}]}  """)
        memStr.append(prefix + "\n" + s"""{ "Offset" : ${idxData} , "Data" : [${memory.slice(idxData, idxData + (lenData+1)*readBlockBytes).mkString(",")}]}  """)
      }
      val writeEnd = idxData + (lenData + 1)*readBlockBytes
      if (writeEnd > dumpMemSize) dumpMemSize = writeEnd
    }
  }

  //emulate RMEMaster response
  def writeDram (memory: Array[Int], writeState: DRAMWriteStateData) = {

    val validDataSignal = writeState.validDataSignal
    val readyDataSignal = writeState.readyDataSignal
    val dataSignal      = writeState.dataSignal
    val strbSignal      = writeState.strbSignal
    val validCmdSignal  = writeState.validCmdSignal
    val readyCmdSignal  = writeState.readyCmdSignal
    val dataCmdSignal   = writeState.dataCmdSignal
    val bitsLenSignal   = writeState.lenSignal
    val ackSignal       = writeState.ackSignal
    
    
    // send ack
    if(ackSignal.getWidth > 0) {
      if (writeState.sendAck == 1) {
        tester.poke(ackSignal, 1)
      } else {
        tester.poke(ackSignal, 0)
      }
      if (writeState.sendAck > 0) {
        writeState.sendAck -= 1
      }
    }
    
    // allow one request
    var readyForCmd = true
    if (writeState.validIndices.length > 0) {
      readyForCmd = false
      tester.poke( readyCmdSignal, 0)
    } else {
      tester.poke( readyCmdSignal, 1)
    }
    
    if (readyForCmd && tester.peek(validCmdSignal).toInt > 0) {
      val delay = writeState.latency()
      val idxData = tester.peek(dataCmdSignal).toInt
      val lenData = tester.peek(bitsLenSignal).toInt
      for(idx <- 0 to lenData) {
        writeState.validIndices.append((delay, idxData + (idx * readBlockBytes), /* ack signal with the last transfer*/if(idx == lenData) true else false))
      }
      //println(s"-D- Mem Write request name=${writeState.name} mem idx=$idxData len=$lenData delay=$delay")
      
    }
    
    var doRead = tester.peek(validDataSignal) > 0
    var idx = 0
    while (idx < writeState.validIndices.length) {
      val (wait, memIdx, ack) =  writeState.validIndices(idx)
      require(wait >= 0)
      if (wait == 0 && doRead) {
        // expect memory idx in bytes
        val memAddr = (memIdx & ~((BigInt(1) << log2Ceil(readBlockBytes)) - 1)).toInt
        val readSize = readBlockBytes
        tester.poke(readyDataSignal, 1)
        val memStrb = tester.peek(strbSignal) // read block valid bytes
        var memData = tester.peek(dataSignal) // read one block of data
        var lastValidByte = 0
        var firstValidByte = readSize
        for (idx1 <- 0 until readSize) {
          if (((memStrb >> idx1) & 1) == 1) {
            lastValidByte = idx1
            if (firstValidByte > idx1) {
              firstValidByte = idx1
            }
          }
        }
        require(memAddr <= memory.length - lastValidByte, s"-F- Write out of memory ${writeState.name} ${memAddr} ${memory.length}-$lastValidByte ")
        // read readSize bytes
        val byteMask = (BigInt(1) << 8) - 1
        // read bytes
        println(s"-D- Mem Write data peek name=${writeState.name} idx=$memIdx addr=$memAddr data=${memData.toString(16)} strb=${memStrb.toString(16)}")
        for(idx1 <- 0 until readSize) {
          val writeData = memData & byteMask
          memData = memData >> 8
          //println(s"-D- Mem memStrb bit $idx1 ${((memStrb >> idx1) & 1)} data = $writeData")
          if (((memStrb >> idx1) & 1) == 1) {
            if (assertWrites) {
              if (memory(memAddr + idx1) != writeData.toInt) {
                end()
                require(false, s"-F- Invalid write data idx=${memAddr + idx1} ${memory(memAddr + idx1)}!=${writeData.toInt}")
              }
            } else {
              memory(memAddr + idx1) = writeData.toInt
            }
          }
        }
        if (dumpMemory && dumpWrites) {
          val prefix = if (memStr.length == 0) """  ,"RawMemory" :[""" else ","
          memStr.append(prefix + "\n" + s"""{ "Offset" : ${memIdx} , "Data" : [${memory.slice(memIdx, memIdx + lastValidByte - firstValidByte).mkString(",")}]}  """)
          // memStr.append(prefix + "\n" + s"""{ "Offset" : ${memIdx} , "Data" : [${dumpMem4Byte(memory.slice(memIdx, memIdx + lastValidByte - firstValidByte)).mkString("\n")}]}  """)
        }
        val writeEnd = memIdx + lastValidByte - firstValidByte
        if (writeEnd > dumpMemSize) dumpMemSize = writeEnd
        writeState.validIndices.remove(idx)
        doRead = false // stop reading
        if(ack) {
          writeState.sendAck = writeState.latency()
        }
        //println(s"-D- Mem Write response idx=$memIdx data=${memData.toString(2)}")
      } else {
        // decrement wait counter
        //require(wait > 0, "-F- Not expected multiple data valid events. TODO: expand behavior to handle request completion")
        writeState.validIndices(idx) = (if (wait == 0) 0 else wait - 1, memIdx, ack)
      }
      idx += 1
    }
   
    if (doRead /* read happened */) {
      tester.poke(readyDataSignal, 0)
    }
  }

  def writeRSAT (memory: Array[Int], cmdStrbMem: Array[Int], cmdBeginDram:Int, cmdNb:Int, cmdSizeByte:Int, writeState: RSATWriteStateData) = {

    val validDataSignal = writeState.validDataSignal
    val readyDataSignal = writeState.readyDataSignal
    val dataSignal      = writeState.dataSignal
    val strbSignal      = writeState.strbSignal
    val validCmdSignal  = writeState.validCmdSignal
    val readyCmdSignal  = writeState.readyCmdSignal
    val dataCmdSignal   = writeState.dataCmdSignal
    
    
    // first set all regs except the 0th one
    // The 0th reg is for launch
    val readyForCmd = tester.peek(readyCmdSignal).toInt > 0
    if (readyForCmd && writeState.sentCmds < cmdNb - 1) {
      tester.poke( validCmdSignal, 1)
      tester.poke( dataCmdSignal, (writeState.sentCmds + 1)*cmdSizeByte) // the address is from 1 to a number of cmds
      writeState.sentCmds += 1
    } else if (readyForCmd && writeState.sentCmds == cmdNb - 1) {
      tester.poke( validCmdSignal, 1)
      tester.poke( dataCmdSignal, 0) // send 0th reg
      // tester.poke( dataCmdSignal, 1) // send 0th reg
      writeState.sentCmds += 1
    } else {
       tester.poke( validCmdSignal, 0)
    }
    
    val readyForData = tester.peek(readyDataSignal).toInt > 0
    val cmdstrb = cmdStrbMem(writeState.sentDats)
    if (readyForData && writeState.sentDats < cmdNb - 1) {
      val start = cmdBeginDram + (writeState.sentDats + 1) * cmdSizeByte
      val end   = start + cmdSizeByte
      val cmdData = constructData(memory.slice(start, end).map(data => (data, 8)))._1
      tester.poke( validDataSignal, 1)
      tester.poke( dataSignal, cmdData)
      tester.poke( strbSignal, cmdstrb)
      writeState.sentDats += 1
    } else if (readyForData && writeState.sentDats == cmdNb - 1) {
      val start = cmdBeginDram
      val end   = start + cmdSizeByte
      val cmdData = constructData(memory.slice(start, end).map(data => (data, 8)))._1
      tester.poke( validDataSignal, 1)
      tester.poke( dataSignal, cmdData)
      tester.poke( strbSignal, cmdstrb)
      writeState.sentDats += 1
    } else {
       tester.poke( validDataSignal, 0)
    }
    
  }
  def checkHost (regIdx : Int, commState: RSATCommStateData) = {

    val validDataSignal = commState.validDataSignal
    val readyDataSignal = commState.readyDataSignal
    val dataSignal      = commState.dataSignal
    val validCmdSignal  = commState.validCmdSignal
    val readyCmdSignal  = commState.readyCmdSignal
    val dataCmdSignal   = commState.dataCmdSignal
    
    tester.poke( validCmdSignal, 1)
    tester.poke( dataCmdSignal, regIdx) // read reg
    tester.poke( readyDataSignal, 1) // read data

    val dataValid = tester.peek(validDataSignal).toInt > 0
    val dataValue = tester.peek(dataSignal)
    if (dataValid) {
      dataValue.toInt
    } else -1
  }


  // read scratchpad sram
  // respond to TensorMasterData
  // set tensor from matrix
  def readSram(matrix: Array[Array[Int]], dataState: SRAMReadStateData) = {

    val outerSize = matrix.length
    require(outerSize > 0)
    val innerSize = matrix(0).length
    require(innerSize > 0)

    val validDataSignal = dataState.validDataSig
    val validIdxSignal  = dataState.validIdxSig
    val bitsIdxSignal   = dataState.idxSig
    if (dataState.valid) {
      val outerTSize = ceil(outerSize / dataState.tensorOuterSize.toFloat).toInt
      val innerTSize = ceil(innerSize / dataState.tensorInnerSize.toFloat).toInt
      val outerIdx = (dataState.index / innerTSize) * dataState.tensorOuterSize
      val innerIdx = (dataState.index % innerTSize) * dataState.tensorInnerSize
      //println(s"-D- read ${dataState.name}: read idx=${dataState.index} to outerIdx=$outerIdx innerIdx=$innerIdx")
      for (j <- 0 until dataState.tensorOuterSize) {
        for (k <- 0 until dataState.tensorInnerSize) {
          if (dataState.index != dataState.lastIndex || dataState.alwaysRead) {
            dataState.reads += 1
          }
          val bitsSignal = dataState.dataSig(j)(k)
          if (outerIdx + j >= outerSize || innerIdx + k >= innerSize) {
            tester.poke( bitsSignal, 0)
          } else {
            tester.poke( bitsSignal, matrix(outerIdx + j)(innerIdx + k))
          }
        }
      }
      dataState.lastIndex = dataState.index
      tester.poke( validDataSignal, 1)
    } else {
      tester.poke( validDataSignal, 0)
    }
    dataState.valid = tester.peek(validIdxSignal).toInt > 0
    
    dataState.index = if (dataState.valid) {
      val nval = tester.peek(bitsIdxSignal).toInt - dataState.idxBegin()
      nval
    } else {
      0
    }
  }

  // read tensor and store it into array
  def writeSram(tnzrAcc: Array[Array[Int]], 
                batch: Int,
                size: Int,
                idxOffset: Int,
                validSignal: Bits, 
                dataSignal: Vec[Vec[UInt]], 
                indexSignal: Bits) = {

    val outerSize = tnzrAcc.length
    require(outerSize > 0)
    val innerSize = tnzrAcc(0).length
    require(innerSize > 0)
    
    var accWrites = 0
    
    val accWrValid = tester.peek(validSignal).toInt > 0
    val accWrIdx = tester.peek(indexSignal).toInt -  idxOffset
    if (accWrValid) {
      val outerTSize = ceil(outerSize / batch).toInt
      val innerTSize = ceil(innerSize / size.toFloat).toInt
      val outerIdx = (accWrIdx / innerTSize) * batch
      val innerIdx = (accWrIdx % innerTSize) * size
      //println(s"-D- writeAcc: write idx=$accWrIdx to outerIdx=$outerIdx innerIdx=$innerIdx")
      for (j <- 0 until batch) {
        for (k <- 0 until size) {
          accWrites += 1
          val accData =  tester.peek(dataSignal(j)(k)).toInt
          if (outerIdx + j >= outerSize || innerIdx + k >= innerSize) {
            require(accData == 0, s"-F- Padded area must not accumulate values outer=${outerIdx + j} inner=${innerIdx + k} $accData")
          } else {
            tnzrAcc(outerIdx + j)(innerIdx + k) = accData
          }
        }
      }
    }
    accWrites
  }
  

  //------------------------------//
  //--- Construct instructions ---//
  //------------------------------//
  // From private ISA.scala
  val taskId: HashMap[String, String] =
    HashMap(("load", "001"),
      ("store", "010"),
      ("comp", "011"),
      ("finish", "100"))

  val memId: HashMap[String, String] =
    HashMap(("inp1", "0000"), ("inp2", "0001"), ("out1", "0010"), ("out2", "0011"), ("aff", "0100"), ("cfg", "0101"),("inp3", "1000"), ("inp4", "1001"))

  def fieldToData(field: BigInt, mask:Int, offset: Int) = {
    val data = (field & ((BigInt(1) << mask) - 1))
    require(data == field, s"-F- Invalid inst field data range field=${field} width=${mask}")
    data << offset
  }
  def constructData (data: Seq[(Int, Int)]) = {
    data.foldLeft((BigInt(0), 0)) {case (acc, item) => {
                   val data = fieldToData(item._1, item._2, acc._2)
                   (data + acc._1, item._2 + acc._2)
                 }
               }
  }
  //src/main/scala/core/Decode.scala
  def memInst(xpad_1: Int,      
                   xpad_0: Int,      
                   ypad_1: Int,      
                   ypad_0: Int,      
                   xstride: Int,     
                   xsize: Int,       
                   ysize: Int,       
                   empty_0: Int,
                   is_init: Int,
                   dram_offset: Int, 
                   sram_offset: Int, 
                   id: String,          
                   push_next: Int,   
                   push_prev: Int,   
                   pop_next: Int,    
                   pop_prev: Int,    
                   op: String          
                   ) : BigInt = {
    
    val inst = List(
     (Integer.parseInt(op,2), OP_BITS),
     (pop_prev, 1),
     (pop_next, 1),
     (push_prev, 1),
     (push_next, 1),
     (Integer.parseInt(id,2), M_ID_BITS),
     (sram_offset, M_SRAM_OFFSET_BITS),
     (dram_offset, M_DRAM_OFFSET_BITS),
     (is_init, 1),
     (empty_0, 4),
     (ysize, M_SIZE_BITS),
     (xsize, M_SIZE_BITS),
     (xstride, M_STRIDE_BITS),
     (ypad_0, M_PAD_BITS),
     (ypad_1, M_PAD_BITS),
     (xpad_0, M_PAD_BITS),
     (xpad_1, M_PAD_BITS)
    )
    
    val data =  constructData(inst)._1

    //println(s"-D- Create MEM INST: op=${op} id=${id} ${data.toString(2)}")
    val instrType = if (op == taskId("store")) {
        if (id == memId("out1")) {
          if (xsize == 0) "StoreSnc" else "StorOut1"
        } else if (id == memId("out2")) {
          if (xsize == 0) "StoreSnc" else "StorOut2"
        } else {
          require(false, "-F- Unsupported id=${id}")
        }
      } else if (op == taskId("load")) {
        if (id == memId("inp1")) {
          if (xsize == 0) "LoadSnc" else "LoadInp1"
        } else if (id == memId("inp2")) {
          if (xsize == 0) "LoadSnc" else "LoadInp2"
        }else if (id == memId("inp3")) {
          if (xsize == 0) "LoadSnc" else "LoadInp3"
        } else if (id == memId("inp4")) {
          if (xsize == 0) "LoadSnc" else "LoadInp4"
        } else if (id == memId("aff")) {
          if (xsize == 0) "LoadSnc" else "LoadAff"
        } else if (id == memId("cfg")) {
          if (xsize == 0) "LoadSnc" else "LoadCfg"
        } else {
          require(false, "-F- Unsupported id=${id}")
        }
      } else {
          require(false, "-F- Unsupported op=${op}")
      }
    if (dumpMemory) {
      val prefix = if (memInstrStr.length == 0) {
        """  ,"Instructions" :[""" +
        "\n  {" +
        """ "Offset" : -1,""" +
        """ "Data" : [ """
      } else ","
      val instTxt = prefix + "\n" + s"""{"TYPE":"${instrType}",""" +
           s""" "push_next":${push_next},""" +
           s""" "push_prev":${push_prev},""" +
           s""" "pop_next":${pop_next},""" +
           s""" "pop_prev":${pop_prev},""" +
           s""" "xpad_1":${xpad_1},""" +
           s""" "xpad_0":${xpad_0},""" +
           s""" "ypad_1":${ypad_1},""" +
           s""" "ypad_0":${ypad_0},""" +
           s""" "xstride":${xstride},""" +
           s""" "xsize":${xsize},""" +
           s""" "ysize":${ysize},""" +
           s""" "is_init":${is_init},""" +
           s""" "dram_offset":${dram_offset},""" +
           s""" "sram_offset":${sram_offset},""" +
           s""" "id":"${id}",""" +
           s""" "op":"${op}" """ +
           s"""}""" +
           s"""${data}"""
      memInstrStr.append(instTxt)
      //println(s"-D- INSTR: ${data.toString(16)} ${instTxt}")
    }
    data
  }

  def finInst(push_next: Int,   
               push_prev: Int,   
               pop_next: Int,    
               pop_prev: Int,    
               op: String) : BigInt = {
    
    val inst = List(
     (Integer.parseInt(op,2), OP_BITS),
     (pop_prev, 1),
     (pop_next, 1),
     (push_prev, 1),
     (push_next, 1),
     (0, INST_BITS - OP_BITS - 4)
    )
    
    val data =  constructData(inst)._1
    if (dumpMemory) {
      val prefix = if (memInstrStr.length == 0) {
        """  ,"Instructions" :[""" +
        "\n  {" +
        """ "Offset" : -1,""" +
        """ "Data" : [ """
      } else ","
      val instTxt = prefix + "\n" + s"""{"TYPE":"CompFin",""" +
             s""" "push_next":${push_next},""" +
             s""" "push_prev":${push_prev},""" +
             s""" "pop_next":${pop_next},""" +
             s""" "pop_prev":${pop_prev},""" +
             s""" "op":"${op}" """ +
             s"""}""" +
             s"""${data}"""
      memInstrStr.append(instTxt)
      //println(s"-D- INSTR: ${data.toString(16)} ${instTxt}")
    }  

    //println(s"-D- Create MEM INST: ${data.toString(2)}")
    data
  }
  
  def compInst(empty_1: Int,          
               cfg_size: Int,      
               cfg_sram_offset: Int, 
               loadOut2: Int,     
               loadOut1: Int, 
               loadInp4: Int,     
               loadInp3: Int, 
               loadInp2: Int,     
               loadInp1: Int, 
               sinkMem: Int, 
               empty_0: Int,
               aff_size: Int, 
               aff_sram_offset: Int, 
               id: Int,          
               push_next: Int,   
               push_prev: Int,   
               pop_next: Int,    
               pop_prev: Int,    
               op: String          
               ) : BigInt = {
    
    val inst = List(
     (Integer.parseInt(op,2), OP_BITS),
     (pop_prev, 1),
     (pop_next, 1),
     (push_prev, 1),
     (push_next, 1),
     (id, M_ID_BITS),
     (aff_sram_offset, M_SRAM_OFFSET_BITS),
     (aff_size, M_SIZE_BITS),
     (empty_0, 15),
     (sinkMem, 3),
     (loadInp1, 1),
     (loadInp2, 1),
     (loadInp3, 1),
     (loadInp4, 1),
     (loadOut1, 1),
     (loadOut2, 1),
     (cfg_sram_offset, M_SRAM_OFFSET_BITS),
     (cfg_size, M_SIZE_BITS),
     (empty_1, 29)
    )
    val data =  constructData(inst)._1

    //println(s"-D- Create GEMM INST: ${data.toString(2)}")
    
    val sinkTargetMem = sinkMem match{
      case 0 => "No output"
      case 1 => "out1 -> inp1"
      case 2 => "out1 -> inp2"
      case 3 => "out1 -> dram"
      case 4 => "out2 -> inp1"
      case 5 => "out2 -> inp2"
      case 6 => "out2 -> dram"
    }
    val isLoadInp1 = if(loadInp1>0) true else false
    val isLoadInp2 = if(loadInp2>0) true else false
    val isLoadInp3 = if(loadInp3>0) true else false
    val isLoadInp4 = if(loadInp4>0) true else false
    val isLoadOut1 = if(loadOut1>0) true else false
    val isLoadOut2 = if(loadOut2>0) true else false
    if (dumpMemory) {
      val prefix = if (memInstrStr.length == 0) {
        """  ,"Instructions" :[""" +
        "\n  {" +
        """ "Offset" : -1,""" +
        """ "Data" : [ """
      } else ","
      val instTxt = prefix + "\n" + s"""{"TYPE":"Compute",""" +
             s""" "push_next":${push_next},""" +
             s""" "push_prev":${push_prev},""" +
             s""" "pop_next":${pop_next},""" +
             s""" "pop_prev":${pop_prev},""" +
             s""" "aff_sram_offset":${aff_sram_offset},""" +
             s""" "aff_size":${aff_size},""" +
             s""" "sinkMem":${sinkTargetMem},""" +
             s""" "isLoadInp1":${isLoadInp1},""" +
             s""" "isLoadInp2":${isLoadInp2},""" +
             s""" "isLoadInp3":${isLoadInp3},""" +
             s""" "isLoadInp4":${isLoadInp4},""" +
             s""" "isLoadOut1":${isLoadOut1},""" +
             s""" "isLoadOut2":${isLoadOut2},""" +
             s""" "cfg_sram_offset":${cfg_sram_offset},""" +
             s""" "cfg_size":${cfg_size},""" +
             s""" "op":"${op}" """ +
             """}""" +
             s"""${data}"""
      memInstrStr.append(instTxt)
      //println(s"-D- INSTR: ${data.toString(16)} ${instTxt}")
    }
    data
  }

def compInst(dataMap: Map[String, Any], rst: Boolean = false) : BigInt = {

    val cfg_size = if (dataMap contains "cfg_size") dataMap("cfg_size").asInstanceOf[Int] else 0      
    val cfg_sram_offset = if (dataMap contains "cfg_sram_offset") dataMap("cfg_sram_offset").asInstanceOf[Int] else 0      
    val loadInp4 = if (dataMap contains "loadInp4") dataMap("loadInp4").asInstanceOf[Int] else 0      
    val loadInp3 = if (dataMap contains "loadInp3") dataMap("loadInp3").asInstanceOf[Int] else 0   
    val loadInp2 = if (dataMap contains "loadInp2") dataMap("loadInp2").asInstanceOf[Int] else 0      
    val loadInp1 = if (dataMap contains "loadInp1") dataMap("loadInp1").asInstanceOf[Int] else 0  
    val loadOut1 = if (dataMap contains "loadOut1") dataMap("loadOut1").asInstanceOf[Int] else 0  
    val loadOut2 = if (dataMap contains "loadOut2") dataMap("loadOut2").asInstanceOf[Int] else 0  
    val sinkMem = if (dataMap contains "sinkMem") dataMap("sinkMem").asInstanceOf[Int] else 0      
    val aff_size = if (dataMap contains "aff_size") dataMap("aff_size").asInstanceOf[Int] else 1      
    val aff_sram_offset = if (dataMap contains "aff_sram_offset") dataMap("aff_sram_offset").asInstanceOf[Int] else 0      
    val push_next = if (dataMap contains "push_next") dataMap("push_next").asInstanceOf[Int] else 0      
    val push_prev = if (dataMap contains "push_prev") dataMap("push_prev").asInstanceOf[Int] else 0      
    val pop_next = if (dataMap contains "pop_next") dataMap("pop_next").asInstanceOf[Int] else 0      
    val pop_prev = if (dataMap contains "pop_prev") dataMap("pop_prev").asInstanceOf[Int] else 0      
    val op = taskId("comp")          
    
    compInst( empty_1 = 0, 
              cfg_size = cfg_size, 
              cfg_sram_offset = cfg_sram_offset, 
              loadInp4 = loadInp4, 
              loadInp3 = loadInp3,
              loadInp2 = loadInp2, 
              loadInp1 = loadInp1,
              loadOut1 = loadOut1,
              loadOut2 = loadOut2,
              sinkMem = sinkMem, 
              empty_0 = 0,
              aff_size = aff_size,               
              aff_sram_offset = aff_sram_offset, 
              id = 0, 
              push_next = push_next, push_prev = push_prev,   
              pop_next = pop_next, pop_prev = pop_prev, op = op)

  }  

def memInst(dataMap: Map[String, Any], 
             instId: String, 
             instOp: String, 
             tsize: Int = 0) : BigInt = {
  
    val xpad_1 = if (dataMap contains "xpad_1") dataMap("xpad_1").asInstanceOf[Int] else 0      
    val xpad_0 = if (dataMap contains "xpad_0") dataMap("xpad_0").asInstanceOf[Int] else 0      
    val ypad_1 = if (dataMap contains "ypad_1") dataMap("ypad_1").asInstanceOf[Int] else 0      
    val ypad_0 = if (dataMap contains "ypad_0") dataMap("ypad_0").asInstanceOf[Int] else 0      
    val xstride = if (dataMap contains "xstride") dataMap("xstride").asInstanceOf[Int] else 0      
    val xsize = if (dataMap contains "xsize") dataMap("xsize").asInstanceOf[Int] else tsize      
    val ysize = if (dataMap contains "ysize") dataMap("ysize").asInstanceOf[Int] else 0
    val is_init = if (dataMap contains "is_init") dataMap("is_init").asInstanceOf[Int] else 0
    val dram_offset = if (dataMap contains "dram_offset") dataMap("dram_offset").asInstanceOf[Int] else 0      
    val sram_offset = if (dataMap contains "sram_offset") dataMap("sram_offset").asInstanceOf[Int] else 1      
    val id = if (dataMap contains "id") dataMap("id").asInstanceOf[String] else instId      
    val push_next = if (dataMap contains "push_next") dataMap("push_next").asInstanceOf[Int] else 0      
    val push_prev = if (dataMap contains "push_prev") dataMap("push_prev").asInstanceOf[Int] else 0      
    val pop_next = if (dataMap contains "pop_next") dataMap("pop_next").asInstanceOf[Int] else 0      
    val pop_prev = if (dataMap contains "pop_prev") dataMap("pop_prev").asInstanceOf[Int] else 0      
    val op = if (dataMap contains "op") dataMap("op").asInstanceOf[String] else instOp          
    
    memInst(       xpad_1 = xpad_1,
                   xpad_0 = xpad_0,
                   ypad_1 = ypad_1,
                   ypad_0 = ypad_0,
                   xstride = xstride,
                   xsize = xsize, // 0 for sync
                   ysize = ysize,
                   empty_0 = 0,
                   is_init = is_init,
                   dram_offset = dram_offset,
                   sram_offset = sram_offset,
                   id = id,
                   push_next = push_next,
                   push_prev = push_prev,
                   pop_next = pop_next,
                   pop_prev = pop_prev,
                   op = op
                   )
  }  
  def finInst(dataMap: Map[String, Any]) : BigInt = {
  
  
    val push_next = if (dataMap contains "push_next") dataMap("push_next").asInstanceOf[Int] else 0      
    val push_prev = if (dataMap contains "push_prev") dataMap("push_prev").asInstanceOf[Int] else 0      
    val pop_next = if (dataMap contains "pop_next") dataMap("pop_next").asInstanceOf[Int] else 1 //it is a compute instr that  usually comes after final store      
    val pop_prev = if (dataMap contains "pop_prev") dataMap("pop_prev").asInstanceOf[Int] else 0      
    val op = if (dataMap contains "op") dataMap("op").asInstanceOf[String] else taskId("finish")          
    
    finInst( push_next = push_next,
             push_prev = push_prev,
             pop_next = pop_next,
             pop_prev = pop_prev,
             op = op
           )
  }  

  // Copy from bigger array to a smaller one
  // row - source row
  // col - source col
  // width - read width (inner index) not used must correspond to dst with
  // height - read height (outer index) not used must correspond to dst height
  def readSubArray(src: Array[Array[Int]], dst: Array[Array[Int]], 
                   row: Int, col: Int, width: Int, height: Int) = {
    val outSrcSize = src.length
    require(outSrcSize > 0)
    val innSrcSize = src(0).length
    require(innSrcSize > 0)
    val outDstSize = dst.length
    require(outDstSize > 0)
    val innDstSize = dst(0).length
    require(innDstSize > 0)
    
    require(width  == innDstSize)
    require(height == outDstSize)
    
    //println(s"-D- readSubArray: read row=$row col=$col width=$width height=$height")
    for (i <- 0 until height) {
      for (j <- 0 until width) {
        if (col + j >= innSrcSize || row + i >= outSrcSize) {
          dst(i)(j) = 0
        } else {
          dst(i)(j) = src(row + i)(col + j)
        }
      }
    }
  }
  
  // Copy from smaller array to a bigger one
  // row - destination row
  // col - destination col
  def writeSubArray(src: Array[Array[Int]], dst: Array[Array[Int]], 
                   row: Int, col: Int) = {
    val outSrcSize = src.length
    require(outSrcSize > 0)
    val innSrcSize = src(0).length
    require(innSrcSize > 0)
    val outDstSize = dst.length
    require(outDstSize > 0)
    val innDstSize = dst(0).length
    require(innDstSize > 0)
    
    val width  = innSrcSize
    val height = outSrcSize
    
    //println(s"-D- memWriteAcc: write row=$row col=$col")
    for (i <- 0 until height) {
      for (j <- 0 until width) {
        if (col + j >= innDstSize || row + i >= outDstSize) {
          require(src(i)(j) == 0, s"-F- Padded area must not accumulate values.")
        } else {
          dst(row + i)(col + j) = src(i)(j)
        }
      }
    }
  }
  
  // split data into bytes
  def splitData(data:BigInt, size:Int) = {
    val array = new scala.collection.mutable.ListBuffer[Int]
    val byteMask = (BigInt(1) << 8) - 1
    var memDada = data
    for (idx <- 0 until size) {
      val writeData = (memDada & byteMask).toInt
      memDada = memDada >> 8
      array.append(writeData)
      //println(s"-D- splitData: idx=$idx val=${BigInt(writeData).toString(2)}")
    }
    array
  }
  // split data into bytes and store in memory
  def addAsBytes(memory: Array[Int], memIdx: Int, dataBytes: Int, data:BigInt) = {
    //println(s"-D- addAsBytes: memIdx=$memIdx bytes=${dataBytes}")
    val res = splitData(data, dataBytes)
    for (idx <- 0 until res.length) {  
      memory(memIdx + idx) = res(idx)
    }
  }
  
  def dutCoreReaderState(c: Core, hasIn1: Boolean = false, hasIn2: Boolean = false, hasIn3: Boolean = false, hasIn4: Boolean = false, hasOut1: Boolean = false, hasOut2: Boolean = false) = {
    // (<rme channel index>,<name>)
    val readers = ListBuffer((0,"fetch"),(1,"affcfg"),(2,"compcfg"))

    val inputReader:ListBuffer[(Int, String)] = (hasIn1, hasIn2, hasIn3, hasIn4) match{
      case (true, true, true, true) => ListBuffer((3,"inp1"), (4,"inp2"),(5,"inp3"), (6,"inp4"))
      case (true, true, true, false) => ListBuffer((3,"inp1"), (4,"inp2"),(5,"inp3"))
      case (true, true, false, true) => ListBuffer((3,"inp1"), (4,"inp2"),(5,"inp4"))      
      case (true, false, true, true) => ListBuffer((3,"inp1"), (4,"inp3"),(5,"inp4"))
      case (true, true, false, false) => ListBuffer((3,"inp1"), (4,"inp2"))        
      case (true, false, false, true) => ListBuffer((3,"inp1"), (4,"inp3"))
      case (true, false, true, false) => ListBuffer((3,"inp1"), (4,"inp4"))
      case (true, false, false, false) => ListBuffer((3,"inp1"))
      case (false, true, true, true) => ListBuffer((3,"inp2"), (4,"inp3"),(5,"inp4"))
      case (false, true, true, false) => ListBuffer((3,"inp2"), (4,"inp3"))
      case (false, true, false, true) => ListBuffer((3,"inp2"), (4,"inp4"))
      case (false, true, false, false) => ListBuffer((3,"inp2"))      
      case (false, false, true, true) => ListBuffer((3,"inp3"), (4,"inp4"))
      case (false, false, false, true) => ListBuffer((3,"inp4"))
      case (false, false, true, false) => ListBuffer((3,"inp3"))
      case _ => ListBuffer[(Int, String)]()
    }
    readers ++= inputReader

    val writers: ListBuffer[(Int, String)] = (hasOut1, hasOut2) match{
      case (true, true) => ListBuffer((0,"out1"),(1,"out2"))
      case (true, false) => ListBuffer((0,"out1"))
      case (false, true) => ListBuffer((0,"out2"))
      case _ => ListBuffer[(Int, String)]()
    }

    val readersState = for((idx,name) <- readers) yield {
      new  DRAMReadStateData (name = name,   /* memory name for printing */ 
                                        validDataSignal = c.io.rme.rd(idx).data.valid, /* chisel name to poke data valid */
                                        readyDataSignal = c.io.rme.rd(idx).data.ready, /* chisel name to poke data valid */
                                        dataSignal = c.io.rme.rd(idx).data.bits.data, /* chisel name to poke data */
                                        dataTagSignal = c.io.rme.rd(idx).data.bits.tag, /* chisel name to poke data */
                                        dataLstSignal = c.io.rme.rd(idx).data.bits.last,/* chisel name to poke data */
                                        validIdxSignal = c.io.rme.rd(idx).cmd.valid, /* chisel name to peek index valid */
                                        readyIdxSignal = c.io.rme.rd(idx).cmd.ready, /* chisel name to poke data valid */
                                        idxSignal = c.io.rme.rd(idx).cmd.bits.addr, /* chisel name to peek index*/
                                        lenSignal = c.io.rme.rd(idx).cmd.bits.len, /* chisel name to peek index*/
                                        tagSignal = c.io.rme.rd(idx).cmd.bits.tag, /* chisel name to peek index*/
                                        latency = () => 7 /* chisel name to peek index*/
                                        )  
    }
    val writersState = for((idx,name) <- writers) yield {
      new  DRAMWriteStateData (name = name,   /* memory name for printing */ 
                                        validDataSignal = c.io.rme.wr(idx).data.valid, /* chisel name to poke data valid */
                                        readyDataSignal = c.io.rme.wr(idx).data.ready, /* chisel name to poke data valid */
                                        dataSignal = c.io.rme.wr(idx).data.bits.data, /* chisel name to peek data */
                                        strbSignal = c.io.rme.wr(idx).data.bits.strb, /* chisel name to peek data */
                                        validCmdSignal = c.io.rme.wr(idx).cmd.valid, /* chisel name to peek index valid */
                                        readyCmdSignal = c.io.rme.wr(idx).cmd.ready, /* chisel name to poke data valid */
                                        dataCmdSignal = c.io.rme.wr(idx).cmd.bits.addr, /* chisel name to peek index*/
                                        lenSignal = c.io.rme.wr(idx).cmd.bits.len, /* chisel name to peek index*/
                                        ackSignal = c.io.rme.wr(idx).ack, /* chisel name to poke ack*/
                                        latency = () => 7 /* chisel name to peek index*/
                                        )  
    }
    (readersState, writersState)
  }

  def serializeInp(inp:Array[BigInt],size1:Int, size2:Int, dataBits:Int): Array[Int] = {
    val res = ArrayBuffer[Int]()
    for (i <- 0 until size1) {
      for (j <- 0 until size2) {
        val tmpByte = BigIntUtil(inp(i*size2+j)).decompose(dataBits/8,8)
        val tmpInt = ArrayBuffer[Int]()
        for(idx <- 0 until tmpByte.toArray.length){tmpInt += tmpByte(idx).toInt} 
        res ++= tmpInt
      }
    }
    res.toArray
  }

  // GOLDEN reference GEMM
  def gemmRef(inp1: Array[Int], inp2: Array[Int], out1: Array[Int], commonSize: Int, inp1Size: Int, inp2Size: Int) : Array[Int] = {

    val res = Array.fill(inp1Size * inp2Size) {0}
    // for (i <- 0 until inp1Size) {
    //   //println(s"a:${inp.slice(i*commonSize, (i+1)*commonSize).mkString(" ")}")
    // }
    // for (i <- 0 until inp2Size) {
    //   //println(s"b:${wgt.slice(i*commonSize, (i+1)*commonSize).mkString(" ")}")
    // }
    for (i <- 0 until inp1Size) {
      for (j <- 0 until inp2Size) {
        var dot = 0
        for (k <- 0 until commonSize) {
          dot += inp1(i*commonSize+k) * inp2(j*commonSize+k)
        }
        //println(s"$i $j \na:${inp.slice(i*commonSize, (i+1)*commonSize).mkString(" ")}\nb:${wgt.slice(j*commonSize, (j+1)*commonSize).mkString(" ")}= $dot")
        res(i*inp2Size+j) = (dot + out1(i*inp2Size+j))%(1<<p(CompKey).data_width)
      }
    }
    for (i <- 0 until inp1Size) {
      //println(s"c:${res.slice(i*wgtSize, (i+1)*wgtSize).mkString(" ")}")
    }
    return res
  }
  // plain vector to commom width rectangular matrix convertion
  def tensorize(vector: Array[Int] /* input matrix */, width: Int /* tensor width */, 
                height: Int /* tensor height */, common:Int /* matrix width */, 
                tr: Boolean = false /* transpose */) : Array[Int] = {
    require(height > 0, "-F- Probably wrong RSAT configuration for this test")
    require(width > 0, "-F- Probably wrong RSAT configuration for this test")
    
    val size = vector.length
    val res = Array.fill(vector.length) {0}
    val tensorsInRow = ceil(common / width.toFloat).toInt
    val tensorsInCol = ceil(size / common / height.toFloat ).toInt
    
    println(s"-D- tesorize Matrix len=${size} width=${common} tensor width=${width} height=${height} tr=${tr}")
    
    for (i <- 0 until size) {
      val matrixRow = i / common
      val matrixCol = i % common
      
      val tenzorRow = matrixRow % height
      val tensorIdxR = matrixRow / height
      val tensorCol = matrixCol % width
      val tensorIdxC = matrixCol / width
      val tensorOffet = if (tr) {
        tensorIdxC * tensorsInCol * width * height + tensorIdxR * (width*height)
      } else {
        tensorIdxR * tensorsInRow * width * height + tensorIdxC * (width*height)
      }
      val destIdx = tensorOffet + tenzorRow * width + tensorCol
      // println(s"-D- tesorize ${i}->${destIdx} tensor row=${tenzorRow}:${tensorIdxR} column=${tensorCol}:${tensorIdxC} matrix row=${matrixRow} column=${matrixCol} size=${size}  tensorOffet=${tensorOffet} tensorsInRow=${tensorsInRow} tensorsInCol=${tensorsInCol}")
      res(destIdx) = vector(i)
    }
    res
  }
  def readInstructionsBlock(memory: Array[Int] /* memory */, offset: Int, data: List[Any]) = {
    val m = data.asInstanceOf[List[Map[String, Any]]]
    val instBytes = INST_BITS / 8 // from ISA.scala
    
    for(idx <- 0 until m.length) {
      val instrData =m(idx)
      val iType = getInstrType(instrData)
      val data = iType match {
        case "Comp" => compInst(instrData)
        case "StorOut1" => memInst(instrData, instOp = taskId("store"), instId = memId("out1"))
        case "StorOut2" => memInst(instrData, instOp = taskId("store"), instId = memId("out2"))
        case "LoadInp1" => memInst(instrData, instOp = taskId("load"), instId = memId("inp1"))
        case "LoadInp2" => memInst(instrData, instOp = taskId("load"), instId = memId("Inp2"))
        case "LoadInp3" => memInst(instrData, instOp = taskId("load"), instId = memId("inp3"))
        case "LoadInp4" => memInst(instrData, instOp = taskId("load"), instId = memId("Inp4"))
        case "CompFin" => finInst(instrData)
        case _  => {
          require(false, s"-F- Unsupproted instruction type ${iType}")
          BigInt(0)
        }
      }
      addAsBytes(memory, memIdx = instBytes*idx + offset, dataBytes = instBytes, data)
    }
  }
  def readInstructions(memory: Array[Int] /* memory */, data: List[Any]) = {
    val m = data.asInstanceOf[List[Map[String, Any]]]
    
    for(idx <- 0 until m.length) {
      val instrBlock =m(idx)
      val offset = instrBlock("Offset").asInstanceOf[Int]
      if (offset < 0) {
        println(s"-W- Ignoring Instructions block $idx")
      } else {
        val data   = instrBlock("Data").asInstanceOf[List[Map[String, Any]]]
        readInstructionsBlock(memory, offset, data)
      }
    }
  }
  def readRawMemory(memory: Array[Int] /* memory */, data: List[Any]) = {
    val m = data.asInstanceOf[List[Map[String, Any]]]
    
    for(idx <- 0 until m.length) {
      val instrBlock =m(idx)
      val offset = instrBlock("Offset").asInstanceOf[Int]
      val data   = instrBlock("Data").asInstanceOf[List[Int]]
      readRawMemoryBlock(memory, offset, data)
    }
  }
  def readRawMemoryBlock(memory: Array[Int] /* memory */, offset: Int, data: List[Int]) = {
    for(idx <- 0 until data.length) {
      memory(offset + idx) = data(idx)
      //println(s"-D- readRawMemoryBlock : ${offset + idx} ${data(idx)}")
    }
  }
  def readDump(fileName: String) = {
    val bufferedSource = Source.fromFile(fileName)
    val mapper = new ObjectMapper() with ScalaObjectMapper
    mapper.registerModule(DefaultScalaModule)
    val m = mapper.readValue[Map[String, Any]](bufferedSource.reader())
    bufferedSource.close
    
    val memSize = m("Size").asInstanceOf[Int]
    val memory = Array.fill(memSize){0}
    val start = m("Start").asInstanceOf[Int]
    val instrCount = m("InstrCount").asInstanceOf[Int]
    if (m contains "RawMemory") {
      readRawMemory(memory, m("RawMemory").asInstanceOf[List[Any]])
    }
    if (loadInstructions && (m contains "Instructions")) {
      readInstructions(memory, m("Instructions").asInstanceOf[List[Any]])
    }
    (memory, start, instrCount)
  }
  def getInstrType(instrData: Map[String, Any]) = {
    if (instrData contains "TYPE") instrData("TYPE") else {
      val op = instrData("op")
      val id = instrData("id")
      if (       op == "finish"){ "CompFin"
      } else if (op == "store") {
          if (       id == "out1") { "StoreOut1"
          } else if (id == "out2") { "StoreOut2"
          } else {
            require(false, s"-F- Unsupproted instruction id ${instrData("id")}")
            ""
          }
      } else if (op == "comp")  { "comp"
      } else if (op == "load")  {
          if ( id == "Inp1") { "LoadInp1"
          } else if (id == "Inp2") { "LoadInp2"
          } else if (id == "Inp3") { "LoadInp3"
          } else if (id == "Inp4") { "LoadInp4"
          } else {
            require(false, s"-F- Unsupproted instruction id ${instrData("id")}")
            ""
          }
      } else {
        require(false, s"-F- Unsupproted instruction op ${instrData("op")}")
        ""
      }
    }
  }
  
  // set address to start execution from
  def setStart(instrStart: Int, instrNb: Int) = {memInstrStart = instrStart; memInstrNb = instrNb}
  def setAssertWrites(aw: Boolean) = {assertWrites = aw}
   
  def end() = {
    if (dumpMemory) {
      val fd = new PrintWriter(new File(dumpMemoryFileName))
      fd.write("{\n")
      fd.write(s""""Size" : ${dumpMemSize},  \n""")
      fd.write(s""""Start" :${memInstrStart},  \n""")
      fd.write(s""""InstrCount" :${memInstrNb},  \n""")
      for (idx <- 0 until memStr.length) {
        fd.write(memStr(idx))
      }
      fd.write("]\n")
      for (idx <- 0 until memInstrStr.length) {
        fd.write(memInstrStr(idx))
      }
      fd.write("]\n")
      fd.write("}]")
      fd.write("}")
      
      
      fd.close

    }
  }
  
  def genRSATCommands(memory: Array[Int], cmdBeginDram: Int, instCount: Int, instBeginDram: Int) = {
    // require(mp.addrBits <= 32, "-F- Change indexing to BigInt")
    val ptrScale = if (mp.addrBits == 32 ) 1 else 2
    val cmdNb = vp.nCtrl + vp.nECnt + vp.nUCnt + vp.nVals + vp.nPtrs * ptrScale
    val cmdSizeByte = vp.regBits / 8
    val vo = vp.nCtrl 
    val eo = vo + vp.nVals
    val uo = eo + vp.nECnt
    val po = uo + vp.nUCnt  

    for (idx <- 0 until cmdNb * cmdSizeByte) {
      memory(cmdBeginDram + idx) = 0
    }
    memory(cmdBeginDram) = 1 // launch cmd
    
    //set instructions count. 0th vo reg
    val instrCountData = splitData(instCount, cmdSizeByte)
    for (idx <- 0 until instrCountData.length) {  
      memory(cmdBeginDram + vo*cmdSizeByte + 0*ptrScale*cmdSizeByte + idx) = instrCountData(idx)
    }
    
    //set instructions ptr. 0th po reg
    val instrPtrData = splitData(instBeginDram, ptrScale * cmdSizeByte)
    for (idx <- 0 until instrPtrData.length) {  
      memory(cmdBeginDram + po*cmdSizeByte + 0*ptrScale*cmdSizeByte + idx) = instrPtrData(idx)
    }
    
    //All other regs are zero
    
    
  }

   def genRSATCommands(memory: Array[Int], instCount: Int, instBeginDram: Int) = {
    // require(mp.addrBits <= 32, "-F- Change indexing to BigInt")
    val ptrScale = if (mp.addrBits == 32 ) 1 else 2
    val cmdNb = vp.nCtrl + vp.nECnt + vp.nUCnt + vp.nVals + vp.nPtrs * ptrScale
    val cmdSizeByte = vp.regBits / 8
    val vo = vp.nCtrl 
    val eo = vo + vp.nVals
    val uo = eo + vp.nECnt
    val po = uo + vp.nUCnt  

    val cmdBeginDram: Int = 0

    for (idx <- 0 until cmdNb * cmdSizeByte) {
      memory(cmdBeginDram + idx) = 0
    }
    memory(cmdBeginDram) = 1 // launch cmd
    
    //set instructions count. 0th vo reg
    val instrCountData = splitData(instCount, cmdSizeByte)
    for (idx <- 0 until instrCountData.length) {  
      memory(cmdBeginDram + vo*cmdSizeByte + 0*ptrScale*cmdSizeByte + idx) = instrCountData(idx)
    }
    
    //set instructions ptr. 0th po reg
    val instrPtrData = splitData(instBeginDram, ptrScale * cmdSizeByte)
    for (idx <- 0 until instrPtrData.length) {  
      memory(cmdBeginDram + po*cmdSizeByte + 0*ptrScale*cmdSizeByte + idx) = instrPtrData(idx)
    }
    
    //All other regs are zero
    
    
  }


  def genRSATCommands(memory: Array[Int], cmdBeginDram: Int, instCount: Int, addrRegInfo: List[Int]) = {
    // require(mp.addrBits <= 32, "-F- Change indexing to BigInt")
    val ptrScale = if (mp.addrBits == 32 ) 1 else 2
    val cmdNb = vp.nCtrl + vp.nECnt + vp.nUCnt + vp.nVals + vp.nPtrs * ptrScale
    val cmdSizeByte = vp.regBits / 8
    val vo = vp.nCtrl 
    val eo = vo + vp.nVals
    val uo = eo + vp.nECnt
    val po = uo + vp.nUCnt  


    for (idx <- 0 until cmdNb * cmdSizeByte) {
      // println(s"-D- genRSATCommands : length memory ${memory.length}, index = ${cmdBeginDram + idx}")
      memory(cmdBeginDram + idx) = 0
    }
    memory(cmdBeginDram) = 1 // launch cmd
    
    //set instructions count. 0th vo reg
    val instrCountData = splitData(instCount, cmdSizeByte)
    for (idx <- 0 until instrCountData.length) {  
      memory(cmdBeginDram + vo*cmdSizeByte + 0*ptrScale*cmdSizeByte + idx) = instrCountData(idx)
    }
    
    //set instructions ptr. 0th po reg

    for(basedAddr <- 0 until addrRegInfo.length){
      val instrPtrData = splitData(addrRegInfo(basedAddr), ptrScale * cmdSizeByte)
      for (idx <- 0 until instrPtrData.length) {  
        memory(cmdBeginDram + po*cmdSizeByte + basedAddr*ptrScale*cmdSizeByte + idx) = instrPtrData(idx)
      }
    }

    
    //All other regs are zero
    
    
  }
}

