package rsat.mem.module
import chisel3._
import chisel3.util._

/**
* @param nIter 
* @param addrWidth 
*/
class ForLoop(nIter:Int,
              addrWidth:Int) extends Module{
    
    private val mus_sel_bits = log2Ceil(nIter+1)
    // create IO
    val io = IO(new Bundle{
        val range = Input(Vec(nIter, UInt(addrWidth.W)))
        val dimensionality = Input(UInt(mus_sel_bits.W))
        val step = Input(Bool())
        val flush = Input(Bool())
        val mux_sel = Output(UInt(mus_sel_bits.W))
        val restart = Output(Bool()) 
    })
    
    val range = io.range
    val dimensionality = io.dimensionality

    val mux_sel = Wire(UInt(mus_sel_bits.W))
    val done:UInt = Wire(UInt(1.W))

    io.mux_sel := mux_sel

    val dim_counter = RegInit(VecInit(Seq.fill(nIter)(0.U(addrWidth.W))))

    val clear = Wire(Vec(nIter, Bool()))
    val inc = Wire(Vec(nIter, Bool()))

    val max_value = RegInit(VecInit(Seq.fill(nIter)(false.B)))

    val maxed_value: UInt = (dim_counter(mux_sel) === range(mux_sel)) && inc(mux_sel)

    // val done_reg = RegNext(!done)
    io.restart :=  (!done) && io.step 

    val inced_cnt:UInt = WireInit(0.U(addrWidth.W))

    inced_cnt := dim_counter(mux_sel) + 1.U 
    

    val done_sel = Wire(UInt((1 + mus_sel_bits).W))

    done_sel := (0 until nIter).foldLeft(Cat(0.U(1.W), 0.U(mus_sel_bits.W)))((p, index) =>
        Mux(!p(mus_sel_bits) && !max_value(index) && (index.U < dimensionality), Cat(1.U(1.W), index.U(mus_sel_bits.W)), p))

    done := done_sel(mus_sel_bits)
    mux_sel := done_sel(mus_sel_bits-1, 0)

    for(i<-0 until nIter){
        clear(i) := Mux((!done || (i.U < mux_sel)) && io.step, true.B, false.B)
    }

    inc(0) := io.step && (0.U < dimensionality)
    for(i <- 1 until nIter){
        inc(i) := Mux((i.U === mux_sel) && (i.U < dimensionality) && io.step, true.B, false.B)
    }

    for(i<-0 until nIter){
        when(io.flush){
            dim_counter(i) := 0.U
        }.otherwise{
            when(clear(i)){
                dim_counter(i) := 0.U
            }.elsewhen(inc(i)){
                dim_counter(i) := inced_cnt
            }
        }
    }
    for(i<-0 until nIter){
        when(io.flush){
            max_value(i) := 0.U
        }.otherwise{
            when(clear(i)){
                max_value(i) := 0.U
            }.elsewhen(inc(i)){
                max_value(i) := maxed_value
            }
        }
    }

}

object GenForLoop extends App{
  (new chisel3.stage.ChiselStage).emitSystemVerilog(new ForLoop(6,8))
}