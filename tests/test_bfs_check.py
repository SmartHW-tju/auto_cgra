from queue import PriorityQueue

class UniquePriorityQueue(PriorityQueue):
    def __init__(self):
        super().__init__()
        self.seen = set()
            
    def check(self, item):
        if item in self.seen:
            return True
        else:
            return False

    def forwardCheck(self, other):
        for item in self.queue:
            if other == item:
                return False
        return True
    
    def backwardCheck(self, other):
        for item in self.queue:
            if item.type == other.type & item.logic_time == other.logic_time:
                return False
        return True

class AdgNodeAttrElem:
    def __init__(self, adgtype, logic_time, arrival_time):
        self.type = adgtype
        self.arrival_time = arrival_time
        self.logic_time = logic_time
    
    def __lt__(self, other):
        try:
            if self.logic_time == other.logic_time:
                return self.arrival_time < other.arrival_time
            else:
                return self.logic_time < other.logic_time
        except AttributeError:
            return NotImplemented
    
    def __eq__(self, other):
        try:
            return self.type == other.type and self.logic_time == other.logic_time and self.arrival_time == other.arrival_time
        except AttributeError:
            return NotImplemented
        
    def __str__(self):
        return f'{self.type} {self.logic_time} {self.arrival_time}'
    
    def __hash__(self):
        return hash((self.type, self.logic_time))

def get_logic_time(self, dfgEdge):
    fr = dfgEdge.fr()
    to = dfgEdge.to()[0]
    logic_time = self.logic_start_time[fr]
    if fr[0:2] == "IN":
        logic_time = self.logic_start_time[to]
    return logic_time

def ForwardcheckNodeAvailable(self, dfgEdge, CandidatePath):
    def updateTime(curr_time, src, dst):
        for net in self._RRG.netsIn(dst):
            if src == net.fr():
                curr_time += net.attrs()["latency"]
                break
        return curr_time
    
    logic_time = self.get_logic_time(dfgEdge)
    
    if not CandidatePath:
        return False
    
    path_length = len(CandidatePath)
    
    idx = 0
    curr_time = 0
    curr_node = None
    iter = 0
    while idx < path_length:
        if iter > BFSRouter._MAXLEN:
            return False
        iter += 1
        elem = CandidatePath[idx]
        
        adg_elem = AdgNodeAttrElem(elem, logic_time, curr_time)
        
        if not self._checkQueuq.forwardCheck(adg_elem):
            return False
            
        if elem[0:2] == "In":
            curr_time = 0
            curr_node = elem
            idx += 1
        elif elem[0:3] == "Out":
            curr_node = elem
            idx += 1
        else:
            curr_node = CandidatePath[idx]
            curr_time = updateTime(curr_time, curr_node, elem)
            idx += 1
    return True     

def BackwardcheckNodeAvailable(self, dfgEdge, CandidatePath):
    if not CandidatePath:
        return False
    
    path_length = len(CandidatePath)
    logic_time = self.get_logic_time(dfgEdge)
    
    idx = 0
    iter = 0
    while idx < path_length:
        if iter > BFSRouter._MAXLEN:
            return False
        
        elem = CandidatePath[idx]
        adg_elem = AdgNodeAttrElem(elem, logic_time, 0)
        
        if not self._checkQueuq.backwardCheck(adg_elem):
            return False
        idx += 1
    return True


pq = UniquePriorityQueue()

pq.put(AdgNodeAttrElem('sw_in0', 1, 2))
pq.put(AdgNodeAttrElem('sw_in0', 1, 2))
pq.put(AdgNodeAttrElem('sw_in1_pass', 1, 2))

element = AdgNodeAttrElem('sw_in0', 1, 2)
for item in pq.queue:
    if element == item:
        print('yes')

for i in range(pq.qsize()):
    print(pq.get())
    