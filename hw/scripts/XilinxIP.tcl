
      ## Integer fifo
      create_ip -name fifo_generator -vendor xilinx.com -library ip -version 13.2 -module_name FIFO_64w_16d_2l
      set_property -dict [list \
          CONFIG.Fifo_Implementation {Common_Clock_Block_RAM} \
          CONFIG.Input_Data_Width 64 \
          CONFIG.Input_Depth 16 \
          CONFIG.asymmetric_port_width {false} \
          ] [get_ips FIFO_64w_16d_2l]
      set_property generate_synth_checkpoint false [get_files FIFO_64w_16d_2l.xci]    
      generate_target {all} [get_files FIFO_64w_16d_2l.xci]
    
