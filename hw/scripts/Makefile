
TARGET := hw
DEVICE := xilinx_zcu104_base_202210_1 
XCLBIN := ./xclbin
XO := ./xo

#include ./utils.mk

DSA := $(call device2sandsa, $(DEVICE))
BUILD_DIR := ./_x.$(TARGET).$(DSA)

BUILD_DIR_cgra = $(BUILD_DIR)/cgra

VPP := v++

RM = rm -f
RMDIR = rm -rf

ECHO:= @echo


###################################################################
# G++ COMPILER FLAGS
######################################################################
host_CXXFLAGS += -g -I./ -I$(XILINX_XRT)/include -I$(XILINX_VIVADO)/include -Wall -O0 -g -std=c++17
# The below are linking flags for C++ Comnpiler
opencl_LDFLAGS += -L$(XILINX_XRT)/lib -lOpenCL -pthread
xrt_LDFLAGS += -L$(XILINX_XRT)/lib -lxrt_coreutil -pthread

CXXFLAGS += $(host_CXXFLAGS)


##########################################################################
# The below commands generate a XO file from a pre-exsisitng RTL kernel.
###########################################################################
VIVADO := $(XILINX_VIVADO)/bin/vivado
$(XO)/cgra.xo: ./package_kernel.tcl ./gen_xo.tcl ../rtl_src/*.v 
	mkdir -p $(XO)
	$(VIVADO) -mode batch -source ./gen_xo.tcl -tclargs $(XO)/cgra.xo cgra $(TARGET) $(DEVICE)
###########################################################################
#END OF GENERATION OF XO
##########################################################################

# Kernel compiler global settings
CLFLAGS += -t $(TARGET) --platform $(DEVICE) --save-temps

CMD_ARGS = $(XCLBIN)/cgra.$(TARGET).xclbin

EMCONFIG_DIR = $(XCLBIN)/

BINARY_CONTAINERS += $(XCLBIN)/cgra.$(TARGET).xclbin
BINARY_CONTAINER_cgra_OBJS += $(XO)/cgra.xo

CP = cp -rf

.PHONY: all clean cleanall 
all: check-devices $(BINARY_CONTAINERS) 

.PHONY: xclbin
xclbin: $(XCLBIN)/cgra.$(TARGET).xclbin

# Building kernel
$(XCLBIN)/cgra.$(TARGET).xclbin: $(BINARY_CONTAINER_cgra_OBJS)
	mkdir -p $(XCLBIN)
	$(VPP) $(CLFLAGS) $(LDCLFLAGS) -l -o $(XCLBIN)/cgra.$(TARGET).xclbin $(XO)/cgra.xo
	$(CP) $(XCLBIN)/cgra.$(TARGET).xclbin ./cgra.xclbin

# Cleaning stuff
clean:
	-$(RMDIR) $(EXECUTABLE) $(XCLBIN)
	-$(RMDIR) *.log cgra.xclbin vivado.jou

cleanall: clean
	-$(RMDIR) $(XCLBIN) $(XO)
	-$(RMDIR) _x
	-$(RMDIR) ./tmp_kernel_pack* ./packaged_kernel*


###################################################################
#check the devices avaiable
########################################################################
check-devices:
ifndef DEVICE
	$(error DEVICE not set. Please set the DEVICE properly and rerun. Run "make help" for more details.)
endif

############################################################################
# check the VITIS environment
#############################################################################

ifndef XILINX_VITIS
$(error XILINX_VITIS variable is not set, please set correctly and rerun)
endif