import numpy as np
from numpy.linalg import inv, pinv, norm, matrix_rank
from numpy import matmul, eye
from numpy.random import choice

def gen_reuse_vec(matA, matT):
    matA = matA.astype(float)
    matT = matT.astype(float)
    matB = matmul(matA, inv(matT))
    d = []

    def gen(n, x):
        if n == matB.shape[1]:
            return [np.array(x[::-1])]
        else:
            return gen(n + 1, x + [0.0]) + gen(n + 1, x + [1.0]) + gen(n + 1, x + [-1.0])

    testers = gen(0, [])
    for v in testers:
        y = matmul(matB, v)
        ny = norm(y)
        nv = norm(v)
        dv = d + [v]
        dv_mat = np.vstack(dv)
        if ny < 1e-5 and nv > 1e-5 and matrix_rank(dv_mat) == dv_mat.shape[0]:
            d.append(v)

    return [x.astype(int) for x in d]

def getMatrix(mat, loop):
    extern_dim = len(loop)
    np_mat = np.array(mat)
    shape = np_mat.shape
    new_shape = tuple(x + extern_dim for x in shape)
    new_mat = np.zeros(new_shape)
    loop_index = 0
    for i in range(new_shape[0]):
        for j in range(new_shape[1]):
            if (i < shape[0]) & (j < shape[1]):
                new_mat[i][j] = mat[i][j]
            elif i - j == shape[0] - shape[1]: 
                new_mat[i][j] = loop[loop_index]
                loop_index = (loop_index + 1)
    return new_mat

def access_map(matA, matT):
    matA = matA.astype(float)
    matT = matT.astype(float)
    matB = matmul(matA, inv(matT))
    return matB

def OS():
    OSDataflow = np.array([[1,0,0],
                           [0,1,0],
                           [1,1,1]])


    accessC = np.array([[1,0,0],
                        [0,1,0]])

    accessB = np.array([[0,1,0],
                        [0,0,1]])

    accessA = np.array([[1,0,0],
                        [0,0,1]])


    print("output station dataflow")
    print("     Tensor A[i,k]")
    revec = gen_reuse_vec(getMatrix(accessA, [1]), getMatrix(OSDataflow, [1]))
    print("         time : ", revec)
    print("     Tensor B[j,k]")
    revec = gen_reuse_vec(getMatrix(accessB, [1]), getMatrix(OSDataflow, [1]))
    print("         time : ", revec)
    print("     Tensor C[i,j]")
    revec = gen_reuse_vec(getMatrix(accessC, [0]), getMatrix(OSDataflow, [1]))
    print("         time : ", revec)
    
def WS():
    WSDataflow = np.array([[1,0,0],
                           [0,0,1],
                           [1,1,1]])


    accessC = np.array([[1,0,0],
                        [0,1,0]])

    accessB = np.array([[0,1,0],
                        [0,0,1]])

    accessA = np.array([[1,0,0],
                        [0,0,1]])


    print("weight station dataflow")
    print("     Tensor A[i,k]")
    revec = gen_reuse_vec(getMatrix(accessA, [0,1]), getMatrix(WSDataflow, [1,1]))
    print("         time : ", revec)
    print("     Tensor B[j,k]")
    revec = gen_reuse_vec(getMatrix(accessB, [1,1]), getMatrix(WSDataflow, [1,1]))
    print("         time : ", revec)
    print("     Tensor C[i,j]")
    revec = gen_reuse_vec(getMatrix(accessC, [1,0]), getMatrix(WSDataflow, [1,1]))
    print("         time : ", revec)
    
    
OS()
WS()
