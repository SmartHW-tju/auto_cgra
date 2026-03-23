import collections
import argparse
import math
from rsat.gen_aff_cfg import extract_controller, map_controller, trim_config_list



def test_demo():
    ctrl_config = map_controller(extract_controller("./addr.csv"), "ctrl_config")
    
    config = []
    if ctrl_config.out_data_strt is not None:
        config.append(("read_addr_gen_starting_addr", ctrl_config.out_data_strt))
        
    if ctrl_config.in_data_strt is not None:
        config.append(("write_addr_gen_starting_addr", ctrl_config.in_data_strt))
        
    if ctrl_config.cyc_strt is not None:
        config.append(("sched_gen_sched_addr_gen_starting_addr", ctrl_config.cyc_strt))
        
    if ctrl_config.dim is not None:
        config.append(("forloop_dimensionality", ctrl_config.dim))

    for i in range(ctrl_config.dim):
        config.append((f"forloop_ranges_{i}", ctrl_config.extent[i]))
            
    for i in range(ctrl_config.dim):
        if ctrl_config.in_data_stride is not None:    
            config.append((f"write_addr_gen_strides_{i}", ctrl_config.in_data_stride[i]))
            
    for i in range(ctrl_config.dim):   
        if ctrl_config.out_data_stride is not None:      
            config.append((f"read_addr_gen_strides_{i}", ctrl_config.out_data_stride[i]))
            
    for i in range(ctrl_config.dim):
        if ctrl_config.cyc_stride is not None:      
            config.append((f"write_sched_gen_sched_addr_gen_strides_{i}", ctrl_config.cyc_stride[i]))

    config_hw = trim_config_list(8, config)
    for idx in config_hw:
        print(idx)

if __name__ == "__main__":
    test_demo()