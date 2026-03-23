import sys 
import time
import json
from rsat.mapping.schedule import *
from rsat.mapping.place import *
from rsat.mapping.route import *
from rsat.mapping.arch import *
from rsat.mapping.Application import *
from rsat.mapping.utils import *

if __name__ == "__main__": 
    
    dfgfile = "./tmp/compute.dot"
    rrgConsfile = "./tmp/rrg_constraint.txt"
    archfile = "/home/mprl/fpga/wzz/auto_cgra/IR/fullmesh.json"

    verbose = False
    # if len(sys.argv) > 4: 
    #     verbose = True
        
    app     = Application(dfgfile, rrgConsfile)
    arch    = Arch(archfile)
    dfg     = app.getDAG()
    compat  = app.compat()
    rrg_constraint = app.getRRGConstraint()
    rrg     = arch.getRRG()
    coords  = arch.getCoords()
    print("rrg_constraint: {}".format(rrg_constraint))
    print(dfg.topologic())
    
    with open("./tmp/single.txt", "w") as fout: 
        fout.write(app.dumpGraph())

    _placer = AnnealingPlacer(arch, silent=True)
    start  = time.perf_counter()
    pr = [['op1', 'op0'], ['op3', 'op2'], ['op5', 'op4'], ['op7', 'op6']]
    placement, routing = _placer.place(dfg, compat, pr, fixed=rrg_constraint,  random_chiose=False, Preload=['C_0_0', 'C_0_1', 'C_1_0', 'C_1_1'])
    mapping_info = _placer.getCfgInfo()
    end  = time.perf_counter()
    print("Time: %.3fs" % (end-start)) 
    print("placement:")
    print(dict2str(placement))
    print("routing:")
    print(dict2str(routing))
    # print(dict2str(mapping_info))
    for _, attr in mapping_info.items(): 
        attr.dump()
    if len(placement) > 0: 
        print("Succeed")
        exit(0)
    else: 
        print("Failed")
        exit(1)
