# def convert_to_fixed_point(number, totalBits=12, IntBits=8, DecimalBits=3):
#     range_ = 2 ** IntBits
#     if(number < range_):
#         return (1 << (totalBits-1)) | (number << 3)
    
#     result = number / range_
    
#     # Step 3: Quantize to 11-bit fixed point (8 integer bits + 3 fractional bits)
#     # First, we'll separate the integer and fractional parts
#     integer_part = int(result)  # Truncate the decimal part
#     fractional_part = result - integer_part  # This gets the fractional part
#     print((integer_part))
#     # Scale the fractional part to fit into 3 bits (0-7 range)
#     # We multiply by 8 (2^3) and then round to get the closest integer value
#     fractional_part_scaled = round(fractional_part * (2**DecimalBits))
#     print(fractional_part_scaled <<5)
    
#     # Ensure the fractional part fits within 3 bits (0-7)
#     fractional_part_scaled &= ((2**DecimalBits) - 1)  # Mask to ensure it's within 0-7
    
#     # Combine the integer and fractional parts into an 11-bit value
#     # We shift the fractional part 8 bits to the left to make room for the integer part
#     fixed_point_value = (integer_part << DecimalBits) | fractional_part_scaled
    
#     return fixed_point_value


# def reverse_fixed_point(fixed_point_value, totalBits=12, IntBits=8, DecimalBits=3):
#     if(fixed_point_value >> (totalBits-1)):
#         return int(fixed_point_value % ((1<<(totalBits-1))) >> DecimalBits)
#     # Step 1: Separate the integer and fractional parts
#     integer_part = fixed_point_value >> DecimalBits  # Shift right by 3 to get the integer part
#     fractional_part_bits = fixed_point_value & (2**DecimalBits-1)  # Mask to get the last 3 bits (fractional part)
    
#     # Step 2: Convert the fractional part back to a float (in the range [0, 1])
#     fractional_part = fractional_part_bits / float(2**DecimalBits)  # Scale back from 0-7 to 0-1
    
#     # Step 3: Combine the integer and fractional parts, then reverse the division by 256
#     original_approximation = (integer_part + fractional_part) * (2**IntBits)
    
#     # Since we might end up with a fraction due to rounding in the conversion process,
#     # we can optionally cast the result back to an integer if that was the expected output type.
#     return int(original_approximation)

# # 示例用法
# value = 668  # 输入整数
# fixed_point_value = convert_to_fixed_point(value)
# recovered_value = reverse_fixed_point(fixed_point_value)

# print(f"Original value: {value}")
# print(f"Quantized fixed-point value: {fixed_point_value}")
# print(f"Recovered value: {recovered_value}")


class Address:
    def __init__(self, street, city, zip_code):
        self.street = street
        self.city = city
        self.zip_code = zip_code
    
    def __str__(self):
        return f"{self.street}, {self.city} {self.zip_code}"

class Person:
    def __init__(self, name, age, address):
        self.name = name
        self.age = age
        self.address = address  # 嵌套的Address对象
    
    def __str__(self):
        return f"{self.name}, {self.age} years old, lives at {self.address}"

import pickle

# 使用pickle保存对象到文件
with open('person.pickle', 'wb') as handle:
    pickle.dump(person_instance, handle, protocol=pickle.HIGHEST_PROTOCOL)
    
# 从文件加载对象
with open('person.pickle', 'rb') as handle:
    loaded_person = pickle.load(handle)
    