import json

def str2list(str):
    return json.loads(str)

def str2dict(str):
    return json.loads(str)

def list2str(list):
    return json.dumps(list)

def dict2str(dict):
    return json.dumps(dict)

def dtype_to_bits(dtype):
    dtype_bits = {
        "float32": 32,
        "int32": 32,
        "int8": 8,
        "int64": 64,
        "float8": 8
    }
    return dtype_bits.get(dtype, None)

def dtype_to_type(dtype):
    dtype_type = {
        "float32": "float",
        "int32": "int",
        "int16": "int",
        "int8": "int",
        "int64": "int",
        "float8": "float"
    }
    return dtype_type.get(dtype, None)

