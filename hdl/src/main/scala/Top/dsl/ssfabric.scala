package rsat.top.dsl

import chisel3.util.log2Ceil

import scala.collection.mutable.{ListBuffer, Map, Set}
import scala.math.ceil

class ssfabric extends IRPrintable {
  //pre-processs
  apply("identifier", identifier.keys)
  // addProp("module_type", "rsat.top.CGRAFabric")

  // nodes and links
  private var nodes : ListBuffer[ssnode] = ListBuffer[ssnode]()
  private var links : ListBuffer[sslink] = ListBuffer[sslink]()

  // Clear all properties
  def reset():Unit={
    getProps.clear()
    nodes.clear()
    links.clear()
  }
  // Add link
  def apply(link:sslink):ssfabric={
    // Add linked nodes
    apply(link.get_sink);apply(link.get_source)

    // Add link
    if(getPropByKey("links")!= None){
      val currLinks = getPropByKey("links").asInstanceOf[ListBuffer[sslink]]
      if(!currLinks.contains(link)){
        this("links", currLinks += link)
      }
    }else{
      this("links", ListBuffer[sslink]() += link)
    }
    links += link
    this
  }
  // Delete link
  def delete(link:sslink):ssfabric={
    if(getPropByKey("links")!= None){
      val currLinks = getPropByKey("links").asInstanceOf[ListBuffer[sslink]]
      if(currLinks.contains(link)){
        this("links", currLinks -= link)
        link.delete
      }
    }
    links -= link
    this
  }
  // Add node
  def apply(node:ssnode) :ssfabric= {
    if(getPropByKey("nodes")!= None){
      val currNodes = getPropByKey("nodes").asInstanceOf[ListBuffer[ssnode]]
      if(!currNodes.contains(node)){
        node("id",(currNodes.size+1))
        apply("nodes", currNodes += node)
      }
    }else{
      node("id",1) 
      apply("nodes", ListBuffer[ssnode]() += node)
    }
    nodes += node
    this
  }
  // Delete node
  def delete(node:ssnode):ssfabric={
    if(getPropByKey("nodes")!= None){
      val currNodes = getPropByKey("nodes").asInstanceOf[ListBuffer[ssnode]]
      if(currNodes.contains(node)){
        apply("nodes", currNodes -= node)
        node.delete
        nodes -= node
      }else{
        assert(false, "No such node")
      }
    }else{
      assert(false, "Empty mesh")
    }
    this
  }
  // Add nodes and links in batch mode
  def apply(seq:Seq[IRPrintable]):ssfabric={
    for (elem <- seq)
      elem match{
        case l:sslink =>
          apply(l)
        case n:ssnode =>
          apply(n)
      }
    this
  }
  // Add Graph
  def apply(graph:(Seq[IRPrintable],Seq[IRPrintable])):ssfabric={
    apply(graph._1)
    apply(graph._2)
    this
  }
  // Pick link by nodes
  def apply(source_node:ssnode, sink_node:ssnode):ListBuffer[sslink]={
    source_node ? sink_node
  }
  // Pick node in mesh
  def apply(row_idx:Int)(col_idx:Int)(nodeType:String):ssnode={
    val currNodes = getPropByKey("nodes").asInstanceOf[ListBuffer[ssnode]]
    val target_node = currNodes.filter(node=>{
      val target_values = Seq(row_idx,col_idx, nodeType)
      val node_info = node.getPropByKeys(Seq("row_idx","col_idx", "nodeType"))
      node_info.zipWithIndex.forall(value_idx => {
        val value = value_idx._1 match {
          case id:identifier => id.id
          case x => x
        }
        val idx = value_idx._2
        value == target_values(idx)
      })
    })
    require(target_node.size == 1,
      target_node.size + " nodes found")
    target_node.head
  }
  // Pick out the nodes that have right kv pair
  private def findNodeByKey(currNodes:ListBuffer[ssnode],
                            keys:Seq[String],values:Seq[Any]) = {
    currNodes.filter(node=>{node.getPropByKeys(keys).zipWithIndex.forall(value_idx =>{
      val value = getValue(value_idx._1)
      val idx = value_idx._2
      value == values(idx)
    })})
  }
  // Pick node with key value pair
  def filter(keys: String*)(values: Any*):Seq[ssnode] = {
    if(getPropByKey("nodes")!=None){
      val currNodes = getPropByKey("nodes").asInstanceOf[ListBuffer[ssnode]]
      findNodeByKey(currNodes, keys,values).toSeq
    }else{
      Seq[ssnode]()
    }
  }
  // Get node or else
  def getOrElse(keys: String*)(values: Any*)(elseNode:ssnode) = {
    if(getPropByKey("nodes")!=None){
      val currNodes = getPropByKey("nodes").asInstanceOf[ListBuffer[ssnode]]
      val cands = findNodeByKey(currNodes, keys,values)
      if(cands.nonEmpty){
        cands.head
      }else{
        elseNode
      }
    }else{
      elseNode
    }
  }
  // Pick node that satisfies condition
  def satisfy(keys: String*)(funcs: (Any=>Boolean)*):Seq[ssnode] = {
    val currNodes = getPropByKey("nodes").asInstanceOf[ListBuffer[ssnode]]
    currNodes.filter(node=>{
      val satisfications = for(value_idx <- node.getPropByKeys(keys).zipWithIndex)
        yield {
          val value = value_idx._1 match {
            case id: identifier => id.id
            case _ =>
          }
          val idx = value_idx._2
          val fs = funcs.toList
          val f = fs(idx)
          f(value)
        }
      satisfications.forall(s=>s)
    }).toSeq
  }

  // --- Pre-Defined Topology ---

  // build mesh
  def buildMesh(node:ssnode, row:Int, col:Int) = {

    val mesh = Array.ofDim[ssnode](row,col)
    // Fill with initial node
    for (row_idx <- 0 until row;col_idx <- 0 until col){
      val temp_node = node.clone
      mesh(row_idx)(col_idx) = temp_node
    }
    connectMesh(mesh)
  }
  def connectMesh(mesh: Array[Array[ssnode]]) = {
    val row = mesh.length
    val col = mesh.head.length
    apply("numRow", row)("numCol", col)
    // Duplicate array nodes and assigne idx properties
    for (row_idx <- 0 until row; col_idx <- 0 until col){
      mesh(row_idx)(col_idx) = mesh(row_idx)(col_idx).clone()
      val temp_node = mesh(row_idx)(col_idx)
      apply(temp_node); temp_node("row_idx", row_idx)("col_idx", col_idx)
    }
    // Traverse
    for (row_idx <- 0 until row; col_idx <- 0 until col){
      // Connect
      if(row_idx + 1 < row)
        apply(mesh(row_idx)(col_idx) <-> mesh(row_idx + 1)(col_idx))
      if(col_idx + 1 < col)
        apply(mesh(row_idx)(col_idx) <-> mesh(row_idx)(col_idx + 1))
    }
    mesh
  }
  // build mesh
  def buildFullMesh(fu_node:ssnode, sw_node:ssnode, 
                    row:Int, col:Int,
                    hasIn1:Boolean, hasIn2:Boolean,
                    hasIn3:Boolean, hasIn4:Boolean,
                    hasOut1:Boolean, hasOut2:Boolean) = {
    val adg_row = 2*row+3
    val adg_col = 2*col+3
    val mesh = Array.ofDim[ssnode](adg_row,adg_col)
    // Fill with initial node
    for (row_idx <- 1 until (adg_row-1);col_idx <- 1 until (adg_col-1)){
      val temp_sw_node = sw_node.clone
      val temp_fu_node = fu_node.clone
      if((row_idx%2==0) & (col_idx%2==0)){
        mesh(row_idx)(col_idx) = temp_fu_node
      }
      if(((row_idx%2==0) & (col_idx%2==1)) || ((row_idx%2==1) & (col_idx%2==0))){
        mesh(row_idx)(col_idx) = temp_sw_node
      }
    }
    val inp_node = new ssnode("input port")
    val out_node = new ssnode("output port")
    if(hasIn1){
      val temp_node = inp_node.clone
      mesh(0)(ceil(adg_col/2).toInt) = temp_node
    }
    if(hasIn2){
      val temp_node = inp_node.clone
      mesh(ceil(adg_row/2).toInt)(0) = temp_node
    }
    if(hasIn3){
      val temp_node = inp_node.clone
      mesh(0)(ceil(adg_col/2).toInt+1) = temp_node
    }
    if(hasIn4){
      val temp_node = inp_node.clone
      mesh(ceil(adg_row/2).toInt+1)(0) = temp_node
    }
    if(hasOut1){
      val temp_node = out_node.clone
      mesh(adg_row-1)(ceil(adg_col/2).toInt) = temp_node
    }
    if(hasOut2){
      val temp_node = out_node.clone
      mesh(ceil(adg_row/2).toInt)(adg_col-1) = temp_node
    }
    // println(s"mesh(0,3) = ${mesh(0)(ceil(col/2).toInt)}")
    connectFullMesh(mesh, hasIn1, hasIn2, hasIn3, hasIn4, hasOut1, hasOut2)
  }

  def connectFullMesh(mesh: Array[Array[ssnode]],
                      hasIn1:Boolean, hasIn2:Boolean,
                      hasIn3:Boolean, hasIn4:Boolean,
                      hasOut1:Boolean, hasOut2:Boolean) = {
    val row = mesh.length
    val col = mesh.head.length
    apply("numRow", row)("numCol", col)
    // Duplicate array nodes and assigne idx properties
    for (row_idx <- 1 until (row-1);col_idx <- 1 until (col-1)){
      if(((row_idx%2==0) & (col_idx%2==0)) || 
        (
          ((row_idx%2==0) & (col_idx%2==1)) || 
          ((row_idx%2==1) & (col_idx%2==0))
        )
        ){
        mesh(row_idx)(col_idx) = mesh(row_idx)(col_idx).clone()
        val temp_node = mesh(row_idx)(col_idx)
        apply(temp_node); temp_node("row_idx", row_idx)("col_idx", col_idx)        
      }
    }
  // println(s"row = ${row}, col = ${col}")
  // println(s"ceil(col/2) = ${ceil(col/2).toInt}, ceil(row/2) = ${ceil(row/2).toInt}")
  // println(s"mesh(0,3) = ${mesh(0)(ceil((col-1)/2).toInt)}")

  if(hasIn1){
      mesh(0)(ceil(col/2).toInt) = mesh(0)(ceil(col/2).toInt).clone()
      val temp_node = mesh(0)(ceil(col/2).toInt)
      apply(temp_node); temp_node("row_idx", 0)("col_idx", ceil(col/2).toInt)
  }
  if(hasIn2){
      mesh(ceil(row/2).toInt)(0) = mesh(ceil(row/2).toInt)(0).clone()
      val temp_node = mesh(ceil(row/2).toInt)(0)
      apply(temp_node); temp_node("row_idx", ceil(row/2).toInt)("col_idx", 0)
  }
  if(hasIn3){
      mesh(0)(ceil(col/2).toInt+1) = mesh(0)(ceil(col/2).toInt+1).clone()
      val temp_node = mesh(0)(ceil(col/2).toInt+1)
      apply(temp_node); temp_node("row_idx", 0)("col_idx", ceil(col/2).toInt+1)
  }
  if(hasIn4){
      mesh(ceil(row/2).toInt+1)(0) = mesh(ceil(row/2).toInt+1)(0).clone()
      val temp_node = mesh(ceil(row/2).toInt+1)(0)
      apply(temp_node); temp_node("row_idx", ceil(row/2).toInt+1)("col_idx", 0)
  }

    if(hasOut1){
      // out to UB
      mesh(row-1)(ceil(col/2).toInt) = mesh(row-1)(ceil(col/2).toInt).clone()
      val temp_node = mesh(row-1)(ceil(col/2).toInt)
      apply(temp_node); temp_node("row_idx", row-1)("col_idx", ceil(col/2).toInt)

      // // UB to inp1
      // mesh(row-1)(ceil(col/2).toInt) = mesh(row-1)(ceil(col/2).toInt).clone()
      // val temp_node_1 = mesh(0)(ceil(col/2).toInt)
      // apply(temp_node_1); temp_node_1("row_idx", 0)("col_idx", ceil(col/2).toInt)

    }
    if(hasOut2){
      mesh(ceil(row/2).toInt)(col-1) = mesh(ceil(row/2).toInt)(col-1).clone()
      val temp_node = mesh(ceil(row/2).toInt)(col-1)
      apply(temp_node); temp_node("row_idx", ceil(row/2).toInt)("col_idx", col-1)

      // // UB to inp2
      // mesh(ceil(row/2).toInt)(col-1) = mesh(ceil(row/2).toInt)(col-1).clone()
      // val temp_node_1 = mesh(ceil(row/2).toInt)(0)
      // apply(temp_node_1); temp_node_1("row_idx", ceil(row/2).toInt)("col_idx", 0)
    }

    // Traverse
    for (row_idx <- 1 until (row-1); col_idx <- 1 until (col-1)){
      // Connect
      if((row_idx%2==1) & (col_idx%2==0)){
        if(row_idx != (row-2)){
          apply(mesh(row_idx)(col_idx) <-- mesh(row_idx + 1)(col_idx - 1))
          apply(mesh(row_idx)(col_idx) <-- mesh(row_idx + 1)(col_idx + 1))          
        }
        if(row_idx != 1){
          apply(mesh(row_idx)(col_idx) <-- mesh(row_idx - 1)(col_idx))
          apply(mesh(row_idx)(col_idx) <-- mesh(row_idx - 1)(col_idx - 1))
          apply(mesh(row_idx)(col_idx) <-- mesh(row_idx - 1)(col_idx + 1))          
        }
      }
      if((row_idx%2==0) & (col_idx%2==1)){
        if(col_idx != 1){
          apply(mesh(row_idx)(col_idx) <-- mesh(row_idx - 1)(col_idx - 1))
          apply(mesh(row_idx)(col_idx) <-- mesh(row_idx + 1)(col_idx - 1))
          apply(mesh(row_idx)(col_idx) <-- mesh(row_idx)(col_idx - 1))
        }
        if(col_idx != (col-2)){
          apply(mesh(row_idx)(col_idx) <-- mesh(row_idx + 1)(col_idx + 1))
          apply(mesh(row_idx)(col_idx) <-- mesh(row_idx - 1)(col_idx + 1))          
        }
      }
      if((row_idx%2==0) & (col_idx%2==0)){
        apply(mesh(row_idx)(col_idx) <-- mesh(row_idx - 1)(col_idx))
        apply(mesh(row_idx)(col_idx) <-- mesh(row_idx)(col_idx - 1))
      }
    }

    for (row_idx <- 1 until (row-1)){
      if(row_idx%2 == 0){
        if(hasIn2){ apply(mesh(ceil(row/2).toInt)(0) --> mesh(row_idx)(1)) }
        if(hasIn4){ apply(mesh(ceil(row/2).toInt+1)(0) --> mesh(row_idx)(1)) }
        if(hasOut2){ 
          apply(mesh(row_idx)(col-2) --> mesh(ceil(row/2).toInt)(col-1)) 
          apply(mesh(ceil(row/2).toInt)(col-1) --> mesh(row_idx)(1)) 
        }
      }
    }
    for (col_idx <- 1 until (col-1)){
      if(col_idx%2 == 0){
        // printf(s"row-2 = ${row-2}, col_idx = ${col_idx}, ceil(col/2) = ${ceil(col/2).toInt}")
        if(hasIn1){ apply(mesh(0)(ceil(col/2).toInt) --> mesh(1)(col_idx)) }
        if(hasIn3){ apply(mesh(0)(ceil(col/2).toInt+1) --> mesh(1)(col_idx)) }
        if(hasOut1){ 
          apply(mesh(row-2)(col_idx) --> mesh(row-1)(ceil(col/2).toInt)) 
          apply(mesh(row-1)(ceil(col/2).toInt) --> mesh(1)(col_idx))
        }
      }
    }

    mesh
  }
  // build array
  def buildArray(fu_node:ssnode, sw_node:ssnode, 
                  array_row:Int, array_col:Int,
                  hasIn1:Boolean, hasIn2:Boolean, 
                  hasIn3:Boolean, hasIn4:Boolean,
                  hasOut1:Boolean, hasOut2:Boolean) = {
    val row = 2*array_row
    val col = 2*array_col
    val array = Array.ofDim[ssnode](row+1,col+1)
    // Fill with initial node
    for (row_idx <- 1 until row;col_idx <- 1 until col){
      if((row_idx%2 == 1) & (col_idx%2 == 1)){
        val temp_node = fu_node.clone
        array(row_idx)(col_idx) = temp_node
      }
      if((row_idx%2 == 0) & (col_idx%2 == 0)){
        val temp_node = sw_node.clone
        array(row_idx)(col_idx) = temp_node
      }
    }
    val inp_node = new ssnode("input port")
    val out_node = new ssnode("output port")
    if(hasIn1){
      val temp_node = inp_node.clone
      array(0)(ceil(col/2).toInt) = temp_node
    }
    if(hasIn2){
      val temp_node = inp_node.clone
      array(ceil(row/2).toInt)(0) = temp_node
    }
    if(hasIn3){
      val temp_node = inp_node.clone
      array(0)(ceil(col/2).toInt+1) = temp_node
    }
    if(hasIn4){
      val temp_node = inp_node.clone
      array(ceil(row/2).toInt+1)(0) = temp_node
    }
    if(hasOut1){
      val temp_node = out_node.clone
      array(row)(ceil(col/2).toInt) = temp_node
    }
    if(hasOut2){
      val temp_node = out_node.clone
      array(ceil(row/2).toInt)(col) = temp_node
    }
    connectArray(array, hasIn1, hasIn2, hasIn3, hasIn4, hasOut1, hasOut2)
  }
  def connectArray(array: Array[Array[ssnode]],
                  hasIn1:Boolean, hasIn2:Boolean, 
                  hasIn3:Boolean, hasIn4:Boolean, 
                  hasOut1:Boolean, hasOut2:Boolean) = {
    val row = array.length-1
    val col = array.head.length-1
    apply("numRow", row)("numCol", col)
    // Duplicate array nodes and assigne idx properties
    for (row_idx <- 1 until row; col_idx <- 1 until col){
      if((row_idx%2 == 1) & (col_idx%2 == 1)){
        array(row_idx)(col_idx) = array(row_idx)(col_idx).clone()
        val temp_node = array(row_idx)(col_idx)
        apply(temp_node); temp_node("row_idx", row_idx)("col_idx", col_idx)
      }
      if((row_idx%2 == 0) & (col_idx%2 == 0)){
        array(row_idx)(col_idx) = array(row_idx)(col_idx).clone()
        val temp_node = array(row_idx)(col_idx)
        apply(temp_node); temp_node("row_idx", row_idx)("col_idx", col_idx)
      }
    }
    if(hasIn1){
      array(0)(ceil(col/2).toInt) = array(0)(ceil(col/2).toInt).clone()
      val temp_node = array(0)(ceil(col/2).toInt)
      apply(temp_node); temp_node("row_idx", 0)("col_idx", ceil(col/2).toInt)
    }
    if(hasIn2){
      array(ceil(row/2).toInt)(0) = array(ceil(row/2).toInt)(0).clone()
      val temp_node = array(ceil(row/2).toInt)(0)
      apply(temp_node); temp_node("row_idx", ceil(row/2).toInt)("col_idx", 0)
    }
    if(hasIn3){
      array(0)(ceil(col/2).toInt+1) = array(0)(ceil(col/2).toInt+1).clone()
      val temp_node = array(0)(ceil(col/2).toInt+1)
      apply(temp_node); temp_node("row_idx", 0)("col_idx", ceil(col/2).toInt+1)
    }
    if(hasIn4){
      array(ceil(row/2).toInt+1)(0) = array(ceil(row/2).toInt+1)(0).clone()
      val temp_node = array(ceil(row/2).toInt+1)(0)
      apply(temp_node); temp_node("row_idx", ceil(row/2).toInt+1)("col_idx", 0)
    }

    if(hasOut1){
      array(row)(ceil(col/2).toInt) = array(row)(ceil(col/2).toInt).clone()
      val temp_node = array(row)(ceil(col/2).toInt)
      apply(temp_node); temp_node("row_idx", row)("col_idx", ceil(col/2).toInt)
    }
    if(hasOut2){
      array(ceil(row/2).toInt)(col) = array(ceil(row/2).toInt)(col).clone()
      val temp_node = array(ceil(row/2).toInt)(col)
      apply(temp_node); temp_node("row_idx", ceil(row/2).toInt)("col_idx", col)
    }
    // Traverse
    // println(s"row = ${row}, col = ${col}")
    for (row_idx <- 1 until row; col_idx <- 1 until col){
      // Connect
      if((row_idx%2 == 0) & (col_idx%2 == 0)){
        if(row_idx == 2 || col_idx == 2){
          apply(array(row_idx-1)(col_idx-1) --> array(row_idx)(col_idx))
        }else{
          apply(array(row_idx)(col_idx) --> array(row_idx-1)(col_idx-1))
        }
        apply(array(row_idx)(col_idx) <-> array(row_idx - 1)(col_idx + 1))
        apply(array(row_idx)(col_idx) <-> array(row_idx + 1)(col_idx - 1))
        // println(s"row_idx = ${row_idx}, col_idx = ${col_idx}")
        if(((row_idx+2) == row) & ((col_idx+2) == col)){
          apply(array(row_idx)(col_idx) --> array(row_idx + 1)(col_idx + 1))
          apply(array(row_idx)(col_idx) --> array(row_idx + 1)(col_idx + 1))
        }else{
          apply(array(row_idx)(col_idx) <-> array(row_idx + 1)(col_idx + 1))
        }

      }
    }

    for (row_idx <- 1 until row){
      if(row_idx%2 == 1){
        if(hasIn2){ apply(array(ceil(row/2).toInt)(0) --> array(row_idx)(1)) }
        if(hasIn4){ apply(array(ceil(row/2).toInt+1)(0) --> array(row_idx)(1)) }

        if(hasOut2){ apply(array(row_idx)(col-1) --> array(ceil(row/2).toInt)(col)) }
      }
    }
    for (col_idx <- 1 until col){
      if(col_idx%2 == 1){
        if(hasIn1){ apply(array(0)(ceil(col/2).toInt) --> array(1)(col_idx)) }
        if(hasIn3){ apply(array(0)(ceil(col/2).toInt+1) --> array(1)(col_idx)) }

        if(hasOut1){ apply(array(row-1)(col_idx) --> array(row)(ceil(col/2).toInt)) }
      }
    }

    array
  }

  // BuildTree
  def buildTree(parent:ssnode, depth:Int,
                is_distribute:Boolean):(Seq[ssnode],Seq[sslink])={
    val childs = parent * 2
    parent("depth",depth)
    childs.foreach(c=>c("depth",depth-1))
    // Determine the direction of tree
    val links = if(is_distribute){
      parent |=> childs
    }else{
      parent <=| childs
    }
    // Connect
    if(depth >1){
      val left_childtree = buildTree(childs(0),depth-1,is_distribute)
      val right_childtree = buildTree(childs(1),depth-1,is_distribute)
      (left_childtree._1 union right_childtree._1 :+ parent,
        left_childtree._2 union right_childtree._2 union links)
    }else{
      (childs :+ parent, links)
    }
  }

  // Get Verilog
  def givemeverilog(dir:String):Unit={

  }

  // Post-Process
  def postprocess():Unit={

    val target = if(getPropByKey("target") == "Xilinx"){
      addProp("module_type", "rsat.top.XilinxCGRAFabric")
    }else if(getPropByKey("target") == "Intel"){
      addProp("module_type", "rsat.top.IntelFabric")
    }else{
      addProp("module_type", "rsat.top.DefualtCGRAFabric")
    }

    nodes = nodes.distinct
    links = links.distinct

    // Add inpAddrGen
    for(perInPort <- nodes.filter(node => getValue(node("nodeType")) == "input port")){
      val inpAddrGenNode = new ssnode("inpAddrGen")
      inpAddrGenNode("correlative", perInPort("id"))
      apply(inpAddrGenNode)
      inpAddrGenNode("num_ports", getValue(perInPort("num_ports")))
    }

    for(perOutPort <- nodes.filter(node => getValue(node("nodeType")) == "output port")){
      val outAddrGenNode_rd = new ssnode("outAddrGen_rd")
      outAddrGenNode_rd("correlative", perOutPort("id"))
      outAddrGenNode_rd("num_ports", getValue(perOutPort("num_ports")))
      apply(outAddrGenNode_rd)
      val outAddrGenNode_wr = new ssnode("outAddrGen_wr")
      outAddrGenNode_wr("correlative", perOutPort("id"))
      outAddrGenNode_wr("num_ports", getValue(perOutPort("num_ports")))
      apply(outAddrGenNode_wr)
    }
    nodes = nodes.distinct
    links = links.distinct

    // Nodes post process - assign default
    val default_keys = this.getAllKeys.filter(key=>{
      key.startsWith("Default") || key.startsWith("default")})
    for(node <- nodes){
      for (key <- default_keys){
        val start_sub = {if(key(7)=='_'){8}else{7}}
        val true_key = key.substring(start_sub)
        val default_value = getPropByKey(key)
        if(!node.has(true_key)){
          node(true_key,default_value)
        }
      }
      node("num_node", nodes.length)
    }

    // final post process
    nodes.foreach(_.postprocess())

    val allInpNodes = nodes.filter(node => getValue(node("nodeType")) == "input port")
    val allOutNodes = nodes.filter(node => getValue(node("nodeType")) == "output port")
    val allOutAddrGenRdNodes = nodes.filter(node => getValue(node("nodeType")) == "outAddrGen_rd")
    val allOutAddrGenWrNodes = nodes.filter(node => getValue(node("nodeType")) == "outAddrGen_wr")
    val allInpAddrGenNodes = nodes.filter(node => getValue(node("nodeType")) == "inpAddrGen")
    
    if(allInpNodes.length == 1){
      apply("hasIn1", true)
      apply("hasIn2", false)
      apply("hasIn3", false)
      apply("hasIn4", false)
      apply("In1Port", getValue(allInpNodes(0)("num_output")))
      val in1AddrGenNode = allInpAddrGenNodes.filter(node => getValue(node("correlative")) == getValue(allInpNodes(0)("id")))
      apply("In1", getValue(allInpNodes(0)("id")))
      apply("In1AddrGen", getValue(in1AddrGenNode(0)("id")))
    }else if(allInpNodes.length == 2){
      apply("hasIn1", true)
      apply("hasIn2", true)
      apply("hasIn3", false)
      apply("hasIn4", false)
      apply("In1Port", getValue(allInpNodes(0)("num_output")))
      apply("In2Port", getValue(allInpNodes(1)("num_output")))
      val in1AddrGenNode = allInpAddrGenNodes.filter(node => getValue(node("correlative")) == getValue(allInpNodes(0)("id")))
      val in2AddrGenNode = allInpAddrGenNodes.filter(node => getValue(node("correlative")) == getValue(allInpNodes(1)("id")))
      apply("In1", getValue(allInpNodes(0)("id")))
      apply("In1AddrGen", getValue(in1AddrGenNode(0)("id")))
      apply("In2", getValue(allInpNodes(1)("id")))
      apply("In2AddrGen", getValue(in2AddrGenNode(0)("id")))
    }else if(allInpNodes.length == 3){
      apply("hasIn1", true)
      apply("hasIn2", true)
      apply("hasIn3", true)
      apply("hasIn4", false)
      apply("In1Port", getValue(allInpNodes(0)("num_output")))
      apply("In2Port", getValue(allInpNodes(1)("num_output")))
      apply("In3Port", getValue(allInpNodes(2)("num_output")))
      val in1AddrGenNode = allInpAddrGenNodes.filter(node => getValue(node("correlative")) == getValue(allInpNodes(0)("id")))
      val in2AddrGenNode = allInpAddrGenNodes.filter(node => getValue(node("correlative")) == getValue(allInpNodes(1)("id")))
      val in3AddrGenNode = allInpAddrGenNodes.filter(node => getValue(node("correlative")) == getValue(allInpNodes(2)("id")))
      apply("In1", getValue(allInpNodes(0)("id")))
      apply("In1AddrGen", getValue(in1AddrGenNode(0)("id")))
      apply("In2", getValue(allInpNodes(1)("id")))
      apply("In2AddrGen", getValue(in2AddrGenNode(0)("id")))
      apply("In3", getValue(allInpNodes(2)("id")))
      apply("In3AddrGen", getValue(in3AddrGenNode(0)("id")))
    }else if(allInpNodes.length == 3){
      apply("hasIn1", true)
      apply("hasIn2", true)
      apply("hasIn3", true)
      apply("hasIn4", true)
      apply("In1Port", getValue(allInpNodes(0)("num_output")))
      apply("In2Port", getValue(allInpNodes(1)("num_output")))
      apply("In3Port", getValue(allInpNodes(2)("num_output")))
      apply("In4Port", getValue(allInpNodes(3)("num_output")))
      val in1AddrGenNode = allInpAddrGenNodes.filter(node => getValue(node("correlative")) == getValue(allInpNodes(0)("id")))
      val in2AddrGenNode = allInpAddrGenNodes.filter(node => getValue(node("correlative")) == getValue(allInpNodes(1)("id")))
      val in3AddrGenNode = allInpAddrGenNodes.filter(node => getValue(node("correlative")) == getValue(allInpNodes(2)("id")))
      val in4AddrGenNode = allInpAddrGenNodes.filter(node => getValue(node("correlative")) == getValue(allInpNodes(3)("id")))
      apply("In1", getValue(allInpNodes(0)("id")))
      apply("In1AddrGen", getValue(in1AddrGenNode(0)("id")))
      apply("In2", getValue(allInpNodes(1)("id")))
      apply("In2AddrGen", getValue(in2AddrGenNode(0)("id")))
      apply("In3", getValue(allInpNodes(2)("id")))
      apply("In3AddrGen", getValue(in3AddrGenNode(0)("id")))
      apply("In4", getValue(allInpNodes(3)("id")))
      apply("In4AddrGen", getValue(in4AddrGenNode(0)("id")))
    }

    if(allOutNodes.length == 1){
      apply("hasOut1", true)    
      apply("Out1Port", getValue(allOutNodes(0)("num_input"))) 
      val out1AddrGenRdNode = allOutAddrGenRdNodes.filter(node => getValue(node("correlative")) == getValue(allOutNodes(0)("id")))
      val out1AddrGenWrNode = allOutAddrGenWrNodes.filter(node => getValue(node("correlative")) == getValue(allOutNodes(0)("id")))
      apply("Out1", getValue(allOutNodes(0)("id")))
      apply("Out1AddrGen_rd", getValue(out1AddrGenRdNode(0)("id")))
      apply("Out1AddrGen_wr", getValue(out1AddrGenWrNode(0)("id")))
    }else if(allOutNodes.length == 2){
      apply("hasOut1", true)
      apply("hasOut2", true)
      apply("Out1Port", getValue(allOutNodes(0)("num_input")))  
      apply("Out2Port", getValue(allOutNodes(1)("num_input"))) 
      val out1AddrGenRdNode = allOutAddrGenRdNodes.filter(node => getValue(node("correlative")) == getValue(allOutNodes(0)("id")))
      val out1AddrGenWrNode = allOutAddrGenWrNodes.filter(node => getValue(node("correlative")) == getValue(allOutNodes(0)("id")))
      val out2AddrGenRdNode = allOutAddrGenRdNodes.filter(node => getValue(node("correlative")) == getValue(allOutNodes(1)("id")))
      val out2AddrGenWrNode = allOutAddrGenWrNodes.filter(node => getValue(node("correlative")) == getValue(allOutNodes(1)("id")))
      apply("Out1", getValue(allOutNodes(0)("id")))
      apply("Out1AddrGen_rd", getValue(out1AddrGenRdNode(0)("id")))
      apply("Out1AddrGen_wr", getValue(out1AddrGenWrNode(0)("id")))      
      apply("Out2", getValue(allOutNodes(1)("id")))
      apply("Out2AddrGen_rd", getValue(out2AddrGenRdNode(0)("id")))
      apply("Out2AddrGen_wr", getValue(out2AddrGenWrNode(0)("id")))
    }
    for(node <- nodes){
      if(getValue(node("nodeType")) == "outAddrGen"){
        node("num_ports", getValue(node("num_input")))
      }
      if(getValue(node("nodeType")) == "inpAddrGen"){
        node("num_ports", getValue(node("num_output")))
      }
      if(getValue(node("nodeType")) == "output port"){
        node("num_ports", getValue(node("num_output")))
      }
    }
    // Links post process
    links.foreach(_.postprocess()) // final post process
  }
}
