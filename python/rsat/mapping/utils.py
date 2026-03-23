import math

import time
from functools import wraps

def timethis(func):
    @wraps(func)
    def wrapper(*args, **kwargs):
        start = time.perf_counter()
        r = func(*args, **kwargs)
        end = time.perf_counter()
        print("{}.{} : {}".format(func.__module__, func.__name__, end - start))
        return r
    
    return wrapper

def int2bin(n, count=24):
    """returns the binary of integer n, using count number of digits"""
    return "".join([str((n >> y) & 1) for y in range(count-1, -1, -1)])

def log2ceil(n):
    return math.ceil(math.log2(n))
    # return int(n).bit_length()

def list2str(lst):
    assert isinstance(lst, list) or isinstance(lst, tuple)
    result = "(List: ["
    for elem in lst:
        if isinstance(elem, list) or isinstance(elem, tuple):
            elem = list2str(elem)
        elif isinstance(elem, dict):
            elem = dict2str(elem)
        result += str(elem) + ", "
        if len(result) > 64:
            result += "\n "
    result += "])"
    return result

def dict2str(dct):
    assert isinstance(dct, dict)
    result = "(Dict: {\n"
    for key in dct:
        elem = str(dct[key])
        if isinstance(elem, list) or isinstance(elem, tuple):
            elem = list2str(elem)
        elif isinstance(elem, dict):
            elem = dict2str(elem)
        result += "\t -- " + str(key) + ": \t" + str(elem) + "\n"
    result += "})"
    return result

def closest(mux_list, num):
    index = 0
    for i in range(0, len(mux_list)):
        if mux_list[i] < num:
            continue
        if mux_list[i] >= num:
            index = i
            break
    
    return index 

def readfile(filename): 
    with open(filename, "r") as fin: 
        return fin.read()

def writefile(filename, content): 
    with open(filename, "w") as fout: 
        fout.write(content)

def dumpCompat(compat, filename): 
    with open(filename, "w") as fout: 
        for key, value in compat.items(): 
            content = key
            for elem in value: 
                content += " " + elem
            content += "\n"
            fout.write(content)

def readCompat(filename): 
    compat = {}
    with open(filename, "r") as fin: 
        lines = fin.readlines()
    for line in lines: 
        splited = line.strip().split()
        if len(splited) < 2: 
            continue
        compat[splited[0]] = splited[1:]
    return compat

def readFUs(filename): 
    result = {}
    with open(filename, "r") as fin: 
        content = fin.readlines()
    for line in content: 
        line = line.strip()
        if len(line) == 0: 
            continue
        elems = line.split()
        name = elems[0]
        typename = elems[1]
        devicename = elems[2]
        inputs = []
        outputs = []
        for idx in range(3, len(elems)): 
            if elems[idx] == "outputs": 
                idx += 1
                break
            inputs.append(elems[idx])
        for jdx in range(idx, len(elems)): 
            outputs.append(elems[idx])
        result[name] = {"type": typename, "device": devicename, "inputs": inputs, "outputs": outputs}
    return result

def writeCompat(filename, compat): 
    with open(filename, "w") as fout: 
        for key, values in compat.items(): 
            fout.write(key)
            for value in values: 
                fout.write(" " + value)
            fout.write("\n")

def getPrefix(content): 
    return content.split(".")[0]

def getPostfix(content): 
    return content.split(".")[-1]

def min_max_normalize(lst):
    minimum = min(lst)
    maximum = max(lst)
    return [(x - minimum) / (maximum - minimum) for x in lst]

@timethis
def find_keys_with_extreme_values(dictionary, extreme_func):
    if not dictionary:
        return []

    extreme_value = extreme_func(dictionary.values())
    return [key for key, value in dictionary.items() if value == extreme_value]

import itertools
def reoderDictByList(dict_, list_):
    new_dict = {}
    for key, value in dict_.items():
        if key not in list(itertools.chain(*list_)):
            new_dict[key] = value
        else:
            for pair in list_:
                tmp_dict = {}
                for tmp_ in pair:
                    tmp_dict[tmp_] = dict_[tmp_]
                tmp_dict = {k: v for k, v in sorted(tmp_dict.items(), key=lambda item: item[1])}
                pair = list(tmp_dict.keys())
                if key in pair:
                    new_dict[key] = value
                    for elem in pair:
                        if elem != key:
                            new_dict[elem] = dict_[elem]
    return new_dict

import re
def getPortNum(s):
    pattern = r"(in|out)(\d+)"
    match = re.search(pattern, s)
    assert match
    num = match.group(2)
    return int(num)

class Base:
    def info(self):
        return "UNKNOWN"

