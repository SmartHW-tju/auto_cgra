import os

from rsat.mapping.utils import Base
from rsat.mapping.graph import HyperGraph
from rsat.mapping.utils import int2bin, log2ceil, list2str


curr_path = os.path.dirname(os.path.abspath(os.path.expanduser(__file__)))
full_ssinst_path = os.path.abspath(os.path.join(curr_path, "../../../hdl/src/main/resources/full.ssinst"))
class FullInst():
    def __init__(self, file_path=full_ssinst_path):
        self.full_inst = {}
        with open(file_path,"r") as file:
            for item in file:
                infos = item.split()
                info = {}
                if(len(infos) <= 3) or (infos[0][0] == "#"):
                    continue
                info["NumOperands"] = int(infos[2])
                info["Latency"] = int(infos[3])
                self.full_inst[infos[0]] = info
    
    def max_num_operand(self, insts:list):
        max_num = 0
        for ins, info in self.full_inst.items():
            if ins in insts:
                max_num = max(max_num, info["NumOperands"])
        return max_num
    
    def max_delay(self, insts:list):
        delay = 0
        for ins, info in self.full_inst.items():
            if ins in insts:
                delay = max(delay, info["Latency"])
        return delay

# In order to improve the utilization of registers in CGRA, 
# the latency of the switch is set to the maximum register delay, 
# and the actual delay is 1
global max_reg_read_latency 
max_reg_read_latency = 3
    
class PE(Base): 
    def __init__(self, info = {}): 
        global max_reg_read_latency
        if len(info) == 0: 
            info = {"input_nodes": [], "output_nodes": [], "data_width": "32"}
        if not "input_nodes" in info: 
            info["input_nodes"] = []
        if not "output_nodes" in info: 
            info["output_nodes"] = []
        if not "data_width" in info: 
            info["data_width"] = 32
        if not "graph" in info: 
            info["graph"] = []
        assert "col_idx" in info, "ProcessingElement: not found col_idx " 
        assert "col_idx" in info, "ProcessingElement: not found row_idx " 
        self._name    = str("PE_"+str(info["id"]))
        self._inputs  = info["input_nodes"].copy()
        self._outputs = info["output_nodes"].copy()
        self._width   = int(info["data_width"])
        self._peCoord = (int(info["row_idx"]), int(info["col_idx"]))
        self._regfile_size = int(info["register_file_size"])
        self._operations = info["operations"]
        self._operation_operands = info["operation_operands"]
        self._graphAbs  = HyperGraph()
        self._graphAbsSimple  = HyperGraph()
        self._graphInfo = info["graph"]
        self._graph     = HyperGraph()
        self._coords = dict()
        self._operation_latency = info["operation_latency"]
        self._reg_latency = info["register_read_latency"]
        max_reg_read_latency = max(max_reg_read_latency, self._reg_latency)
        self._pip_max_delay = info["max_delay"]

        self._id = int(info["id"])
        self._num_input = int(info["num_input"])
        self._num_output = int(info["num_output"])
        self._config_width = int(info["config_width"])
        self._data_width = int(info["data_width"])
        self._granularity = int(info["granularity"])
        self._max_util = int(info["max_util"])
        self._flow_control = bool(info["flow_control"])
        
        self._full_insts = FullInst()
        self._max_num_operand = self._full_insts.max_num_operand(self._operations)
        self._max_delay = self._full_insts.max_delay(self._operations)
        self._num_id_bit = log2ceil(int(info["num_node"]))
        self._num_config_index_bit = log2ceil(self._max_util)
        self._num_operand_sel_bit = log2ceil(self._num_input + self._regfile_size + 1)
        self._num_delay_sel_bit = log2ceil(self._max_delay+1) if self._flow_control else 1
        self._decomposer = self._data_width / self._granularity
        self._num_opcode_bit = log2ceil(len(self._operations) + 1)
        self._num_offset_bit = log2ceil(self._decomposer)
        self._num_output_bit = log2ceil(self._num_output + self._regfile_size + 1)
        
        self._num_tail_zero = None
        if not self._flow_control:
            if self._max_util > 1:
                num_tail_zero = (self._config_width -
                                1 -  # data valid
                                self._num_config_index_bit -  # configure register index
                                self._num_config_index_bit -  # Number of registers polled
                                self._num_id_bit -  # node id
                                self._max_num_operand * self._num_operand_sel_bit -  # select source port for each operand
                                self._max_num_operand * self._num_delay_sel_bit -  # Set delay in non-flow control mode
                                self._num_opcode_bit -  # select operator
                                self._num_offset_bit -  # the offset of output
                                self._num_output_bit -  # select sink port
                                1 -  # output_broadcast
                                2 -  # execute mode
                                self._num_config_index_bit)  # jump pointer index
            else:
                self._num_tail_zero = (self._config_width -
                                self._1 -  # data valid
                                self._num_id_bit -  # node id
                                self._max_num_operand * self._num_operand_sel_bit -  # select source port for each operand
                                self._max_num_operand * self._num_delay_sel_bit -  # Set delay in non-flow control mode
                                self._num_opcode_bit -  # select operator
                                self._num_offset_bit -  # the offset of output
                                self._num_output_bit -  # select sink port
                                1)  # output_broadcast
        else:
            if self._max_util > 1:
                self._num_tail_zero = (self._config_width -
                                1 -  # data valid
                                self._num_config_index_bit -  # configure register index
                                self._num_config_index_bit -  # Number of registers polled
                                self._num_id_bit -  # node id
                                self._max_num_operand * self._num_operand_sel_bit -  # select source port for each operand
                                self._num_opcode_bit -  # select operator
                                self._num_offset_bit -  # the offset of output
                                self._num_output_bit -  # select sink port
                                1 -  # output_broadcast
                                2 -  # execute mode
                                self._num_config_index_bit)  # jump pointer index
            else:
                self._num_tail_zero = (self._config_width -
                                1 -  # data valid
                                self._num_id_bit -  # node id
                                self._max_num_operand * self._num_operand_sel_bit -  # select source port for each operand
                                self._num_opcode_bit -  # select operator
                                self._num_offset_bit -  # the offset of output
                                self._num_output_bit -  # select sink port
                                1)  # output_broadcast

        
        # if not self._flow_control:
        #     if self._max_util > 1:
        #         self._num_tail_zero = (self._config_width
        #                                - 1 
        #                                - self._num_config_index_bit 
        #                                - self._num_config_index_bit 
        #                                - self._num_id_bit 
        #                                - self._max_num_operand * self._num_operand_sel_bit
        #                                - self._max_num_operand * self._num_delay_sel_bit 
        #                                - self._num_opcode_bit 
        #                                - self._num_offset_bit 
        #                                - self._num_output_bit 
        #                                - 1 
        #                                - 2 
        #                                - self._num_config_index_bit)
        #     else:
        #         self._num_tail_zero = (self._config_width
        #                                - 1 
        #                                - self._num_id_bit 
        #                                - self._max_num_operand * self._num_operand_sel_bit 
        #                                - self._max_num_operand * self._num_delay_sel_bit 
        #                                - self._num_opcode_bit 
        #                                - self._num_offset_bit 
        #                                - self._num_output_bit 
        #                                - 1
        #                                - 2 
        #                                - self._num_config_index_bit 
        #                                )
        # else:
        #     if self._max_util > 1:
        #         self._num_tail_zero = (self._config_width 
        #                                - 1 
        #                                - self._num_config_index_bit 
        #                                - self._num_config_index_bit
        #                                - self._num_id_bit 
        #                                - self._max_num_operand * self._num_operand_sel_bit 
        #                                - self._num_opcode_bit 
        #                                - self._num_offset_bit 
        #                                - self._num_output_bit 
        #                                - 1 
        #                                - 2 
        #                                - self._num_config_index_bit )
        #     else:
        #         self._num_tail_zero = (self._config_width 
        #                                - 1 
        #                                - 2 
        #                                - self._num_id_bit 
        #                                - self._max_num_operand * self._num_operand_sel_bit 
        #                                - self._num_opcode_bit 
        #                                - self._num_offset_bit 
        #                                - self._num_output_bit 
        #                                - 1)

        for idx in range(len(self._operations)): 
            typeUnit = self._name + "." + self._operations[idx]
            self._coords[typeUnit] = self._peCoord
            self._graphAbs.addVertex(typeUnit, {"type": typeUnit, "device": self._operations[idx], "unit": typeUnit, "latency":self._operation_latency[idx],"actual_latency":self._operation_latency[idx], "maxDelay":self._pip_max_delay, "operands":self._operation_operands[idx], "config_reg":self._max_util})
            for in_idx in range(self._operation_operands[idx]): 
                in_name = typeUnit + ".in" + str(in_idx)
                self._graphAbs.addVertex(in_name, {"type": "__INPUT_PORT__", "device": self._operations[idx] + ".in" + str(in_idx), })
                self._graphAbs.addNet([in_name, typeUnit], {"latency":0,"actual_latency":0})
            self._graphAbs.addVertex(typeUnit + ".out0", {"type": "__OUTPUT_PORT__", "device": typeUnit + ".out0", })
            # self._graphAbs.addNet([typeUnit, typeUnit + ".out0"], {"latency":self._reg_latency if self._operations[idx] is "Pass" else self._operation_latency[idx],"actual_latency":self._operation_latency[idx]})
            self._graphAbs.addNet([typeUnit, typeUnit + ".out0"], {"latency":self._operation_latency[idx],"actual_latency":self._operation_latency[idx]})

            self._graphAbsSimple.addVertex(typeUnit, {"type": typeUnit, "device": self._operations[idx], "unit": typeUnit, "latency":self._operation_latency[idx],"actual_latency":self._operation_latency[idx], "maxDelay":self._pip_max_delay, "operands":self._operation_operands[idx], "config_reg":self._max_util})

        for idx in range(self._regfile_size): 
            name = self._name + "." + str("reg_" + str(idx))
            self._coords[name] = self._peCoord
            self._graphAbs.addVertex(name, {"type": name, "device": "reg", "unit": name, "maxDelay":0, "latency":self._reg_latency})
            name_in = self._name + ".reg_" + str(idx) + ".in0"
            name_out = self._name + ".reg_" + str(idx) + ".out0"
            self._graphAbs.addVertex(name_in, {"type": "__INPUT_PORT__", "device": "reg" + str(idx) + ".in0", "unit": str("reg" + str(idx))})
            self._graphAbs.addVertex(name_out, {"type": "__OUTPUT_PORT__", "device": "reg" + str(idx) + ".out0", "unit": str("reg" + str(idx))})
            self._graphAbs.addNet([name_in, name], {"latency":0, "actual_latency":0})
            self._graphAbs.addNet([name, name_out], {"latency":0, "actual_latency":0})
            
            self._graphAbsSimple.addVertex(name, {"type": name, "device": "reg", "unit": name, "maxDelay":0, "latency":self._reg_latency})
        
        self._graphAbsSimple.addVertex(self._name + ".in", {"type": "__INPUT_PORT__", "device": self._name + ".in"})
        for idx in range(info["num_input"]): 
            name = self._name + "." + str("in" + str(idx))
            self._graphAbs.addVertex(name, {"type": "__INPUT_PORT__", "device": self._name + "." + name, "pe": self._name})
        
        self._graphAbsSimple.addVertex(self._name + ".out", {"type": "__INPUT_PORT__", "device": self._name + ".out"})
        for idx in range(info["num_output"]): 
            name = self._name + "." + str("out" + str(idx))
            self._graphAbs.addVertex(name, {"type": "__OUTPUT_PORT__", "device": self._name + "." + name, "pe": self._name})
            
        for in_idx in range(info["num_input"]):
            for idx in range(len(self._operations)):
                for op_in_idx in range(self._operation_operands[idx]): 
                    fr = self._name + "." + str("in" + str(in_idx))
                    to = self._name + "." + self._operations[idx] + ".in" + str(op_in_idx)
                    assert fr in self._graphAbs.vertices(), "PE: Invalid edge source: " + fr
                    assert to in self._graphAbs.vertices(), "PE: Invalid edge sink: " + to
                    self._graphAbs.addNet([fr, to], {"latency":1,"actual_latency":1})
                    
        for idx in range(len(self._operations)):
            typeUnit = self._name + "." + self._operations[idx]
            self._graphAbsSimple.addNet([self._name + ".in", typeUnit], {})
                  
        for in_idx in range(self._regfile_size): 
            for idx in range(len(self._operations)):
                for op_in_idx in range(self._operation_operands[idx]): 
                    fr = self._name + ".reg_" + str(in_idx) + ".out0"
                    to = self._name + "." + self._operations[idx] + ".in" + str(op_in_idx)
                    assert fr in self._graphAbs.vertices(), "PE: Invalid edge source: " + fr
                    assert to in self._graphAbs.vertices(), "PE: Invalid edge sink: " + to
                    self._graphAbs.addNet([fr, to], {"latency":self._reg_latency,"actual_latency":1})
                
                fr = self._name + ".reg_" + str(in_idx)
                to = self._name + "." + self._operations[idx]
                self._graphAbsSimple.addNet([fr, to], {"latency":self._reg_latency})
        
        for idx in range(len(self._operations)):
            typeUnit = self._name + "." + self._operations[idx]
            fr = typeUnit + ".out0"
            assert fr in self._graphAbs.vertices(), "PE: Invalid edge source: " + fr
            for out_idx in range(info["num_output"]): 
                to = self._name + "." + str("out" + str(out_idx))
                assert to in self._graphAbs.vertices(), "PE: Invalid edge sink: " + to
                self._graphAbs.addNet([fr, to], {"latency":1, "actual_latency":1})
            self._graphAbsSimple.addNet([typeUnit, self._name + ".out"], {})

        for idx in range(len(self._operations)):
            typeUnit = self._name + "." + self._operations[idx]
            fr = typeUnit + ".out0"
            assert fr in self._graphAbs.vertices(), "PE: Invalid edge source: " + fr
            for out_idx in range(self._regfile_size): 
                to = self._name + ".reg_" + str(out_idx) + ".in0"
                assert to in self._graphAbs.vertices(), "PE: Invalid edge sink: " + to
                self._graphAbs.addNet([fr, to], {"latency":1, "actual_latency":1})
                self._graphAbsSimple.addNet([self._name + "." + self._operations[idx], self._name + ".reg_" + str(out_idx)], {})
                
        self._graph = self._graphAbs.copy()
    
    def instruction(self):
        return self._operations
    
    def name(self): 
        return self._name

    def inputs(self): 
        return self._inputs

    def outputs(self): 
        return self._outputs

    def input(self, index): 
        if index >= len(self._inputs): 
            return None
        return self._inputs[index]
    
    def output(self, index): 
        if index >= len(self._inputs): 
            return None
        return self._outputs[index]

    def width(self): 
        return self._width

    def coords(self): 
        return self._coords
    
    def graphAbs(self): 
        return self._graphAbs

    def graphAbsSimple(self): 
        return self._graphAbsSimple

    def graph(self): 
        return self._graph
    
    def dumpGraphAbs(self):
        return '\n'.join(self._graphAbs.info().split('\n'))
               
    def dumpGraph(self):
        return '\n'.join(self._graph.info().split('\n'))
               
    def dumpRRG(self):
        return '\n'.join(self._graph.info().split('\n'))
    
    def info(self): 
        return "ProcessingElement Name: "    + self._name + "\t -> " + \
               "coords: "    + self._coords + "; " + \
               "Inputs: "  + list2str(self._inputs) + "; " + \
               "Outputs: " + list2str(self._outputs) + "; " + \
               "Width: "   + str(self._width) + "."
    def get_num_operand(self):
        return self._max_num_operand
    
    def get_num_output(self):
        return self._num_output + self._regfile_size
    
    def get_instructions(self):
        return self._instructions

    def get_id_bits(self, node_id):
        return int2bin(node_id, self._num_id_bit)
    
    def get_config_index_bits(self, config_index):
        return int2bin(config_index, self._num_config_index_bit)
    
    def get_curr_num_util_bits(self, curr_num_util):
        return int2bin(curr_num_util, self._num_config_index_bit)
    
    def get_input_bits(self, num:list):
        bits = ""
        for i in num:
            bits = bits + int2bin(i, self._num_operand_sel_bit)
        if len(num) < max(self._operation_operands):
            for i in range(max(self._operation_operands) - len(num)):
                bits = bits + int2bin(0, self._num_operand_sel_bit)
        return bits
    
    def get_delay_bits(self, delay:list):
        bits = ""
        for i in delay:
            bits = bits + int2bin(i, self._num_delay_sel_bit)
        return bits
    
    def get_opcode_bits(self, opcode):
        op_idx = self._operations.index(opcode)
        return int2bin(op_idx, self._num_opcode_bit)
    
    def get_offset_bits(self, offset):
        return int2bin(offset, self._num_offset_bit)
    
    def get_output_select_bits(self, output):
        return int2bin(output, self._num_output_bit)
    
    def get_output_broadcast_bits(self, output_broadcast):
        return int2bin(output_broadcast, 1)
    
    def get_instr(self, config_index, curr_num_util, operand_source: list,
                    operand_delay: list, opcode: str, offset_select: int,  output_select: int,
                    output_broadcast: int, exe_mode: int, jump_pointer: int):
        
        config_inst = "1"
        config_inst = config_inst + int2bin(self._id, self._num_id_bit)
        if(self._max_util > 1):
            config_inst = config_inst + self.get_config_index_bits(config_index)
            config_inst = config_inst + self.get_curr_num_util_bits(curr_num_util)
            
        config_inst = config_inst + self.get_input_bits(operand_source)
        if not self._flow_control:
            config_inst = config_inst + self.get_delay_bits(operand_delay)
        
        config_inst = config_inst + self.get_opcode_bits(opcode)
        
        if self._decomposer > 1:
            config_inst = config_inst + self.get_offset_bits(offset_select)
            
        config_inst = config_inst + self.get_output_select_bits(output_select)
        config_inst = config_inst + int2bin(output_broadcast, 1)
        config_inst = config_inst + int2bin(exe_mode, 2)
        config_inst = config_inst + int2bin(jump_pointer, self._num_config_index_bit) 
        config_inst = config_inst + ("1" * self._num_tail_zero)

        assert len(config_inst) == self._config_width, "PE: Invalid config width"
        
        return config_inst


class Switch(Base): 
    def __init__(self, info = {}): 
        global max_reg_read_latency
        if len(info) == 0: 
            info = {"input_nodes": [], "output_nodes": []}
        if not "input_nodes" in info: 
            info["input_nodes"] = []
        if not "output_nodes" in info: 
            info["output_nodes"] = []
        if not "graph" in info: 
            info["graph"] = []
        assert "col_idx" in info, "switch: not found col_idx " 
        assert "col_idx" in info, "switch: not found row_idx " 
        self._name      = str("SW_" + str(info["id"]))
        self._inputs    = info["input_nodes"].copy()
        self._outputs   = info["output_nodes"].copy()
        self._graphAbs  = HyperGraph()
        self._graphInfo = info["graph"]
        self._graph     = HyperGraph()
        self._graphAbsSimple  = HyperGraph()
        self._coords = dict()
        self._coords[self._name] = (int(info["row_idx"]), int(info["col_idx"]))
        
        self._id = info["id"]
        self._num_id_bit =log2ceil(int(info["num_node"]))
        self._num_input = info["num_input"]
        self._num_output = info["num_output"]
        self._config_width = info["config_width"]
        self._data_width = info["data_width"]
        self._max_util = info["max_util"]
        self._granularity = info["granularity"]
        self._flow_control = info["flow_control"]
        self._id_bit =log2ceil(info["num_node"])
        self._config_index_bit = log2ceil(self._max_util)
        self._source_sel_bit = log2ceil(self._num_input + 1)
        self._decomposer = self._data_width // self._granularity
        self._offset_bit = log2ceil(self._decomposer)

        if self._max_util > 1:
            self._num_tail_zero = self._config_width - 1 - 2*self._config_index_bit - self._id_bit - self._num_output*(self._source_sel_bit + self._offset_bit) - 2*self._config_index_bit - self._source_sel_bit
        else:
            self._num_tail_zero = self._config_width - 1 - self._id_bit - self._num_output*(self._source_sel_bit + self._offset_bit) - 2*self._config_index_bit
        
        self._graphAbsSimple.addVertex(self._name, {"device": "SW"})
        
        for idx in range(info["num_input"]): 
            name = self._name + "." + str("in" + str(idx))
            self._graphAbs.addVertex(name, {"type": "__INPUT_PORT__", "device": "SW", "switch": self._name, "config_reg":self._max_util})
        for idx in range(info["num_output"]): 
            name = self._name + "." + str("out" + str(idx))
            self._graphAbs.addVertex(name, {"type": "__OUTPUT_PORT__", "device": "SW", "switch": self._name, "config_reg":self._max_util})
        for in_idx in range(info["num_input"]):
            for out_idx in range(info["num_output"]):
                fr = self._name + "." + str("in" + str(in_idx))
                to = self._name + "." + str("out" + str(out_idx))
                assert fr in self._graphAbs.vertices(), "Switch: Invalid edge source: " + fr
                assert to in self._graphAbs.vertices(), "Switch: Invalid edge sink: " + to
                # self._graphAbs.addNet([fr, to], {"latency":max_reg_read_latency, "actual_latency":1})
                self._graphAbs.addNet([fr, to], {"latency":1, "actual_latency":1, "config_reg":self._max_util})

        self._graph = self._graphAbs.copy()

    def inputs(self): 
        return self._inputs

    def outputs(self): 
        return self._outputs

    def input(self, index): 
        if index >= len(self._inputs): 
            return None
        return self._inputs[index]
    
    def output(self, index): 
        if index >= len(self._inputs): 
            return None
        return self._outputs[index]

    def coords(self): 
        return self._coords
    
    def graphAbs(self): 
        return self._graphAbs

    def graphAbsSimple(self): 
        return self._graphAbsSimple

    def graph(self): 
        return self._graph

    def info(self): 
        return "Switch Name: " + self._name + "\n" + \
               " -> Switch Abstract HyperGraph: " + "\n\t".join([""] + self._graphAbs.info().split("\n")) + "\n" + \
               " -> Switch HyperGraph: " + "\n\t".join([""] + self._graph.info().split("\n"))
               
    def dumpGraphAbs(self):
        return '\n'.join(self._graphAbs.info().split('\n'))
               
    def dumpGraph(self):
        return '\n'.join(self._graph.info().split('\n'))
               
    def dumpRRG(self):
        return '\n'.join(self._graph.info().split('\n'))

    def get_num_input(self):
        return self._num_input
    
    def get_num_output(self):
        return self._num_output

    def get_id_bits(self):
        return int2bin(self._id, self.num_id_bit)
    
    def get_config_index_bits(self, config_index):
        return int2bin(config_index, self._config_index_bit)
    
    def get_curr_num_util_bits(self, curr_num_util):
        return int2bin(curr_num_util, self._config_index_bit)
    
    def get_source_sel_bits(self, source_sel:list):
        bits = ""
        assert len(source_sel) == self._num_output, "SwitchCfgGen: source length not match"
        for i in source_sel:
            bits = bits + int2bin(i, self._source_sel_bit)
        return bits

    def get_offset_bits(self, offset:list):
        bits = ""
        assert len(offset) == self._num_output, "SwitchCfgGen: offset length not match"
        for i in offset:
            bits = bits + int2bin(i, self._offset_bit)
        return bits

    def get_mate_bits(self, mate:int):
        return int2bin(mate, self._config_index_bit)
    
    def get_instr(self, config_index: int, curr_num_util: int, sources_select: list, 
                  offset_select: list,  sources_mate_select: int, drain_mate_select: int, earliest_port:int):
        if(self._max_util >1):
            total_cfg_width = 1 + 2*self._config_index_bit + self._num_id_bit + self._num_output * (self._source_sel_bit + self._offset_bit) + 2*self._config_index_bit + self._source_sel_bit
        else:
            total_cfg_width = 1 + self._num_id_bit + self._num_output * (self._source_sel_bit + self._offset_bit) + 2*self._config_index_bit
        assert total_cfg_width <= self._config_width, "SwitchCfgGen: config_width not match, need_cfg_width = {}, but the config width is {}".format(total_cfg_width, self._config_width)
        
        config_inst = "1"
        config_inst = config_inst + int2bin(self._id, self._num_id_bit)
        assert len(int2bin(self._id, self._num_id_bit)) == self._num_id_bit
        if(self._max_util > 1):
            config_inst = config_inst + self.get_config_index_bits(config_index)
            assert len(self.get_config_index_bits(config_index)) == self._config_index_bit
            
            config_inst = config_inst + self.get_curr_num_util_bits(curr_num_util)
            assert len(self.get_curr_num_util_bits(curr_num_util)) == self._config_index_bit

        config_inst = config_inst + self.get_source_sel_bits(sources_select)
        assert len(self.get_source_sel_bits(sources_select)) == self._num_output * self._source_sel_bit

        config_inst = config_inst + self.get_offset_bits(offset_select)
        assert len(self.get_offset_bits(offset_select)) == self._num_output * self._offset_bit

        config_inst = config_inst + self.get_mate_bits(sources_mate_select)
        
        config_inst = config_inst + self.get_mate_bits(drain_mate_select)
        
        if(self._max_util >1):
            config_inst = config_inst + int2bin(earliest_port, self._source_sel_bit)
        
        config_inst = config_inst + ("1" * self._num_tail_zero)

        # print(f"SwitchCfgGen config_message = {config_inst}")
        # print("id = {}, config_index = {}, curr_num_util = {}, sources_select = {}, offset_select = {}".format(self._id, 
        #                                                                                                        config_index, 
        #                                                                                                        curr_num_util, 
        #                                                                                                        sources_select, 
        #                                                                                                        offset_select))
        # print(f"SwitchCfgGen config_message = {config_inst}")
        # decimal_value = int(config_inst, 2)
        # hex_value = hex(decimal_value)
        # print(hex_value)
        assert len(config_inst) == self._config_width, "SwitchCfgGen: config_width not match"
        return config_inst


class Port(Base): 
    def __init__(self, name, info = {}, portType= None): 
        if len(info) == 0: 
            info = {"input_nodes": [], "output_nodes": []}
        if not "input_nodes" in info: 
            info["input_nodes"] = []
        if not "output_nodes" in info: 
            info["output_nodes"] = []
        if not "graph" in info: 
            info["graph"] = []
        assert "col_idx" in info, "ProcessingElement: not found col_idx " 
        assert "col_idx" in info, "ProcessingElement: not found row_idx " 
        self._name      = str(name + "_"+ str(info["id"]))
        self._inputs    = info["input_nodes"].copy()
        self._outputs   = info["output_nodes"].copy()
        self._graphAbs  = HyperGraph()
        self._graphAbsSimple = HyperGraph()
        self._graphInfo = info["graph"]
        self._graph     = HyperGraph()
        self._coords = dict()
        self._coords[self._name] = (int(info["row_idx"]), int(info["col_idx"]))
        
        self._id = info["id"]
        self._num_id_bit =log2ceil(int(info["num_node"]))
        self._max_dim = info["max_dim"]
        self._rd_wr_addr_width = info["rd_wr_addr_width"]
        self._port_sel_addr_width = info["port_sel_addr_width"]
        self._mask_bits = info["mask_bits"]
        self._config_width = info["config_width"]
        self._config_type_width = info["config_type_width"]
        self._mem_height = info["mem_height"]
        
        self._fetch_addr_width = info["fetch_addr_width"]
        self._height_addr_width = info["height_addr_width"]
        self._cyc_int_bit = info["cyc_int_bit"]
        self._cyc_decimal_bit = info["cyc_decimal_bit"]
        self._in_out_name = None
        
        if name == "InPort":
            self._num_port = info["num_output"]
        elif name == "OutPort":
            self._num_port = info["num_input"]
        else:
            self._num_port = 0
        self._rd_addr_id = 0
        self._rd_addr_max_dim = 0
        self._rd_addr_mask_bits = 0
        self._rd_addr_addr_width = 0
        self._rd_addr_config_width = 0

        self._wr_addr_id = 0
        self._wr_addr_max_dim = 0
        self._wr_addr_mask_bits = 0
        self._wr_addr_addr_width = 0
        self._wr_addr_config_width = 0
        
        self._graphAbsSimple.addVertex(self._name, {"portType":name})

        self._graphAbs.addVertex(self._name, {"type": name, "device": name, "portType":name, "maxDelay":0})

        # output port
        for idx in range(info["num_input"]): 
            port_name = self._name + "." + str("in" + str(idx))
            self._graphAbs.addVertex(port_name, {"type": "__OUTPUT_PORT__", "device": port_name, "Port": self._name})
            fr = port_name
            to = self._name
            assert fr in self._graphAbs.vertices(), "Port: Invalid edge source: " + fr
            assert to in self._graphAbs.vertices(), "Port: Invalid edge sink: " + to
            self._graphAbs.addNet([fr, to], {"latency":0,"actual_latency":0})
        
        # input port 
        for idx in range(info["num_output"]): 
            port_name = self._name + "." + str("out" + str(idx))
            self._graphAbs.addVertex(port_name, {"type": "__INPUT_PORT__", "device": port_name, "Port": self._name})
            fr = self._name
            to = port_name
            assert fr in self._graphAbs.vertices(), "Port: Invalid edge source: " + fr
            assert to in self._graphAbs.vertices(), "Port: Invalid edge sink: " + to
            self._graphAbs.addNet([fr, to], {"latency":0, "actual_latency":0})

        self._graph = self._graphAbs.copy()

    def inputs(self): 
        return self._inputs

    def outputs(self): 
        return self._outputs

    def input(self, index): 
        if index >= len(self._inputs): 
            return None
        return self._inputs[index]
    
    def output(self, index): 
        if index >= len(self._inputs): 
            return None
        return self._outputs[index]
    
    def coords(self): 
        return self._coords
    
    def graphAbs(self): 
        return self._graphAbs

    def graphAbsSimple(self): 
        return self._graphAbsSimple

    def graph(self): 
        return self._graph

    def addAddrGen(self, id, max_dim, mask_bits, addr_width, config_width, cyc_int_bit, cyc_decimal_bit, is_wr=False):
        if is_wr:
            self._wr_addr_id = id
            self._wr_addr_max_dim = max_dim
            self._wr_addr_mask_bits = mask_bits
            self._wr_addr_addr_width = addr_width
            self._wr_addr_config_width = config_width
            self._wr_cyc_int_bit = cyc_int_bit
            self._wr_cyc_decimal_bit = cyc_decimal_bit            
            # self._wr_config_type_width = config_type_width
        else:
            self._rd_addr_id = id
            self._rd_addr_max_dim = max_dim
            self._rd_addr_mask_bits = mask_bits
            self._rd_addr_addr_width = addr_width
            self._rd_addr_config_width = config_width
            self._rd_cyc_int_bit = cyc_int_bit
            self._rd_cyc_decimal_bit = cyc_decimal_bit
            # self._rd_config_type_width = config_type_width

    def info(self): 
        return "Port Name: " + self._name + "\n" + \
               " -> Port Abstract HyperGraph: " + "\n\t".join([""] + self._graphAbs.info().split("\n")) + "\n" + \
               " -> Port HyperGraph: " + "\n\t".join([""] + self._graph.info().split("\n"))
               
    def dumpGraphAbs(self):
        return '\n'.join(self._graphAbs.info().split('\n'))
               
    def dumpGraph(self):
        return '\n'.join(self._graph.info().split('\n'))
               
    def dumpRRG(self):
        return '\n'.join(self._graph.info().split('\n'))

# generate module item
class Top(Base): 
    def __init__(self, name, info = {}): 
        self.nodes = info["nodes"]
        self.links = info["links"]
        self._name = name
        self._pesRaw = []
        self._switchesRaw = []
        self._inportsRaw = []
        self._outputsRaw = []
        for node in self.nodes:
            if node["nodeType"] == "processing element":
                self._pesRaw.append(node)
            elif node["nodeType"] == "switch":
                self._switchesRaw.append(node)
            elif node["nodeType"] == "input port":
                self._inportsRaw.append(node)
            elif node["nodeType"] == "output port":
                self._outputsRaw.append(node)
            
        self._graphAbs = HyperGraph()
        self._graph    = HyperGraph()
        self._graphAbsSimple = HyperGraph()
        self._coords = dict()
        self._inst = dict()
        
        self._port_name ={}
        if "In1" in info:
            self._port_name["inp1"] = str("InPort_"+str(info["In1"]))
        if "In2" in info:
            self._port_name["inp2"] = str("InPort_"+str(info["In2"]))
        if "In3" in info:
            self._port_name["inp3"] = str("InPort_"+str(info["In3"]))
        if "In4" in info:
            self._port_name["inp4"] = str("InPort_"+str(info["In4"]))
        if "Out1" in info:
            self._port_name["out1"] = str("OutPort_"+str(info["Out1"]))
        if "Out2" in info:
            self._port_name["out2"] = str("OutPort_"+str(info["Out2"]))
        
        self.construct(self._pesRaw, self._switchesRaw, self._inportsRaw, self._outputsRaw, self.links)

    def get_port_name(self, port_name):
        if not port_name in self._port_name:
            raise Exception("Invalid port name, arch just support InPort and OutPort: {}".format(list(self._port_name.keys())))
        return self._port_name[port_name]

    def name(self):
        return self._name
    
    def graphAbs(self): 
        return self._graphAbs

    def graph(self): 
        return self._graph

    def graphAbsSimple(self): 
        return self._graphAbsSimple

    def construct(self, pe, switches, inports, outports, links): 
        self._port_mem_bank = {}
        port_mem_bank_tmp = {}
        for pe_info in self._pesRaw: 
            prefixedPE = PE(pe_info)
            self._coords.update(prefixedPE.coords())
            self._graphAbs.extend(prefixedPE.graphAbs())
            self._inst[prefixedPE.name()] = prefixedPE.instruction()
            self._graphAbsSimple.extend(prefixedPE.graphAbsSimple())
            
        for sw_info in self._switchesRaw: 
            prefixedSW = Switch(sw_info)
            self._coords.update(prefixedSW.coords())
            self._graphAbs.extend(prefixedSW.graphAbs())
            self._graphAbsSimple.extend(prefixedSW.graphAbsSimple())
            
        for inport_info in self._inportsRaw: 
            prefixedInPort = Port("InPort", inport_info)
            self._coords.update(prefixedInPort.coords())
            self._graphAbs.extend(prefixedInPort.graphAbs())
            self._graphAbsSimple.extend(prefixedInPort.graphAbsSimple())
            port_mem_bank_tmp[prefixedInPort._name] = prefixedInPort._num_port
            
        for outport_info in self._outputsRaw: 
            prefixedOutPort = Port("OutPort", outport_info)
            self._coords.update(prefixedOutPort.coords())
            self._graphAbs.extend(prefixedOutPort.graphAbs())
            self._graphAbsSimple.extend(prefixedOutPort.graphAbsSimple())
            port_mem_bank_tmp[prefixedOutPort._name] = prefixedOutPort._num_port
        
        for p_, adg_ in self._port_name.items():
            self._port_mem_bank[p_] = port_mem_bank_tmp[adg_]
        
        for link in self.links:
            source = link["source"]
            source_name = ""
            if source[1] == "switch":
                source_name = source_name + "SW_"
            elif source[1] == "processing element":
                source_name = source_name + "PE_"
            elif source[1] == "input port":
                source_name = source_name + "InPort_"
            elif source[1] == "output port":
                source_name = source_name + "OutPort_"
            fr = source_name + str(source[0])
            
            simple_fr = fr
            if source[1] == "processing element":
                simple_fr = fr +".out"
                
            if source[1] == "input port":
                fr = fr +".out"
            elif source[1] == "output port":
                fr = fr +".out"
            else:
                fr = fr + ".out"
            fr = fr + str(link["source_out_idx"])
            
            sink = link["sink"]
            sink_name = ""
            if sink[1] == "switch":
                sink_name = sink_name + "SW_"
            elif sink[1] == "processing element":
                sink_name = sink_name + "PE_"
            elif sink[1] == "input port":
                sink_name = sink_name + "InPort_"
            elif sink[1] == "output port":
                sink_name = sink_name + "OutPort_"
            to = sink_name + str(sink[0])
            
            simple_to = to
            if sink[1] == "processing element":
                simple_to = to +".in"
                
            if sink[1] == "input port":
                to = to +".in"
            elif sink[1] == "output port":
                to = to +".in"
            else:
                to = to + ".in"
            to = to + str(link["sink_in_idx"])
            
            assert fr in self._graphAbs.vertices(), "Module: Invalid edge source: " + fr
            assert to in self._graphAbs.vertices(), "Module: Invalid edge sink: " + to
            self._graphAbs.addNet([fr, to], {"latency":0,"actual_latency":0})
            
            assert simple_fr in self._graphAbsSimple.vertices(), "Module: Invalid edge source: " + simple_fr
            assert simple_to in self._graphAbsSimple.vertices(), "Module: Invalid edge sink: " + simple_to
            self._graphAbsSimple.addNet([simple_fr, simple_to], {"latency":0,"actual_latency":0})
            
            self._graph = self._graphAbs.copy()
            
    def coords(self): 
        return self._coords
    
    def info(self): 
        return "Module Name: " + self._name + "\n" + \
               " -> Module Abstract HyperGraph: " + "\n\t".join([""] + self._graphAbs.info().split("\n")) + "\n" + \
               " -> Module HyperGraph: " + "\n\t".join([""] + self._graph.info().split("\n"))
    
    def get_instructions(self):
        return self._inst
    
    def dumpGraphAbs(self):
        return "\n".join(self._graphAbs.info().split("\n"))
    
    def dumpgraphAbsSimple(self):
        return "\n".join(self._graphAbsSimple.info().split("\n"))
        
    def dumpGraph(self):
        return "\n".join(self._graph.info().split("\n"))
    
    def dumpRRG(self):
        return "\n".join(self._graph.info().split("\n"))