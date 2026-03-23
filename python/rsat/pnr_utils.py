
from rsat.logger import LOG
from rsat.mapping.utils import *
import re
import copy

def swattr_sort_func_time(elem):
    if "INPUT" in elem.dfgedge.fr():
        return (elem.ops_fr_idx, elem.time, elem.dfgedge.attr("source_idx"), elem.ops_to_idx)
    # elif "OUTPUT" in elem.dfgedge.to()[0]:
    #     return (elem.ops_fr_idx, elem.seq_idx, elem.time, elem.logic_time, elem.ops_to_idx)
    else:
        return (elem.ops_fr_idx, elem.seq_idx, elem.time, elem.logic_time, elem.ops_to_idx)
        # return (elem.ops_fr_idx, elem.time, elem.dfgedge.attr("source_idx"), elem.ops_to_idx)


def swattr_sort_func_time_folding_mode(elem):
    if "INPUT" in elem.dfgedge.fr():
        # return (elem.ops_to_idx, elem.ops_fr_idx, elem.time, elem.seq_idx, elem.dfgedge.attr("src_bank_id"))
        return (elem.ops_fr_idx, elem.ops_to_idx, elem.time, elem.seq_idx, elem.dfgedge.attr("src_bank_id"))
    else:
        return (elem.ops_fr_idx, elem.seq_idx, elem.time, elem.logic_time, elem.ops_to_idx)
    
def swattr_sort_func_time_folding_mode_other(elem):
    if "INPUT" in elem.dfgedge.fr():
        return (elem.ops_fr_idx, elem.ops_to_idx, elem.time, elem.seq_idx, elem.dfgedge.attr("src_bank_id"))
    else:
        # return (elem.ops_fr_idx, elem.ops_to_idx, elem.seq_idx, elem.time, elem.logic_time)
        return (elem.ops_to_idx, elem.ops_fr_idx, elem.seq_idx, elem.time, elem.logic_time)
    
class SWAttrElem:
    def __init__(self, src, dst, time, dfgedge, logic_time, fr_idx, to_idx, seq_idx, exe_logic_time = 0, folding_mode=False):
        self.src = src
        self.dst = dst        
        self.time = time
        self.dfgedge = dfgedge
        self.logic_time = logic_time
        self.execute_logic_time = exe_logic_time
        self.ops_fr_idx = fr_idx
        self.ops_to_idx = to_idx
        self.seq_idx = seq_idx
        self.dfg_fr = dfgedge.fr() + ".out" + str(dfgedge.attr("src_bank_id")) + "." + str(dfgedge.attr("source_idx")) if folding_mode else dfgedge.fr() + ".out" + str(dfgedge.attr("source_idx"))
        self.dfg_to = dfgedge.to()[0] + ".in" + str(dfgedge.attr("dst_bank_id")) + "." + str(dfgedge.attr("sink_id")) if folding_mode else dfgedge.to()[0] + ".in" + str(dfgedge.attr("sink_id"))
        
    def __lt__(self, other):
        return self.time < other.time

    def __eq__(self, other):
        adg_eq = (self.src == other.src) and (self.dst == other.dst)
        dfg_eq = (self.dfgedge.fr() == other.dfgedge.fr()) and (self.dfgedge.to()[0] == other.dfgedge.to()[0] )
        return adg_eq & dfg_eq & (self.time == other.time)

    def __str__(self):
        return f'{self.src:^10}{self.dst:^10}{self.time:^10}{self.logic_time:^10}{self.execute_logic_time:^20}{self.dfg_fr:^15}{self.dfg_to:^15}'

    def __copy__(self):
        return SWAttrElem(self.src, self.dst, self.time, self.dfgedge, self.together)

    def __hash__(self):
        return hash((self.src, self.dst))

class SWAttrQueue:
    def __init__(self, max_done_time, folding_mode):
        self.queue = {}
        self.max_done_time = max_done_time
        self.folding_mode = folding_mode

    def push(self, item):
        item_lt = item.logic_time
        if str(item_lt) in  self.queue.keys():
            self.queue[str(item_lt)].add(item)
        else:
            tmp_q = set()
            tmp_q.add(item)
            self.queue[str(item_lt)] = tmp_q
      
    def merge(self, input_port_time):
        tmp_reg_config_info = copy.deepcopy(self.queue)
        reg_info_list = list(tmp_reg_config_info.values())    
        merged_list = lambda lst: [elem for subset in lst for elem in subset]
        reg_info_list = merged_list(reg_info_list)
        if self.folding_mode:
            reg_info_list.sort(key=swattr_sort_func_time_folding_mode)
        else:
            reg_info_list.sort(key=swattr_sort_func_time)

        from_inport = []
        other = []
        to_outport = []
        for item in reg_info_list:
            if ("INPUT_" in item.dfg_fr) or ("OUTPUT_" in item.dfg_fr):
                net = item.dfgedge
                fr_ = net.fr() + "." + str(net.attr("source_idx")) + "." + str(net.attr("src_bank_id"))
                to_ = net.to()[0]
                name_ = fr_ + "-" + to_
                item_tmp = item
                if name_ in input_port_time:
                    item_tmp.time = item_tmp.time + input_port_time[name_] #+ net.attr("source_idx") * 2
                from_inport.append(item_tmp)
            # elif ("OUTPUT_" in item.dfg_to):
            #     to_outport.append(item)
            else:
                if self.folding_mode:
                    if ("OUTPUT_" in item.dfg_to):
                        to_outport.append(item)
                    else:
                        other.append(item)
                else:
                    other.append(item)
        if self.folding_mode:
            from_inport.sort(key=swattr_sort_func_time_folding_mode)
            other.sort(key=swattr_sort_func_time_folding_mode_other)
            to_outport.sort(key=swattr_sort_func_time_folding_mode)
            reg_info_list = from_inport + other + to_outport
            return reg_info_list
        else:
            from_inport.sort(key=swattr_sort_func_time)
            other.sort(key=swattr_sort_func_time)
            reg_info_list = from_inport + other
            return reg_info_list

def get_PE_in_port_num(port, outpurt_num):
    if port[0:2] == "in":
        pattern = r"(in)(\d+)"
        match = re.search(pattern, port)
        assert match
        num = match.group(2)
        return int(num)+1
    elif port[0:3] == "out":
        pattern = r"(out)(\d+)"
        match = re.search(pattern, port)
        assert match
        num = match.group(2)
        return int(num) + 1
    elif port[0:3] == "reg":
        pattern = r"(reg_)(\d+)"
        match = re.search(pattern, port)
        assert match
        num = match.group(2)
        return int(num) + 1 + outpurt_num
    else:
        raise Exception("Invalid port name")
       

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


def get_combinations(lst):
    subsequences = []
    n = len(lst)
    for i in range(n):
        if i==0:
            subsequences.append((lst[i],))
            for j in range(i + 1, n):
                subsequences.append(tuple(lst[i:j + 1]))        
        else:
            subsequences.append(tuple(lst[i:n]))
    return subsequences

def get_sw_config_info(src_dst_attr):
    src_dst_attr = [[]]
    for item in src_dst_attr:
        # LOG.log("info", item)
        item_fr = item.dfg_fr
        item_src_port = item.src
        item_dst_port = item.dst
        item_time = item.time
            
        tmp_config_reg_last = src_dst_attr[-1]
        together = []
                
        for item_tmp in tmp_config_reg_last:
            item_tmp_fr = item_tmp.dfg_fr
            item_tmp_src_port = item_tmp.src
            item_tmp_time = item_tmp.time
            if (item_tmp_src_port == item_src_port) & (item_tmp_fr == item_fr) & (item_tmp_time == item_time):
                    together.append(item_tmp)
            
        conflict = False
        for pt in tmp_config_reg_last:
            pt_fr = pt.dfg_fr
            pt_src_port = pt.src
            pt_dst_port = pt.dst
            pt_time = pt.time
            if (pt_dst_port == item_dst_port) & (pt_src_port != item_src_port):
                conflict = True
                break
            if (pt_dst_port == item_dst_port) & (pt_src_port == item_src_port) & (pt_fr != item_fr):
                conflict = True
                break
            if (pt_src_port == item_src_port) & (pt_fr != item_fr):
                conflict = True
                break
            if (pt_dst_port == item_dst_port) & (pt_src_port == item_src_port) & (pt_time != item_time):
                conflict = True
                break
    
        if conflict:
            if together:
                for pt in together:
                    src_dst_attr[-1].remove(pt)
                if not src_dst_attr[-1]:
                    src_dst_attr.pop()
                src_dst_attr.append(together)
            else:
                src_dst_attr.append([])
        src_dst_attr[-1].append(item) 
    
    return src_dst_attr

# def check_sw_config_validity(src_dst_attr, lt):
#     for item in src_dst_attr

def get_sw_src_dst_port(edgeAttr, op_in_pe_index, toposeq, input_num, input_port_time = {}, max_done_time = 0, folding_mode=False):
    sw_queue = SWAttrQueue(max_done_time, folding_mode)
    for edge in edgeAttr:
        from_port = get_SW_in_port_num(edge.srcPort[1])
        to_port = get_SW_in_port_num(edge.dstPort)
        if "INPUT" in edge.edge.fr():
            # if folding_mode:
            #     fr_idx = edge.edge.attr("src_bank_id")
            # else:
            fr_idx = 0
        else:
            fr_idx = op_in_pe_index[edge.edge.fr()]
        # fr_idx = 0 if "INPUT" in edge.edge.fr() else op_in_pe_index[edge.edge.fr()]
        to_idx = len(toposeq) if "OUTPUT" in edge.edge.to()[0] else op_in_pe_index[edge.edge.to()[0]]
        if "INPUT" in edge.edge.fr():
            seq_idx = 0
        elif "OUTPUT" in edge.edge.to()[0]:
            seq_idx = toposeq.index(edge.edge.fr())
        else:
            seq_idx = toposeq.index(edge.edge.to()[0])
        sw_queue.push(SWAttrElem(from_port, to_port, edge.time, edge.edge, edge.logic_time, fr_idx, to_idx, seq_idx, exe_logic_time=edge.logic_time, folding_mode=folding_mode))

    input_port_time_tmp = {}
    for port, time in input_port_time.items():
        port_split = port.split("-")
        tmp_port = port_split[0] + "-" + port_split[1]
        input_port_time_tmp[tmp_port] = time
    
    src_dst_attr = [[]]
    together = [] 
    queue_tmp = sw_queue.merge(input_port_time_tmp) 
    for item in queue_tmp:
        LOG.log("info", item)
        item_fr = item.dfg_fr
        item_src_port = item.src
        item_dst_port = item.dst
        item_time = item.time
        item_op_fr_idx = item.ops_fr_idx
        item_op_to_idx = item.ops_to_idx
            
        tmp_config_reg_last = src_dst_attr[-1]
        together = []
         
        for item_tmp in tmp_config_reg_last:
            item_tmp_fr = item_tmp.dfg_fr
            item_tmp_src_port = item_tmp.src
            item_tmp_time = item_tmp.time
            item_tmp_op_fr_idx = item_tmp.ops_fr_idx
            item_tmp_op_to_idx = item_tmp.ops_to_idx
            if folding_mode:
                if (item_tmp_src_port == item_src_port) & (item_tmp_fr == item_fr) & (item_tmp_time == item_time) & (item_op_fr_idx == item_tmp_op_fr_idx) & (item_tmp_op_to_idx == item_op_to_idx):
                    together.append(item_tmp)
            else:
                if (item_tmp_src_port == item_src_port) & (item_tmp_fr == item_fr) & (item_tmp_time == item_time):
                    together.append(item_tmp)
            
        conflict = False
        for pt in tmp_config_reg_last:
            pt_fr = pt.dfg_fr
            pt_src_port = pt.src
            pt_dst_port = pt.dst
            pt_time = pt.time
            pt_op_fr_idx = pt.ops_fr_idx
            pt_op_to_idx = pt.ops_to_idx
            if (pt_dst_port == item_dst_port) & (pt_src_port != item_src_port):
                conflict = True
                break
            if (pt_dst_port == item_dst_port) & (pt_src_port == item_src_port) & (pt_fr != item_fr):
                conflict = True
                break
            if (pt_src_port == item_src_port) & (pt_fr != item_fr):
                conflict = True
                break
            if (pt_dst_port == item_dst_port) & (pt_src_port == item_src_port) & (pt_time != item_time):
                conflict = True
                break
            if folding_mode:
                if (pt_op_fr_idx == item_op_fr_idx) & (pt_op_to_idx != item_op_to_idx) & (pt.dfgedge.fr() == item.dfgedge.fr()):
                    conflict = True
                    break
            
        if conflict:
            if together:
                for pt in together:
                    src_dst_attr[-1].remove(pt)
                if not src_dst_attr[-1]:
                    src_dst_attr.pop()
                src_dst_attr.append(together)
            else:
                src_dst_attr.append([])
        src_dst_attr[-1].append(item) 
        
    src_dst_port = []
    last_port = []
    last_port_folding_mode = []
    for config_idx in range(len(src_dst_attr)):
        maxTime = -1
        config = src_dst_attr[config_idx]
        src_dst_port.append({})
        last_port.append(2 ** log2ceil(input_num) - 1)
        last_port_time = []
        for each_port in config:
            if each_port.time > maxTime:
                maxTime = each_port.time
                last_port[-1] = each_port.src
                
            src_dst_port[-1][each_port.dst] = each_port.src
            
            last_port_time.append(each_port)
        # if folding_mode:
        #     last_port_time = sorted(last_port_time, key=swattr_sort_func_time_folding_mode)
        # else:
        #     last_port_time = sorted(last_port_time, key=swattr_sort_func_time)
        last_port_folding_mode.append(last_port_time[-1].src)
        # last_port_time = sorted(last_port_time, key=sort_func)

    if folding_mode:
        return src_dst_port, last_port_folding_mode
    else:
        return src_dst_port, last_port