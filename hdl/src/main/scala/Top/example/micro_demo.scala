package rsat.top

import dsl._

object micro_demo extends App{
// identifier("row_idx","col_idx")

  // Define Default Switch
  val sw_default = new ssnode("switch")

  // Define General Function Unit
  val fu_general = new ssnode("processing element")
  fu_general(
    "instructions", List("Add32x2", "Mul32x2", "Add32", "Mul32") )(
    "max_delay", 4)

  // Define fullmesh
  val fullMeshDemo = new ssfabric
  fullMeshDemo.apply("name", "fullmesh")
  // fullMeshDemo("default_data_width", 0)
  fullMeshDemo("target", "Xilinx")

  // Build Topology
  val switchMesh = fullMeshDemo.buildFullMesh(fu_general, sw_default, 8,8, hasIn1 = true, hasIn2 = true, hasIn3 = true, hasIn4 = false, hasOut1 = true, hasOut2 = false)

  // print IR
  fullMeshDemo.printIR(filename = "fullMeshDemo")
}
