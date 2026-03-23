from rsat.generateDFG.UBAffineCfg import transform_strides_and_ranges, spm_transform_strides_and_ranges, trim_config

addr_width = 8
stride = [0, 4, 8, 1]
range_ =[2, 2, 2, 4]
tform_ranges, tform_strides = spm_transform_strides_and_ranges(range_, stride, len(stride))


print(tform_ranges)
print(tform_strides)

range_ = [trim_config(addr_width, tform_ranges[i]) for i in range(len(tform_ranges))]
stride_ = [trim_config(addr_width, tform_strides[i]) for i in range(len(tform_strides))]

print(range_)
print(stride_)