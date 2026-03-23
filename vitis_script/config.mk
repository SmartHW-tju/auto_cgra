VIVADO := $(XILINX_VIVADO)/bin/vivado
$(TEMP_DIR)/cgra.xo: scripts/package_kernel.tcl scripts/gen_xo.tcl src/hdl/*.v 
	mkdir -p $(TEMP_DIR)
	$(VIVADO) -mode batch -source scripts/gen_xo.tcl -tclargs $(TEMP_DIR)/cgra.xo cgra $(TARGET) $(PLATFORM) $(XSA)
