import json

import rsat.mapping.utils as utils
from rsat.mapping.utils import Base
from rsat.mapping.protocols import *
import networkx as nx
from networkx.algorithms import isomorphism as iso
from networkx.algorithms import clique
from rsat.mapping.utils import *

class Arch(Base): 
    def __init__(self, filename = None): 
        self._filename     = filename

        self._archRaw      = None
        self._pesRaw       = None
        self._switchesRaw  = None
        self._inportsRaw   = None
        self._outputsRaw   = None

        self._arch      = None
        self._pes        = None
        self._inports   = None
        self._outputs   = None

        self._readArch()
        self._parsePEs()
        self._parseSwitchs()
        self._parseInports()
        self._parseOutports()
        self._parseTop()
        self._getRRG()
        self._parseAddrGen()

    def getPE(self, name): 
        return self._pes[name] if name in self._pes else None

    def getSwitch(self, name):
        return self._switchs[name] if name in self._switchs else None

    def arch(self): 
        return self._arch

    def pes(self): 
        return self._pes

    def inports(self): 
        return self._inports

    def outports(self): 
        return self._outputs

    def switches(self): 
        return self._switches

    def top(self): 
        return self._top

    def getRRG(self): 
        return self._top.graph()
    
    def getSimpleRRG(self):
        return self._top.graphAbsSimple()

    def getCoords(self):
        return self._top.coords()

    def getInstruction(self):
        return self._top.get_instructions()

    def fus(self): 
        return self._fusInfo

    # @timethis
    def _readArch(self): 
        self._archRaw = None
        with open(self._filename, "r") as fin: 
            content = fin.read()
            assert self._filename[-5:-1] == '.jso'
            self._archRaw = json.loads(content)
        self._pesRaw = []
        self._switchesRaw = []
        self._inportsRaw = []
        self._outputsRaw = []
        self._inportAddrRaw = []
        self._outportRdAddrRaw = []
        self._outportWrAddrRaw = []
        
        self._mini_pe_id = 0x7fffffff
        nodes = self._archRaw["nodes"]
        for node in nodes:
            if node["nodeType"] == "processing element":
                self._mini_pe_id = min(self._mini_pe_id, int(node["id"]))
                self._pesRaw.append(node)
            elif node["nodeType"] == "switch":
                self._switchesRaw.append(node)
            elif node["nodeType"] == "input port":
                self._inportsRaw.append(node)
            elif node["nodeType"] == "output port":
                self._outputsRaw.append(node)
            elif node["nodeType"] == "inpAddrGen":
                self._inportAddrRaw.append(node)
            elif node["nodeType"] == "outAddrGen_rd":
                self._outportRdAddrRaw.append(node)
            elif node["nodeType"] == "outAddrGen_wr":
                self._outportWrAddrRaw.append(node)
    # @timethis    
    def _parsePEs(self): 
        infos = self._pesRaw
        self._pes = {}
        for node in infos: 
            name = str("PE_"+str(node["id"]))
            self._pes[name] = PE(node)
            
    # @timethis
    def _parseSwitchs(self): 
        infos = self._switchesRaw
        self._switchs = {}
        for node in infos: 
            name = str("SW_"+str(node["id"]))
            self._switchs[name] = Switch(node)
            
    # @timethis
    def _parseAddrGen(self):
        infos = self._inportAddrRaw
        for node in infos: 
            correlative = node["correlative"]
            id = node["id"]
            dim = node["max_dim"]
            mask_bits = node["mask_bits"]
            addr_width = node["addr_width"]
            config_width = node["config_width"]
            name = str("InPort_"+str(correlative))
            cyc_int_bit = node["cyc_int_bit"]
            cyc_decimal_bit = node["cyc_decimal_bit"]
            self._inports[name].addAddrGen(id, dim, mask_bits, addr_width, config_width, cyc_int_bit, cyc_decimal_bit, False)
        
        infos = self._outportRdAddrRaw
        for node in infos: 
            correlative = node["correlative"]
            id = node["id"]
            dim = node["max_dim"]
            mask_bits = node["mask_bits"]
            addr_width = node["addr_width"]
            config_width = node["config_width"]
            name = str("OutPort_"+str(correlative))
            cyc_int_bit = node["cyc_int_bit"]
            cyc_decimal_bit = node["cyc_decimal_bit"]
            self._outputs[name].addAddrGen(id, dim, mask_bits, addr_width, config_width, cyc_int_bit, cyc_decimal_bit, False)

        infos = self._outportWrAddrRaw
        for node in infos: 
            correlative = node["correlative"]
            id = node["id"]
            dim = node["max_dim"]
            mask_bits = node["mask_bits"]
            addr_width = node["addr_width"]
            config_width = node["config_width"]
            name = str("OutPort_"+str(correlative))
            cyc_int_bit = node["cyc_int_bit"]
            cyc_decimal_bit = node["cyc_decimal_bit"]
            self._outputs[name].addAddrGen(id, dim, mask_bits, addr_width, config_width, cyc_int_bit, cyc_decimal_bit, True)
            
    # @timethis        
    def _parseInports(self): 
        infos = self._inportsRaw
        self._inports = {}
        for node in infos: 
            name = str("InPort_"+str(node["id"]))
            self._inports[name] = Port("InPort", node)
            
    # @timethis       
    def _parseOutports(self): 
        infos = self._outputsRaw
        self._outputs = {}
        for node in infos: 
            name = str("OutPort_"+str(node["id"]))
            self._outputs[name] = Port("OutPort", node)
            
    def _getRRG(self): 
        self._rrg = self._top.graphAbs().info()
        
    def _parseTop(self): 
        self._top = Top(self._archRaw["module_type"], self._archRaw)

    def info(self): 
        result = ""
        for name in self._pes.keys(): 
            result += self._pes[name].info() + "\n"
        result += "\n"
        for name in self._switches.keys(): 
            result += self._switches[name].info() + "\n"
        result += "\n"
        for name in self._inports.keys(): 
            result += self._inports[name].info() + "\n"
        for name in self._outputs.keys(): 
            result += self._outputs[name].info() + "\n"
        result += "\n"
        return result

    def pePort(self):
        _pePort = dict()
        for peName, pe in self._pes.items():
            _pePort[peName] = dict()
            _pePort[peName]["in"] = len(pe.inputs())
            _pePort[peName]["out"] = len(pe.outputs())
        return _pePort

    # calculate the shortest path among ADG nodes
    
    # @timethis
    def nodeDist(self):
        rrg = self._top.graphAbsSimple()
        rrg.dump("./tmp/simple_rrg.txt")
        inf = 0x7fffffff
        graph = rrg.toNX()
        all_paths = dict(nx.all_pairs_shortest_path(graph))
        # print(all_paths)
        node_dist = {}
        for iname, _ in rrg.vertices().items():
            for jname, _ in rrg.vertices().items():
                if iname == jname:
                    node_dist[(iname, jname)] = 0
                else:
                    try:
                        node_dist[(iname, jname)] = len(all_paths[iname][jname])
                    except:
                        node_dist[(iname, jname)] = inf
        # print(node_dist)
        return node_dist
    # def nodeDist(self):
    #     rrg = self._top.graphAbsSimple()
    #     inf = 0x7fffffff
    #     node_dist = {}
    #     for iname, _ in rrg.vertices().items():
    #         node_dist[(iname, iname)] = 0
    #         for jname, _ in rrg.vertices().items():
    #             if iname != jname:
    #                 try:
    #                     path_length = nx.shortest_path_length(rrg.toNX(), iname, jname)
    #                     node_dist[(iname, jname)] = path_length
    #                 except nx.NetworkXNoPath:
    #                     node_dist[(iname, jname)] = inf
    #     return node_dist
    
    def get_input_sw(self):
        input_sw = []
        for iname, _ in self._inports.items():
            for net_1 in self._top.graphAbs().netsOut(iname):
                for net in self._top.graphAbs().netsOut(net_1.to()[0]):
                    input_sw.append(net.to()[0])
        return input_sw
    
    def get_output_sw(self):
        output_sw = []
        for oname, _ in self._outputs.items():
            for net_1 in self._top.graphAbs().netsIn(oname):
                for net in self._top.graphAbs().netsIn(net_1.fr()):
                    output_sw.append(net.fr())
        return output_sw

    def get_min_pe_id(self):
        return self._mini_pe_id
    
    def get_port_bank(self):
        return self._top._port_mem_bank