package rsat.mem.module

import scala.math._
import chisel3._
import chisel3.util._
import chiseltest._
import org.scalatest.flatspec.AnyFlatSpec

class addr_gen_model(nIter: Int, address_width: Int){
    private val _iterator_support: Int = nIter
    private val _address_width: Int = address_width 

    private var _starting_addr: Int = 0
    private var _dimensionality: Int = 0

    var address: Int = 0

    private var _ranges = new Array[Int](_iterator_support)

    private var _strides = new Array[Int](_iterator_support)

    private var _dim_cnts = new Array[Int](_iterator_support)
    var update_curr = false

    def set_config(ranges:List[Int], strides:List[Int], starting_addr:Int, dimensionality:Int){
        for(i <- 0 until dimensionality){
            _ranges(i) = ranges(i)
            _strides(i) = strides(i)
        }
        _starting_addr = starting_addr
        _dimensionality = dimensionality
    }

    def step(){
        for(i <- 0 until _dimensionality){
            if(i == 0){
                update_curr =true
            }
            if(update_curr){
                _dim_cnts(i) = _dim_cnts(i) + 1
                if(_dim_cnts(i) == _ranges(i)){
                    _dim_cnts(i) = 0
                }
            }
        }
        address = _starting_addr
        for(i <- 0 until _dimensionality){
            var offset =_dim_cnts(i) * _strides(i)
            address += offset
        }
    }

}

class TestAddrGen extends AnyFlatSpec with ChiselScalatestTester {


    private val nIter: Int = 6
    private val addrWidth: Int = 16
    val model = new addr_gen_model(nIter, addrWidth)

    model.set_config(ranges=List(3,3,3), strides=List(1,3,9), starting_addr=0, dimensionality=3)

  "AddrGen" should "pass" in {
    test(new AddrGen(nIter, addrWidth)) { dut =>
    
    
    dut.io.mux_sel.poke(0.U)
    dut.io.restart.poke(false.B)
    dut.io.flush.poke(false.B)
    dut.io.start_addr.poke(0.U)
    dut.io.step.poke(false.B)

    dut.io.strides(0).poke(1.U)
    dut.io.strides(1).poke(3.U)
    dut.io.strides(2).poke(9.U)

    dut.clock.step(5)

    dut.io.step.poke(true.B)
    
    for(i <- 1 until 100){
        if(i%9 == 0){
            dut.io.mux_sel.poke(2.U)
        }else{
            if(i%3 == 0){
                dut.io.mux_sel.poke(1.U)
            }else{
                dut.io.mux_sel.poke(0.U)
            }
        }
        dut.clock.step(1) 
        model.step()
        // println(model.address)
    }
}
}
}

// // addertest.scala
// object AddrTestGen extends App {
//   chisel3.iotesters.Driver.execute(args, () => new AddrGen(6,16))(c => new AdderTest(c))
// }