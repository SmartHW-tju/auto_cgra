package rsat.top

import dsl._

object demo4x4 extends App{

  // Define Default Switch
  val sw_default = new ssnode("switch")

  // Define General Function Unit
  val fu_general = new ssnode("processing element")
  fu_general("instructions", List("FAdd32", "FMul32"))


  // define the CGRA fabric
  val my_cgra = new ssfabric
  my_cgra("default_data_width", 64)
  my_cgra("target", "Xilinx")

  // Build Topology
  val array = my_cgra.buildArray(fu_general, sw_default, 4, 4, hasIn1 = true, hasIn2 = true, hasIn3 = true, hasIn4 = true, hasOut1 = true, hasOut2 = false)

  // print IR
  my_cgra.printIR(filename = "demo4x4")
}
