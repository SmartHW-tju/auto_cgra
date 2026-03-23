def topological_sort(graph):
    indegree = {u: 0 for u in graph}  # 节点入度

    for u in graph:
        for v in graph[u]:
            indegree[v] += 1

    queue = [u for u in graph if indegree[u] == 0]
    order = []

    while queue:
        u = queue.pop(0)
        order.append(u)

        for v in graph[u]:
            indegree[v] -= 1
            if indegree[v] == 0:
                queue.append(v)

    return order


# 任务图
graph = {
    'A': ['B', 'C'],
    'B': ['D'],
    'C': ['D'],
    'D': []
}

# CGRA资源大小
rows = 4
cols = 4

# 节点放置结果
placement = {
    'A': (1, 2),
    'B': (2, 1),
    'C': (1, 1),
    'D': (3, 3)
}

# 路由结果
routes = {
    ('A', 'B'): [(1, 2), (2, 2), (2, 1)],
    ('A', 'C'): [(1, 2), (1, 1)],
    ('B', 'D'): [(2, 1), (2, 2), (3, 3)],
    ('C', 'D'): [(1, 1), (2, 1), (3, 3)]
}

# 每个PE的执行时间
PE_time = 10

# 初始化每个节点的最早开始时间和最晚结束时间
est = {node: 0 for node in graph}
lst = {node: float("inf") for node in graph}

# 通过拓扑排序得到任务顺序
order = topological_sort(graph)

# 计算每个节点的时间
for u in order:
    for v in graph[u]:
        # u到v的路由长度
        route_len = len(routes[(u, v)])
        # v的最早开始时间
        est[v] = max(est[v], est[u] + route_len * PE_time)

# 反向遍历任务顺序，计算每个节点的最晚结束时间
for u in reversed(order):
    if graph[u]:  # 如果u有后继节点
        tmp = []
        for v in graph[u]:
            tmp_ = lst[v] - len(routes[(u, v)]) * PE_time
            tmp.append(tmp_)
        print(tmp)
        print(u, v)
        print(list(lst[v] - len(routes[(u, v)]) * PE_time for v in graph[u]))
        lst[u] = min(lst[v] - len(routes[(u, v)]) * PE_time for v in graph[u])
    else:  # 如果u没有后继节点，它的最晚结束时间就是它的最早开始时间加上执行时间
        lst[u] = est[u] + PE_time

# 检查每个依赖关系
for u in graph:
    for v in graph[u]:
        if est[v] < lst[u]:
            print("Violate dependency: {} -> {}".format(u, v))
        else:
            print("Satisfy dependency: {} -> {}".format(u, v))