from rsat.mapping.place import *
from rsat.mapping.route import *
from rsat.mapping.arch import *
from rsat.mapping.Application import *

from rsat.pnr_utils import get_PE_in_port_num, get_SW_in_port_num, get_sw_src_dst_port
from rsat.logger import LOG
from bitstring import BitArray

import re
from queue import PriorityQueue
from collections import deque
import os, json

class PnRRes():
    def __init__(self, mapping_info, schedule_resulut, 
                 last_end_time, topoSeq, 
                 input_time, output_time, 
                 pe_op_sort, pe_op_index,
                 compute_buf_order):
        self.mapping_info = mapping_info
        self.schedule_resulut = schedule_resulut
        self.last_end_time = last_end_time
        self.topoSeq = topoSeq
        self.input_time = input_time
        self.output_time = output_time
        self.pe_op_sort = pe_op_sort
        self.pe_op_index = pe_op_index
        self.compute_buf_order = compute_buf_order
        

class PnR():
    def __init__(self, arch, dfgInfo, preload_seq, comput_seq, use_astar = False, cache_line_size=1, port_constraints={}, silent=False):
        
        # self.arch_file_ = archfile
        self.arch_ = arch
        self.preload_seq_ = preload_seq
        self.comput_seq_ = comput_seq
        self.cache_line_size_ = cache_line_size
        self.place_ = AnnealingPlacer(self.arch_, use_astar = use_astar, silent=silent) # Placer(self.arch_, silent=silent)

        
        self.last_end_time = {}
        
        self.topoSeq = {}
        
        self.InOutPort_ = {}
        
        self.arch_top_ = self.arch_.top()
        
        self.rrg     = self.arch_.getRRG()
        self.coords  = self.arch_.getCoords()
        self.constraint_ = None
        self.preLoad_ = None
        
        self.adg_mem_bank = self.arch_.get_port_bank()
        
        if dfgInfo["preLoad"]["consts"]:
            self.constraint_ = dfgInfo["preLoad"]["consts"]
            
            path = os.path.join(os.getcwd(), 'tmp')
            dot_name = path + "/preload.dot"
            self.preLoad_ = Application(dot_name)
            self.preLoad_dfg_ = self.preLoad_.getDAG()
            self.preLoad_compat_ = self.preLoad_.compat()
            self.preLoad_rrg_constraint_ = {}
            
            if "preload" in port_constraints:
                tmp = port_constraints["preload"]
                for port, adg_node in tmp.items():
                    self.preLoad_rrg_constraint_[port] = self.get_Arch_port_name(adg_node)

                self.InOutPort_["preload"] = self.preLoad_rrg_constraint_
            
            # print(self.preLoad_.getDAG().topologic())
            
        if dfgInfo["compute"]["ops"]:
            
            import pydot
            (graph,) = pydot.graph_from_dot_file(r"./tmp/compute.dot")
            graph.write_png(r"./tmp/compute.png")
            path = os.path.join(os.getcwd(), 'tmp')
            dot_name = path + "/compute.dot"
            self.compute_ = Application(dot_name)
            self.compute_dfg_ = self.compute_.getDAG()
            # self.compute_dfg_.dump("./tmp/compute.txt")
            self.compute_compat_ = self.compute_.compat()
            
            self.compute_rrg_constraint_ = {}
            if "compute" in port_constraints:
                tmp = port_constraints["compute"]
                for port, adg_node in tmp.items():
                    self.compute_rrg_constraint_[port] = self.get_Arch_port_name(adg_node)
                self.InOutPort_["compute"] = self.compute_rrg_constraint_
    
    def storeResult(self):
        return PnRRes(mapping_info = self.mapping_info,
                              schedule_resulut = self.schedule_resulut,
                              last_end_time = self.last_end_time,
                              topoSeq = self.topoSeq,
                              input_time = self.input_time,
                              output_time = self.output_time,
                              pe_op_sort  = self.pe_op_sort,
                              pe_op_index = self.pe_op_index,
                              compute_buf_order = self.compute_buf_order
                            )

    
    
    def recoverResult(self, PnRRes):
        self.mapping_info = PnRRes.mapping_info
        self.schedule_resulut = PnRRes.schedule_resulut
        self.last_end_time = PnRRes.last_end_time
        self.topoSeq = PnRRes.topoSeq
        self.input_time = PnRRes.input_time
        self.output_time = PnRRes.output_time
        self.pe_op_sort  = PnRRes.pe_op_sort
        self.pe_op_index = PnRRes.pe_op_index
        self.compute_buf_order = PnRRes.compute_buf_order
        
        LOG.log("title", "PreLoad P&R Result")
        LOG.log("info", "Placement: {}".format(dict2str(self.schedule_resulut["preLoad"]["placement"])))
        LOG.log("info", "Route: {}".format(dict2str(self.schedule_resulut["preLoad"]["routing"])))
        LOG.log("title", "Compute P&R Result")
        LOG.log("info", "Placement: {}".format(dict2str(self.schedule_resulut["compute"]["placement"])))
        LOG.log("info", "Route: {}".format(dict2str(self.schedule_resulut["compute"]["routing"])))
        LOG.log("info", "pe_op_index: {}".format(dict2str(self.pe_op_index)))
    def get_Arch_port_name(self, port):
        return self.arch_top_.get_port_name(port)
    
    def getInOutPort(self):
        return self.InOutPort_
    
    def get_lst_adg(self):
        return self.last_end_time
    
    def pnr_with_fix_preload(self, logic_start_time, output_preload, dfg_cluster):
        self.schedule_resulut = {}
        self.mapping_info = {}
        
        self.dfg_cluster = dfg_cluster
        
        preLoad = []
        self.place_.clear()
        if self.preLoad_:
            LOG.log("info", "PreLoad PnR..")
            # start  = time.perf_counter()
            placement, routing = self.place_.PreLoadplace(self.preLoad_dfg_, 
                                                   self.preLoad_compat_, 
                                                   self.preload_seq_, 
                                                   fixed=self.preLoad_rrg_constraint_,
                                                   dfg_cluster = dfg_cluster["preload"])

            self.mapping_info["preLoad"] = self.place_.getCfgInfo()
            # end  = time.perf_counter()
            self.schedule_resulut["preLoad"] = {"placement": placement, "routing": routing}
            
            LOG.log("title", "PreLoad P&R Result")
            LOG.log("info", "Placement: \n{}".format(dict2str(placement)))
            LOG.log("info", "Route: \n{}".format(dict2str(routing)))
            
            for const in self.constraint_:
                self.compute_rrg_constraint_[const] = placement[const]
                preLoad.append(const)
            LOG.log("info", "end time each op: \n{}".format(self.place_.get_lst_adg()))
            self.last_end_time["preLoad"] = max(list(self.place_.get_lst_adg().values()))
            self.topoSeq["preLoad"] = list(self.place_.get_topoSeq().keys())
        
        
        LOG.log("debug", "compute_rrg_constraint: \n{}".format(dict2str(self.compute_rrg_constraint_)))
        self.place_.clear()
        LOG.log("info", "Compute PnR..")
        # print(preLoad)
        # print(self.compute_rrg_constraint_)
        placement, routing = self.place_.place(self.compute_dfg_, 
                                               self.compute_compat_, 
                                               self.comput_seq_, 
                                               logic_start_time=logic_start_time,
                                               fixed=self.compute_rrg_constraint_, 
                                               cache_line_size=self.cache_line_size_, 
                                               random_chiose=False, 
                                               Preload = preLoad,
                                               dfg_cluster = dfg_cluster["compute"],
                                               output_preload = output_preload)
        LOG.log("title", "Compute P&R Result")
        LOG.log("info", "Placement: {}".format(dict2str(placement)))
        LOG.log("info", "Route: {}".format(dict2str(routing)))
        
        self.input_time, self.output_time = self.place_.get_buf_time_info()
        self.pe_op_sort, self.pe_op_index = self.place_.get_pe_op_order()

        LOG.log("info", "end time each op: \n{}".format(self.place_.get_lst_adg()))
        self.mapping_info["compute"] = self.place_.getCfgInfo()
        
        self.schedule_resulut["compute"] = {"placement": placement, "routing": routing}
        
        comp_time = 0
        for _, out_info in self.output_time.items():
            comp_time = max(comp_time, max(list(out_info.values())))
        self.last_end_time["compute"] = max(list(self.place_.get_lst_adg().values())) # comp_time
        
        self.topoSeq["compute"] = list(self.place_.get_topoSeq().keys())
        
        self.compute_buf_order = self.place_.compute_buf_order
        LOG.log("debug", "buf order: {}".format(self.compute_buf_order))

    def pnr_without_fix_preload(self, logic_start_time, output_preload, dfg_cluster):
        self.schedule_resulut = {}
        self.mapping_info = {}
        
        self.dfg_cluster = dfg_cluster
        
        preLoad = []
        self.place_.clear()
        if self.preLoad_:
            LOG.log("info", "PreLoad PnR..")
            # start  = time.perf_counter()
            placement, routing = self.place_.place(self.preLoad_dfg_, 
                                                   self.preLoad_compat_, 
                                                   self.preload_seq_, 
                                                   fixed=self.preLoad_rrg_constraint_,
                                                   dfg_cluster = dfg_cluster["preload"])
            self.mapping_info["preLoad"] = self.place_.getCfgInfo()
            # end  = time.perf_counter()
            self.schedule_resulut["preLoad"] = {"placement": placement, "routing": routing}
            
            LOG.log("title", "PreLoad P&R Result")
            LOG.log("info", "Placement: {}".format(dict2str(placement)))
            LOG.log("info", "Route: {}".format(dict2str(routing)))
            
            for const in self.constraint_:
                self.compute_rrg_constraint_[const] = placement[const]
                preLoad.append(const)
                
            LOG.log("info", "end time each op: \n{}".format(self.place_.get_lst_adg()))
            self.last_end_time["preLoad"] = max(list(self.place_.get_lst_adg().values()))
            self.topoSeq["preLoad"] = list(self.place_.get_topoSeq().keys())

        LOG.log("debug", "compute_rrg_constraint: \n{}".format(dict2str(self.compute_rrg_constraint_)))
        self.place_.clear()
        LOG.log("info", "Compute PnR..")
        # print(preLoad)
        # print(self.compute_rrg_constraint_)
        placement, routing = self.place_.place(self.compute_dfg_, 
                                               self.compute_compat_, 
                                               self.comput_seq_, 
                                               logic_start_time=logic_start_time,
                                               fixed=self.compute_rrg_constraint_, 
                                               cache_line_size=self.cache_line_size_, 
                                               random_chiose=False, 
                                               Preload = preLoad,
                                               dfg_cluster = dfg_cluster["compute"],
                                               output_preload = output_preload)
        
        LOG.log("title", "PreLoad P&R Result")
        LOG.log("info", "Placement: {}".format(dict2str(placement)))
        LOG.log("info", "Route: {}".format(dict2str(routing)))
        LOG.log("info", "end time each op: \n{}".format(self.place_.get_lst_adg()))
        
        self.input_time, self.output_time = self.place_.get_buf_time_info()
        self.pe_op_sort, self.pe_op_index = self.place_.get_pe_op_order()
        
        self.mapping_info["compute"] = self.place_.getCfgInfo()
        
        self.schedule_resulut["compute"] = {"placement": placement, "routing": routing}
        
        comp_time = 0
        for _, out_info in self.output_time.items():
            comp_time = max(comp_time, max(list(out_info.values())))
        self.last_end_time["compute"] = max(list(self.place_.get_lst_adg().values())) # comp_time
        self.topoSeq["compute"] = list(self.place_.get_topoSeq().keys())

        self.compute_buf_order = self.place_.compute_buf_order
        LOG.log("debug", "buf order: {}".format(self.compute_buf_order))

    def pnr(self, logic_start_time, output_preload, dfg_cluster):
        self.output_preload = output_preload
        # self.pnr_without_fix_preload(logic_start_time)
        # return self.schedule_resulut, self.mapping_info
        try:
            self.place_.clear()
            self.pnr_with_fix_preload(logic_start_time, output_preload, dfg_cluster)
            return self.schedule_resulut, self.mapping_info
        except ValueError:
            LOG.log("warning", "P&R failed with fixed preload...")
            self.place_.clear()
            self.pnr_without_fix_preload(logic_start_time, output_preload, dfg_cluster)
            return self.schedule_resulut, self.mapping_info

    def get_pnr_result(self):
        return self.schedule_resulut, self.mapping_info

    def generate_config_bit(self, cache_size, data_width, granularity, dfg_cluster, intrin_name="defualt", folding_mode = False, rewrite = False):
        
        self.config_bit = {}
        self.dfg_cluster = dfg_cluster
        self.mem_port_order = {}
       
        input_port_time = {}
        for _, port_name in self.input_time.items():
            input_port_time.update(port_name)

        if "preLoad" in self.mapping_info:
            LOG.log("title", "Generate config infomation for PreLoad Phase")
            self.mem_port_order["preLoad"] = {}
            
            cfg_info = []
            pnr_res = self.mapping_info["preLoad"]
            max_done_time = self.last_end_time["preLoad"]
            toposeq = self.topoSeq["preLoad"]
            dfg_cluster = self.dfg_cluster["preload"]
            tmp_dfg_cluster = {}
            for i_, j_ in dfg_cluster.items():
                if j_ not in tmp_dfg_cluster:
                    tmp_dfg_cluster[j_] = []
                tmp_dfg_cluster[j_].append(i_)
            dfg_cluster = [sorted(sublist, key=lambda x: toposeq.index(x)) for sublist in list(tmp_dfg_cluster.values())]
            dfg_order_index = {}
            for sublist in dfg_cluster:
                for idx, elem in enumerate(sublist):
                    dfg_order_index[elem] = idx
            
            for adg_name, adg_attr in pnr_res.items():
                # PE configure information
                if adg_name[0:2] == "PE":
                    header = f'{"time":^10}{"logic_time":^10}{"op":^10}{"src":^40}{"dst":^10}{"offset":^10}{"cfg_idx":^10}{"num_util":^10}{"mode":^5}{"jump":^5}'
                    LOG.log("subtitle", "module " + adg_name)
                    LOG.log("info", header)
                    # config_bit order in register
                    # |     pass     |          | load to reg0 |
                    # | load to reg0 |    or    
                    # | load to reg1 |          
                    # | load to reg2 |
                    
                    reg_num = sum(1 for key in adg_attr.inPortUsed if 'reg' in key)
                    reg_out_num = (reg_num + len(adg_attr.outPortUsed)) -1
                    
                    adg_arch = self.arch_.getPE(adg_name)
                    
                    pe_cfg_num = adg_arch._max_util
                    
                    assert reg_out_num < pe_cfg_num, "During the preloading phase, {} requires {} configuration registers to store information, but only {}".format(adg_name, reg_out_num, pe_cfg_num)
                    
                    output_num = adg_arch._num_output
                    
                    config_idx =  0
                    pe_exe_mode = 2 
                    jump_config = 0
                    
                    for attr_idx in range(len(adg_attr.edgePass)):
                        edge_attr = adg_attr.edgePass[attr_idx]
                        dstPort_tmp = list(set(edge_attr.dstPort))
                        
                        assert len(dstPort_tmp) <= 2,"Placement and routing error in preLoading stage, the dst port of {} in single edge more than 2, which is {}".format(adg_name, dstPort_tmp)
                        
                        for port in dstPort_tmp:
                            reg_port = None
                            pe_port = None                            
                            if port[0:3] == "reg":
                                reg_port = get_PE_in_port_num(port, output_num)
                            else:
                                pe_port = get_PE_in_port_num(port, output_num)
                        
                            src = {}
                            for port in edge_attr.srcPort:
                                if "reg" in port[0]:
                                    for edge_attr_tmp in adg_attr.edgePass:
                                        if port[0] in edge_attr_tmp.dstPort:
                                            src[port] = get_PE_in_port_num(edge_attr_tmp.srcPort[0][0], output_num)
                                else:        
                                    src[port] = get_PE_in_port_num(port[0], output_num)
                            src = dict(sorted(src.items()))
                            operand_source =  list(src.values())
                            
                            if config_idx == reg_out_num:
                                jump_config = reg_out_num
                            else:
                                jump_config = config_idx + 1
                                    
                            if pe_port:
                                LOG.log("info", f'{edge_attr.time:^10}{edge_attr.logic_time:^10}{edge_attr.operator:^10}{"["+" ".join(map(str, operand_source))+"]":^40}{pe_port:^10}{0:^10}{reg_out_num:^10}{0:^10}{pe_exe_mode:^5}{reg_out_num:^5}')
                                cfg_bits = adg_arch.get_instr(config_index = reg_out_num, 
                                                                curr_num_util = 0, 
                                                                operand_source = operand_source, 
                                                                operand_delay = [], 
                                                                opcode = edge_attr.operator, 
                                                                offset_select = 0,
                                                                output_select = pe_port, 
                                                                output_broadcast = 0,
                                                                exe_mode = pe_exe_mode, 
                                                                jump_pointer = reg_out_num)
                                cfg_info.append(cfg_bits)
                            
                            else:
                                LOG.log("info", f'{edge_attr.time:^10}{edge_attr.logic_time:^10}{edge_attr.operator:^10}{"["+" ".join(map(str, operand_source))+"]":^40}{reg_port:^10}{0:^10}{config_idx:^10}{reg_out_num:^10}{pe_exe_mode:^5}{jump_config:^5}')
                                cfg_bits = adg_arch.get_instr(config_index = config_idx, 
                                                                    curr_num_util = 0, 
                                                                    operand_source = operand_source, 
                                                                    operand_delay = [], 
                                                                    opcode = edge_attr.operator, 
                                                                    offset_select = 0,
                                                                    output_select = reg_port, 
                                                                    output_broadcast = 0,
                                                                    exe_mode = pe_exe_mode, 
                                                                    jump_pointer = jump_config)
                                cfg_info.append(cfg_bits)
                                config_idx += 1        

                                        
                if adg_name[0:2] == "SW":
                    header = f'{"src":^10}{"dst":^10}{"time":^10}{"logic_time":^10}{"new logic_time":^20}{"fr":^15}{"to":^15}'
                    LOG.log("subtitle", "module " + adg_name)
                    LOG.log("info", header)
                    adg_arch = self.arch_.getSwitch(adg_name)
                    
                    output_num = adg_arch._num_output
                    input_num = adg_arch._num_input + 1
                    
                    src_dst_port, curr_last_port = get_sw_src_dst_port(adg_attr.edgePass, dfg_order_index, toposeq, input_num, input_port_time = {}, folding_mode=folding_mode)
                    
                    assert len(src_dst_port) == len(curr_last_port)
                    curr_num_util = len(src_dst_port)
                    config_index = 0
                    for each_cfg in src_dst_port:
                        source_select = []
                        offset_select = []
                        sources_mate_select = 0
                        drain_mate_select = 0
                        for i in range(output_num):
                            if i in each_cfg:
                                source_select.append(each_cfg[i])
                            else:
                                source_select.append(2 ** log2ceil(input_num) - 1)
                            offset_select.append(0)
                        
                        cfg_bits = adg_arch.get_instr(config_index, 
                                        curr_num_util-1, 
                                        source_select, 
                                        offset_select, 
                                        sources_mate_select, 
                                        drain_mate_select,
                                        earliest_port = curr_last_port[config_index])
                        
                        LOG.log("debug", "\tconfig_id: {}, \tconfig_index: {}, source select: {}, earliest_port: {}".format(adg_name, config_index, source_select, curr_last_port[config_index]))
                        
                        cfg_info.append(cfg_bits)
                        config_index += 1
                
                if "InPort_" in adg_name:
                    tmp_mem_bank = {}
                    for edge_attr in adg_attr.edgePass:
                        bank_id = edge_attr.edge.attr("source_idx")
                        if str(bank_id) not in tmp_mem_bank:
                            tmp_mem_bank[str(bank_id)] = []
                        tmp_mem_bank[str(bank_id)].append(edge_attr.edge.attr("src_bank_id"))
                    self.mem_port_order["preLoad"][adg_name] = tmp_mem_bank
                
                if "OutPort_" in adg_name:
                    tmp_mem_bank = {}
                    for edge_attr in adg_attr.edgePass:
                        bank_id = edge_attr.edge.attr("sink_idx")
                        if str(bank_id) not in tmp_mem_bank:
                            tmp_mem_bank[str(bank_id)] = []
                        tmp_mem_bank[str(bank_id)].append(edge_attr.edge.attr("dst_bank_id"))
                    self.mem_port_order["preLoad"][adg_name] = tmp_mem_bank
                
            self.config_bit["preload"] = cfg_info          
                    
        
        if "compute" in self.mapping_info:
            LOG.log("title", "Generate config infomation for Compute Phase")
            self.mem_port_order["compute"] = {}
            cfg_info = []
            pnr_res = self.mapping_info["compute"]
            max_done_time = self.last_end_time["compute"]
            toposeq = self.topoSeq["compute"]

            pe_static_dynamic_mode = 0
            pe_static_pointer = 0

            pe_mem_access_order = {}
            
            for adg_name, adg_attr in pnr_res.items():
                
                if adg_name[0:2] == "PE":
                    header = f'{"time":^10}{"logic_time":^10}{"op":^10}{"src":^40}{"dst":^10}{"offset":^10}{"cfg":^10}{"mode":^5}{"s_p":^5}'
                    LOG.log("subtitle", "module " + adg_name)
                    LOG.log("info", header)
                    
                    op_order = self.pe_op_sort[adg_name]
                    
                    pe_mem_access_order[adg_name] = adg_attr.get_dfg_order()
                    
                    adg_arch = self.arch_.getPE(adg_name)
                    input_sw = self.arch_.get_input_sw()
                    
                    output_num = adg_arch._num_output
                    pe_cfg_num = adg_arch._max_util
                    
                    curr_num_util = 0
                    for edgeAttr in adg_attr.edgePass:
                        if edgeAttr.operator[0:3] != "reg":
                            curr_num_util += 1
                
                    assert curr_num_util < pe_cfg_num, "During the compute phase, {} requires {} configuration registers to store information, but only {}".format(adg_name, curr_num_util, pe_cfg_num)
                    
                    edge_op_info = {}
                    for edgeAttr in adg_attr.edgePass:
                        
                        # if edgeAttr.operator[0:3] == "reg":
                        #     continue
                        to_ = edgeAttr.edge.to()[0]
                        fr_ = edgeAttr.edge.fr()
                        node = fr_ if "OUTPUT" in to_ else to_
                        if node not in edge_op_info:
                            edge_op_info[node] = []
                        edge_op_info[node].append(edgeAttr)
                    
                    edge_info = []
                    for op in op_order:
                        edge_info += edge_op_info[op]
                    
                    config_index = 0
                    for edgeAttr in edge_info: # adg_attr.edgePass:
                        if edgeAttr.operator[0:3] == "reg":
                            continue
                        srcPort = edgeAttr.srcPort
                        src = {}
                        for port in srcPort:
                            src[port] = get_PE_in_port_num(port[0], output_num)
                        src = dict(sorted(src.items()))
                        
                        operand_source = list(src.values())

                        dstPort = edgeAttr.dstPort
                        output_broadcast = 0
                        output_select = 0
                        
                        if (config_index+1) == len(adg_attr.edgePass):
                            offset_select = int(data_width // granularity)
                        else:
                            offset_select = 0   
                                                 
                        # TODO: inster PASS instrcution
                        if len(dstPort) > 1:
                            reg_output = [s for s in dstPort if "reg" in s]
                            outport_output = [s for s in dstPort if "reg" not in s]
                            assert len(reg_output) <= 1, "The results of the processing element({}) can only be output to one RegisterFile at most. Currently, there are {}".format(adg_name, reg_output)
                            
                            if len(reg_output) == 0:
                                output_broadcast = 1
                                output_select = get_PE_in_port_num(port[0], output_num)
                                opcode = edgeAttr.operator
                                if (config_index+1) == len(adg_attr.edgePass):
                                    offset_select = int(data_width // granularity)
                                else:
                                    offset_select = 0 
                                LOG.log("info", f'{edgeAttr.time:^10}{edgeAttr.logic_time:^10}{edgeAttr.operator:^10}{"["+" ".join(map(str, operand_source))+"]":^40}{ output_select:^10}{offset_select:^10}{config_index:^10}{0:^5}{0:^5}')
                                cfg_bits = adg_arch.get_instr(config_index = config_index, 
                                                                curr_num_util = curr_num_util-1, 
                                                                operand_source = operand_source, 
                                                                operand_delay = operand_delay, 
                                                                opcode = opcode, 
                                                                offset_select = offset_select,
                                                                output_select = output_select, 
                                                                output_broadcast = output_broadcast,
                                                                exe_mode = 0, 
                                                                jump_pointer = 0)
                                cfg_info.append(cfg_bits)
                                config_index += 1
                            else:
                                reg_output_select = get_PE_in_port_num(reg_output[0], output_num)
                                opcode = edgeAttr.operator
                                if (config_index+1) == len(adg_attr.edgePass):
                                    offset_select = int(data_width // granularity)
                                else:
                                    offset_select = 0 
                                LOG.log("info", f'{edgeAttr.time:^10}{edgeAttr.logic_time:^10}{edgeAttr.operator:^10}{"["+" ".join(map(str, operand_source))+"]":^40}{reg_output_select:^10}{offset_select:^10}{config_index:^10}{0:^5}{0:^5}')
                                cfg_bits = adg_arch.get_instr(config_index = config_index, 
                                                                curr_num_util = curr_num_util-1, 
                                                                operand_source = operand_source, 
                                                                operand_delay = operand_delay, 
                                                                opcode = opcode, 
                                                                offset_select = offset_select,
                                                                output_select = reg_output_select, 
                                                                output_broadcast = output_broadcast,
                                                                exe_mode = 0, 
                                                                jump_pointer = 0)
                                cfg_info.append(cfg_bits)
                                config_index += 1
                                
                                curr_num_util += 1
                                output_select = get_PE_in_port_num(outport_output[0], output_num)
                                if len(outport_output) > 1:
                                    output_broadcast = 1
                                opcode = "Pass"
                                offset_select = 0 
                                LOG.log("info", f'{edgeAttr.time:^10}{edgeAttr.logic_time:^10}{opcode:^10}{"["+" ".join(map(str, operand_source))+"]":^40}{output_select:^10}{offset_select:^10}{config_index:^10}{0:^5}{0:^5}')
                                cfg_bits = adg_arch.get_instr(config_index = config_index, 
                                                                curr_num_util = curr_num_util-1, 
                                                                operand_source = [reg_output_select], 
                                                                operand_delay = operand_delay, 
                                                                opcode = opcode, 
                                                                offset_select = offset_select,
                                                                output_select = output_select, 
                                                                output_broadcast = output_broadcast,
                                                                exe_mode = 0, 
                                                                jump_pointer = 0)
                                cfg_info.append(cfg_bits)
                                config_index += 1
                                
                        else:
                            output_select = get_PE_in_port_num(dstPort[0], output_num)
                            operand_delay = []
                            opcode = edgeAttr.operator
                            if (config_index+1) == len(adg_attr.edgePass):
                                offset_select = int(data_width // granularity)
                            else:
                                offset_select = 0  
                            LOG.log("info", f'{edgeAttr.time:^10}{edgeAttr.logic_time:^10}{opcode:^10}{"["+" ".join(map(str, operand_source))+"]":^40}{output_select:^10}{offset_select:^10}{offset_select:^10}')
                            cfg_bits = adg_arch.get_instr(config_index = config_index, 
                                                          curr_num_util = curr_num_util-1, 
                                                          operand_source = operand_source, 
                                                          operand_delay = operand_delay, 
                                                          opcode = opcode, 
                                                          offset_select = offset_select,
                                                          output_select = output_select, 
                                                          output_broadcast = output_broadcast,
                                                          exe_mode = 0, 
                                                          jump_pointer = 0)
                            cfg_info.append(cfg_bits)
                            config_index += 1
                
                if adg_name[0:2] == "SW":
                    header = f'{"src":^10}{"dst":^10}{"time":^10}{"logic_time":^10}{"new logic_time":^20}{"fr":^15}{"to":^15}'
                    LOG.log("subtitle", "module " + adg_name)
                    LOG.log("info", header)
                    
                    if "SW_3" == adg_name:
                        x=1
                        pass
                         
                    output_sw = self.arch_.get_output_sw()
                    
                    adg_arch = self.arch_.getSwitch(adg_name)
                    
                    output_num = adg_arch._num_output
                    input_num = adg_arch._num_input + 1
                
                    # Sort the ports based on the arrival time
                    # edge_pass = sorted(adg_attr.edgePass, key=lambda edge: edge.time)
                    
                    is_outputsw = False
                    for sw in output_sw:
                        sw_tmp =sw.split(".")
                        if adg_name == sw_tmp[0]:
                            is_outputsw = True
                        
                    if is_outputsw:
                        src_dst_port, curr_last_port = get_sw_src_dst_port(adg_attr.edgePass, 
                                                                           self.pe_op_index, 
                                                                           toposeq, 
                                                                           input_num, 
                                                                           input_port_time = input_port_time, 
                                                                           max_done_time=max_done_time, 
                                                                           folding_mode=folding_mode)
                        assert len(src_dst_port) == len(curr_last_port)
                        curr_num_util = len(src_dst_port)
                        config_index = 0
                        for each_cfg in src_dst_port:
                            source_select = []
                            offset_select = []
                            sources_mate_select = 0
                            drain_mate_select = 0
                            for i in range(output_num):
                                if i in each_cfg:
                                    source_select.append(each_cfg[i])
                                else:
                                    source_select.append(2 ** log2ceil(input_num) - 1)
                                offset_select.append(0)
                            
                            LOG.log("debug", "\tconfig_id: {}, \tconfig_index: {}, source select: {}, earliest_port: {}".format(adg_name, config_index, source_select, curr_last_port[config_index]))

                            cfg_bits = adg_arch.get_instr(config_index, 
                                            curr_num_util-1, 
                                            source_select, 
                                            offset_select, 
                                            sources_mate_select, 
                                            drain_mate_select,
                                            earliest_port = curr_last_port[config_index])
                            cfg_info.append(cfg_bits)
                            config_index += 1

                    else:

                        src_dst_port, curr_last_port = get_sw_src_dst_port(adg_attr.edgePass, self.pe_op_index, toposeq, input_num, input_port_time = input_port_time, max_done_time=max_done_time, folding_mode=folding_mode)
                        curr_num_util = len(src_dst_port)
                        config_index = 0
                        for each_cfg in src_dst_port:
                            source_select = []
                            offset_select = []
                            sources_mate_select = 0
                            drain_mate_select = 0
                            for i in range(output_num):
                                if i in each_cfg:
                                    source_select.append(each_cfg[i])
                                else:
                                    source_select.append(2 ** log2ceil(input_num) - 1)
                                offset_select.append(0)
                                
                            LOG.log("debug", "\tconfig_id: {}, \tconfig_index: {}, source select: {}, earliest_port: {}".format(adg_name, config_index, source_select, curr_last_port[config_index]))

                            cfg_bits = adg_arch.get_instr(config_index, 
                                            curr_num_util-1, 
                                            source_select, 
                                            offset_select, 
                                            sources_mate_select, 
                                            drain_mate_select,
                                        earliest_port = curr_last_port[config_index])
                            cfg_info.append(cfg_bits)
                            config_index += 1
                            
                if "InPort_" in adg_name:
                    tmp_mem_bank = {}
                    for edge_attr in adg_attr.edgePass:
                        bank_id = edge_attr.edge.attr("source_idx")
                        if str(bank_id) not in tmp_mem_bank:
                            tmp_mem_bank[str(bank_id)] = []
                        tmp_mem_bank[str(bank_id)].append(edge_attr.edge.attr("src_bank_id"))
                    self.mem_port_order["compute"][adg_name] = tmp_mem_bank
                
                if "OutPort_" in adg_name:
                    tmp_mem_bank = {}
                    for edge_attr in adg_attr.edgePass:
                        bank_id = edge_attr.edge.attr("sink_idx")
                        if str(bank_id) not in tmp_mem_bank:
                            tmp_mem_bank[str(bank_id)] = []
                        tmp_mem_bank[str(bank_id)].append(edge_attr.edge.attr("dst_bank_id"))
                    self.mem_port_order["compute"][adg_name] = tmp_mem_bank
                    
            self.config_bit["compute"] = cfg_info    
        
        path = os.path.join(os.getcwd(), 'tmp')
        os.makedirs(path, exist_ok=True)

        json_file_path = os.path.join(path, "pnr_result_trace.json")
        config_name_ = "cfg_" + intrin_name + "_" + str(data_width) + "_" + str(granularity)
        lst_adg_name_ = "lst_adg_" + intrin_name + "_" + str(data_width) + "_" + str(granularity)
        compute_buf_order_name_ = "compute_buf_order_" + intrin_name + "_" + str(data_width) + "_" + str(granularity)
        mem_port_order_name_ = "mem_port_order_" + intrin_name + "_" + str(data_width) + "_" + str(granularity)
        input_time_name_ = "input_time_" + intrin_name + "_" + str(data_width) + "_" + str(granularity)
        output_time_name_ = "output_time_" + intrin_name + "_" + str(data_width) + "_" + str(granularity)
        # op_time_name_ = "op_time_" + intrin_name + "_" + str(data_width) + "_" + str(granularity)

        if not os.path.exists(json_file_path):
            with open(json_file_path, 'w') as file:
                json.dump({config_name_ : self.config_bit, 
                           lst_adg_name_ : self.last_end_time, 
                           compute_buf_order_name_ : self.compute_buf_order, 
                           mem_port_order_name_ : self.mem_port_order,
                           input_time_name_ : self.input_time,
                           output_time_name_ : self.output_time
                           }, file)
        else:
            LOG.log("info", "P&R result saved in {}".format(json_file_path))
            with open(json_file_path, 'r+') as file:
                data = json.load(file)
                if (config_name_ not in data) or (lst_adg_name_ not in data) or rewrite:
                    data[config_name_] = self.config_bit
                    data[lst_adg_name_] = self.last_end_time
                    data[compute_buf_order_name_] = self.compute_buf_order
                    data[mem_port_order_name_] = self.mem_port_order
                    data[input_time_name_] = self.input_time,
                    data[output_time_name_] = self.output_time
                    file.seek(0)
                    json.dump(data, file)
                    file.truncate()
        
        return self.config_bit
        