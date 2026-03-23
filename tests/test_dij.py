# import heapq

# graph = {
#     'A': [('B', 2), ('C', 3)],
#     'B': [('C', 1), ('D', 1)],
#     'C': [('B', 1), ('D', 8), ('E', 8)],
#     'D': [('E', 7)],
#     'E': [('D', 9)]
# }

# def dijkstra(graph, start, end):
#     distances = {node: float('inf') for node in graph}
#     distances[start] = 0
    
#     predecessors = {node: None for node in graph}
    
#     queue = []
#     heapq.heappush(queue, (distances[start], start))
    
#     while queue:
#         cur_dist, cur_node = heapq.heappop(queue)
        
#         if cur_node == end:
#             # 生成路径
#             path = []
#             while cur_node is not None:
#                 path.append(cur_node)
#                 cur_node = predecessors[cur_node]
#             return path[::-1]
        
#         for neighbor, weight in graph[cur_node]:
#             new_dist = cur_dist + weight
#             if new_dist < distances[neighbor]:
#                 distances[neighbor] = new_dist
#                 predecessors[neighbor] = cur_node
#                 heapq.heappush(queue, (new_dist, neighbor))
                
# result = dijkstra(graph, 'A', 'E')
# print(result) # ['A', 'C', 'E']


import heapq

def reconstruct_path(predecessors, current_node):

  path = []
  
  while current_node is not None:
    path.append(current_node)
    current_node = predecessors[current_node]

  # 翻转路径
  path.reverse()
  
  return path

graph = {
  'A': [('B', 10), ('C', 3)],
  'B': [('C', 1), ('D', 2)],
  'C': [('B', 4), ('D', 8), ('E', 2)],
  'D': [('E', 7)],
  'E': [('D', 9)]
}

def dijkstra(graph, start, end):

  distances = {node: float('inf') for node in graph}
  distances[start] = 0
  
  predecessors = {start: None}
  
  pq = []
  heapq.heappush(pq, (0, start))
  
  visited = set()

  while pq:

    cur_dist, cur_node = heapq.heappop(pq)
    
    if not valid(cur_node):
      # 节点不符合要求,回退
      cur_node = predecessors[cur_node]
      continue
    
    visited.add(cur_node)
    
    if cur_node == end:  
      return reconstruct_path(predecessors, end)

    for neighbor, weight in graph[cur_node]:
      if neighbor in visited:
        continue
          
      new_dist = cur_dist + weight
      
      if new_dist < distances[neighbor]:
        distances[neighbor] = new_dist
        predecessors[neighbor] = cur_node
        heapq.heappush(pq, (new_dist, neighbor))
      
def valid(node):
  # 校验节点的方法
  return True
      
result = dijkstra(graph, 'A', 'D')
print(result)

