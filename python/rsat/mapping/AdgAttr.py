from rsat.logger import LOG, LOGP
from rsat.pnr_utils import get_SW_in_port_num
import heapq, functools
import pickle

from queue import PriorityQueue
import sys, re
import copy
import random

class AdgAttrPQ(PriorityQueue):
    def __init__(self):
        super().__init__()
        self.seen = {}
        
    def put(self, item, block=True, timeout=None):
        super().put(item, block, timeout)
        if not item.__hash__() in self.seen:
            self.seen[item.__hash__()] = []
        self.seen[item.__hash__()].append(item)
        
    def check(self, item):
        if item in self.seen:
            return True
        else:
            return False

    def forwardCheck(self, other, isOutPutSW=False):
        # if ("SW" in other.src) & ("SW" in other.dst):
        #     if other.__hash__() in self.seen:
        #         for pt in self.seen[other.__hash__()]:
        #             if (pt.src != other.src) & (pt.logic_time == other.logic_time) & (pt.arrival_time  > other.arrival_time):
        #                 if isOutPutSW:
        #                     return True
        #                 return False
        
        # if ("SW" in other.src) & ("SW" in other.dst):
        #     if other.__hash__() in self.seen:
        #         for pt in self.seen[other.__hash__()]:
        #             if (pt.src != other.src) & (pt.logic_time == other.logic_time):
        #                 if & (pt.arrival_time  > other.arrival_time):
        #                 if isOutPutSW:
        #                     return True
        #                 return False
        
        if("PE" in other.dst):
            dst_splite = other.dst.split(".")
            if ("in" in dst_splite[1]) & (other.__hash__() in self.seen):
                for pt in self.seen[other.__hash__()]:
                    if (pt.arrival_time == other.arrival_time) & (pt.logic_time != other.logic_time):
                        return False
        return True
    
    def backwardCheck(self, other):
        #TODO:If there are multiple operations in the same logic time, it does not work.
        # if(("PE" in other.src) or ("PE" in other.dst)):
        #     if other.__hash__() in self.seen:
        #         for pt in self.seen[other.__hash__()]:
        #             if ((pt.src == other.src) & (pt.logic_time == other.logic_time)):
        #                 return False
        
        return True

    def find_same_net(self, other):
        if ("SW" in other.src) & ("SW" in other.dst):
            if other in self.seen:
                for pt in self.seen[other]:
                    if (pt.src == other.src) & (pt.arrival_time == other.arrival_time):
                        return 1
        return 0

    def copy(self):
        new_queue = AdgAttrPQ()
        new_queue.queue = list(self.queue)
        new_queue.seen = self.seen.copy()
        return new_queue

class AdgNetAttrElem:
    def __init__(self, src, dst, logic_time, arrival_time, dfgEdge):
        self.arrival_time = arrival_time
        self.logic_time = logic_time
        self.src = src
        self.dst = dst
        self.dfg_fr = dfgEdge.fr() + ".out" + str(dfgEdge.attr("source_idx"))
        self.dfg_to = dfgEdge.to()[0] + ".in" + str(dfgEdge.attr("sink_idx"))
    
    def __lt__(self, other):
        try:
            if self.logic_time == other.logic_time:
                return self.arrival_time < other.arrival_time
            else:
                return self.logic_time < other.logic_time
        except AttributeError:
            return NotImplemented
    
    def __eq__(self, other):
        try:
            return self.src == other.src and self.dst == other.dst and self.logic_time == other.logic_time and self.arrival_time == other.arrival_time
        except AttributeError:
            return NotImplemented
        
    def __str__(self):
        return f'{self.src:<25}{self.dst:<25}{self.logic_time:>10}{self.arrival_time:>10}'

    def __hash__(self):
        return hash((self.dst))
    
    def __copy__(self):
        return AdgNetAttrElem(self.src, self.dst, self.logic_time, self.arrival_time, self.dfgEdge)
    
    def net_same_as(self, other):
        return (self.src == other.src) & (self.dst == other.dst)
    
    
class SWAttrSet:
    def __init__(self):
        self.config_reg = [set()]
        self.current_reg_trace = set()
        self.current_logic_time = 0
        
    def addElem(self, item):
        elem = next((x for x in self.config_reg[-1] if x.dst == item.dst), None)
        if elem:
            if elem.src != item.src:
                self.config_reg.append(set())
                self.config_reg[-1].add(item)
        else:
            self.config_reg[-1].add(item)

    def get_regs_num(self):
        return len(self.config_reg)
    
    def checkAvailable(self, item):
        elem = next((x for x in self.config_reg[-1] if x.dst == item.dst), None)
        if elem:
            if elem.src != item.src:
                return len(self.config_reg) + 1
        return len(self.config_reg)

    def copy(self):
        new_set = SWAttrSet()
        new_set.config_reg = self.config_reg.copy()
        new_set.current_reg_trace = self.current_reg_trace.copy()
        new_set.current_logic_time = self.current_logic_time
        return new_set

class SWAdgAttrElem:
    def __init__(self, src, dst, logic_time, arrival_time):
        self.arrival_time = arrival_time
        self.logic_time = logic_time
        self.src = src
        self.dst = dst
    
    def __lt__(self, other):
        try:
            if self.logic_time == other.logic_time:
                return self.arrival_time < other.arrival_time
            else:
                return self.logic_time < other.logic_time
        except AttributeError:
            return NotImplemented
    
    def __eq__(self, other):
        try:
            return self.src == other.src and self.dst == other.dst
        except AttributeError:
            return NotImplemented
    
    def __ne__(self, other):
        try:
            return self.src != other.src and self.dst == other.dst
        except AttributeError:
            return NotImplemented
    
    def __str__(self):
        return f'{self.src:<25}{self.dst:<25}{self.logic_time:>10}{self.arrival_time:>10}'

    def __hash__(self):
        return hash((self.dst))
    
    def __copy__(self):
        return SWAdgAttrElem(self.src, self.dst, self.logic_time, self.arrival_time)
    
class AdgRoutePath():
    def __init__(self, dfg_edge, route_path=None, latency=None, route_cost=None):
        self.dfg_edge = dfg_edge
        # self.path_name = path_name
        self.route_path = route_path
        self.latency = latency
        self.route_cost = route_cost
    
    def __hash__(self):
        return hash((self.dfg_edge.fr(), self.dfg_edge.to()[0]))
    
    def __str__(self):
        return self.route_path
    
    def __copy__(self):
        return AdgRoutePath(self.dfg_edge, self.route_path, self.latency, self.route_cost)
    
    def get_name(self):
        return (self.dfg_edge.fr(), self.dfg_edge.to()[0]) 
    



# pass-through DFG edge attributes, used for ADGNodeAttr
class EdgePassAttr:
    def __init__(self, srcPort, dstPort, DFGEdge, time, op=None, logic_time = 0, topo_index=0, edge_time={}):
        """_summary_

        Args:
            srcPort (int): source port of the passed node
            dstPort (int): destination port of the passed node
            DFGEdge (DFGEdge)
        """
        self.time = time
        self.edge_time = edge_time
        self.srcPort = srcPort
        self.dstPort = dstPort
        self.edge = DFGEdge
        self.operator = op
        self.logic_time = logic_time
        self.topo_index = topo_index
        
        self.is_RegToOut = False
        self.correlative_time = 0
    
    def __str__(self):
        time = self.time if self.time else " "
        srcPort = str(self.srcPort) if self.srcPort else " "
        dstPort = str(self.dstPort) if self.dstPort else " "
        edge_fr = self.edge.fr() + ".out" + str(self.edge.attr("src_bank_id")) if self.edge.fr() else " "
        edge_to = self.edge.to()[0] + ".in" + str(self.edge.attr("dst_bank_id")) if self.edge.to()[0] else " "
        operator = self.operator if self.operator else " "
        logic_time = self.logic_time if self.logic_time else " "
        
        return f'\t{time:^5}{srcPort:^50}{dstPort:^40}{edge_fr:^15}{edge_to:^15}{operator:^10}{logic_time:^5}'

    
    def dump(self):
        return "\t\t\t{}\t{}\t{}\t{} -> {}\t{}\t{}\n".format(self.time, 
                                                             self.srcPort, 
                                                             self.dstPort, 
                                                             self.edge.fr(), 
                                                             self.edge.to()[0], 
                                                             self.operator,
                                                             self.logic_time)

# ADG node attributes used for mapping
class ADGNodeAttr:
    def __init__(self) -> None:
        """_summary_

        Args:
            dfgNode ( dfgNode ): dfgNode and edgePass are mutually exclusive
            inPortUsed ( {int:bool} )
            outPortUsed ( {int:bool} )
        """
        self.adgNode = None
        self.edgePass = []
        self.inPortUsed = {}
        self.outPortUsed = {}

    def AddAttr(self, adgNode, EdgePassAttr, inPortUsed, outPortUsed):
        self.adgNode = adgNode
        self.edgePass += EdgePassAttr
        self.inPortUsed.update(inPortUsed)
        self.outPortUsed.update(outPortUsed)
    
    def get_dfg_order(self):
        mem_port_order = {}
        for edge_attr in self.edgePass:
            fr = edge_attr.edge.fr()
            to = edge_attr.edge.to()[0]
            match_fr = re.match(r"INPUT_(\w+)", fr)
            match_to = re.match(r"OUTPUT_(\w+)", to)
            if "INPUT_" in fr:
                buf_name = match_fr.group(1)
                if buf_name not in mem_port_order:
                    mem_port_order[buf_name] = []
                mem_port_order[buf_name].append(edge_attr.edge.attr("source_idx"))
            if "OUTPUT_" in to:
                buf_name = match_to.group(1)
                if buf_name not in mem_port_order:
                    mem_port_order[buf_name] = []
                mem_port_order[buf_name].append(edge_attr.edge.attr("sink_idx"))
        return mem_port_order
    
    def dump(self):
        print("adgNode: {}\nedgeInfo".format(self.adgNode))
        print(f'\t{"time":^5}{"srcport":^50}{"dstPort":^40}{"edge fr":^10}{"edge to":^15}{"operator":^15}{"logic_time":^5}')
        for info in self.edgePass:
            print(info)
        print("\tinPortUsed:{}\n\toutPortUsed:{}\n".format(self.inPortUsed, self.outPortUsed))
    
    def getNodeArrivedTime(self, node):
        assert node[0:2] == "PE"
        node_splite = node.split(".")
        
        for edge_attr in self.edgePass:
            if node_splite[1][0:3] == "reg": 
                if edge_attr.srcPort:
                    for port in edge_attr.srcPort:
                        if port[0] == node_splite[1]:
                            return edge_attr.time
            else:
                if node_splite[1] in edge_attr.operator:
                    if edge_attr.is_RegToOut:
                        return edge_attr.correlative_time
                    return edge_attr.time
        
        return 0
    
    def getSWConfigResNum(self):
        assert "SW" in self.adgNode

    def getPENodeOpAttr(self, op_name):
        edgeAttrs = self.edgePass[::-1]
        # for idx in range(len(edgeAttrs) - 1, -1, -1):
        #     attr = edgeAttrs[idx]
        for attr in edgeAttrs:
            if attr.operator == op_name:
                return attr, self.edgePass.index(attr)
        return None, None
        
    def getInsterPassNodeArrivedTime(self, node):
        assert node[0:2] == "PE"
        node_splite = node.split(".")
        
        for edge_attr in self.edgePass:
            if node_splite[1][0:3] != "reg": 
                if node_splite[1] in edge_attr.operator:
                    if not edge_attr.is_RegToOut:
                        return edge_attr.correlative_time      
        return 0

        
class SWAttrConfigQueue:
    def __init__(self, sw_name, reg_num, output_is_preload):
        self.logicTime_SWAttrConfigElem = {}
        self.reg_num = reg_num
        self.sw_name = sw_name
        self.output_is_preload = output_is_preload
        
        self.check_logicTime_SWAttrConfigElem = {}
        self.check_config_reg = [[]]

        self.conflict = False
        
    def AddAttr(self, item):
        item_lt = item.logic_time
        if str(item_lt) in  self.logicTime_SWAttrConfigElem.keys():
            self.logicTime_SWAttrConfigElem[str(item_lt)].add(item)
        else:
            tmp_q = set()
            tmp_q.add(item)
            self.logicTime_SWAttrConfigElem[str(item_lt)] = tmp_q

    def CheckAddAttr(self, item):
        item_lt = item.logic_time
        
        if str(item_lt) in self.check_logicTime_SWAttrConfigElem.keys():
            self.check_logicTime_SWAttrConfigElem[str(item_lt)].add(item)
        else:
            tmp_q = set()
            tmp_q.add(item)
            self.check_logicTime_SWAttrConfigElem[str(item_lt)] = tmp_q      

        self.CheckConfigReg()
        
    def CheckConfigReg(self):
        
        def sort_func(elem):
            return (elem.time, elem.logic_time)
        
        config_reg = {}
        reg_info_list = list(self.check_logicTime_SWAttrConfigElem.values())    
        merged_list = lambda lst: [elem for subset in lst for elem in subset]
        reg_info_list = merged_list(reg_info_list)
        reg_info_list = sorted(reg_info_list, key=sort_func)
        
        tmp_config_reg = [[]]
        
        for item in reg_info_list:
            item_fr = item.dfg_fr
            item_src_port = item.src
            item_dst_port = item.dst
            item_time = item.time
            item_logic_time = item.logic_time  
            tmp_config_reg_last = tmp_config_reg[-1]
            together = []
                
            for item_tmp in tmp_config_reg_last:
                item_tmp_fr = item_tmp.dfg_fr
                item_tmp_src_port = item_tmp.src
                item_tmp_time = item_tmp.time
                item_tmp_logic_time = item_tmp.logic_time
                if (item_tmp_src_port == item_src_port) & (item_tmp_fr == item_fr) & (item_tmp_time == item_time) & (item_tmp_logic_time == item_logic_time):
                    together.append(item_tmp)
                
            conflict = False
            for pt in tmp_config_reg_last:
                pt_fr = pt.dfg_fr
                pt_src_port = pt.src
                pt_dst_port = pt.dst
                pt_time = pt.time
                pt_logic_time = pt.logic_time
                if (pt_dst_port == item_dst_port) & (pt_src_port != item_src_port):
                    conflict = True
                    break
                if (pt_dst_port == item_dst_port) & (pt_src_port == item_src_port) & (pt_fr != item_fr):
                    conflict = True
                    break
                if (pt_src_port == item_src_port) & (pt_fr != item_fr):
                    conflict = True
                    break
                if (pt_dst_port == item_dst_port) & (pt_src_port == item_src_port) & (pt_time != item_time) & (item_logic_time != pt_logic_time):
                    conflict = True
                    break
                if (pt_dst_port == item_dst_port) & (pt_src_port == item_src_port) & (pt_time == item_time) & (item_logic_time != pt_logic_time):
                    conflict = True
                    break
            if conflict:
                if together:
                    for pt in together:
                        tmp_config_reg[-1].remove(pt)
                    tmp_config_reg.append(together)
                else:
                    tmp_config_reg.append([])
            tmp_config_reg[-1].append(item) 
        
        self.conflict = conflict
        self.check_config_reg = config_reg

    
    def checkNodeAvailable(self, item):
        
        # def sort_func(elem):
        #     return (elem.time, elem.exe_logic_time)
        
        self.check_logicTime_SWAttrConfigElem = copy.deepcopy(self.logicTime_SWAttrConfigElem)

        self.CheckAddAttr(item)
        
        tmp_config_reg = list(self.check_config_reg.values())
        merged_list = lambda lst: [elem for subset in lst for elem in subset]
        tmp_config_reg = merged_list(tmp_config_reg)
        
        self.temporary_reg_num = tmp_config_reg
        
        if len(tmp_config_reg) > (self.reg_num - 1):
            LOG.log("warning", "{} requires more than {} registers".format(self.sw_name, self.reg_num))
            return False
        # LOG.log("debug", "checkNodeAvailable {}".format(self.sw_name))        
        return True
    
class SWAttrConfigElem:
    def __init__(self, src, dst, time, dfgedge, logic_time, exe_logic_time):
        self.src = src
        self.dst = dst        
        self.time = time
        self.dfgedge = dfgedge
        self.logic_time = logic_time
        self.exe_logic_time = exe_logic_time
        self.dfg_fr = dfgedge.fr() + "." + str(dfgedge.attr("source_idx"))
        self.dfg_to = dfgedge.to()[0] + "." + str(dfgedge.attr("sink_idx"))
        
    def __lt__(self, other):
        return self.time < other.time

    def __eq__(self, other):
        adg_eq = (self.src == other.src) and (self.dst == other.dst)
        dfg_eq = (self.dfgedge.fr() == other.dfgedge.fr()) and (self.dfgedge.to()[0] == other.dfgedge.to()[0] )
        return adg_eq & dfg_eq & (self.time == other.time)

    def __str__(self):
        return f'{self.src:^10}{self.dst:^10}{self.time:^10}{self.logic_time:^10}{self.exe_logic_time:^10}{self.dfg_fr:^15}{self.dfg_to:^15}'

    def __copy__(self):
        return SWAdgAttrElem(self.src, self.dst, self.time, self.dfgedge, self.logic_time, self.exe_logic_time)

    def __hash__(self):
        return hash((self.src, self.dst, self.dfg_fr, self.logic_time, self.exe_logic_time))

class TGNode:
    def __init__(self, adg_node):
        self.fr = {}
        self.to = {}        
        self.adg_node = adg_node
        self.alap_time = 0
        
    def update_fr(self, fr):
        self.fr.update(fr)
        
    def update_to(self, to):
        self.to.update(to)
        
    def set_alap(self, alap_time):
        self.alap_time = alap_time
    # def __str__(self):
    #     def get_op_port(tmp):
    #         fr = tmp[0][0] + "." + tmp[1][0]
    #         to = tmp[0][1] + "." + tmp[1][1]
    #         return fr, to
        
    #     line = max(len(self.fr), len(self.to))
    #     fr_keys = list(self.fr.keys())
    #     to_keys = list(self.to.keys())
    #     if line == 1:
    #         fr_str = " " if fr_keys==0 else ""
            
    #     else:
    #         str_ = f'{self.fr:^10}{self.to:^10}{self.time:^10}{self.adg_node:^10}{self.op_lat:^10}'
    #         for 
    #     return f'{self.src:^10}{self.dst:^10}{self.time:^10}{self.logic_time:^10}{self.exe_logic_time:^10}{self.dfg_fr:^15}{self.dfg_to:^15}'