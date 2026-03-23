from __future__ import absolute_import, print_function

import tvm
import tvm.testing
from tvm.script import tir as T
from tvm import tir
from rsat import transform
import numpy as np
from rsat.build_module import *
import rsat
from rsat.environment import get_env
from tvm.contrib import utils
from tvm import rpc
from rsat.testing import simulator
from tvm import te

# print(matrix)

# packed = matrix.reshape(2,2,2,2).transpose((0, 2, 3, 1))
# print(packed)

# c_ref = np.array([[ 30, 70, 110, 150],
#                   [ 70, 174, 278, 382],
#                   [110, 278, 446, 614],
#                   [150, 382, 614, 846]])
c_ref = np.array([i+1 for i in range(16)]).reshape(4, 4).astype("int32")
print("orig: ")
print(c_ref)
# print("\ntranspose: ")
# print(np.transpose(c_ref))
# C_ref = c_ref.reshape(2,2,2,2).transpose((2, 1, 0, 3))

C_ref = c_ref.reshape(2,2,2,2).transpose((3, 1, 0, 2))

# C_ref = c_ref.reshape(2,4,2,4).transpose((3, 2, 1, 0))

print(C_ref)


# [[ 30  70 110 150]
#  [ 70 174 278 382]
#  [110 278 446 614]
#  [150 382 614 846]]
