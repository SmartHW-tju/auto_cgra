package rsat.top.util

import rsat.top.util.Encoding.update_encoding
import chisel3.util.log2Ceil
import scala.collection.mutable.ListBuffer

import scala.collection.mutable

/*
 * All System Variable can be access by all module
 */

object FixedConfig {
  //
  var data_word_width : Int = -1
  var host_word_width : Int= -1
  var num_test_data_memory_words : Int= -1
  var test_data_memory_buffer_depth : Int= -1

  // Module Num / ID
  var num_module : Int = -1
  var _module_id = 0
  var module_id_width : Int = -1
  var module_id_list : ListBuffer[Int] = new ListBuffer[Int]()

  // The max register bits in PE
  val CONF_RF_MAX_BITS: Int = 32
}
