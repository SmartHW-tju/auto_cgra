import networkx as nx
from networkx.algorithms import isomorphism as iso
from networkx.algorithms import clique
import random
from collections import OrderedDict

import rsat.mapping.utils as utils
from rsat.mapping.utils import Base
from rsat.mapping.graph import HyperGraph
from rsat.mapping.protocols import *

class MazeRouter(Base): 

    _MAXNUM = 16
    _MAXLEN = 16

    def __init__(self, RRG, patience=256): 
        self._RRG = RRG
        self._patience = patience
        self._DFG = None
        self._results = {}
        self._placement = None
        self._mappingDFG = None

    def routeDFG(self, DFG, placement, used): 
        self._links = {}
        self._paths = {}
        self._results = {}
        toRoute = []
        self._DFG = DFG
        self._placement = placement
        for fr in DFG.vertices().keys(): 
            for net in DFG.netsOut(fr): 
                for to in net.to():
                    frSplited = fr.split(".")
                    toSplited = to.split(".")
                    if not frSplited[0] in placement or not toSplited[0] in placement: 
                        continue
                    frFU = placement[frSplited[0]]
                    toFU = placement[toSplited[0]]
                    
                    frFUSplited = frFU.split(".")
                    toFUSplited = toFU.split(".")
                        
                    tmp_candidates = []
                    if (frFUSplited[0] == toFUSplited[0]) and (frFUSplited[1].split("_")[0] != "reg") and  (toFUSplited[1].split("_")[0] != "reg"): 
                        for name, vertex in self._RRG.vertices().items(): 
                            nameSplited = name.split(".")
                            if (nameSplited[0] == frFUSplited[0]) and (nameSplited[1].split("_")[0] == "reg") and len(nameSplited)==2:
                                tmp_candidates.append(name)
                        if len(tmp_candidates) == 0: 
                            return None        
                        pos = random.randint(0, len(tmp_candidates) - 1)
                        count = 0
                        while tmp_candidates[pos] in used: 
                            pos = random.randint(0, len(tmp_candidates) - 1)
                            count += 1
                            if count > 1024: 
                                print("FAILED: Not enough candidates:", tmp_candidates[pos])
                                return None
                        frRRG = frFU + ".out" + str(net.attrs()["source_idx"])
                        toRRG_reg =  tmp_candidates[pos] + ".in0"
                        frRRG_reg =  tmp_candidates[pos] + ".out0"
                        toRRG =  toFU + ".in" + str(net.attrs()["sink_idx"])
                        if not (frSplited[0] == to or toSplited[0] == fr): 
                            toRoute.append((frRRG, toRRG_reg))
                            toRoute.append((frRRG_reg, toRRG))
                    else:     
                        frRRG = frFU + ".out" + str(net.attrs()["source_idx"])
                        toRRG =  toFU + ".in" + str(net.attrs()["sink_idx"])
                        if not (frSplited[0] == to or toSplited[0] == fr): 
                            toRoute.append((frRRG, toRRG))
                        else: 
                            assert len(frSplited) == 1 or len(toSplited) == 1
        return self.route(toRoute)

    def findRoute(self, link): 
        g = self._RRG.toNX()
        shortest_path = nx.dijkstra_path(g, link[0], link[1])
        if (len(shortest_path) < MazeRouter._MAXLEN) & (len(shortest_path) > 0): 
            return True
        return False                        

    def route(self, links): 
        candidates = {}
        numdist = []
        
        def get_dist(name):
            splite = name[0].split("-")
            return int(splite[2])
        
        for link in links: 
            paths = self._find(link)
            candidates[link] = sorted(list(paths.keys()), key=lambda x: len(x))
        self._results = {}
        for link, index in candidates.items(): 
            numdist.append(get_dist(index))
            self._results[link] = self._paths[self._links[link][0]]
        return sum(numdist)
    
    def results(self): 
        return self._results

    def _find(self, link): 
        links = []
        paths = {}
        
        g = self._RRG.toNX()
 
        if link in self._links: 
            tmps = self._links[link]
            for tmp in tmps: 
                paths[tmp] = self._paths[tmp]
            return paths
        shortest_path = nx.dijkstra_path(g, link[0], link[1])
        shortest_path_length = nx.dijkstra_path_length(g, link[0], link[1])
        name = link[0] + "-" + link[1] + "-" + str(len(shortest_path)) +  "-delay-" + str(shortest_path_length)
        if len(shortest_path) < MazeRouter._MAXLEN: 
            paths[name] = shortest_path
            links.append(name)
                        
        self._links[link] = links
        for key, value in paths.items(): 
            self._paths[key] = value
        return paths

    def _proprocess(self):
        paths = {}
        has_pass = False
        for link, path in self._results.items():
            for idx in range(len(path)):
                node = path[idx]
                nodeSplited = node.split(".")
                if nodeSplited[1] == "Pass":
                    assert len(path) > 3
                    has_pass = True
                    fr_1 = path[0]
                    fr_2 = path[idx+2]
                    to_1 = path[idx]
                    to_2 = path[-1]
                    paths[(fr_1, to_1)] = path[0:idx]
                    paths[(fr_2, to_2)] = path[idx+2:-1]
                    break
            if not has_pass: 
                paths[link] = path
        self._results = paths

    def calEdgeRouteLat(self, latency_type="latency"):
        topoSeq = self._DFG.topologic()
        g = nx.DiGraph()
        nodes = set()
        fr_to_letency = dict()
        self._latency = []
        for link_name, _ in self._paths.items():
            linkSplited = link_name.split("-")
            fr_ = linkSplited[0].split(".")
            to_ = linkSplited[1].split(".")
            fr = fr_[0] if len(fr_) == 2 else fr_[0]+"."+fr_[1]
            to = to_[0]  if len(to_) == 2 else to_[0]+"."+to_[1]
            latency = int(linkSplited[4])
            nodes.add(fr)
            nodes.add(to)
            fr_to_letency[(fr, to)] = latency
        for i in nodes:
            vertex = self._RRG.vertex(i)
            g.add_node(i, latency= 0 if vertex is None else vertex.attr(latency_type))
        for fr_to, latency in fr_to_letency.items():
            g.add_edge(fr_to[0], fr_to[1], latency=latency)
        source = utils.find_keys_with_extreme_values(topoSeq, min)
        for fr in source:
            dfs_edges = list(nx.dfs_edges(g, source=self._placement[fr]))
            for edge in dfs_edges:
                self._latency.append(g.get_edge_data(*edge)[latency_type])
        self._mappingGraph = self._DFG.copy()
        for node in self._placement:
            self._mappingGraph.vertex(node).addAttr("opLatency", 0 if g.nodes.data()[self._placement[node]][latency_type] is None else g.nodes.data()[self._placement[node]]["latency"])
        for fr in self._mappingGraph.vertices().keys():
            for idx in range(len(self._mappingGraph.netsOut(fr))):
                net = self._mappingGraph.netsOut(fr)[idx]
                latency = nx.dijkstra_path_length(g, self._placement[net.fr()], self._placement[net.to()[0]], weight=latency_type)
                self._mappingGraph.netsOut(fr)[idx].addAttr(latency_type, latency)
        for fr in self._mappingGraph.vertices().keys():
            for idx in range(len(self._mappingGraph.netsIn(fr))):
                net = self._mappingGraph.netsIn(fr)[idx]
                latency = nx.dijkstra_path_length(g, self._placement[net.fr()], self._placement[net.to()[0]], weight=latency_type)
                self._mappingGraph.netsIn(fr)[idx].addAttr(latency_type, latency)
        
    def get_latency(self,latency_type="latency"):
        self.calEdgeRouteLat(latency_type)
        topoNode = self._DFG.topologic()
        latencyTable = {}
        for dfgnode in topoNode:
            if self._mappingGraph.vertex(dfgnode).attr("type") == "output":
                latencyTable[dfgnode] = {}
                latencyTable[dfgnode]["routeLat"] = []
                for net in self._mappingGraph.netsIn(dfgnode):
                    latencyTable[dfgnode]["routeLat"].append(net.attr(latency_type))
                latencyTable[dfgnode]["latency"] = max(latencyTable[dfgnode]["routeLat"])
            elif self._mappingGraph.vertex(dfgnode).attr("type") == "op": 
                latencyTable[dfgnode] = {}
                latencyTable[dfgnode]["opLat"] = self._mappingGraph.vertex(dfgnode).attr("opLatency")
                latencyTable[dfgnode]["routeLat"] = []
                for net in self._mappingGraph.netsIn(dfgnode):
                    latencyTable[dfgnode]["routeLat"].append(net.attr(latency_type))
                latencyTable[dfgnode]["latency"] = latencyTable[dfgnode]["opLat"] + max(latencyTable[dfgnode]["routeLat"])    
            else:
                latencyTable[dfgnode] = {}
                latencyTable[dfgnode]["latency"] = 0
        topoNode = list(OrderedDict(sorted(self._DFG.topologic().items(), key=lambda x: x[1], reverse=True)).keys())
        maxLatency = 0

        # print(utils.dict2str(self._placement))
        print(utils.dict2str(latencyTable))
        self._outputLat = {}
        for dfgNode in topoNode:
            lat = {dfgNode: latencyTable[dfgnode]["latency"]}
            for cur in topoNode:
                if (cur not in latencyTable.keys()) or (cur not in lat.keys()):
                    cur_lat = 0
                else:
                    cur_lat = lat[cur] 
                for net in self._mappingGraph.netsIn(cur):
                    pre = net.fr()
                    if pre not in lat:
                        lat[pre] = latencyTable[pre]["latency"] + cur_lat
                    else:
                        lat[pre] = max(lat[pre], latencyTable[pre]["latency"] + cur_lat)
            # print(lat)
            maxLatency = max(maxLatency, max(list(lat.values())))
            if self._mappingGraph.vertex(dfgnode).attr("type") == "output":
                adgNode = self._placement[dfgnode]
                self._outputLat[adgNode] = max(list(lat.values()))
        return maxLatency
    
    def getOutputLatency(self):
        return self._outputLat
    
    def getInputLatency(self,latency_type="latency"):
        topoNode = self._DFG.topologic()
        inputLat = {}
        for dfgnode in topoNode:
            if self._mappingGraph.vertex(dfgnode).attr("type") == "input":
                maxLat = 0
                for net in self._mappingGraph.netsOut(dfgnode):
                    to = net.to()
                    routeLat = net.attr(latency_type)
                    if self._mappingGraph.vertex(to).attr("type") == "op":
                        maxLat = max(maxLat, routeLat + self._mappingGraph.vertex(dfgnode).attr("opLatency"))
                    else:
                        maxLat = max(maxLat, routeLat)
            adgNode = self._placement[dfgnode]
            inputLat[adgNode] = maxLat
        return inputLat
    