package unittest.util

import scala.math.pow

object helper {
  def getMask(bits: Int) : Long = {
    if (bits <= 0) throw new IllegalArgumentException ("bits should be greater than 0")
    return (pow(2, bits) - 1).toLong
  }
}