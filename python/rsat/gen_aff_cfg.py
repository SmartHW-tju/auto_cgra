import collections
import math

ControllerInfo = collections.namedtuple('ControllerInfo',
                                        'dim extent \
                                         cyc_stride \
                                         in_data_stride \
                                         cyc_strt delay \
                                         mode agg_read_padding \
                                         in_data_strt \
                                         out_data_stride \
                                         out_data_strt \
                                         mux_data_stride \
                                         mux_data_strt tb_share')

verbose_controller_info = True

def transform_strides_and_ranges(ranges, strides, dimensionality):
    assert len(ranges) == len(strides), "Strides and ranges should be same length..."
    tform_ranges = [range_item - 2 for range_item in ranges[0:dimensionality]]
    range_sub_1 = [range_item - 1 for range_item in ranges]
    tform_strides = [strides[0]]
    offset = 0
    for i in range(dimensionality - 1):
        offset -= (range_sub_1[i] * strides[i])
        tform_strides.append(strides[i + 1] + offset)
    for j in range(len(ranges) - dimensionality):
        tform_strides.append(0)
        tform_ranges.append(0)
    return (tform_ranges, tform_strides)

def cyc_transform_strides_and_ranges(ranges, strides, dimensionality):
    assert len(ranges) == len(strides), "Strides and ranges should be same length..."
    tform_ranges = [range_item - 2 for range_item in ranges[0:dimensionality]]
    range_sub_1 = [range_item -1 for range_item in ranges]
    tform_strides = [strides[0]]
    offset = 0
    for i in range(dimensionality - 1):
        offset -= (range_sub_1[i] * strides[i])
        tform_strides.append(strides[i])
    for j in range(len(ranges) - dimensionality):
        tform_strides.append(0)
        tform_ranges.append(0)
    return (tform_ranges, tform_strides)

def search_for_config(cfg_file, key):
    lines = cfg_file
    matches = [l for l in lines if key in l]
    # to account for multiple aggs, tbs, take lowest starting addr
    # for blocks of memories
    if key[0:5] == "write":
        mux_matches = [l for l in lines if "mux_" + key in l]

        for mux in mux_matches:
            matches.remove(mux)
    if len(matches) > 1:
        addrs = []
        for i in range(len(matches)):
            addrs.append(matches[i].split(',')[1])
        matches[0] = matches[addrs.index(min(addrs))]
    # return nothing if no matches (in / out do not always exist)
    if len(matches) > 0:
        return int(matches[0].split(',')[1])
    

# Trim an individual config
def trim_config(addr_width, cfg_reg_name, value):
    bmask = int(math.pow(2, addr_width)) - 1
    # if lake_util_verbose_trim:
    #     print(f"Port name: {cfg_reg_name}, Port width: {cfg_port.width}, corresponding mask_val: {bmask}")
    return (cfg_reg_name, value & bmask)
    
def trim_config_list(addr_width, config_list):
    # Store trimmed values here...
    config = []
    for name, value in config_list:
        config.append(trim_config(addr_width, name, value))
    return config



def extract_controller(file_path):
    file_lines = None
    with open(file_path) as ctrl_f:
        file_lines = ctrl_f.readlines()

    dim = search_for_config(file_lines, 'dimensionality')
    cyc_strt = search_for_config(file_lines, 'cycle_starting_addr')
    mux_data_strt = search_for_config(file_lines, 'mux_write_data_starting_addr')
    in_data_strt = search_for_config(file_lines, 'write_data_starting_addr')
    out_data_strt = search_for_config(file_lines, 'read_data_starting_addr')
    delay = search_for_config(file_lines, 'delay')
    mode = search_for_config(file_lines, 'mode')
    agg_read_padding = search_for_config(file_lines, 'agg_read_padding')
    tb_share = search_for_config(file_lines, 'tb_share')

    ranges = []
    cyc_strides = []
    in_data_strides = []
    out_data_strides = []
    mux_data_strides = []

    for i in range(dim):
        ranges.append(search_for_config(file_lines, f"extent_{i}"))
        cyc_strides.append(search_for_config(file_lines, f"cycle_stride_{i}"))
        mux_data_strides.append(search_for_config(file_lines, f"mux_write_data_stride_{i}"))
        in_data_strides.append(search_for_config(file_lines, f"write_data_stride_{i}"))
        out_data_strides.append(search_for_config(file_lines, f"read_data_stride_{i}"))

    ctrl_info = ControllerInfo(dim=dim,
                               cyc_strt=cyc_strt,
                               in_data_strt=in_data_strt,
                               extent=ranges,
                               cyc_stride=cyc_strides,
                               in_data_stride=in_data_strides,
                               out_data_strt=out_data_strt,
                               delay=delay,
                               mode=mode,
                               agg_read_padding=agg_read_padding,
                               tb_share=tb_share,
                               out_data_stride=out_data_strides,
                               mux_data_stride=mux_data_strides,
                               mux_data_strt=mux_data_strt)
    return ctrl_info


def map_controller(controller, name, flatten=False, linear_ag=False):
    ctrl_dim = controller.dim
    ctrl_ranges = controller.extent
    ctrl_cyc_strides = controller.cyc_stride
    ctrl_in_data_strides = controller.in_data_stride
    ctrl_cyc_strt = controller.cyc_strt
    ctrl_in_data_strt = controller.in_data_strt
    ctrl_out_data_strides = controller.out_data_stride
    ctrl_out_data_strt = controller.out_data_strt
    ctrl_mux_data_strides = controller.mux_data_stride
    ctrl_mux_data_strt = controller.mux_data_strt
    ctrl_delay = controller.delay
    ctrl_mode = controller.mode
    ctrl_agg_read_padding = controller.agg_read_padding
    ctrl_tb_share = controller.tb_share

    if verbose_controller_info:
        print(f"extracted controller for: {name}")
        print(f"dim: {ctrl_dim}")
        print(f"range: {ctrl_ranges}")
        print(f"sched stride: {ctrl_cyc_strides}")
        print(f"in data stride: {ctrl_in_data_strides}")
        print(f"sched start: {ctrl_cyc_strt}")
        print(f"in data start: {ctrl_in_data_strt}")
        print(f"out data stride: {ctrl_out_data_strides}")
        print(f"out data start: {ctrl_out_data_strt}")
        print(f"mux data start: {ctrl_mux_data_strt}")
        print(f"mux data stride: {ctrl_mux_data_strides}")

    if flatten:
        # flatten iteration domains if possible
        flatten_iter = []
        for i in range(ctrl_dim - 1):
            # for every stride, compare if stride[i] * ctrl_ranges = stride[i+1]
            if ctrl_cyc_strides[i] * ctrl_ranges[i] != ctrl_cyc_strides[i + 1]:
                continue
            if ctrl_in_data_strt is not None:
                if ctrl_in_data_strides[i] * ctrl_ranges[i] != ctrl_in_data_strides[i + 1]:
                    continue
            if ctrl_out_data_strt is not None:
                if ctrl_out_data_strides[i] * ctrl_ranges[i] != ctrl_out_data_strides[i + 1]:
                    continue
            flatten_iter.append(i)

        print("start flattening")
        print("ctrl_dim", ctrl_dim)
        print("ctrl_ranges", ctrl_ranges)
        print("ctrl_cyc_strides", ctrl_cyc_strides)
        print("ctrl_in_data_strides", ctrl_in_data_strides)
        print("ctrl_out_data_strides", ctrl_out_data_strides)
        print("can flatten", flatten_iter)
        # preprocessing for removals of the lists
        for i in range(len(flatten_iter)):
            flatten_iter[i] -= i
        print("now can flatten", flatten_iter)

        # tranform to the flattened iteration domains
        ctrl_dim -= len(flatten_iter)
        for i in flatten_iter:
            ctrl_ranges[i] = ctrl_ranges[i] * ctrl_ranges[i + 1]
            ctrl_ranges.pop(i + 1)
            ctrl_cyc_strides.pop(i + 1)
            if ctrl_in_data_strt is not None:
                ctrl_in_data_strides.pop(i + 1)
            if ctrl_out_data_strt is not None:
                ctrl_out_data_strides.pop(i + 1)
        print("finished flattening")
        print("ctrl_dim", ctrl_dim)
        print("ctrl_ranges", ctrl_ranges)
        print("ctrl_cyc_strides", ctrl_cyc_strides)
        print("ctrl_in_data_strides", ctrl_in_data_strides)
        print("ctrl_out_data_strides", ctrl_out_data_strides)

    # Now transforms ranges and strides
    (tform_extent, tform_cyc_strides) = cyc_transform_strides_and_ranges(ctrl_ranges, ctrl_cyc_strides, ctrl_dim)
    tform_in_data_strides = None
    if ctrl_in_data_strt is not None:
        # hack to linearize in2agg and agg2sram data_stride
        if linear_ag:
            print(name, "linearization")
            print("original write data strides:", ctrl_in_data_strides)
            for i in range(len(ctrl_in_data_strides) - 1):
                s = ctrl_ranges[i] * ctrl_in_data_strides[i]
                if "in2agg" in name:
                    if (s % 4) > 0:
                        s = (int(s / 4) + 1) * 4
                elif "agg2sram" in name:
                    s = s
                elif "sram2tb" in name:
                    s = s % 4
                ctrl_in_data_strides[i + 1] = s
            print("new write data strides:", ctrl_in_data_strides)
        (tform_extent, tform_in_data_strides) = transform_strides_and_ranges(ctrl_ranges, ctrl_in_data_strides, ctrl_dim)

    tform_out_data_strides = None
    if ctrl_out_data_strt is not None:
        # hack to linearize in2agg and agg2sram data_stride
        if linear_ag:
            print(name, "linearization")
            print("original read data strides:", ctrl_out_data_strides)
            for i in range(len(ctrl_out_data_strides) - 1):
                s = ctrl_ranges[i] * ctrl_out_data_strides[i]
                if "tb2out" in name:
                    if (s % 4) > 0:
                        s = (int(s / 4) + 1) * 4
                elif "agg2sram" in name:
                    s = s % 4
                elif "sram2tb" in name:
                    s = s
                ctrl_out_data_strides[i + 1] = s
            print("new read data strides:", ctrl_out_data_strides)
        (tform_extent, tform_out_data_strides) = transform_strides_and_ranges(ctrl_ranges, ctrl_out_data_strides, ctrl_dim)

    tform_mux_data_strides = None
    if ctrl_mux_data_strt is not None:
        (tform_extent, tform_mux_data_strides) = transform_strides_and_ranges(ctrl_ranges, ctrl_mux_data_strides, ctrl_dim)

    # Basically give a starting margin for everything...
    garnet_delay = 0

    mapped_ctrl = ControllerInfo(dim=ctrl_dim,
                                 cyc_strt=ctrl_cyc_strt + garnet_delay,
                                 in_data_strt=ctrl_in_data_strt,
                                 extent=tform_extent,
                                 cyc_stride=tform_cyc_strides,
                                 in_data_stride=tform_in_data_strides,
                                 out_data_strt=ctrl_out_data_strt,
                                 delay=ctrl_delay,
                                 mode=ctrl_mode,
                                 agg_read_padding=ctrl_agg_read_padding,
                                 tb_share=ctrl_tb_share,
                                 out_data_stride=tform_out_data_strides,
                                 mux_data_strt=ctrl_mux_data_strt,
                                 mux_data_stride=tform_mux_data_strides)

    return mapped_ctrl