import random
import math
from collections import deque
from collections import OrderedDict
import re
import itertools

import rsat.mapping.utils as utils
from rsat.mapping.utils import Base
from rsat.mapping.graph import HyperGraph
from rsat.mapping.protocols import *
from rsat.mapping.route import *
from rsat.mapping.bfs_route import *
from rsat.mapping.arch import *
from rsat.mapping.utils import *
from rsat.mapping.AdgAttr import AdgAttrPQ, TGNode
from rsat.logger import LOG, LOGP

class AnnealingPlacer: 
    
    def __init__(self,arch: Arch, use_astar = False, fixed: dict = {}, maxIters: int = 300, 
                 temper_min: float=1, temper: float = 150, early: int = 512, 
                 maxDist: int = 10, silent: bool = False, MAX_TEMP: int = 200): 
        self._MAX_temp = MAX_TEMP
        self._silent = silent
        self._temper = temper
        self._temper_min = temper_min
        self._early  = early
        self._maxIters = maxIters
        self._maxDist = maxDist
        self._fixed = fixed
        self._RRG = arch.getRRG()
        self._RRG_simple = arch.getSimpleRRG()
        # self._Router = CliqueRouter(self._RRG)
        self._placement = {}
        self._adgNodeAttr = {}
        self._adgNodeTimePaths = dict()
        self._route_result = dict()
        
        self._coords = arch.getCoords()
        self._peInstr = arch.getInstruction()
        self._adgNodeDict = arch.nodeDist()
        self._adgInput = arch.inports()
        self._adgOutput = arch.outports()    
        self._unmapedConst = []
        self._pePortInfo = arch.pePort()
        self._inPortSw = arch.get_input_sw()
        self._outPortSw = arch.get_output_sw()
        self._min_pe_id = arch.get_min_pe_id()
        self._Router = BFSRouter(self._RRG, self._inPortSw, self._outPortSw, use_astar) #BFSRouter(self._RRG) # MazeRouter(self._RRG)

    def clear(self):
        self._placement = {}
        self._adgNodeAttr = {}
        self._adgNodeTimePaths = dict()
        self._route_result = dict()
        self._forCheckPQ = AdgAttrPQ()
        self._backCheckPQ = AdgAttrPQ()
        self._sw_reg = {}
        
    def DFGisMapped(self, dfgNode):
        if dfgNode in self._placement.keys():
            return True
        return False
    
    def ADGisMapped(self, adgNode, dfgNode):
        if "op" in dfgNode:
            for dfg_tmp, adg_tmp in self._placement.items():
                if adg_tmp == adgNode:
                    dfg_cluster_id = self.dfg_cluster[dfg_tmp]
                    if self.dfg_cluster[dfgNode] == dfg_cluster_id:
                        return False
                    else:
                        return True
        else:
            if adgNode in self._placement.values():
                return True
        return False
    
    def getAdgNode2InputDist(self, node):
        minDist = 0x7fffffff
        for vname, vertex in self._RRG.vertices().items():
            if vertex.attr('portType') == 'InPort':
                minDist = min(minDist, self._adgNodeDict[(vname, node)])
        return minDist
    
    def getAdgNode2OutputDist(self, node):
        minDist = 0x7fffffff
        for vname, vertex in self._RRG.vertices().items():
            if vertex.attr('portType') == 'OutPort':
                minDist = min(minDist, self._adgNodeDict[(node, vname)])
        return minDist
    
    # sort candidates according to their distances with the mapped src and dst ADG nodes of this DFG node
    def sortCandidates(self, node, condidates):
        srcAdgNode = []
        distAdgNode = []
        num2in = 0
        num2out = 0
        op_x = 0
        op_y = 0
        for net in self._DFG.netsIn(node):
            src = net.fr()
            if "INPUT" in src:
                if self.DFGisMapped(src):
                    adgNode = self._placement[src]
                    srcAdgNode.append(adgNode)
                else:
                    num2in += 1
                continue
            if self.DFGisMapped(src):
                adgNode = self._placement[src]
                srcAdgNode.append(adgNode)
                (op_x, op_y) = self._coords[adgNode]
            elif src in self.clusetr:
                srcAdgNode.append(self.clusetr[src])
                (op_x, op_y) = self._coords[self.clusetr[sink]]
        
        for net in self._DFG.netsOut(node):
            sink = net.to()[0]
            if "OUTPUT" in sink:
                num2out += 1
                continue
            if self.DFGisMapped(sink):
                adgNode = self._placement[sink]
                distAdgNode.append(adgNode)
                (op_x, op_y) = self._coords[adgNode]
            elif sink in self.clusetr:
                distAdgNode.append(self.clusetr[sink])
                (op_x, op_y) = self._coords[self.clusetr[sink]]
            if self._DFG.vertex(sink).attrs()["type"] == "reg":
                to_name = sink.split("_")
                op_x = int(to_name[1])
                op_y = int(to_name[2])
        # sum distance between candidate and the srcAdgNode & dstAdgNode & IO
        if node in self.clusetr:
            (op_x, op_y) = self._coords[self.clusetr[node]]
        sortedCondidates={}
        
        if self.isInit:
            for name in condidates:
                sum = 0
                src_sum = 0
                for src in srcAdgNode:
                    sum += self._adgNodeDict[(src, name)]
                    src_sum += self._adgNodeDict[(src, name)]
                for sink in distAdgNode:
                    sum += self._adgNodeDict[(name, sink)]
                sum += num2in * self.getAdgNode2InputDist(name)
                sum += num2out * self.getAdgNode2OutputDist(name)
                (pe_x, pe_y) = self._coords[name]
                distance = int(math.pow(pe_x-op_x, 2) + math.pow(pe_y-op_y, 2))
                split = name.split(".")
                if len(split) > 1:
                    regNum = split[1].split("_")
                    if len(regNum) > 1:
                        sortedCondidates[name] = sum + int(regNum[1]) + distance if not self.isPreload else (sum + int(regNum[1]), distance)
                    else:
                        sortedCondidates[name] = sum + distance if not self.isPreload else (sum, distance)
                else:
                    sortedCondidates[name] = sum + distance if not self.isPreload else (sum, distance)
            if self.isPreload:
                return OrderedDict(sorted(sortedCondidates.items(), key=lambda x: (x[1][0], x[1][1])))
            return OrderedDict(sorted(sortedCondidates.items(), key=lambda x: x[1]))
        
        for name in condidates:
            sum = 0
            for src in srcAdgNode:
                sum += self._adgNodeDict[(src, name)]
            for sink in distAdgNode:
                sum += self._adgNodeDict[(name, sink)]
            sum += num2in * self.getAdgNode2InputDist(name)
            sum += num2out * self.getAdgNode2OutputDist(name)
            split = name.split(".")

            if len(split) > 1:
                regNum = split[1].split("_")
                if len(regNum) > 1:
                    sortedCondidates[name] = sum + int(regNum[1])
                else:
                    sortedCondidates[name] = sum
            else:
                sortedCondidates[name] = sum
        return OrderedDict(sorted(sortedCondidates.items(), key=lambda x: x[1]))

    # def get_preload_id(self, node):
    #     for net in self._DFG.netsOut(node):
    #         to = net.to()[0]
    #         if self._DFG.vertices(net.to()[0]).attrs()["type"] == "const":
    #             to_name = net.split("_")
    #             return int(to_name[1]), int(to_name[2])

    # @timethis
    def tryCandidate(self, dfgnode, condidate):
        success = True
        # for fr in DFG.vertices().keys(): 
        tmp_routed_result = dict()
        for net in self._DFG.netsIn(dfgnode):
            src = net.fr()
            if src in self._unmapedConst or (src not in self._placement.keys()):
                break
            # if hash((net.fr(), net.to()[0])) in self._route_result:
            #     continue
            if net in self._placement.keys():
                continue
            adgNode = self._placement[src]
            frRRG = adgNode + ".out" + str(net.attrs()["source_idx"])
            toRRG =  condidate + ".in" + str(net.attrs()["sink_idx"])
            # LOGP.log("info", " -------- placement ----------")
            # LOGP.log("info", dict2str(self._placement))
            # LOGP.log("info", " -----------------------------\n\n")
            success, route_res = self._Router.findRoute(net, (frRRG, toRRG), self.isPreload)
            if success:
                tmp_routed_result[route_res.__hash__()] = route_res
                continue
            else:
                break
        if success:
            out_to_sets = set()
            for net in self._DFG.netsOut(dfgnode):
                sink = net.to()[0]
                if net in self._route_result:
                    continue
                if self.DFGisMapped(sink):
                    adgNode = self._placement[sink]
                    frRRG = condidate + ".out" + str(net.attrs()["source_idx"])
                    toRRG =  adgNode + ".in" + str(net.attrs()["sink_idx"])                    
                    if not "reg" in adgNode:
                        out_to_sets.add((net, (frRRG, toRRG)))
                        continue
                    success, route_res = self._Router.findRoute(net, (frRRG, toRRG), self.isPreload)
                    if success:
                        tmp_routed_result[route_res.__hash__()] = route_res
                        continue
                    else:
                        break
            while out_to_sets:
                tmp = out_to_sets.pop()
                success, route_res = self._Router.findRoute(tmp[0], tmp[1], self.isPreload)
                if success:
                    tmp_routed_result[route_res.__hash__()] = route_res
                    continue
                else:
                    break
        if not success:
            self._Router.fallBack()
            self._Router.removeAdgNodeTimePaths(tmp_routed_result)
            return False
        self._route_result.update(tmp_routed_result)
        self._placement[dfgnode] = condidate
        self._Router.updateTargetAdgNodeAttr()
        
        return True
    
    # @timethis
    def findCandidates(self, dfgNode):
        candidates = []    
        
        for name, vertex in self._RRG.vertices().items(): 
            if vertex.attr("device") in self._compat[dfgNode] and (not self.ADGisMapped(name, dfgNode)): 
                name_split = name.split(".")
                op_name = name_split[1]
                dfg_type = self._compat[dfgNode]
                if (op_name == dfg_type) | (dfg_type == "reg"):
                    candidates.append(name)
        random.shuffle(candidates)
        sortedCandidates = self.sortCandidates(dfgNode, candidates)
        return sortedCandidates
    
    # @timethis
    def tryCandidates(self, dfgNode, candidates, random_chiose=False):
        iter = 0
        if random_chiose:
            while 1:
                tmp_candidates = candidates
                # name = random.choice(list(candidates.keys()))
                if len(candidates) == 0:
                    return False
                name = random.choice(list(candidates))
                # random_value = candidates[random_key]
                iter += 1
                if self.tryCandidate(dfgNode, name):
                    return True
                else:
                    if type(tmp_candidates) == list:
                        tmp_candidates.remove(name)
                    else:
                        if name in tmp_candidates:
                            del tmp_candidates[name]
                if iter > self._maxIters:
                    return False
        else:
            for name in candidates:
                if self.tryCandidate(dfgNode, name):
                    return True
            
            return False
    
    # @timethis
    def unmapSome(self, tmp):
        for node in self._DFG.vertices().keys():
            if (random.random() % self._MAX_temp < tmp) & (self.DFGisMapped(node)) & (not node in self._fixed.keys()):
                if node in self._placement.keys():
                    self._placement.pop(node)
                    self._Router.unmapAdgNode(node)
                    find_Candidates = self.findCandidates(node)
                    if (len(find_Candidates) < 1) & (not self.isPreload):
                        same_op_dfg = []
                        for like_node, op_type in self._compat.items():
                            if like_node != node & op_type != self._compat[node]:
                                same_op_dfg.append(like_node)
                        same_unmap = random.choice(list(same_op_dfg))        
                        self._placement.pop(same_unmap)
                        self._Router.unmapAdgNode(same_unmap)
                    break
            # if (random.random() % self._MAX_temp < tmp) & (self.DFGisMapped(node)) & (not node in self._fixed.keys()):
            #     if node in self._placement.keys():
            #         self._placement.pop(node)
            #         break

    # @timethis
    def incrPlace(self, random_chiose):  
        for node in self._topoSeq:
            if (self._DFG.vertex(node).attr("type") == "reg") & (self._topoSeq[node] == 0) & (not node in self._fixed.keys()):
                self._unmapedConst.append(node)
            else:
                if not self.DFGisMapped(node):
                    nodeCondidates = self.findCandidates(node)
                else:
                    nodeCondidates = [self._placement[node]]
                if (len(nodeCondidates) == 0) | (not self.tryCandidates(node, nodeCondidates, random_chiose)):
                    if self._silent:
                        LOG.log("warning", "Cannot find a place for node: ", node)
                    return False
        while(len(self._unmapedConst) > 0):
            node = self._unmapedConst.pop()
            nodeCondidates = self.findCandidates(node)
            if (len(nodeCondidates) == 0) | (not self.tryCandidates(node, nodeCondidates, random_chiose)):
                if self._silent:
                    LOG.log("warning", "Cannot find a place for node: ", node)
                return False
        return self.check_all_placement()  
    
    def pnr(self, temper, random_chiose=False):
        self.unmapSome(temper)
        return self.incrPlace(random_chiose)

    # def insterPassOpToDFG(self, dfg_edge):
    #     new_dfg = self._DFG.copy()
    #     topoSeq = self._topoSeq.copy()
    #     logic_start_time = self.logic_start_time
    #     edge_src = dfg_edge.fr()
    #     edge_dst = dfg_edge.to()[]
    #     pass_name = edge_src+".PASS."+edge_dst
    #     self._DAG.addVertex(pass_name, {"type": "op", "optype": "PASS",})
    #     self._DAG.addNet([edge_src, pass_name], {"source_idx":attr[0], "sink_idx":0})
    #     self._DAG.addNet([pass_name, edge_dst], {"source_idx":attr[0], "sink_idx":0})

    def cluster_op(self, preload, fixed):
        self.clusetr = {}
        for op in preload:
            for net in self._DFG.netsOut(op):
                self.clusetr[net.to()[0]] = fixed[op]
            for net in self._DFG.netsIn(op):
                self.clusetr[net.fr()] = fixed[op]
        
    # @timethis
    def place(self, DFG: HyperGraph, compat: dict, topoSeq: list, logic_start_time: dict = {}, init: dict = {}, fixed: dict = {}, cache_line_size=1, random_chiose=False, Preload = [], dfg_cluster = {}, output_preload = False): 
        self._DFG = DFG
        self._compat = compat
        self._fixed = fixed
        self._cache_line_size = cache_line_size
        self.dfg_cluster = dfg_cluster
        self._topoSeq = reoderDictByList(self._DFG.topologic(), topoSeq) #self._DFG.topologic()
        # LOGP.log("info", reoderDictByList(self._DFG.topologic(), topoSeq))
        # LOGP.log("info", "reorder:")
        LOGP.log("info", self._topoSeq)
        LOGP.log("info", "toposeq:\n{}".format(list(self._topoSeq.keys())))
        tmp_dfg_cluster = {}
        for i_, j_ in dfg_cluster.items():
            if j_ not in tmp_dfg_cluster:
                tmp_dfg_cluster[j_] = []
            tmp_dfg_cluster[j_].append(i_)
        LOGP.log("info", "dfg_cluster:\n{}".format(tmp_dfg_cluster))

        # self.path_num = self._DFG.toNX().number_of_edges()
        
        # init logic starting time
        logic_start_time_for_all = {}
        for name, _ in DFG.vertices().items(): 
            logic_start_time_for_all[name] = 0
        
        # for name in self._topoSeq: 
        #     for net in self._DFG.netsOut(name):
        #         sink = net.to()[0]
        #         if name[0:2] == "IN": # is input port
        #             port = net.attrs()["source_idx"]
        #             if name+"."+str(port) in logic_start_time:
        #                 tmp_time = logic_start_time[name+"."+str(port)]
        #             else:
        #                 tmp_time = 0
        #         else:
        #             tmp_time = logic_start_time_for_all[name]
        #         logic_start_time_for_all[sink] = max(logic_start_time_for_all[sink], tmp_time)
        for name in self._topoSeq: 
            if name in logic_start_time:
                logic_start_time_for_all[name] = logic_start_time[name]
        self.logic_start_time = logic_start_time_for_all
        self._Router.initialization(DFG, self._fixed, self._cache_line_size, self._inPortSw, logic_start_time_for_all, self._adgNodeDict, output_preload)
        LOGP.log("info", "logic_start_time:\n\t{}".format(self.logic_start_time))
        self._last_end_time_adg = None
        
        self.compute_buf_order = []
        for vertex in self._topoSeq: 
            for net in DFG.netsIn(vertex):
                fr = net.fr()
                if "INPUT_" in fr:
                    match = re.match(r"INPUT_(\w+)", fr)
                    buf_name = match.group(1)
                    if buf_name not in self.compute_buf_order:
                        self.compute_buf_order.append(buf_name)
        
        self.cluster_op(preload=Preload, fixed=fixed)
        # if not improved for maxItersNoImprv, end
        maxItersNoImprv = 50
        # if not improved for restartIters, restart from the cached status
        restartIters = 20
        
        for k,v in init.items():
            if k not in fixed:
                self._placement[k] = v
        for k,v in fixed.items():
            if k not in init:
                self._placement[k] = v

        oldObj = 0x7fffffff
        minObj = 0x7fffffff

        def metropolis(diff, temper):
            if diff < 0:
                return True
            else:
                return random.random() < math.exp((-diff) / temper)
                    
        lastImprvIter = 0
        lastRestartIter = 0
        
        self._bestPlacement = self._fixed
        lastAcceptPlacement = self._fixed
        
        self._adgNodeAttr = {}
        best_adgNodeAttr = {}
        lastAccept_adgNodeAttr = {}    
            
        self._adgNodeTimePaths = dict()
        best_adgNodeTimePaths = dict()
        lastAccept_adgNodeTimePaths = dict()   
          
        self._forCheckPQ = AdgAttrPQ()
        best_forCheckPQ = AdgAttrPQ()
        lastAccept_forCheckPQ = AdgAttrPQ() 
               
        self._backCheckPQ = AdgAttrPQ()
        best_backCheckPQ = AdgAttrPQ()
        lastAccept_backCheckPQ = AdgAttrPQ() 
        
        self._sw_reg = {}
        best_sw_reg = {}
        lastAccept_sw_reg = {}
        self._sw_reg_info = {}
        best_sw_reg_info = {}
        lastAccept_sw_reg_info = {}
        
        sucess = False
        
        self.isPreload = False
        if not Preload:
            self.isPreload = True
        self.isInit = True
        self._Router.setAdgNodeAttr(self._adgNodeAttr, self._adgNodeTimePaths, self._forCheckPQ, self._backCheckPQ, self._sw_reg, self._sw_reg_info) 
        sucess = self.incrPlace(random_chiose)
        # LOGP.log("info", dict2str(self._placement))
        if sucess:
            self._adgNodeAttr, self._adgNodeTimePaths, self._forCheckPQ, self._backCheckPQ, self._sw_reg, self._sw_reg_info = self._Router.get_est_adg()
            oldObj = self._Router.get_latency(self._topoSeq, self._adgNodeTimePaths, self._placement, Preload)
            
            lastAcceptPlacement = self._placement.copy()
            lastAccept_adgNodeAttr = self._adgNodeAttr.copy()
            lastAccept_adgNodeTimePaths = self._adgNodeTimePaths.copy()
            lastAccept_forCheckPQ = self._forCheckPQ.copy()
            lastAccept_backCheckPQ = self._backCheckPQ.copy()
            lastAccept_sw_reg = self._sw_reg.copy()
            lastAccept_sw_reg_info = self._sw_reg_info
        else:
            LOG.log("error", dict2str(self._placement))
            # for sw_name, regs in self._Router._sw_config_reg.items():
            #     LOG.log("error", "{} config_regs:{}".format(sw_name, regs.get_regs_num()))
            LOG.log("error", "The first attempt to get the initial state fails, and the second attempt begins...")
            self._Router.initialization(DFG, self._fixed, self._cache_line_size, self._inPortSw, logic_start_time_for_all, self._adgNodeDict, output_preload)
            self._Router.setAdgNodeAttr({}, {}, AdgAttrPQ(), AdgAttrPQ(),{}, {}) 
            sucess = self.incrPlace(random_chiose)
            if sucess:
                self._adgNodeAttr, self._adgNodeTimePaths, self._forCheckPQ, self._backCheckPQ, self._sw_reg, self._sw_reg_info = self._Router.get_est_adg()
                oldObj = self._Router.get_latency(self._topoSeq, self._adgNodeTimePaths, self._placement, Preload)
                lastAcceptPlacement = self._placement.copy()
                lastAccept_adgNodeAttr = self._adgNodeAttr.copy()
                lastAccept_adgNodeTimePaths = self._adgNodeTimePaths.copy()
                lastAccept_forCheckPQ = self._forCheckPQ.copy()
                lastAccept_backCheckPQ = self._backCheckPQ.copy()
                lastAccept_sw_reg = self._sw_reg.copy()
                lastAccept_sw_reg_info = self._sw_reg_info

            else:
                LOG.log("error", dict2str(self._placement))
                # LOG.log("error", dict2str(self._Router._adgNodeTimePaths))
                LOG.log("error", "The second attempt also fails, and the algorithm ends...")
                raise ValueError("not found valide initial placement")
        self.isInit = False        
        for i in range(self._maxIters):
            
            sucess = self.pnr(self._temper, random_chiose)
            if sucess:
                self._adgNodeAttr, self._adgNodeTimePaths, self._forCheckPQ, self._backCheckPQ, self._sw_reg, self._sw_reg_info = self._Router.get_est_adg()
                newObj = self._Router.get_latency(self._topoSeq, self._adgNodeTimePaths, self._placement, Preload)
                # LOGP.log("info", "oldObj: {}, newObj: {}".format(oldObj, newObj))
                difObj = newObj - oldObj
                if(metropolis(difObj, self._temper)):
                    if(newObj < minObj):
                        minObj = newObj
                        self._bestPlacement = self._placement.copy()
                        best_adgNodeAttr, best_adgNodeTimePaths, best_forCheckPQ, best_backCheckPQ, best_sw_reg, best_sw_reg_info = self._Router.get_est_adg()
                        lastImprvIter = i
                        lastRestartIter = i
                        self._temper *= 0.9 #995
                    lastAcceptPlacement = self._placement.copy()
                    lastAccept_adgNodeAttr, lastAccept_adgNodeTimePaths, lastAccept_forCheckPQ, lastAccept_backCheckPQ, lastAccept_sw_reg, lastAccept_sw_reg_info = self._Router.get_est_adg()
                    oldObj = newObj
            else:
                self._placement = lastAcceptPlacement.copy()
                self._adgNodeAttr, self._adgNodeTimePaths, self._forCheckPQ, self._backCheckPQ, self._sw_reg, self._sw_reg_info = lastAccept_adgNodeAttr, lastAccept_adgNodeTimePaths, lastAccept_forCheckPQ, lastAccept_backCheckPQ, lastAccept_sw_reg, lastAccept_sw_reg_info
                self._Router.setAdgNodeAttr(self._adgNodeAttr, self._adgNodeTimePaths, self._forCheckPQ, self._backCheckPQ, self._sw_reg, self._sw_reg_info)
                
            # LOGP.log("debug", (utils.dict2str(self._placement))
            # if not improved for long time, STOP
            if(i - lastImprvIter > maxItersNoImprv):
                break     
            # if not improved for some time, restart from the cached status 
            if(i - lastRestartIter > restartIters):
                self._placement = self._bestPlacement.copy()
                self._adgNodeAttr, self._adgNodeTimePaths, self._forCheckPQ, self._backCheckPQ, self._sw_reg, self._sw_reg_info = best_adgNodeAttr, best_adgNodeTimePaths, best_forCheckPQ, best_backCheckPQ, best_sw_reg, best_sw_reg_info
                self._Router.setAdgNodeAttr(self._adgNodeAttr, self._adgNodeTimePaths, self._forCheckPQ, self._backCheckPQ, self._sw_reg, self._sw_reg_info)
                
                lastRestartIter = i
        if sucess:
            self.result = {}
            for _, item in best_adgNodeTimePaths.items():
                name = item.get_name()
                self.result[name] = item.route_path
            self._adgNodeAttr = best_adgNodeAttr
            self._last_end_time_adg = self._Router.get_lst_dfg(self._topoSeq, self._bestPlacement, best_adgNodeAttr)
            for sw_name, regs in self._sw_reg.items():
                LOGP.log("debug", "{} config_regs:{}".format(sw_name, regs.get_regs_num()))
            self.get_time_dfg(self._Router._adgNodeTimePaths, self._adgNodeAttr, topoSeq=self._topoSeq, placement=self._bestPlacement)
            return self._bestPlacement, self.result
        else:
            self.result = {}
            for _, item in lastAccept_adgNodeTimePaths.items():
                name = item.get_name()
                self.result[name] = item.route_path
            self._adgNodeAttr = lastAccept_adgNodeAttr
            self._last_end_time_adg = self._Router.get_lst_dfg(self._topoSeq, lastAcceptPlacement, lastAccept_adgNodeAttr)
            self.get_time_dfg(self._Router._adgNodeTimePaths, self._adgNodeAttr, topoSeq=self._topoSeq, placement=lastAcceptPlacement)
            return lastAcceptPlacement, self.result
            # return None, None
    
    def PreLoadplace(self, DFG: HyperGraph, compat: dict, topoSeq: list, logic_start_time: dict = {}, init: dict = {}, fixed: dict = {}, cache_line_size=1, random_chiose=False, Preload = [], dfg_cluster = {}, output_preload = False): 
        self._DFG = DFG
        self._compat = compat
        self._fixed = fixed
        self._cache_line_size = cache_line_size
        self.dfg_cluster = dfg_cluster
        self._topoSeq = reoderDictByList(self._DFG.topologic(), topoSeq) #self._DFG.topologic()

        LOGP.log("debug", "operation toppseq:\n" + " ".join(map(str, list(self._topoSeq.keys()))))
        
        # self.path_num = self._DFG.toNX().number_of_edges()
        
        # init logic starting time
        logic_start_time_for_all = {}
        for name, _ in DFG.vertices().items(): 
            logic_start_time_for_all[name] = 0
        
        for name in self._topoSeq: 
            for net in self._DFG.netsOut(name):
                sink = net.to()[0]
                if name[0:2] == "IN": # is input port
                    port = net.attrs()["source_idx"]
                    if name+"."+str(port) in logic_start_time:
                        tmp_time = logic_start_time[name+"."+str(port)]
                    else:
                        tmp_time = 0
                else:
                    tmp_time = logic_start_time_for_all[name]
                logic_start_time_for_all[sink] = max(logic_start_time_for_all[sink], tmp_time)
        self.logic_start_time = logic_start_time_for_all
        self._Router.initialization(DFG, self._fixed,  self._cache_line_size, self._inPortSw, logic_start_time_for_all, self._adgNodeDict, output_preload)
        LOGP.log("info", "logic_start_time:".format(self.logic_start_time))
        self._last_end_time_adg = None
        self.cluster_op(preload=Preload, fixed=fixed)
        for k,v in init.items():
            if k not in fixed:
                self._placement[k] = v
        for k,v in fixed.items():
            if k not in init:
                self._placement[k] = v

        self._bestPlacement = self._fixed
        self._adgNodeAttr = {}
        self._adgNodeTimePaths = dict()
        self._forCheckPQ = AdgAttrPQ()
        self._backCheckPQ = AdgAttrPQ()
        self._sw_reg = {}
        self._sw_reg_info = {}

        sucess = False
        self.isPreload = True
        self.isInit = True
        self._Router.setAdgNodeAttr(self._adgNodeAttr, self._adgNodeTimePaths, self._forCheckPQ, self._backCheckPQ, self._sw_reg, self._sw_reg_info) 
        sucess = self.incrPlace(random_chiose)
        if not sucess:
            LOG.log("warning", "The first attempt to get the initial state fails, and the second attempt begins...")
            self._Router.initialization(DFG, self._fixed, self._cache_line_size, self._inPortSw, 
                                        logic_start_time_for_all, self._adgNodeDict, output_preload)
            sucess = self.incrPlace(random_chiose)
            if not sucess:
                LOG.log("error", "The second attempt also fails, and the algorithm ends...")
                exit(1)
        self._adgNodeAttr, self._adgNodeTimePaths, self._forCheckPQ, self._backCheckPQ, self._sw_reg, self._sw_reg_info = self._Router.get_est_adg()
        # lat_adg = self._Router.get_latency(self._topoSeq, self._adgNodeTimePaths, self._placement, Preload)
        self.result = {}
        self.isInit = False
        for _, item in self._adgNodeTimePaths.items():
            name = item.get_name()
            self.result[name] = item.route_path
        # self._adgNodeAttr = self._adgNodeAttr
        self._last_end_time_adg = self._Router.get_lst_dfg(self._topoSeq, self._placement, self._adgNodeAttr)
        self.get_time_dfg(self._Router._adgNodeTimePaths, self._adgNodeAttr, topoSeq=self._topoSeq, placement=self._placement)
        for sw_name, regs in self._sw_reg.items():
            LOGP.log("debug", "{} config_regs:{}".format(sw_name, regs.get_regs_num()))
        return self._placement, self.result
        
    def getCfgInfo(self):
        # max_time = max(list(self._last_end_time_adg.values()))
        # for adg_name, adg_attr in self._adgNodeAttr.items():
        #     # if adg_name in self._outPortSw:
        #     #     continue
        #     if adg_name[0:2] == "PE":
        #         continue
        #     if adg_name[0:2] == "SW":
        #         for idx in range(len(adg_attr.edgePass)):
        #             ee = adg_attr.edgePass[idx]
        #             # dfg_edge = ee.edge
        #             logic_time_ = ee.logic_time
        #             # if fr[0:2] == "IN":
        #             #     to = dfg_edge.to()[0]
        #             #     logic_time_ = self.logic_start_time[to]
        #             adg_attr.edgePass[idx].time = ee.time + logic_time_ * max_time
        #             adg_attr.edgePass[idx].topo_index = list(self._topoSeq.keys()).index(ee.edge.fr())
        #         if any(adg_name in out_sw for out_sw in self._outPortSw):
        #             edge_pass = sorted(adg_attr.edgePass, key=lambda edge: (edge.logic_time, edge.topo_index, edge.time))
        #         else:
        #             edge_pass = sorted(adg_attr.edgePass, key=lambda edge: (edge.logic_time, edge.time))
        #         # if adg_name in self._outPortSw:
        #         #     edge_pass = sorted(adg_attr.edgePass, key=lambda edge: list(self._topoSeq.keys()).index(edge.edge.fr()))
        #         self._adgNodeAttr[adg_name].edgePass = edge_pass
        return self._adgNodeAttr
    
    def check_all_placement(self):
        return (len(self._placement) == len(self._topoSeq))
    
 
    def get_est_adg(self):
        return self._Router.get_est_adg()
    
    def get_lst_adg(self):
        return self._last_end_time_adg
    
    def get_topoSeq(self):
        return self._topoSeq
    
    def get_time_dfg(self, adgNodeTimePaths, adgNodeAttr, topoSeq, placement):
        route_cost = 0
        dfg_edg_lat = {}
        for _, item in adgNodeTimePaths.items():
            dfg_fr = item.dfg_edge.fr()
            dfg_to = item.dfg_edge.to()[0]
            route_cost += item.route_cost
            dfg_edg_lat[(dfg_fr, dfg_to)] = item.latency

        op_out_info = {}
        op_time_info = {}
        for adg_name, adg_attr in adgNodeAttr.items():
            if "PE" in adg_name:
                for edgeAttr in adg_attr.edgePass:
                    to_ = edgeAttr.edge.to()[0]
                    fr_ = edgeAttr.edge.fr()
                    node = fr_ if "OUTPUT" in to_ else to_
                    dstPort = edgeAttr.dstPort
                    out_to_reg = [item for item in dstPort if 'reg' in item]
                    if len(out_to_reg)>0:
                        op_out_info[node] = self._RRG.vertex(adg_name + "." + out_to_reg[0]).attrs()["latency"]
                    else:
                        op_out_info[node] = 0
                        
                    for net, time in edgeAttr.edge_time.items():
                        dfg_fr = net.fr()
                        dfg_to = net.to()[0]
                        op_time_info[(dfg_fr, dfg_to)] = time
                        
        
        latencyTableNode = {}
        lat_table = {dfg:0 for dfg in topoSeq}
        for dfgnode in topoSeq:
            adgNode = placement[dfgnode]
            latencyTableNode[dfgnode] = TGNode(adgNode)
            
        for dfgnode in topoSeq:
            tmp_lat_lable = []
            for net in self._DFG.netsIn(dfgnode):
                wire_time = dfg_edg_lat[(net.fr(), dfgnode)]
                op_wire_time = op_time_info[(net.fr(), dfgnode)] if (net.fr(), dfgnode) in op_time_info else 0
                tmp_lat_lable.append(op_wire_time)
                
                adg_fr_ = net.fr()
                adg_to_ = net.to()[0]
                fr_ = net.fr()
                to_ = net.to()[0]
                
                if "OUTPUT" in to_:
                    to_ = to_ + "." + str(net.attr("sink_idx")) + "." + str(net.attr("dst_bank_id"))
                    
                if "INPUT" in fr_:
                    fr_ = fr_ + "." + str(net.attr("source_idx")) + "." + str(net.attr("src_bank_id"))
                    
                latencyTableNode[adg_to_].update_fr({(fr_, to_):(wire_time, op_wire_time)})  
                latencyTableNode[adg_fr_].update_to({(fr_, to_):(wire_time, op_wire_time)})
                
            if tmp_lat_lable:
                lat_table[dfgnode] = max(tmp_lat_lable)
                if "op" in dfgnode:
                    latencyTableNode[dfgnode].set_alap(max(tmp_lat_lable))
        
        node_alap = {}
        for dfgnode in topoSeq:
            node_alap[dfgnode] = latencyTableNode[dfgnode].alap_time
        
        pe_op = {}
        for op, pe_ins in placement.items():
            if "op" in op:
                pe_ins_ = pe_ins.split(".")
                pe = pe_ins_[0] 
                if pe not in pe_op:
                    pe_op[pe] = []
                pe_op[pe].append(op)

        pe_op_sort = {}
        for pe, ops in pe_op.items():
            tmp = {}
            for op in topoSeq:
                if op in ops:
                    tmp[op] = latencyTableNode[op].alap_time
            pe_op_sort[pe] = list(dict(sorted(tmp.items(), key=lambda item: item[1])).keys())
       
        pe_op_index = {} 
        for _, value in pe_op_sort.items():
            pe_op_index.update({elem: index for index, elem in enumerate(value)})

        input_time = {}
        output_time = {}
        for node, info in latencyTableNode.items():
            if "INPUT" in node:
                tmp = []
                for edge, time_tmp in info.to.items():
                    to_node = edge[1]
                    prologue_is_op = False
                    for pro_edge in latencyTableNode[to_node].fr:
                        if "op" in pro_edge[0]:
                            prologue_is_op = True
                            break
                    if prologue_is_op:
                        time = latencyTableNode[to_node].alap_time - time_tmp[0]
                    else:
                        time = 0
                    tmp.append((edge, time))
                tmp = sorted(tmp, key=lambda item: pe_op_index[item[0][1]])
                tmp = {item[0][0] + "-" + item[0][1] + "-" + str(pe_op_index[item[0][1]]):item[1] for item in tmp}
                input_time[node] = tmp
            if "OUTPUT" in node:
                tmp = []
                for edge, time_tmp in info.fr.items():
                    time = time_tmp[0] + time_tmp[1]
                    tmp.append((edge, time))
                tmp = sorted(tmp, key=lambda item: pe_op_index[item[0][0]])
                tmp = {item[0][0] + "-" + item[0][1] + "-" + str(pe_op_index[item[0][0]]):item[1] for item in tmp}
                output_time[node] = tmp

        for node, info in input_time.items():
            LOG.log("info", "input_time {}:\n{}".format(node, dict2str(info)))
        for node, info in output_time.items():
            LOG.log("info", "output_time {}:\n{}".format(node, dict2str(info)))
        LOG.log("info", "pe_op_sort:\n{}".format(dict2str(pe_op_sort)))
        LOG.log("info", "op_in_pe_index:\n{}".format(dict2str(pe_op_index)))

        self.input_time = input_time
        self.output_time = output_time
        self.pe_op_sort = pe_op_sort
        self.pe_op_index = pe_op_index

    def get_buf_time_info(self):
        return self.input_time, self.output_time
    
    def get_pe_op_order(self):
        return self.pe_op_sort, self.pe_op_index            

        
        