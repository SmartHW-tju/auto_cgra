package unittest.util

import scala.util.Random
import scala.math.pow

class RandomArray(val len: Int, val bits: Int, val r: Random) {
  if (bits < 1) throw new IllegalArgumentException ("bits should be greater than 1")

  def any : Array[Int] = {
    return Array.fill(len) { r.nextInt(pow(2, bits).toInt) - pow(2, bits-1).toInt }
  }

  def positive : Array[Int] = {
    return Array.fill(len) { r.nextInt(pow(2, bits-1).toInt) }
  }

  def negative : Array[Int] = {
    return Array.fill(len) { 0 - r.nextInt(pow(2, bits-1).toInt) }
  }
}
