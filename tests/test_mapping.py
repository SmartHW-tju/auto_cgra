
from rsat.mapping.utils import *
from rsat.mapping.graph import *
from rsat.mapping.arch import *
from rsat.mapping.protocols import *
from rsat.mapping.Application import *
from rsat.mapping.route import *

import networkx as nx

def testArch(): 
    archfile = "/home/mprl/fpga/wzz/auto_cgra/IR/fullmesh.json"
    arch = Arch(archfile)
    coords  = arch.getCoords()
    # print(coords)
    simple = arch.top().graphAbsSimple()
    graph = simple.toNX()
    all_paths = dict(nx.all_pairs_shortest_path(graph))
    # print(all_paths["PE_13.reg_5"]["PE_13.reg_7"])
    print(arch.nodeDist())
    with open("./tmp/fullmesh.txt", "w") as fout: 
        fout.write(arch.top().dumpgraphAbsSimple())

def testApp():
    appfile = "./compute.dot"
    app = Application(appfile, None)
    print(app.getRRGConstraint())
    print("compt: ", app.compat())
    print(app.getDAG().topologic())
    print(list(nx.topological_sort(app.getDAG().toNX())))
    with open("./tmp/load.txt", "w") as fout: 
        fout.write(app.dumpGraph())


def _getCoords(dfg, placement, coords):
    coords_delter = []
    for fr in dfg.vertices().keys(): 
        for net in dfg.netsOut(fr): 
            for to in net.to(): 
                frSplited = fr.split(".")
                toSplited = to.split(".")
                frFU = placement[frSplited[0]]
                toFU = placement[toSplited[0]]
                        
                x1, y1 = coords[frFU]
                x2, y2 = coords[toFU]
                delter = abs(x1 - x2) + abs(y1 - y2)
                        
                if not (frSplited[0] == to or toSplited[0] == fr): 
                    coords_delter.append(delter)
                else: 
                    assert len(frSplited) == 1 or len(toSplited) == 1
    return coords_delter

       
if __name__ == "__main__": 
    testArch()
    testApp()
    # testRoote()