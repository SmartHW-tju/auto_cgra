
create_project gen_ip /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip -part xczu9eg-ffvb1156-2-e
set_property board_part xilinx.com:zcu102:part0:3.4 [current_project]
update_compile_order -fileset sources_1

create_ip -name fifo_generator -vendor xilinx.com -library ip -version 13.2 -module_name FIFO_32w_16d_2l
set_property -dict [list     CONFIG.Fifo_Implementation {Common_Clock_Block_RAM}     CONFIG.Input_Data_Width 32     CONFIG.Input_Depth 16     CONFIG.asymmetric_port_width {false}     ] [get_ips FIFO_32w_16d_2l]
generate_target {instantiation_template} [get_files FIFO_32w_16d_2l.xci]
generate_target {instantiation_template} [get_files /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_32w_16d_2l/FIFO_32w_16d_2l.xci]
update_compile_order -fileset sources_1
set_property generate_synth_checkpoint false [get_files  /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_32w_16d_2l/FIFO_32w_16d_2l.xci]
generate_target all [get_files  /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_32w_16d_2l/FIFO_32w_16d_2l.xci]
export_ip_user_files -of_objects [get_files /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_32w_16d_2l/FIFO_32w_16d_2l.xci] -no_script -sync -force -quiet
export_simulation -of_objects [get_files ${path}/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_32w_16d_2l/FIFO_32w_16d_2l.xci] -directory ${path}/gen_ip/gen_ip.ip_user_files/sim_scripts -ip_user_files_dir ${path}/gen_ip/gen_ip.ip_user_files -ipstatic_source_dir ${path}/gen_ip/gen_ip.ip_user_files/ipstatic -lib_map_path [list {modelsim=${path}/gen_ip/gen_ip.cache/compile_simlib/modelsim} {questa=${path}/gen_ip/gen_ip.cache/compile_simlib/questa} {xcelium=${path}/gen_ip/gen_ip.cache/compile_simlib/xcelium} {vcs=${path}/gen_ip/gen_ip.cache/compile_simlib/vcs} {riviera=${path}/gen_ip/gen_ip.cache/compile_simlib/riviera}] -use_ip_compiled_libs -force -quiet

    
create_ip -name fifo_generator -vendor xilinx.com -library ip -version 13.2 -module_name FIFO_64w_16d_2l
set_property -dict [list     CONFIG.Fifo_Implementation {Common_Clock_Block_RAM}     CONFIG.Input_Data_Width 64     CONFIG.Input_Depth 16     CONFIG.asymmetric_port_width {false}     ] [get_ips FIFO_64w_16d_2l]
generate_target {instantiation_template} [get_files FIFO_64w_16d_2l.xci]
generate_target {instantiation_template} [get_files /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_64w_16d_2l/FIFO_64w_16d_2l.xci]
update_compile_order -fileset sources_1
set_property generate_synth_checkpoint false [get_files  /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_64w_16d_2l/FIFO_64w_16d_2l.xci]
generate_target all [get_files  /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_64w_16d_2l/FIFO_64w_16d_2l.xci]
export_ip_user_files -of_objects [get_files /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_64w_16d_2l/FIFO_64w_16d_2l.xci] -no_script -sync -force -quiet
export_simulation -of_objects [get_files ${path}/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_64w_16d_2l/FIFO_64w_16d_2l.xci] -directory ${path}/gen_ip/gen_ip.ip_user_files/sim_scripts -ip_user_files_dir ${path}/gen_ip/gen_ip.ip_user_files -ipstatic_source_dir ${path}/gen_ip/gen_ip.ip_user_files/ipstatic -lib_map_path [list {modelsim=${path}/gen_ip/gen_ip.cache/compile_simlib/modelsim} {questa=${path}/gen_ip/gen_ip.cache/compile_simlib/questa} {xcelium=${path}/gen_ip/gen_ip.cache/compile_simlib/xcelium} {vcs=${path}/gen_ip/gen_ip.cache/compile_simlib/vcs} {riviera=${path}/gen_ip/gen_ip.cache/compile_simlib/riviera}] -use_ip_compiled_libs -force -quiet

    
create_ip -name fifo_generator -vendor xilinx.com -library ip -version 13.2 -module_name FIFO_128w_16d_2l
set_property -dict [list     CONFIG.Fifo_Implementation {Common_Clock_Block_RAM}     CONFIG.Input_Data_Width 128     CONFIG.Input_Depth 16     CONFIG.asymmetric_port_width {false}     ] [get_ips FIFO_128w_16d_2l]
generate_target {instantiation_template} [get_files FIFO_128w_16d_2l.xci]
generate_target {instantiation_template} [get_files /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_128w_16d_2l/FIFO_128w_16d_2l.xci]
update_compile_order -fileset sources_1
set_property generate_synth_checkpoint false [get_files  /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_128w_16d_2l/FIFO_128w_16d_2l.xci]
generate_target all [get_files  /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_128w_16d_2l/FIFO_128w_16d_2l.xci]
export_ip_user_files -of_objects [get_files /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_128w_16d_2l/FIFO_128w_16d_2l.xci] -no_script -sync -force -quiet
export_simulation -of_objects [get_files ${path}/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_128w_16d_2l/FIFO_128w_16d_2l.xci] -directory ${path}/gen_ip/gen_ip.ip_user_files/sim_scripts -ip_user_files_dir ${path}/gen_ip/gen_ip.ip_user_files -ipstatic_source_dir ${path}/gen_ip/gen_ip.ip_user_files/ipstatic -lib_map_path [list {modelsim=${path}/gen_ip/gen_ip.cache/compile_simlib/modelsim} {questa=${path}/gen_ip/gen_ip.cache/compile_simlib/questa} {xcelium=${path}/gen_ip/gen_ip.cache/compile_simlib/xcelium} {vcs=${path}/gen_ip/gen_ip.cache/compile_simlib/vcs} {riviera=${path}/gen_ip/gen_ip.cache/compile_simlib/riviera}] -use_ip_compiled_libs -force -quiet

    
create_ip -name fifo_generator -vendor xilinx.com -library ip -version 13.2 -module_name FIFO_256w_16d_2l
set_property -dict [list     CONFIG.Fifo_Implementation {Common_Clock_Block_RAM}     CONFIG.Input_Data_Width 256     CONFIG.Input_Depth 16     CONFIG.asymmetric_port_width {false}     ] [get_ips FIFO_256w_16d_2l]
generate_target {instantiation_template} [get_files FIFO_256w_16d_2l.xci]
generate_target {instantiation_template} [get_files /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_256w_16d_2l/FIFO_256w_16d_2l.xci]
update_compile_order -fileset sources_1
set_property generate_synth_checkpoint false [get_files  /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_256w_16d_2l/FIFO_256w_16d_2l.xci]
generate_target all [get_files  /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_256w_16d_2l/FIFO_256w_16d_2l.xci]
export_ip_user_files -of_objects [get_files /media/mprl/5C66D7AEC9E9D2F5/fpga/wzz/auto_cgra/blackbox/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_256w_16d_2l/FIFO_256w_16d_2l.xci] -no_script -sync -force -quiet
export_simulation -of_objects [get_files ${path}/gen_ip/gen_ip.srcs/sources_1/ip/FIFO_256w_16d_2l/FIFO_256w_16d_2l.xci] -directory ${path}/gen_ip/gen_ip.ip_user_files/sim_scripts -ip_user_files_dir ${path}/gen_ip/gen_ip.ip_user_files -ipstatic_source_dir ${path}/gen_ip/gen_ip.ip_user_files/ipstatic -lib_map_path [list {modelsim=${path}/gen_ip/gen_ip.cache/compile_simlib/modelsim} {questa=${path}/gen_ip/gen_ip.cache/compile_simlib/questa} {xcelium=${path}/gen_ip/gen_ip.cache/compile_simlib/xcelium} {vcs=${path}/gen_ip/gen_ip.cache/compile_simlib/vcs} {riviera=${path}/gen_ip/gen_ip.cache/compile_simlib/riviera}] -use_ip_compiled_libs -force -quiet

    