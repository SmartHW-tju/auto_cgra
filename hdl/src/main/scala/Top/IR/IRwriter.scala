package rsat.IR

import java.io._
import java.util

import org.yaml.snakeyaml.Yaml

import scala.collection.JavaConverters._
import scala.collection.mutable

object IRwriter {
  def writeCgra(c:mutable.Map[String,Any], filename:String) = {

    val jMap = new util.HashMap[String, String]()

    // convert the java map to a scala map
    val sMap = jMap.asScala

    val yaml = new Yaml
    val output = yaml.dump(jMap)
    System.out.println(output)

    val pw = new PrintWriter(new File(filename))
    pw.write(output)
    pw.close
  }
}
