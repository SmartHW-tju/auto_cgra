
hex_values = [
        "3b22a00000000000",
        "baca000000000000",
        "efecacbae4000000",
        "51d3b304471c71c7",
]

for val in hex_values:
    binary_value = bin(int(val, 16))[2:]

    print("Converted binary value:", binary_value)