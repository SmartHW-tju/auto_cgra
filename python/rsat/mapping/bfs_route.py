import networkx as nx
from networkx.algorithms import isomorphism as iso
from networkx.algorithms import clique
import random
from collections import OrderedDict, namedtuple
import concurrent.futures
from multiprocessing import Pool, Manager
from rsat.mapping.utils import *
import heapq

import rsat.mapping.utils as utils
from rsat.mapping.utils import Base, timethis
from rsat.mapping.graph import HyperGraph
from rsat.mapping.protocols import *
from rsat.mapping.AdgAttr import AdgAttrPQ, AdgNetAttrElem, SWAttrSet, SWAdgAttrElem, AdgRoutePath, EdgePassAttr, ADGNodeAttr, SWAttrConfigQueue, SWAttrConfigElem
from rsat.logger import LOG, LOGP
import multiprocessing
from queue import PriorityQueue


import sys
import re

HEURISTIC_DISCOUNT = 2

def getNodeAndPort(node):
    if node[0:2] == "In":
        nodeSplited = node.split(".")
        return nodeSplited[0], nodeSplited[1]
    elif node[0:3] == "Out":
        nodeSplited = node.split(".")
        return nodeSplited[0], nodeSplited[1]
    elif node[0:2] == "SW":
        nodeSplited = node.split(".")
        return nodeSplited[0], nodeSplited[1]
    elif node[0:2] == "PE":
        nodeSplited = node.split(".")
        if len(nodeSplited) < 3:
            return nodeSplited[0], nodeSplited[1]
        else:
            return nodeSplited[0], nodeSplited[1], nodeSplited[2]
    else:
        assert False, "{} is not avaliable".format(node)

def isInPort(port):
    if port[0:1] == "in":
        return True
    else:
        return False

def get_SW_in_port_num(port):
    if port[0:2] == "in":
        pattern = r"(in)(\d+)"
        match = re.search(pattern, port)
        assert match
        num = match.group(2)
        return int(num)
    elif port[0:3] == "out":
        pattern = r"(out)(\d+)"
        match = re.search(pattern, port)
        assert match
        num = match.group(2)
        return int(num)
    else:
        raise Exception("Invalid port name")

class BFSRouter(Base): 

    _MAXNUM = 16
    _MAXLEN = 64

    def __init__(self, RRG, inPortSW, outPortSW, use_astar=False): 
        self._RRG = RRG
        self._inPortSw = inPortSW
        self._outPortSw = outPortSW
        self._DFG = None
        self._placement = None
        self._mappingDFG = None
        self._adgNodeTimePaths = dict()
        self._RRG.dump("./tmp/rrg.txt")
        self._cache_line_size = 1
        self._fixed = {}
        # the DFG information of each occupied ADG node
        self._adgNodeAttr = {} # int:ADGNodeAttr
        self._trace_adgNodeAttr = {}
        
        self._forwardCheckQueuq = AdgAttrPQ()
        self._trace_forwardCheckQueuq = AdgAttrPQ()
        
        self._backwardCheckQueuq = AdgAttrPQ()
        self._trace_backwardCheckQueuq = AdgAttrPQ()
        
        self._sw_config_info = {}
        self._trace_sw_config_info = {}
        
        self._sw_config_reg = {}
        self._trace_sw_config_reg = {}
        
        self._adgNodeDict = None
        
        self.use_astar = use_astar
        
        self._output_preload = False
        # self._sw_to_outport_port = set()
        # for net in self._top.graphAbs().netsOut(oname):
        #         output_sw.append(net.fr())
        # for node in self._outPortSw:
        #     for net in self._RRG.netsOut(node):
        #         to = net.to()[0]
        #         if "OutPort" in to:
        #             self._sw_to_outport_port.add(net.fr())

    #  if this input port of this ADG node is used
    def isAdgNodeInPortUsed(self, node, portIdx):
        if node not in self._adgNodeAttr:
            return False
        satus = self._adgNodeAttr[node].inPortUsed.get(portIdx, False)
        return satus
    
    def isAdgNodeOutPortUsed(self, node, portIdx):
        if node not in self._adgNodeAttr:
            return False
        satus = self._adgNodeAttr[node].outPortUsed.get(portIdx, False)
        return satus
    
    def get_logic_time(self, dfgEdge):
        fr = dfgEdge.fr()
        to = dfgEdge.to()[0]
        logic_time = self.logic_start_time[fr]
        if fr[0:2] == "IN":
            logic_time = self.logic_start_time[to]
        return logic_time


    # @timethis
    def adgNodeAttrUpdate(self, result, restart=False):
        
        edge = result.dfg_edge
        path = result.route_path
        logic_time = self.get_logic_time(edge)
        
        # print("edge: {} -> {}, path: {}".format(edge.fr(), edge.to()[0], path))        
        def add_pq(src, dst, arrived_time):
            self._forwardCheckQueuq.put(AdgNetAttrElem(src, dst, logic_time, arrived_time, edge))
        
        def add_set(src, dst, arrived_time):
            src_ = src.split(".")
            dst_ = dst.split(".")
            if src_[0] == dst_[0]:
                if not src_[0] in self._sw_config_reg:
                    self._sw_config_reg[src_[0]] = SWAttrSet()
                self._sw_config_reg[src_[0]].addElem(SWAdgAttrElem(src, dst, logic_time, arrived_time))
        
        def updateTime(curr_time, src, dst):
            for net in self._RRG.netsIn(dst):
                if src == net.fr():
                    curr_time += net.attrs()["latency"]
                    break
            
            return curr_time
        
        
        if (hash((edge.fr(), edge.to()[0])) in self._adgNodeTimePaths) & (not restart):
            return True

        self._adgNodeTimePaths[result.__hash__()] = result
        route_link = len(path)
        idx = 0
        curr_time = 0
        curr_node = None
        iter = 0
        while idx < route_link:
            if iter > BFSRouter._MAXLEN:
                return False
            iter += 1
                
            elem = path[idx]
            
            if "InPort" in elem:
                curr_time = 0
                inport_name, port = getNodeAndPort(elem)
                if inport_name not in self._adgNodeAttr:
                    self._adgNodeAttr[inport_name] = ADGNodeAttr()
                self._adgNodeAttr[inport_name].AddAttr(adgNode = inport_name, 
                                                       EdgePassAttr = [EdgePassAttr(port, None, edge, 0, logic_time=logic_time)], 
                                                       inPortUsed = {port:True}, 
                                                       outPortUsed = {})
                curr_node = elem
                idx += 1
            elif "OutPort" in elem:
                if "INPUT" in edge.fr():
                    curr_time = 0
                outport_name, port = getNodeAndPort(elem)
                if outport_name not in self._adgNodeAttr:
                    self._adgNodeAttr[outport_name] = ADGNodeAttr()
                self._adgNodeAttr[outport_name].AddAttr(outport_name, 
                                                            [EdgePassAttr(None, port, edge, curr_time, logic_time=logic_time)], 
                                                            {}, 
                                                            {port:True})
                curr_node = elem
                idx += 1
            elif "SW" in elem:
                src_sw, src_port = getNodeAndPort(path[idx])
                dst_sw, dst_port = getNodeAndPort(path[idx+1])
                assert src_sw == dst_sw
                    
                if src_sw not in self._adgNodeAttr:
                    self._adgNodeAttr[src_sw] = ADGNodeAttr()
                    sw_config_reg = self._RRG.vertex(path[idx]).attr("config_reg")
                    self._sw_config_info[src_sw] = SWAttrConfigQueue(src_sw, sw_config_reg, output_is_preload=self._output_preload)
                    
                curr_time = updateTime(curr_time, curr_node, elem)
                    
                if idx-1 >= 0:
                    add_pq(path[idx-1], path[idx], curr_time)
                    add_set(path[idx-1], path[idx], curr_time)
                add_pq(path[idx], path[idx+1], curr_time +1)
                add_set(path[idx], path[idx+1], curr_time +1)
                
                self._adgNodeAttr[src_sw].AddAttr(adgNode = src_sw, 
                                                  EdgePassAttr =[EdgePassAttr((curr_node, src_port, curr_time), dst_port, edge, curr_time, logic_time=logic_time)], 
                                                  inPortUsed = {src_port:True}, 
                                                  outPortUsed = {dst_port:True})
                self._sw_config_info[src_sw].AddAttr(SWAttrConfigElem(src=src_port, 
                                                                      dst=dst_port, 
                                                                      time=curr_time, 
                                                                      dfgedge=edge, 
                                                                      logic_time=logic_time,
                                                                      exe_logic_time=logic_time))
                
                curr_node = path[idx+1]
                curr_time += 1 # switch latency
                idx += 2
            elif "PE" in elem:
                splited = elem.split(".")
                if len(splited)<3:
                    # PE_x.in
                    node_pe, pe_op = getNodeAndPort(elem)
                    if node_pe not in self._adgNodeAttr:
                        self._adgNodeAttr[node_pe] = ADGNodeAttr()
                    if "in" in pe_op:
                        curr_time = updateTime(curr_time, curr_node, elem)
                        if idx-1 >= 0:
                            add_pq(path[idx-1], path[idx], curr_time)
                        self._adgNodeAttr[node_pe].AddAttr(node_pe, 
                                                                [], 
                                                                {pe_op:True},
                                                                {})
                        curr_node = elem
                        idx += 1
                    elif "out" in pe_op:
                        if self.isPreload:
                            curr_time = updateTime(curr_time, curr_node, elem)
                            add_pq(path[idx-1], path[idx], curr_time)
                            before_node_pe, before_pe_op, _ = getNodeAndPort(curr_node)
                            if before_node_pe in self._adgNodeAttr:
                                nodeAttr = self._adgNodeAttr[before_node_pe]
                                for i in range(len(nodeAttr.edgePass)):
                                    edgeattr = nodeAttr.edgePass[i]
                                    if edgeattr.operator == before_pe_op:
                                        if edgeattr.dstPort is None:
                                            self._adgNodeAttr[before_node_pe].edgePass[i].dstPort = []
                                        self._adgNodeAttr[before_node_pe].edgePass[i].dstPort += [pe_op]
                                        self._adgNodeAttr[node_pe].AddAttr(adgNode = node_pe, 
                                                                           EdgePassAttr = [], 
                                                                           inPortUsed = {}, 
                                                                           outPortUsed = {pe_op:True})
                                        curr_node = path[idx]
                                        idx += 1
                                        break
                            else:
                                return False
                        else:
                            forward_node = path[idx-1]
                            forward_node_splited = forward_node.split(".")
                            if len(forward_node_splited) == 3:
                                assert forward_node_splited[0] == node_pe
                                forward_node_op = forward_node_splited[1]
                                forward_node_attr, forward_index = self._adgNodeAttr[node_pe].getPENodeOpAttr(forward_node_op)
                                if forward_node_attr:
                                    forward_node_out_port = forward_node_attr.dstPort
                                    if forward_node_out_port:
                                        forward_node_out_port_reg = [element for element in forward_node_out_port if "reg" in element]
                                        if len(forward_node_out_port_reg) > 0:
                                            src_port = forward_node_out_port_reg[0]
                                            # curr_time = updateTime(curr_time, curr_node, elem)
                                            if forward_node_attr.is_RegToOut:
                                                curr_time = forward_node_attr.correlative_time
                                            else:
                                                self._adgNodeAttr[node_pe].edgePass[forward_index].is_RegToOut = True

                                            curr_time += self._RRG.vertex(node_pe+"."+"Pass").attrs()["latency"] + self._RRG.vertex(node_pe+"."+src_port).attrs()["latency"]*3
                                            self._adgNodeAttr[node_pe].AddAttr(node_pe, 
                                                                            [EdgePassAttr([(src_port, src_port)], [pe_op], edge, curr_time, "Pass", logic_time=logic_time, edge_time={edge:curr_time})], 
                                                                            {}, 
                                                                            {})
                                            self._adgNodeAttr[node_pe].edgePass[forward_index].correlative_time = curr_time
                                            idx += 1   
                                    else:
                                        if forward_node_attr.dstPort is None:
                                            self._adgNodeAttr[node_pe].edgePass[forward_index].dstPort = []
                                        self._adgNodeAttr[node_pe].edgePass[forward_index].dstPort += [pe_op]
                                        self._adgNodeAttr[node_pe].AddAttr(node_pe, [], {}, {pe_op:True})
                                        idx += 1
                                else:
                                    return False
                            else:
                                return False
                    elif "reg" in pe_op[0:3]:
                        curr_time = updateTime(curr_time, curr_node, elem)
                            
                        add_pq(path[idx-1], path[idx], curr_time)
                    
                        curr_node = elem
                        idx += 1
                    elif pe_op[0:4] == "Pass":
                        curr_time = updateTime(curr_time, curr_node, elem)
                        add_pq(path[idx-1], path[idx], curr_time)
                        curr_node = elem
                        idx += 1
                    else:
                        return False
                else: 
                    node_pe, pe_op, port = getNodeAndPort(elem)
                    if node_pe not in self._adgNodeAttr:
                        self._adgNodeAttr[node_pe] = ADGNodeAttr()
                    if "reg" in pe_op[0:3]:
                        if idx == 0 and "out" in port[0:3]:
                            self._adgNodeAttr[node_pe].AddAttr(node_pe, 
                                                                   [EdgePassAttr(None, pe_op, edge, 0, pe_op, logic_time=logic_time, edge_time={})], 
                                                                   {}, 
                                                                   {pe_op:True})
                            curr_node = path[idx]
                            idx += 1
                        else:
                            if "in" in port[0:2]:
                                before_node_pe, before_pe_op, _ = getNodeAndPort(curr_node)
                                if before_node_pe in self._adgNodeAttr:
                                    nodeAttr = self._adgNodeAttr[before_node_pe]
                                    for i in range(len(nodeAttr.edgePass)):
                                        edgeattr = nodeAttr.edgePass[i]
                                        if (edgeattr.edge.to()[0] == edge.fr()):
                                            if edgeattr.operator == before_pe_op:
                                                curr_time = updateTime(curr_time, curr_node, elem)
                                                add_pq(path[idx-1], path[idx], curr_time)
                                                if edgeattr.dstPort is None:
                                                    self._adgNodeAttr[before_node_pe].edgePass[i].dstPort = []
                                                self._adgNodeAttr[before_node_pe].edgePass[i].dstPort += [pe_op]
                                                self._adgNodeAttr[node_pe].AddAttr(node_pe, [], {pe_op:True}, {})
                                                curr_node = path[idx]
                                                idx += 1
                                                break
                                    # LOG.log("error", "adg node {} No previously placed operation {} found".format(before_node_pe, before_pe_op))
                                else:
                                    return False
                            elif "out" in port[0:3]:
                                add_pq(path[idx-1], path[idx], curr_time)
                                curr_node = path[idx]
                                idx += 1
                                
                    else:
                        if idx == 0: # operator output is uesed
                            if node_pe in self._adgNodeAttr:
                                nodeAttr = self._adgNodeAttr[node_pe]
                                has_break = False
                                for i in range(len(nodeAttr.edgePass)):
                                    edgeattr = nodeAttr.edgePass[i]
                                    if edgeattr.operator == pe_op:
                                        if (edgeattr.edge.to()[0] == edge.fr()):
                                            curr_time = edgeattr.time + self._RRG.vertex(node_pe+"."+pe_op).attrs()["latency"]
                                            self._adgNodeAttr[node_pe].edgePass[i].edge_time.update({edge:curr_time})
                                            curr_node = path[idx]
                                            idx += 1
                                            has_break = True
                                            break
                                if not has_break:
                                    return False
                            else:
                                return False
                        else:
                            addNewOpAttr = True
                            attr = getNodeAndPort(curr_node)
                            curr_time = updateTime(curr_time, curr_node, elem)
                                
                            add_pq(path[idx-1], path[idx], curr_time)
                                
                            nodeAttr = self._adgNodeAttr[node_pe]
                            for i in range(len(nodeAttr.edgePass)):
                                edgeattr = nodeAttr.edgePass[i]
                                if edgeattr.operator == pe_op:
                                    if ("in" in port):
                                        opds = self._RRG.vertex(node_pe+"."+pe_op).attrs()["operands"]
                                        if len(edgeattr.srcPort) != opds:
                                            addNewOpAttr = False
                                            self._adgNodeAttr[node_pe].edgePass[i].edge_time.update({edge:curr_time})
                                            curr_time = max(curr_time, edgeattr.time)
                                            self._adgNodeAttr[node_pe].edgePass[i].time = curr_time                                    
                                            self._adgNodeAttr[node_pe].edgePass[i].srcPort += [(attr[1], port)]
                                            curr_node = path[idx]
                                            idx += 1
                                            break
                                    elif ("out" in port[0:3]) & (edgeattr.edge.fr() == edge.fr()):
                                        addNewOpAttr = False
                                        curr_time = edgeattr.time + self._RRG.vertex(node_pe+"."+pe_op).attrs()["latency"]
                                        self._adgNodeAttr[node_pe].edgePass[i].edge_time.update({edge:curr_time})
                                        curr_node = path[idx]
                                        idx += 1
                                        break
                            if addNewOpAttr:
                                self._adgNodeAttr[node_pe].AddAttr(node_pe, 
                                                                   [EdgePassAttr([(attr[1], port)], None, edge, curr_time, pe_op, logic_time=logic_time, edge_time={edge:curr_time})], 
                                                                   {attr[1]:True}, 
                                                                   {})
                                curr_node = path[idx]
                                idx += 1                                    
            else:
                return False
        return True
    
    def backwardUpdatePQ(self, result):
        
        # print("edge: {} -> {}, path: {}".format(edge.fr(), edge.to()[0], path))
        edge = result.dfg_edge
        path = result.route_path.copy()
        logic_time = self.get_logic_time(edge)
        
        def add_pq(dst, src, earliest_time):
            self._backwardCheckQueuq.put(AdgNetAttrElem(src, dst, logic_time, earliest_time, edge))
        
        def updateTime(curr_time, src, dst):
            for net in self._RRG.netsIn(dst):
                if src == net.fr():
                    curr_time -= net.attrs()["latency"]
                    break
            return curr_time
        
        path = path[::-1]
        
        route_link = len(path)
        idx = 0
        curr_time = 0
        curr_node = None
        iter = 0
        while idx < route_link:
            if iter > BFSRouter._MAXLEN:
                return False
            iter += 1
                
            elem = path[idx]
            
            if "OutPort" in elem:
                if idx-1>=0:
                    curr_time = updateTime(curr_time, curr_node, elem)
                    add_pq(path[idx-1], path[idx], curr_time)
                curr_time = 0
                curr_node = elem
                idx += 1
            elif "InPort" in elem:
                curr_time = 0
                curr_node = elem
                idx += 1
            elif "SW" in elem:
                curr_time = updateTime(curr_time, curr_node, elem)
                if idx-1 >= 0:
                    add_pq(path[idx-1], path[idx], curr_time)
                add_pq(path[idx], path[idx+1], curr_time - 1)
                curr_node = path[idx+1]
                curr_time -= 1
                idx += 2
            elif "PE" in elem:
                splited = elem.split(".")
                splited_0 = splited[0]
                splited_1 = splited[1]
                if len(splited) > 2 :
                    splited_2 = splited[2]
                if len(splited)<3:
                    if "in" in splited[1]:
                        curr_time = updateTime(curr_time, curr_node, elem)
                        if idx-1 >= 0:
                            add_pq(path[idx-1], path[idx], curr_time)
                        curr_node = elem
                        idx += 1
                    elif "out" in splited_1:
                        curr_time = updateTime(curr_time, curr_node, elem)
                        add_pq(path[idx-1], path[idx], curr_time)
                    elif "reg" in splited_1:
                        curr_time = updateTime(curr_time, curr_node, elem)
                        add_pq(path[idx-1], path[idx], curr_time)
                        curr_node = elem
                        idx += 1
                    elif "Pass" in splited_1:
                        curr_time = updateTime(curr_time, curr_node, elem)
                        add_pq(path[idx-1], path[idx], curr_time)
                        curr_node = elem
                        idx += 1
                else:
                    if "reg" in splited_1:
                        if idx == 0:
                            curr_node = elem
                            idx += 1
                        else:
                            curr_time = updateTime(curr_time, curr_node, elem)
                            add_pq(path[idx-1], path[idx], curr_time)
                            curr_node = elem
                            idx += 1
                    else:
                        if idx == 0:
                            curr_node = elem
                            idx += 1
                        else:
                            curr_time = updateTime(curr_time, curr_node, elem)
                            add_pq(path[idx-1], path[idx], curr_time)
                            curr_time -= self._RRG.vertex(splited_0+"."+splited_1).attrs()["latency"]
                            curr_node = path[idx]
                            idx += 1
    
    
    # @timethis
    def ForwardcheckNodeAvailable(self, dfgEdge, CandidatePath):
        
        def updateTime(curr_time, src, dst):
            for net in self._RRG.netsIn(dst):
                if src == net.fr():
                    curr_time += net.attrs()["latency"]
                    break
            return curr_time
        
        def updateTimeForAll(curr_time, src, dst):
            src_node_splited = src.split(".")
            dst_node_splited = dst.split(".")
            if (len(src_node_splited) == 3) & (src_node_splited[0] == dst_node_splited[0]) & ("out" in dst_node_splited[1]) & (not self.isPreload):
                node_pe = src_node_splited[0]
                src_node_op = src_node_splited[1]
                if node_pe in self._adgNodeAttr:
                    src_node_attr, _ = self._adgNodeAttr[node_pe].getPENodeOpAttr(src_node_op)
                    if src_node_attr:
                        curr_time = src_node_attr.time 
                        src_node_out_port = src_node_attr.dstPort
                        if src_node_out_port:
                            src_node_out_port_reg = [element for element in src_node_out_port if "reg" in element]
                            if len(src_node_out_port_reg) > 0:
                                src_port = src_node_out_port_reg[0]
                                curr_time = updateTime(curr_time, src, dst)
                                if src_node_attr.is_RegToOut:
                                    curr_time = src_node_attr.correlative_time
                                else:
                                    curr_time += self._RRG.vertex(node_pe+"."+"Pass").attrs()["latency"] + self._RRG.vertex(node_pe+"."+src_port).attrs()["latency"]*3
                    return curr_time
            return updateTime(curr_time, src, dst)
        
        logic_time = self.get_logic_time(dfgEdge)
        
        if not CandidatePath:
            return False
        
        path_length = len(CandidatePath)
        
        idx = 0
        iter = 0
        curr_time = 0
        start_time = 0
        while idx < (path_length-1):
            if iter > BFSRouter._MAXLEN:
                return False
            iter += 1
            src = CandidatePath[idx]
            dst = CandidatePath[idx+1]
            if (idx == 0):
                if (src[0:2] == "In") | (src[0:3] == "Out"):
                    curr_time = 0
                else:
                    adg_node = src.split(".")[0]
                    if(adg_node not in self._adgNodeAttr):
                        curr_time = 0
            curr_time = updateTimeForAll(curr_time, src, dst)
            if idx == 0:
                start_time = curr_time
            adg_elem = AdgNetAttrElem(src, dst, logic_time, curr_time, dfgEdge)
            src_ = src.split(".")
            dst_ = dst.split(".")
            if src_[0] == dst_[0]:
                sw_config_reg = self._RRG.vertex(src).attr("config_reg")
                if src[0] in self._sw_config_reg:
                    sw_regs = self._sw_config_reg[src[0]].checkAvailable(SWAdgAttrElem(src, dst, logic_time, curr_time))
                    if sw_regs > sw_config_reg:
                        # print("need more config_regs")
                        return (False, None)
            if ("SW" in src_[0]) and (src_[0] == dst_[0]):
                if src_[0] in self._sw_config_info: 
                    available = self._sw_config_info[src_[0]].checkNodeAvailable(item = SWAttrConfigElem(src=src_[1], 
                                                                                                               dst=dst_[1],
                                                                                                               time=curr_time, 
                                                                                                               dfgedge=dfgEdge, 
                                                                                                               logic_time=logic_time, 
                                                                                                               exe_logic_time=logic_time))
                    if not available:
                        return False
                    
            if not self._forwardCheckQueuq.forwardCheck(adg_elem, (dst in self._outPortSw)):
                return (False, None)
            idx += 1
        return (True, curr_time- start_time)
    
    # @timethis
    def BackwardcheckNodeAvailable(self, dfgEdge, CandidatePath):
        if not CandidatePath:
            return False
        
        path_length = len(CandidatePath)
        logic_time = self.get_logic_time(dfgEdge)
        
        def updateTime(curr_time, src, dst):
            for net in self._RRG.netsOut(dst):
                if src == net.fr():
                    curr_time -= net.attrs()["latency"]
                    break
            return curr_time
        
        idx = 0
        iter = 0
        current_time = 0
        while idx < (path_length-1):
            if iter > BFSRouter._MAXLEN:
                return False
            
            src = CandidatePath[idx]
            dst = CandidatePath[idx+1]
            current_time = updateTime(current_time, src, dst)
            adg_elem = AdgNetAttrElem(src, dst, logic_time, current_time, dfgEdge)
            src_ = src.split(".")
            dst_ = dst.split(".")
            if src_[0] == dst_[0]:
                sw_config_reg = self._RRG.vertex(src).attr("config_reg")
                if src[0] in self._sw_config_reg:
                    sw_regs = self._sw_config_reg[src[0]].checkAvailable(SWAdgAttrElem(src, dst, logic_time, 0))
                    if sw_regs > sw_config_reg:
                        # print("need more config_regs")
                        return False
            if not self._backwardCheckQueuq.backwardCheck(adg_elem):
                return False
            idx += 1
            
        return True


    def _get_links(self, node, predecessors):
        links = []
        tmp_node = node
        while tmp_node is not None:
            links.append(tmp_node)
            tmp_node = predecessors[tmp_node]
        links.reverse()
        return links
    
    def balence_weight(self, node_name, weight):
        if "SW" in node_name:
            node_name_ = node_name.split(".") 
            if node_name_[0] in self._sw_config_reg:
                used_regs = self._sw_config_reg[node_name_[0]].get_regs_num()
                if used_regs >= (self._RRG.vertex(node_name_[0]).attr("config_reg") - 2):
                    return used_regs * weight
        return 0
    
    # def sw_same_in_out_weight(self, sw_in, sw_out):
    #     if
    
    # @timethis
    def bidirectional_dijkstra(self, dfgEdge, start_node, end_node, use_astar=False, insert_reg = False, insert_pass = False):
        
        def get_adg_code(adg_node):#, start_node, end_node):
            # start_node_tmp = start_node.splite(".")
            # end_node_tmp = end_node.splite(".")
            # if ("PE" in start_node_tmp[0]) & (start_node_tmp[0] == end_node_tmp[1])
            if "PE" in adg_node:
                return 0
            elif "SW" in adg_node:
                return 1
            else:
                return 2
        
        # Initialize the priority queue for the forward search from the origin
        forward_pq = PriorityQueue()
        forward_pq.put((get_adg_code(start_node), 0, 0, start_node))
        forward_expanded = []
        forward_cost = {}
        forward_latency = {}
        forward_predecessors = {}
        forward_cost[start_node] = 0
        forward_latency[start_node] = 0
        # Initialize the priority queue for the backward search from the
        # destination
        backward_pq = PriorityQueue()
        backward_pq.put((get_adg_code(end_node), 0, 0, end_node))
        backward_expanded = []
        backward_cost = {}
        backward_latency = {}
        backward_predecessors = {}
        backward_cost[end_node] = 0
        backward_latency[end_node] = 0
        
        # The main loop alternates between forward and backward expansions
        while((not forward_pq.empty()) and (not backward_pq.empty())):

            #### FORWARD EXPANSION ####
            (_, cost, lat, node) = forward_pq.get()
            forward_expanded.append(node)
            
            if not node in forward_predecessors:
                forward_predecessors[node] = None
            # If this node has been touched by both searches, it is potentially the center node
            # The center node is the node which has the shortest total distance to
            # the origin and destination
            if node in backward_expanded:
                path = self._get_path(forward_predecessors, backward_predecessors, node, node)
                if self.ForwardcheckNodeAvailable(dfgEdge, path)[0]:
                    return path, int(forward_cost[node] + backward_cost[node]), int(forward_latency[node] + backward_latency[node])

            # propagate to neighboring nodes
            Already_Tried_Reg = set()
            for net in self._RRG.netsOut(node):
                to = net.to()
                isOccupy = False
                to_tmp = to[0].split(".")
                for op, adg_node in self._fixed.items():
                    if adg_node in to:
                        if (dfgEdge.fr() != op) or (dfgEdge.to()[0] != op):
                            isOccupy = True
                if isOccupy:
                    continue
                to_tmp = to[0].split(".")
                if ("reg_" in to_tmp[1]):
                    if Already_Tried_Reg:
                        if ~(to_tmp[1] in Already_Tried_Reg):
                            continue
                if self._is_valid_node(to[0], start_node, end_node, insert_reg, insert_pass):
                    forward_links = self._get_links(node, forward_predecessors)
                    forward_links += to
                    if not self.ForwardcheckNodeAvailable(dfgEdge, forward_links)[0]:
                        continue
                    net_latency = net.attrs()["latency"] if "latency" in net.attrs() else 0
                    # Proposed time of reaching this neighbor via this node
                    proposed_cost = cost + net_latency #+ self.balence_weight(to[0], 10) + self.balence_weight(node, 10)
                    proposec_lat = lat + net_latency
                    
                    # If this is better than the current path, then make the update and
                    # add that neighbor to the PQ
                    if(proposed_cost < (forward_cost[to[0]] if to[0] in forward_cost else float("inf"))):
                        if(use_astar):
                            proposed_cost += self.get_dict(node, to[0]) * HEURISTIC_DISCOUNT
                        forward_cost[to[0]] = proposed_cost
                        forward_latency[to[0]] = proposec_lat
                        forward_predecessors[to[0]] = node
                        forward_pq.put((get_adg_code(to[0]), proposed_cost, proposec_lat, to[0]))
                        if ("reg_" in to_tmp[1]):
                            Already_Tried_Reg.add(to_tmp[1])

            #### BACKWARD EXPANSION ####
            (_, cost, lat, node) = backward_pq.get()
            backward_expanded.append(node)
            
            if not node in backward_predecessors:
                backward_predecessors[node] = None
                
            # If this node has been touched by both searches, it is potentially the center node
            # The center node is the node which has the shortest total distance to
            # the origin and destination
            if node in forward_expanded:
                path = self._get_path(forward_predecessors, backward_predecessors, node, node)
                if self.ForwardcheckNodeAvailable(dfgEdge, path)[0]:
                    return path, int(forward_cost[node] + backward_cost[node]), int(forward_latency[node] + backward_latency[node])

            # backward to neighboring nodes
            Already_Tried_Reg = set()
            for net in self._RRG.netsIn(node):
                fr = net.fr()
                fr_tmp = fr.split(".")
                isOccupy = False
                for op, adg_node in self._fixed.items():
                    if adg_node in fr:
                        if (dfgEdge.fr() != op) or (dfgEdge.to()[0] != op):
                            isOccupy = True
                if isOccupy:
                    continue
                if ("reg_" in fr_tmp[1]):
                    if Already_Tried_Reg:
                        if ~(fr_tmp[1] in Already_Tried_Reg):
                            continue
                if self._is_valid_node(fr, start_node, end_node, insert_reg, insert_pass):
                    backward_links = self._get_links(node, backward_predecessors)
                    backward_links += [fr]
                    check = backward_links[::-1]
                    if not self.BackwardcheckNodeAvailable(dfgEdge, check):
                        continue
                    # Proposed time of reaching this neighbor via this node
                    net_latency = net.attrs()["latency"] if "latency" in net.attrs() else 0
                    proposed_cost = cost + net_latency # + self.balence_weight(fr, 10) + self.balence_weight(node, 10)
                    proposec_lat = lat + net_latency
                    
                    # If this is better than the current path, then make the update and
                    # add that neighbor to the PQ
                    if(proposed_cost < (backward_cost[fr] if fr in backward_cost else float("inf"))):
                        if(use_astar):
                            proposed_cost += self.get_dict(fr, node) * HEURISTIC_DISCOUNT
                        backward_cost[fr] = proposed_cost
                        backward_latency[fr] = proposec_lat
                        backward_predecessors[fr] = node
                        backward_pq.put((get_adg_code(fr), proposed_cost, proposec_lat, fr))
                        if ("reg_" in fr_tmp[1]):
                            Already_Tried_Reg.add(fr_tmp[1])
                        

        # print("Bidirectional search has failed.")
        return None, float("inf"), float("inf")

    def get_dict(self, src, dst):
        if((src, dst) in self._adgNodeDict):
            return self._adgNodeDict[(src, dst)]
        return 0

    def _get_path(self, forward_predecessors, backward_predecessors, forward_node, backward_node):
        forward_path = []
        while forward_node is not None:
            forward_path.append(forward_node)
            forward_node = forward_predecessors[forward_node]
        backward_path = []
        while backward_node is not None:
            backward_path.append(backward_node)
            backward_node = backward_predecessors[backward_node]
        return forward_path[::-1] + backward_path[1:]

    def _is_valid_node(self, node, src, dst, insert_reg = False, insert_pass=False):
        tmp = node.split(".")
        src_tmp = src.split(".")
        dst_tmp = src.split(".")
        same_pe_op = True if ("PE" in src_tmp[0]) & (src_tmp[0] == dst_tmp[0]) & (len(src_tmp) == 3) & (len(dst_tmp) ==3) else False
        if "PE" in tmp[0]:
            if (len(tmp) < 3) and (tmp[1] != "Pass"):
                if ("in" in tmp[1]) or ("out" in tmp[1]) or tmp[1][0:3] == "reg":
                    return True
                else:
                    return False
            elif(len(tmp) == 3):
                if ((tmp[1] in src) & (tmp[0] == src_tmp[0])) or ((tmp[1] in dst) & (tmp[0] == dst_tmp[0])):
                    return True
                elif (tmp[1] == "Pass") & insert_pass:
                        return True
                elif("reg" in tmp[1]):
                    if not insert_reg:
                        return False
                    if same_pe_op:
                        if tmp[0] in self._adgNodeAttr:
                            pe_used_reg = self._adgNodeAttr[tmp[0]].inPortUsed
                            if tmp[1] in pe_used_reg:
                                return False
                        return True
                    return False
                else:
                    return False
        if node[0:2] == "Ou" and len(tmp) <=1 : # is OutPutPort
            return False
        return True
    
    # @timethis
    def findRoute(self, dfgEdge, link, isPreload=True): 
        self.isPreload = isPreload
        # LOG.log("debug", "{}->{}  {}->{}".format(dfgEdge.fr(), dfgEdge.to()[0], link[0], link[1]))
        if(dfgEdge.fr() == "op1" and dfgEdge.to()[0] == "op0"):
            x = 1
            pass 
        
        res = self.bidirectional_dijkstra(dfgEdge, link[0], link[1], self.use_astar, insert_reg = True, insert_pass = False)

        # res = self.bidirectional_dijkstra(dfgEdge, link[0], link[1], self.use_astar, insert_reg = False, insert_pass = False)

        # if (res is None) or (res[0] is None):
        #     res = self.bidirectional_dijkstra(dfgEdge, link[0], link[1], self.use_astar, insert_reg = True, insert_pass= False)

        # if (res is None) or (res[0] is None):
        #     res = self.bidirectional_dijkstra(dfgEdge, link[0], link[1], self.use_astar, insert_reg = False, insert_pass= True)
 
        if (res is None) or (res[0] is None):
            res = self.bidirectional_dijkstra(dfgEdge, link[0], link[1], self.use_astar, insert_reg = True, insert_pass= True)
            if (res is None) or (res[0] is None):
                return False, None
        
        
        result = AdgRoutePath(dfgEdge, route_path = res[0], latency = res[2], route_cost = res[1])
        Update_success = self.adgNodeAttrUpdate(result)
        self.backwardUpdatePQ(result)
        # for _, attr in self._adgNodeAttr.items():
        #     elems = attr.toAdgNetAttrElem(self.logic_start_time, self._RRG)
        #     for elem in elems:
        #         self._forwardCheckQueuq.put(elem)
        # for item in self._backwardCheckQueuq.queue:
        #     print(item)
        # print("---------------------------\n\n")        
        
        if(not Update_success):
            return False, None
        if (len(res[0]) > 0): 
            return True, result
        return False, None
    
    def updateTargetAdgNodeAttr(self):
        self._trace_adgNodeAttr = self._adgNodeAttr.copy()
        self._trace_forwardCheckQueuq = self._forwardCheckQueuq.copy()
        self._trace_backwardCheckQueuq = self._backwardCheckQueuq.copy()
        self._trace_sw_config_reg = self._sw_config_reg.copy()
        self._trace_sw_config_info = self._sw_config_info.copy()
        
        # self._forwardCheckQueuq = AdgAttrPQ()
        # for _, attr in self._adgNodeAttr.items():
        #     elems = attr.toAdgNetAttrElem(self.logic_start_time, self._RRG)
        #     for elem in elems:
        #         self._forwardCheckQueuq.put(elem)
                
    def fallBack(self):
        self._adgNodeAttr = self._trace_adgNodeAttr.copy()
        self._forwardCheckQueuq = self._trace_forwardCheckQueuq.copy()
        self._sw_config_reg = self._trace_sw_config_reg.copy()
        self._backwardCheckQueuq = self._trace_backwardCheckQueuq.copy()
        self._sw_config_info = self._trace_sw_config_info.copy()
        # self._forwardCheckQueuq = AdgAttrPQ()
        # for _, attr in self._adgNodeAttr.items():
        #     elems = attr.toAdgNetAttrElem(self.logic_start_time, self._RRG)
        #     for elem in elems:
        #         self._forwardCheckQueuq.put(elem)   
    def removeAdgNodeTimePaths(self, tmp_routed_result):
        for _, adg_path_attr in tmp_routed_result.items():
            edge = adg_path_attr.dfg_edge
            route_path = adg_path_attr.route_path
            if (hash((edge.fr(), edge.to()[0])) in self._adgNodeTimePaths):
                if route_path == self._adgNodeTimePaths[hash((edge.fr(), edge.to()[0]))].route_path:
                    self._adgNodeTimePaths.pop(hash((edge.fr(), edge.to()[0])))

                 
    def unmapAdgNode(self, node):
        visit = set()
        queue = []
        heapq.heappush(queue, node)

        while queue:
            cur_node = heapq.heappop(queue)
            
            if not cur_node in visit:
                for net in self._DFG.netsIn(node):
                    self._adgNodeTimePaths.pop(AdgRoutePath(net), None)
                                                
                for net in self._DFG.netsOut(node):
                    to = net.to()[0]
                    heapq.heappush(queue, to)
                    self._adgNodeTimePaths.pop(AdgRoutePath(net), None)
                visit.add(cur_node)
        
        self._adgNodeAttr = {}
        self._forwardCheckQueuq = AdgAttrPQ()
        self._backwardCheckQueuq = AdgAttrPQ()
        self._sw_config_reg = {}
        for _, item in self._adgNodeTimePaths.items():
            _ = self.adgNodeAttrUpdate(item, True)
            self.backwardUpdatePQ(item)

    def setAdgNodeAttr(self, adgNodeAttr, timePaths, forCheckPQ, backCheckPQ, sw_reg, sw_reg_info):
        self._adgNodeAttr = adgNodeAttr
        self._adgNodeTimePaths = timePaths
        self._forwardCheckQueuq = forCheckPQ
        self._backwardCheckQueuq = backCheckPQ
        self._sw_config_reg = sw_reg
        self._sw_config_info = sw_reg_info
        # self._forwardCheckQueuq = AdgAttrPQ()
        # for _, attr in self._adgNodeAttr.items():
        #     elems = attr.toAdgNetAttrElem(self.logic_start_time, self._RRG)
        #     for elem in elems:
        #         self._forwardCheckQueuq.put(elem)
                
    def initialization(self, dfg, fixed, cache_line_size, inPortSw, logic_start_time, adgNodeDict, output_preload = False):
        self._DFG = dfg      
        self._fixed = fixed
        self._cache_line_size = cache_line_size
        self._inPortSw = inPortSw
        self._adgNodeAttr = {}
        self.logic_start_time = logic_start_time
        self._forwardCheckQueuq = AdgAttrPQ()
        self._backwardCheckQueuq = AdgAttrPQ()
        self._adgNodeDict = adgNodeDict
        self._sw_config_reg = {}
        self._sw_config_info = {}
        self._output_preload = output_preload
        
    # @timethis
    def get_latency(self, topoSeq, route_path, placement, isPreload=[], latency_type="latency"):
        self._placement = placement
        self._result = route_path
        self.dfg_edg_lat = {}
        
        route_cost = 0
        for _, item in self._result.items():
            dfg_fr = item.dfg_edge.fr()
            dfg_to = item.dfg_edge.to()[0]
            route_cost += item.route_cost
            self.dfg_edg_lat[(dfg_fr, dfg_to)] = item.latency
            
        self.latencyTable = {dfg:0 for dfg in topoSeq}
        for dfgnode in topoSeq:
            tmp_lat_lable = []
            for net in self._DFG.netsIn(dfgnode):
                # if not (net.fr(), dfgnode) in self.dfg_edg_lat:
                #     print(dict2str(self._placement))
                #     print(dict2str(self._paths))
                #     print(dict2str(self.dfg_edg_lat))
                tmp_lat_lable.append(self.dfg_edg_lat[(net.fr(), dfgnode)] + self.latencyTable[net.fr()])
            if tmp_lat_lable:
                self.latencyTable[dfgnode] = max(tmp_lat_lable)
        return route_cost #max(list(self.latencyTable.values()))*10 + route_cost
    
    def get_est_adg(self):
        return self._adgNodeAttr, self._adgNodeTimePaths, self._forwardCheckQueuq, self._backwardCheckQueuq, self._sw_config_reg, self._sw_config_info
    
    def get_lst_dfg(self, topoSeq, Placement, adgNodeAttr):
        lst_dfg = {}
        for dfgnode in topoSeq:
            adgnode = Placement[dfgnode]
            adgnode_tmp = adgnode.split(".")
            time = 0
            adgAttr = adgNodeAttr[adgnode_tmp[0]]
            for edge in adgAttr.edgePass:
                time = max(time, edge.time)
            lst_dfg[dfgnode] = time
        return lst_dfg
            