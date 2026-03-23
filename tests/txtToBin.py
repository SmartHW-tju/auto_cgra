import struct

def txt_to_bin(txt_file, bin_file):
    with open(txt_file, 'r') as txt:
        with open(bin_file, 'wb') as bin:
            for line in txt:
                # 移除行末的换行符并解析十六进制数据
                hex_data = line.strip()
                data = struct.pack('<Q', int(hex_data, 16))  # '>Q' 表示使用大端序
                # 将数据写入二进制文件
                bin.write(data)

if __name__ == "__main__":
    txt_file = "./temp_sim/vmem.txt" 
    bin_file = "./temp_sim/vmem_4x4_os_vec.bin" 
    txt_to_bin(txt_file, bin_file)
    print("Conversion completed.")