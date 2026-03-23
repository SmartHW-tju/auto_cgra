import xmltodict
import json

import networkx as nx
import copy
from pathlib import Path
import numpy as np

from rsat.mapping import utils as utils
from rsat.mapping.utils import Base
from rsat.mapping.graph import HyperGraph
from rsat.mapping.utils import *
from rsat.logger import LOG, LOGP

const_itypes = {"int8", "uint8", "int16", "uint16", "int32", "uint32", "int64", "uint64",
                "byte", "ubyte", "ushort", "short", "intc", "uintc", "uint", "int"}
const_ftypes = {"float16", "half", "float32", "single", "float64", "double", "float"}
const_alias = {"float": "single", "int": "int32", "uint": "uint32"}

class Application(Base): 
    def __init__(self, filename = None, RRGConstraint = None): 
        self._DAG = HyperGraph()
        self._app_name = ""
        # key: node ID
        # value: opcode
        self._op_nodes = dict()
        self._app_compat = dict()
        # key: node ID
        # value: const value
        self._const_nodes = dict()
        self._input_nodes = dict()
        self._output_nodes = dict()
        self._reg_nodes = list()
        # key: tuple of edge
        # value: int of operand or None
        self._operands = dict()
        self.comments = []
        self.endian = ">" # default is big-endian
        self._constraint = dict()

        self.read_dot(filename)

        if not RRGConstraint is None: 
            info = utils.readfile(RRGConstraint)
            lines = info.split("\n")
            index = 0
            while index < len(lines): 
                line = lines[index]
                splited = line.split()
                if len(splited) > 1: 
                    temp = index
                    tempSplited = splited
                    self._constraint[tempSplited[0]] = tempSplited[1]
                    index += 1
                elif len(splited) == 0: 
                    index += 1
                    continue
                else: 
                    break
    
    # @timethis
    def read_dot(self, file):
        """set application data flow graph to this

        Args:
            file: file path to application dot

        Return:
            bool: whether the read successes or not

        Data requirement
            Node attributes:
                "type" attribute: type of the node
                    1. "op":    operational node
                    2. "const": constant value
                    3. "input": input data from memory (load)
                    4. "output" output data to memory (store)
                Additional attributes for each type
                    For "op" node
                        "opcode" attribute: string of opcode for ALU
                    For "const" node, either "float" or "int" attribute is needed
                        "float" attribute:  float value of the constant
                        "int" attribute:    int value of the constant

            Edge attributes:
                "operand" attributes (optional): int value to specify the dependent data must be inputted to which MUXs.
        """

        try: # read
            g = nx.nx_pydot.read_dot(file)
        except FileNotFoundError:
            LOG.log("error", file + " is not found")
            return False
        except TypeError:
            LOG.log("error", file + " cannot load as dot file")
            return False

        # get app name
        path = Path(file)
        self._app_name = path.stem

        # get comments
        if "graph" in g.graph:
            if "comment" in g.graph["graph"]:
                self.comments = g.graph["graph"]["comment"].strip('"').split(",")

        # endian setting
        if "little-endian" in self.comments:
            self.endian = "<"
        elif "big-endian" in self.comments:
            self.endian = ">"

        dag = nx.DiGraph(g)
        dag = self._inster_reg(dag)
        # check attributes of nodes
        for u, attr in dag.nodes(data=True):
            try:
                self._verifyNodeAttr(u, attr)
            except ValueError as E:
                print(E)
                return False
        # check attributes of edges
        for u1, u2, attr in dag.edges(data=True):
            source_idx = 0
            sink_idx = 0
            src_bank_id = 0
            dst_bank_id = 0
            if "source_idx" in attr:
                try:
                    source_idx = int(attr["source_idx"])
                except ValueError:
                    print("Operand must be a positive integer but",
                            attr["source_idx"], "is specified for edge",
                            u1, "->", u2)
                    return False
            if "sink_idx" in attr:
                try:
                    sink_idx = int(attr["sink_idx"])
                except ValueError:
                    print("Operand must be a positive integer but",
                            attr["sink_idx"], "is specified for edge",
                            u1, "->", u2)
                    return False
            if "src_bank_id" in attr:
                try:
                    src_bank_id = int(attr["src_bank_id"])
                except ValueError:
                    print("Operand must be a positive integer but",
                            attr["src_bank_id"], "is specified for edge",
                            u1, "->", u2)
                    return False
            if "dst_bank_id" in attr:
                try:
                    dst_bank_id = int(attr["dst_bank_id"])
                except ValueError:
                    print("Operand must be a positive integer but",
                            attr["dst_bank_id"], "is specified for edge",
                            u1, "->", u2)
                    return False
            
            self._operands[(u1,u2)] = [source_idx, sink_idx,src_bank_id,dst_bank_id]
        # chech input for each node
        for v in dag:
            if dag.in_degree(v) == 0 and dag.out_degree(v) == 0:
                print("App Error: operation ", v, "does not have input and output")

        # add nodes to DAG
        for u, attr in self._op_nodes.items():
            self._DAG.addVertex(u, {"type": "op", "optype": attr[0],})
        for u, val in self._const_nodes.items():
            self._DAG.addVertex(u, {"type": "reg","value": val,})
        for u, attr, in self._input_nodes.items():
            self._DAG.addVertex(u, {"type": "input",})
        for u, attr in self._output_nodes.items():
            self._DAG.addVertex(u, {"type": "output",})
        for u in self._reg_nodes:
            self._DAG.addVertex(u, {"type": "reg",})
        # add edges to DAG
        for (u1, u2), attr in self._operands.items():
            fr = str(u1)
            to = str(u2)
            assert fr in self._DAG.vertices(), "Application: Invalid edge source: " + fr
            assert to in self._DAG.vertices(), "Application: Invalid edge sink: " + to
            self._DAG.addNet([fr, to], {"source_idx":attr[0], "sink_idx":attr[1], "src_bank_id":attr[2], "dst_bank_id":attr[3]})
            # self._DAG.add_edge(u1, u2, operand = operand)
        return True

    def _verifyNodeAttr(self, node, attr):
        if "type" in attr.keys():
            attr_type = attr["type"]
            # op node
            if attr_type == "op":
                if not "opcode" in attr.keys():
                    raise ValueError("Missing opcode for node: ", node)
                else:
                    opcode = attr["opcode"]
                if not "operand" in attr.keys():
                    operand = 1
                else:
                    operand = int(attr["operand"])
                if not "outport" in attr.keys():
                    outport = 1
                else:
                    outport = int(attr["outport"])
                self._op_nodes[node] = [opcode, operand, outport]
                self._app_compat[node] = opcode
            # const node
            elif attr_type == "const":
                self._const_nodes[node] = self._decode_const(node, attr)
                self._app_compat[node] = "reg"
            elif attr_type == "input":
                if not "port" in attr.keys():
                    self._input_nodes[node] = 1
                else:
                    self._input_nodes[node] = attr["port"]
                self._app_compat[node] = "InPort"
            elif attr_type == "output":
                if not "port" in attr.keys():
                    self._output_nodes[node] = 1
                else:
                    self._output_nodes[node] = attr["port"]
                self._app_compat[node] = "OutPort"
            elif attr_type == "reg":
                self._reg_nodes.append(node)
                self._app_compat[node] = "reg"
            else:
                raise ValueError("Unknown node type \"{0}\" for node: {1}".format(attr_type, node))
        else:
            raise ValueError("Missing type attribute for node: " + node)

    def _inster_reg(self,g):
        G = g.copy()
        
        # remove self-loop
        cycles = list(nx.simple_cycles(G))
        filtered_cycles = [cycle for cycle in cycles if len(cycle) == 1 and cycle[0] == cycle[-1]]
        i=0
        for cycle in filtered_cycles:
            for edge in g.edges(cycle):
                source, target = edge
                new_node = source + "_reg"
                node_attr = {"type":"reg"}
                if source == target:
                    edges_reg_attr = G.get_edge_data(*edge)
                    G.remove_edge(*edge)
                    node_in_edge_attr = {"source_idx":edges_reg_attr["source_idx"]}
                    node_out_edge_attr = {"sink_idx":edges_reg_attr["sink_idx"]}
                    G.add_node(new_node,**node_attr)
                    G.add_edge(cycle[0], new_node, **node_in_edge_attr)
                    G.add_edge(new_node, cycle[0], **node_out_edge_attr)
                    i=i+1
                for u, attr in g.nodes(data=True):
                    if (u == target) and attr["type"] == "output":
                        G.remove_edge(*edge)
                        G.add_node(new_node,**node_attr)
                        G.add_edge(new_node, target)
        # single processing element multi operation
        return G

    def _decode_const(self, node, attr):
        if not "datatype" in attr.keys():
            dtype = "int"
        else:
            dtype = attr["datatype"].strip("\"")

        if not "value" in attr.keys():
            value = "0"
        else:
            value = attr["value"].strip("\"")

        if dtype in const_itypes:
            cstr = value
            if cstr.startswith("0x"):
                base = 16
                cstr = cstr[2:]
            else:
                base = 10
            try:
                cvalue = int(cstr, base)
            except ValueError:
                print("Warning: unable to decode {0} as {1} type value", value, dtype)

        elif dtype in const_ftypes:
            try:
                cvalue = float(value)
            except ValueError:
                print("Warning: unable to decode {0} as {1} type value", value, dtype)

        else:
            raise ValueError("Missing const value (int or float) for node: " + node)

        if dtype in const_alias:
            dtype = const_alias[dtype]
        # convert to the specified data type
        return int(getattr(np, dtype)(cvalue).newbyteorder(self.endian).tobytes().hex(), 16)
        
    def dumpGraph(self):
        return "\n".join(self._DAG.info().split("\n"))
    
    def getAppName(self):
        """Returns application name
        """
        return self._app_name

    def compat(self):
        return self._app_compat

    def getDAG(self):
        return copy.deepcopy(self._DAG)

    def getRRGConstraint(self):
        return self._constraint

    def hasConst(self):
        """Returns wheather the application has constant values or not.
        """
        return len(self._const_nodes) > 0

    def getInputCount(self):
        return len(self._input_nodes)

    def getOutputCount(self):
        return len(self._output_nodes)

    def getConstValue(self, node):
        return self._const_nodes[node]