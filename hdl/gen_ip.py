
import os, math
path = os.path.dirname(os.path.abspath(__file__))

file_head = """
create_project gen_ip {}/gen_ip -part xczu9eg-ffvb1156-2-e
set_property board_part xilinx.com:zcu102:part0:3.4 [current_project]
update_compile_order -fileset sources_1
"""

def gen_fifo(data_width, depth, latency=2, path="."):
    module_name = f"FIFO_{data_width}w_{depth}d_{latency}l"
    fifo_config = f"""
create_ip -name fifo_generator -vendor xilinx.com -library ip -version 13.2 -module_name {module_name}
set_property -dict [list \
    CONFIG.Fifo_Implementation {{Common_Clock_Block_RAM}} \
    CONFIG.Input_Data_Width {data_width} \
    CONFIG.Input_Depth {depth} \
    CONFIG.asymmetric_port_width {{false}} \
    ] [get_ips {module_name}]
generate_target {{instantiation_template}} [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
update_compile_order -fileset sources_1
set_property generate_synth_checkpoint false [get_files  {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
generate_target all [get_files  {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
export_ip_user_files -of_objects [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci] -no_script -sync -force -quiet
export_simulation -of_objects [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci] -directory {path}/gen_ip/gen_ip.ip_user_files/sim_scripts -ip_user_files_dir {path}/gen_ip/gen_ip.ip_user_files -ipstatic_source_dir {path}/gen_ip/gen_ip.ip_user_files/ipstatic -lib_map_path [list {{modelsim={path}/gen_ip/gen_ip.cache/compile_simlib/modelsim}} {{questa={path}/gen_ip/gen_ip.cache/compile_simlib/questa}} {{xcelium={path}/gen_ip/gen_ip.cache/compile_simlib/xcelium}} {{vcs={path}/gen_ip/gen_ip.cache/compile_simlib/vcs}} {{riviera={path}/gen_ip/gen_ip.cache/compile_simlib/riviera}}] -use_ip_compiled_libs -force -quiet

    """
    return fifo_config

def gen_SinglePortSyncReadRAM(unitBits, widthBits, depth, latency=2, path="."):

    assert widthBits % unitBits == 0
    assert latency > 0
    assert (depth > 0) and ((depth & (depth - 1)) == 0)
    maskWrite =  widthBits / unitBits > 1
    wen = "_wen_" if (maskWrite)  else "_"
    module_name = f"SinglePortSyncReadRAM_u{unitBits}_w{widthBits}_d{depth}_l{latency}"
    if maskWrite:
        assert unitBits == 8
        bram_config = f"""
create_ip -name blk_mem_gen -vendor xilinx.com -library ip -version 8.4 -module_name {module_name}
set_property -dict [list \
  CONFIG.Byte_Size {8} \
  CONFIG.Fill_Remaining_Memory_Locations {{false}} \
  CONFIG.Use_Byte_Write_Enable {{true}} \
  CONFIG.Write_Depth_A {depth} \
  CONFIG.Write_Width_A {widthBits} \
] [get_ips {module_name}]
generate_target {{instantiation_template}} [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
update_compile_order -fileset sources_1
set_property generate_synth_checkpoint false [get_files  {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
generate_target all [get_files  {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
export_ip_user_files -of_objects [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci] -no_script -sync -force -quiet
export_simulation -of_objects [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci] -directory {path}/gen_ip/gen_ip.ip_user_files/sim_scripts -ip_user_files_dir {path}/gen_ip/gen_ip.ip_user_files -ipstatic_source_dir {path}/gen_ip/gen_ip.ip_user_files/ipstatic -lib_map_path [list {{modelsim={path}/gen_ip/gen_ip.cache/compile_simlib/modelsim}} {{questa={path}/gen_ip/gen_ip.cache/compile_simlib/questa}} {{xcelium={path}/gen_ip/gen_ip.cache/compile_simlib/xcelium}} {{vcs={path}/gen_ip/gen_ip.cache/compile_simlib/vcs}} {{riviera={path}/gen_ip/gen_ip.cache/compile_simlib/riviera}}] -use_ip_compiled_libs -force -quiet
        """
    else:
        bram_config = f"""
create_ip -name blk_mem_gen -vendor xilinx.com -library ip -version 8.4 -module_name {module_name}
set_property -dict [list \
  CONFIG.Write_Depth_A {depth} \
  CONFIG.Write_Width_A {widthBits} \
] [get_ips {module_name}]
generate_target {{instantiation_template}} [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
update_compile_order -fileset sources_1
set_property generate_synth_checkpoint false [get_files  {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
generate_target all [get_files  {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
export_ip_user_files -of_objects [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci] -no_script -sync -force -quiet
export_simulation -of_objects [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci] -directory {path}/gen_ip/gen_ip.ip_user_files/sim_scripts -ip_user_files_dir {path}/gen_ip/gen_ip.ip_user_files -ipstatic_source_dir {path}/gen_ip/gen_ip.ip_user_files/ipstatic -lib_map_path [list {{modelsim={path}/gen_ip/gen_ip.cache/compile_simlib/modelsim}} {{questa={path}/gen_ip/gen_ip.cache/compile_simlib/questa}} {{xcelium={path}/gen_ip/gen_ip.cache/compile_simlib/xcelium}} {{vcs={path}/gen_ip/gen_ip.cache/compile_simlib/vcs}} {{riviera={path}/gen_ip/gen_ip.cache/compile_simlib/riviera}}] -use_ip_compiled_libs -force -quiet
        """
    return bram_config


# fsqrt fabs fexp fmul fdiv flog 
def float_point(data_width, Operation_Type, path="."):
    if Operation_Type == "fsqrt":
        module_name = f"fsqrt_{data_width}"
        Operation_Type = "Square_root"
        if data_width == 16:
            C_Latency = 16
        elif data_width == 32 :
            C_Latency = 29
            C_Accum_Input_Msb = 32
            C_Accum_Lsb = -31
            C_Accum_Msb = 32
        elif data_width ==64 :
            C_Latency = 58
    elif Operation_Type == "fabs":
        module_name = f"fabs_{data_width}"
        Operation_Type = "Absolute"
        C_Latency = 0
        if data_width == 32 :
            C_Accum_Input_Msb = 32
            C_Accum_Lsb = -31
            C_Accum_Msb = 32
    elif Operation_Type == "fexp":
        module_name = f"fexp_{data_width}"
        Operation_Type = "Exponential"
        if data_width == 16:
            C_Latency = 14
        elif data_width == 32 :
            C_Latency = 21
            C_Accum_Input_Msb = 32
            C_Accum_Lsb = -31
            C_Accum_Msb = 32 
        elif data_width ==64 :
            C_Latency = 45
    elif Operation_Type == "fmul":
        module_name = f"fmul_{data_width}"
        Operation_Type = "Multiply"
        if data_width == 16:
            C_Latency = 7
        elif data_width == 32 :
            C_Latency = 9
            C_Accum_Input_Msb = 15
            C_Accum_Lsb = -24
            C_Accum_Msb = 32
        elif data_width ==64 :
            C_Latency = 13
    elif Operation_Type == "fdiv":
        module_name = f"fdiv_{data_width}"
        Operation_Type = "Divide"
        if data_width == 16:
            C_Latency = 16
        elif data_width == 32 :
            C_Latency = 29
            C_Accum_Input_Msb = 32
            C_Accum_Lsb = -31
            C_Accum_Msb = 32
        elif data_width ==64 :
            C_Latency = 58
    elif Operation_Type == "flog":
        module_name = f"flog_{data_width}"
        Operation_Type = "Logarithm"
        if data_width == 32 :
            C_Latency = 29
            C_Accum_Input_Msb = 15
            C_Accum_Lsb = -24
            C_Accum_Msb = 32
        elif data_width ==64 :
            C_Latency = 65
          
    if data_width == 16:
        precision_type = "Half"
        C_Accum_Input_Msb = 15
        C_Accum_Lsb = -24
        C_Accum_Msb = 32
        C_A_Exponent_Width = 5
        C_A_Fraction_Width = 11
        C_Result_Exponent_Width = 5
        C_Result_Fraction_Width = 11
    elif data_width == 32 :
        precision_type = "Single"
        C_A_Exponent_Width = 8
        C_A_Fraction_Width = 24
        C_Result_Exponent_Width = 8
        C_Result_Fraction_Width = 24
    elif data_width ==64 :
        precision_type = "Double"
        C_Accum_Input_Msb = 32
        C_Accum_Lsb = -31
        C_Accum_Msb = 32
        C_A_Exponent_Width = 11
        C_A_Fraction_Width = 53
        C_Result_Exponent_Width = 11
        C_Result_Fraction_Width = 53
        
        
    float_point_config =     f"""

create_ip -name floating_point -vendor xilinx.com -library ip -version 7.1 -module_name {module_name}
set_property -dict [list \
  CONFIG.A_Precision_Type {precision_type} \
  CONFIG.C_A_Exponent_Width {C_A_Exponent_Width} \
  CONFIG.C_A_Fraction_Width {C_A_Fraction_Width} \
  CONFIG.C_Accum_Input_Msb {C_Accum_Input_Msb} \
  CONFIG.C_Accum_Lsb {C_Accum_Lsb} \
  CONFIG.C_Accum_Msb {C_Accum_Msb}\
  CONFIG.C_Latency {C_Latency} \
  CONFIG.C_Mult_Usage {{Full_Usage}} \
  CONFIG.C_Rate {1} \
  CONFIG.C_Result_Exponent_Width {C_Result_Exponent_Width} \
  CONFIG.C_Result_Fraction_Width {C_Result_Fraction_Width} \
  CONFIG.Operation_Type {Operation_Type} \
  CONFIG.Result_Precision_Type {precision_type} \
] [get_ips {module_name}]
generate_target {{instantiation_template}} [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
update_compile_order -fileset sources_1
set_property generate_synth_checkpoint false [get_files  {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
generate_target all [get_files  {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
export_ip_user_files -of_objects [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci] -no_script -sync -force -quiet
export_simulation -of_objects [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci] -directory {path}/gen_ip/gen_ip.ip_user_files/sim_scripts -ip_user_files_dir {path}/gen_ip/gen_ip.ip_user_files -ipstatic_source_dir {path}/gen_ip/gen_ip.ip_user_files/ipstatic -lib_map_path [list {{modelsim={path}/gen_ip/gen_ip.cache/compile_simlib/modelsim}} {{questa={path}/gen_ip/gen_ip.cache/compile_simlib/questa}} {{xcelium={path}/gen_ip/gen_ip.cache/compile_simlib/xcelium}} {{vcs={path}/gen_ip/gen_ip.cache/compile_simlib/vcs}} {{riviera={path}/gen_ip/gen_ip.cache/compile_simlib/riviera}}] -use_ip_compiled_libs -force -quiet
    """
    return float_point_config
    
    
    
    
def fadd(data_width, path="."):
    module_name = f"fadd_{data_width}"
    Operation_Type = "Add"
    if data_width == 16:
        precision_type = "Half"
        C_A_Exponent_Width = 5
        C_A_Fraction_Width = 11
        C_Accum_Input_Msb = 15
        C_Accum_Lsb = -24
        C_Accum_Msb = 32
        C_Latency = 12
        C_Result_Exponent_Width = 5
        C_Result_Fraction_Width = 11
    elif data_width == 32 :
        precision_type = "Single"
        C_A_Exponent_Width = 8
        C_A_Fraction_Width = 24
        C_Accum_Input_Msb = 15
        C_Accum_Lsb = -24
        C_Accum_Msb = 32
        C_Latency = 12
        C_Result_Exponent_Width = 8
        C_Result_Fraction_Width = 24
    elif data_width ==64 :
        precision_type = "Double"
        C_A_Exponent_Width = 11
        C_A_Fraction_Width = 53
        C_Accum_Input_Msb = 32
        C_Accum_Lsb = -31
        C_Accum_Msb = 32
        C_Latency = 15
        C_Result_Exponent_Width = 11
        C_Result_Fraction_Width = 53
    fadd_config =     f"""       
create_ip -name floating_point -vendor xilinx.com -library ip -version 7.1 -module_name {module_name}
set_property -dict [list \
  CONFIG.A_Precision_Type {precision_type} \
  CONFIG.Add_Sub_Value {Operation_Type} \
  CONFIG.C_A_Exponent_Width {C_A_Exponent_Width} \
  CONFIG.C_A_Fraction_Width {C_A_Fraction_Width} \
  CONFIG.C_Accum_Input_Msb {C_Accum_Input_Msb} \
  CONFIG.C_Accum_Lsb {C_Accum_Lsb} \
  CONFIG.C_Accum_Msb {C_Accum_Msb} \
  CONFIG.C_Latency {C_Latency} \
  CONFIG.C_Mult_Usage {{Full_Usage}} \
  CONFIG.C_Rate {1} \
  CONFIG.C_Result_Exponent_Width {C_Result_Exponent_Width} \
  CONFIG.C_Result_Fraction_Width {C_Result_Fraction_Width} \
  CONFIG.Result_Precision_Type {precision_type} \
] [get_ips {module_name}]
generate_target {{instantiation_template}} [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
update_compile_order -fileset sources_1
set_property generate_synth_checkpoint false [get_files  {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
generate_target all [get_files  {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci]
export_ip_user_files -of_objects [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci] -no_script -sync -force -quiet
export_simulation -of_objects [get_files {path}/gen_ip/gen_ip.srcs/sources_1/ip/{module_name}/{module_name}.xci] -directory {path}/gen_ip/gen_ip.ip_user_files/sim_scripts -ip_user_files_dir {path}/gen_ip/gen_ip.ip_user_files -ipstatic_source_dir {path}/gen_ip/gen_ip.ip_user_files/ipstatic -lib_map_path [list {{modelsim={path}/gen_ip/gen_ip.cache/compile_simlib/modelsim}} {{questa={path}/gen_ip/gen_ip.cache/compile_simlib/questa}} {{xcelium={path}/gen_ip/gen_ip.cache/compile_simlib/xcelium}} {{vcs={path}/gen_ip/gen_ip.cache/compile_simlib/vcs}} {{riviera={path}/gen_ip/gen_ip.cache/compile_simlib/riviera}}] -use_ip_compiled_libs -force -quiet
    """
    return fadd_config

    
    

with open("gen_ip.tcl", 'w') as file:
    file.write(file_head.format(path))
    # fifo
    file.write(gen_fifo(32, 16, path=path))
    file.write(gen_fifo(64, 16, path=path))
    file.write(gen_fifo(128, 16, path=path))
    file.write(gen_fifo(256, 16, path=path))
    file.write(gen_SinglePortSyncReadRAM(8, 64, 64, latency=2, path=path))
    file.write(gen_SinglePortSyncReadRAM(8, 64, 32, latency=2, path=path))
    file.write(gen_SinglePortSyncReadRAM(64, 64, 64, latency=2, path=path))
    file.write(gen_SinglePortSyncReadRAM(64, 64, 32, latency=2, path=path))
    file.write(gen_SinglePortSyncReadRAM(128, 128, 128, latency=2, path=path))
    file.write(gen_SinglePortSyncReadRAM(128, 128, 64, latency=2, path=path))
    # Float-point in:2 out:1 with aclk operation_type:fmul,fdiv width: 16,32,64
    # file.write(float_point(data_width=16, Operation_Type="fmul", path=path))
    # file.write(float_point(data_width=32, Operation_Type="fmul",path=path))
    # file.write(float_point(data_width=64, Operation_Type="fmul",path=path))
    # file.write(float_point(data_width=16, Operation_Type="fdiv",path=path))
    # file.write(float_point(data_width=32,Operation_Type="fdiv",path=path))
    # file.write(float_point(data_width=64,Operation_Type="fdiv",path=path))
    # file.write(fadd(data_width=16, path=path))
    # file.write(fadd(data_width=32, path=path))
    # file.write(fadd(data_width=64, path=path))
    # #  Float-point in:1 out:1 with aclk operation_type:fsqrt,fexp,flog width: 16,32,64
    # file.write(float_point(data_width=16, Operation_Type="fsqrt", path=path))
    # file.write(float_point(data_width=32, Operation_Type="fsqrt", path=path))
    # file.write(float_point(data_width=64, Operation_Type="fsqrt", path=path))
    # file.write(float_point(data_width=16, Operation_Type="fexp", path=path))
    # file.write(float_point(data_width=32, Operation_Type="fexp", path=path))
    # file.write(float_point(data_width=64, Operation_Type="fexp", path=path))
    # file.write(float_point(data_width=32, Operation_Type="flog", path=path))
    # file.write(float_point(data_width=64, Operation_Type="flog", path=path))
    # #  Float-point in:1 out:1 without aclk operation_type:fabs width: 16,32,64
    # file.write(float_point(data_width=16, Operation_Type="fabs", path=path))
    # file.write(float_point(data_width=32, Operation_Type="fabs", path=path))
    # file.write(float_point(data_width=64, Operation_Type="fabs", path=path))
    
    
    
    

