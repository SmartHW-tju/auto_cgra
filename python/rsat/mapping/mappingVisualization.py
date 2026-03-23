import pandas as pd
import os
import sys
import random
import json
import yaml

from pyvis.network import Network


def add_PE(network, node):
    node_id = str(node.split(".")[1].split["_"][1])
    network.add_node(node_id, label=node, size=25, shape='square', color='#f46049')


def add_SW(network, node):
    node_id = str(node.split(".")[1].split["_"][1])    
    network.add_node(node_id, label=node, size=25, color='#fbbe5b')

def add_Input(network, node):
    node_id = str(node.split(".")[1].split["_"][1])   
    network.add_node(node_id, label=node, size=25, color='#fbbe5b')

def add_Output(network, node):
    node_id = str(node.split(".")[1].split["_"][1])   
    network.add_node(node_id, label=node, size=25, color='#fbbe5b')

def generate_adg_graph(filename, graph_name, graph_folder):
    # First Check if file exists
    if (not os.path.exists(filename)):
        return
    with open(filename) as f:
        data = json.load(f)
    
    PE = set()
    SW = set()
    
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
        if(node['nodeType'] == "output port"):
            op_nodes.append(node)
        if(node['nodeType'] == "inpAddrGen"):
            inAddrgen_nodes.append(node)
        if(node['nodeType'] == "outAddrGen_rd") or (node['nodeType'] == "outAddrGen_wr"):
            outAddrgen_nodes.append(node)

    
    net = Network(directed=True, width='100%', notebook=True, cdn_resources='remote')


    # Add Functional Units
    for node in functional_units:
        id = node["id"]
        title = "PE\n" + str(id) + '\n'
        net.add_node(int(id), label='PE ' + str(id), title=title, size=25, shape='square', color='#f46049')

    # Add Switches
    for node in switches:
        id = node["id"]
        title = "SW\n" + str(id) + '\n'
        net.add_node(int(id), label='SW ' + str(id), title=title, size=25, shape='circle', color='#ADF7B6')
    

    # Add Input Vector Ports
    for node in ip_nodes:
        id = node["id"]
        net.add_node(int(id), label='transpose ' + str(id), shape='square', color='#D7FFF1')
    
    # Add Output Vector Ports
    for node in op_nodes:
        id = node["id"]
        net.add_node(int(id), label='aggregator ' + str(id), shape='square', color='#9BC1BC')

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

        net.add_edge(sourceId, sinkId, arrows='to', label = label, smooth=lineStyle, color={'color': '#000000 ', 'opacity': .1}, dashes=True, physics=physics, weight=5)
    
    # Add hidden links between similar data and vector port types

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
