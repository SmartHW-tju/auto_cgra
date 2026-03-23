VIVADO := $(XILINX_VIVADO)/bin/vivado
$(TEMP_DIR)/cgra.xo: ./package_kernel.tcl ./gen_xo.tcl ../rtl_src/*.v 
	mkdir -p $(TEMP_DIR)
	$(VIVADO) -mode batch -source ./gen_xo.tcl -tclargs $(TEMP_DIR)/cgra.xo cgra $(TARGET) $(PLATFORM) $(XSA)
