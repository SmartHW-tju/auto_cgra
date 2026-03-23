package rsat.verif

import chisel3._

object TraceMgr {
  def Event(event: String, format: String, data: Bits*): Unit = {
    printf(event + " " + format, data:_*)
  }
  def Header(event: String, format: String, data: Bits*): Unit = {
    printf(":" + event + " " + format, data:_*)
  }
}
