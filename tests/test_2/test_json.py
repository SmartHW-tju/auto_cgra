import pickle

# # 使用pickle保存对象到文件
# with open('person.pickle', 'wb') as handle:
#     pickle.dump(person_instance, handle, protocol=pickle.HIGHEST_PROTOCOL)
    
# 从文件加载对象
with open('/home/mprl/fpga/wzz/auto_cgra/tests/test_2/tmp/fullmesh25_GEMM_2x2X2_32_WS_1_mapping_result_.pickle', 'rb') as handle:
    loaded_person = pickle.load(handle)

print(loaded_person)
