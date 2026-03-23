from sys import argv
from pyvis.network import Network
from graphviz import Digraph


def getStructure(filename): 
    vertices = {}
    edges = []
    with open(filename, "r+", encoding='utf-8') as fd:
        for line in fd.readlines():
            if 'vertex' in line:
                _, name = line.split()
                hier = name.split(".")
                current = vertices
                for idx, elem in enumerate(hier): 
                    if idx == len(hier) - 1: 
                        if not elem in current: 
                            current[elem] = name
                    else: 
                        if (not elem in current) or isinstance(current[elem], str): 
                            current[elem] = {}
                        current = current[elem]
            elif 'edge' in line or 'net' in line: 
                _, fromNode, toNode = line.split()
                edges.append([fromNode, toNode])
    
    return vertices, edges

def getHighlights(fileV=None, fileE=None): 
    hlV = []
    hlE = []
    if not fileV is None: 
        with open(fileV, "r") as fin: 
            lines = fin.readlines()
            for line in lines: 
                line = line.strip()
                if len(line) == 0: 
                    continue
                else: 
                    hlV.append(line.split()[0])
    if not fileE is None: 
        with open(fileE, "r") as fin: 
            lines = fin.readlines()
            for line in lines: 
                line = line.strip()
                splited = line.split()
                if len(line) == 0: 
                    continue
                else: 
                    hlE.append(splited[0]+"__->__"+splited[1])
    return set(hlV), set(hlE)

def genGraph(name, vertices, edges, hlV=set(), hlE=set()): 
    for idx in range(len(edges)): 
        edges[idx][0] = name + "." + edges[idx][0]
        edges[idx][1] = name + "." + edges[idx][1]
    vertex2subgraph = {}
    def _genGraph(name, vertices): 
        if isinstance(vertices, dict): 
            graphName = "cluster_" + name
            graph = Digraph(graphName, engine='dot')
            graph.attr(splines = 'ortho', rankdir = 'LR')
            graph.node(name, label=name)
            vertex2subgraph[name] = graphName
            for key in vertices.keys(): 
                temp = _genGraph(name + "." + key, vertices[key])
                if isinstance(temp, str): 
                    if temp in hlV: 
                        graph.node(temp, label=key, color='blue')
                    else: 
                        graph.node(temp, label=key)
                    vertex2subgraph[temp] = graphName
                else: 
                    graph.subgraph(temp)
            return graph
        return name
    
    graph = _genGraph(name, vertices)
    for edge in edges: 
        if edge[0]+"__->__"+edge[1] in hlE: 
            graph.edge(edge[0], edge[1], \
                       ltail=vertex2subgraph[edge[0]], lhead=vertex2subgraph[edge[1]], \
                       color='red')
        else: 
            edge = graph.edge(edge[0], edge[1], \
                              ltail=vertex2subgraph[edge[0]], lhead=vertex2subgraph[edge[1]])
    return graph

def genNetwork(filename): 
    vertices = []
    edges = []
    physics = True
    lineStyle = {'type': 'dynamic'}
    with open(filename, "r+", encoding='utf-8') as fd:
        for line in fd.readlines():
            if 'vertex' in line:
                _, name = line.split()
                vertices.append(name)
            elif 'edge' in line or 'net' in line: 
                _, fromNode, toNode = line.split()
                edges.append([fromNode, toNode])
                
    net = Network(directed=True, width='100%', notebook=True, cdn_resources='remote')
    vertices_name = {}
    for idx in range(len(vertices)):
        vertices_name[vertices[idx]] = idx
    for vertex in vertices:
        hier = vertex.split(".")
        typeVertex = vertex.split("_")
        color = ""
        shanpe = ""
        if typeVertex[0] == "PE":
            color='#f46049'
            shanpe = 'square'
        elif typeVertex[0] == "SW":
            color='#ADF7B6'
            shape='circle'
        if typeVertex[0] == "InPort":
            color='#D7FFF1'
            shanpe = 'square'
        else:
            color='#9BC1BC'        
            shanpe = 'square'
        net.add_node(vertices_name[vertex], label=vertex, size=25, shape=shanpe, color=color)
    for link in edges:
        fr_idx = vertices_name[link[0]]
        to_idx = vertices_name[link[1]]
        net.add_edge(fr_idx, to_idx, smooth=lineStyle, color={'color': '#000000 ', 'opacity': .1}, dashes=True, physics=physics, weight=5)
    net.set_template
    net.show(filename + '.html')
    print('Finished: ' + filename + '.html')
        

if __name__ == "__main__": 
    filename = ""
    outputname = ""
    if len(argv) > 1:
        filename = argv[1]
    else: 
        filename = input("Filename: ")
    if len(argv) > 2:
        outputname = argv[2]
    else: 
        outputname = filename + ".dot"
    if len(argv) > 3:
        fileV = argv[3]
    else: 
        fileV = None
    if len(argv) > 4:
        fileE = argv[4]
    else: 
        fileE = None
    vertices, edges = getStructure(filename)
    hlV, hlE = getHighlights(fileV, fileE)
    # print(json.dumps(vertices, indent=4))
    genNetwork(filename)
    graph = genGraph(filename.split("/")[-1].split(".")[0], vertices, edges, hlV, hlE)
    graph.render(outputname, view=False)
