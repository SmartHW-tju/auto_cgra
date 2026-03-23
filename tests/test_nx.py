import networkx as nx

# 创建一个有向图
G = nx.DiGraph()

# 添加节点和边
G.add_edge('A', 'B', weight=1)
G.add_edge('A', 'C', weight=3)
G.add_edge('B', 'C', weight=2)
G.add_edge('B', 'D', weight=4)
G.add_edge('C', 'D', weight=1)

# 计算所有节点对之间的最短路径
shortest_paths = dict(nx.all_pairs_shortest_path(G))
print(shortest_paths)
# 打印最短路径
for source, paths in shortest_paths.items():
    for target, path in paths.items():
        print(f"Shortest path from {source} to {target}: {path}")
        
dict = {'a': 1, 'b': 2, 'c': 3}
for i in dict:
    print(i)
    
# [['op_0', 'op_1'], ['op_2', 'op_3'], ['op_4', 'op_5'], ['op_6', 'op_7']]
# {'INPUT_A': 0, 'INPUT_B': 0, 'op1': 1, 'op3': 1, 'op5': 1, 'op7': 1, 'C_0_0': 3, 'C_0_1': 3, 'C_1_0': 3, 'C_1_1': 3, 'OUTPUT_C': 3, 'op0': 4, 'op2': 4, 'op4': 4, 'op6': 4}

# {'INPUT_A': 0, 'INPUT_B': 0, 'op1': 1, 'op0': 4, 'op3': 1, 'op2': 4, 'op5': 1, 'op4': 4, 'op7': 1, 'op6': 4, 'C_0_0': 3, 'C_0_1': 3, 'C_1_0': 3, 'C_1_1': 3, 'OUTPUT_C': 3}


# 原始字典
dict_ = {'INPUT_A': 0, 'INPUT_B': 0, 'op1': 1, 'op3': 1, 'op5': 1, 'op7': 1, 'C_0_0': 3, 'C_0_1': 3, 'C_1_0': 3, 'C_1_1': 3, 'OUTPUT_C': 3, 'op0': 4, 'op2': 4, 'op4': 4, 'op6': 4}

# 需要修改的键的列表
list_ = [['op0', 'op1'], ['op2', 'op3'], ['op4', 'op5'], ['op6', 'op7']]

# 创建一个新的字典来存储修改后的键值对
new_dict = {}

import itertools

for key, value in dict_.items():
    if key not in list(itertools.chain(*list_)):
        new_dict[key] = value
    else:
        for pair in list_:
            if key in pair:
                new_dict[key] = value
                for elem in pair:
                    if elem != key:
                        new_dict[elem] = dict_[elem]
print(new_dict)