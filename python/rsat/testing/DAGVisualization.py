import pandas as pd
import os
import sys
import random
import json
import yaml

from pyvis.network import Network


def add_function_unit(network, node):
    id = node["id"]
    title = "Processing element\n" + id + '\n'
    network.add_node(node, label='PE ' + id, title=title, size=25, shape='square', color='#f46049')


def add_switch(network, node):
    id = node["id"]        
    network.add_node(node, label='SW ' + id, size=25, color='#fbbe5b')

def add_input(network, node):
    id = node["id"] 
    network.add_node(node, label='trans ' + id, size=25, color='#fbbe5b')

# def add_output(network, node):
#     id = node["id"] 
#     network.add_node(node, label='aggrs ' + id, size=25, color='#fbbe5b')

def generate_adg_graph(filename, graph_name, graph_folder):
    # First Check if file exists
    if (not os.path.exists(filename)):
        return
    with open(filename) as f:
        data = json.load(f)
    
    # Get the Data from the file
    links = pd.DataFrame.from_dict(data['links'])
    nodes = pd.DataFrame(data['nodes'])
    if "In1AddrGen" in data.keys():
        In1_id = data['In1AddrGen']
    else:
        In1_id = None
    if "In2AddrGen" in data.keys():
        In2_id = data['In2AddrGen']
    else:
        In2_id = None
    if "Out1AddrGen" in data.keys():
        Out1_id = data['Out1AddrGen']
    else:
        Out1_id = None
    if "Out2AddrGen" in data.keys():
        Out2_id = data['Out2AddrGen']
    else:
        Out2_id = None
        
    # Parse the input file
    functional_units = list()
    switches = list()
    
    ip_nodes = list()
    op_nodes = list()

    inAddrgen_nodes = list()
    outAddrgen_nodes = list()

    for i in range(len(nodes)):
        node = nodes.iloc[i]
        if(node['nodeType'] == "processing element"):
            functional_units.append(node)
        if(node['nodeType'] == "switch"):
            switches.append(node)
        if(node['nodeType'] == "input port"):
            ip_nodes.append(node)
        # if(node['nodeType'] == "output port"):
        #     op_nodes.append(node)
        if(node['nodeType'] == "inpAddrGen"):
            inAddrgen_nodes.append(node)
        if(node['nodeType'] == "outAddrGen_rd") or (node['nodeType'] == "outAddrGen_wr"):
            outAddrgen_nodes.append(node)

    
    net = Network(directed=True, width='100%', notebook=True, cdn_resources='remote')


    # Add Functional Units
    for node in functional_units:
        id = node["id"]
        title = "Processing element\n" + str(id) + '\n'
        net.add_node(int(id), label='PE ' + str(id), title=title, size=25, shape='square', color='#f46049')

    # Add Switches
    for node in switches:
        id = node["id"]
        title = "Switch\n" + str(id) + '\n'
        net.add_node(int(id), label='SW ' + str(id), title=title, size=25, shape='circle', color='#ADF7B6')
    

    # Add Input Vector Ports
    for node in ip_nodes:
        id = node["id"]
        net.add_node(int(id), label='transpose ' + str(id), shape='square', color='#D7FFF1')
    
    # # Add Output Vector Ports
    # for node in op_nodes:
    #     id = node["id"]
    #     net.add_node(int(id), label='aggregator ' + str(id), shape='square', color='#9BC1BC')

    # for node in inAddrgen_nodes:
    #     id = node["id"]
    #     ss = ""
    #     if(int(id) == In1_id):
    #         ss = "Inp1 "
    #     elif(int(id) == In2_id):
    #         ss = "Inp2 "
    #     net.add_node(int(id), label= ss + 'AddrGen ' + str(id), shape='square', color='#DAF7DC')
    
    # for node in outAddrgen_nodes:
    #     id = node["id"]
    #     ss = ""
    #     if(int(id) == Out1_id):
    #         ss = "Out1 "
    #     elif(int(id) == Out2_id):
    #         ss = "Out2 "
    #     net.add_node(int(id), label= ss + 'Addrgen ' + str(id), shape='square', color='#FAFF81')
    

    # Add Links
    for i in range(len(links)):
        link = links.iloc[i]
        physics = True
        lineStyle = {'type': 'dynamic'}
        
        label = ""
        if(link["source"][1] == "processing element"):
            label = label + str(int(link["source_out_idx"])+1)
        else:
            label = label + str(int(link["source_out_idx"]))
        label = label + "->"
        
        if(link["sink"][1] == "processing element"):
            label = label + str(int(link["sink_in_idx"])+1)
        else:
            label = label + str(int(link["sink_in_idx"]))
            
        sourceId = int(link["source"][0])
        sinkId = int(link["sink"][0])
        # label =  str(int(link["source_out_idx"])) + "->" + str(int(link["sink_in_idx"]))
        if (sinkId in net.get_nodes()) & (sourceId in net.get_nodes()):
            net.add_edge(sourceId, sinkId, arrows='to', label = label, smooth=lineStyle, color={'color': '#000000 ', 'opacity': .1}, dashes=True, physics=physics, weight=5)
        
    # Add hidden links between similar data and vector port types

    # for node in inAddrgen_nodes:
    #     id = node["id"]
    #     correlative = node["correlative"]
    #     net.add_edge(int(id), int(correlative), smooth=lineStyle, color={'color': '#000000 ', 'opacity': .1}, dashes=True, physics=physics, weight=5)
    
    # for node in outAddrgen_nodes:
    #     id = node["id"]
    #     correlative = node["correlative"]
    #     net.add_edge(int(id), int(correlative), smooth=lineStyle, color={'color': '#000000 ', 'opacity': .1}, dashes=True, physics=physics, weight=5)


    default_colors = ['#ff8c00', '#00FF00', '#cd853f', '#00FFFF', '#FF00FF', '#5f9ea0', '#FCF5C7', '#FFC09F', '#ADF7B6', '#D7FFF1', '#9BC1BC', '#DAF7DC', '#FAFF81', '#BDA0BC', '#C1F7DC']

    net.set_template
    net.show(graph_folder + '/' + graph_name + '.html')
    print('Finished: ' + graph_folder + '/' + graph_name)

def adg_vis(filename, graph_name):
    # First Check if file exists
    if (not os.path.exists(filename)):
        return
    
    with open(filename) as f:
        data = json.load(f)

    if 'nodes' not in data:
        return

    folder = "./archGraph/"
    graph_folder = folder +  filename[:-5]


    if not os.path.exists(graph_folder):
        os.makedirs(graph_folder)

    generate_adg_graph(filename, graph_name, graph_folder)
        
    print('Finished: ' + graph_name)


adg_file = sys.argv[1]

if adg_file.endswith('.json'):
    adg_vis(adg_file, adg_file.split('/')[-1][:-5])
else:
    print('ADG JSON File Required. Given: ' + adg_file)
