source /tools/Xilinx/Vitis/2022.2/settings64.sh
source /tools/Xilinx/Vivado/2022.2/settings64.sh
source /tools/Xilinx/Vitis_HLS/2022.2/settings64.sh
source /home/mprl/Xilinx/petalinux/settings.sh
source /opt/xilinx/xrt/setup.sh

export PLATFORM_REPO_PATHS=/tools/Xilinx/Vitis/2022.2/base_platforms/xilinx_zcu102_base_202220_1
export ROOTFS=/opt/xilinx/platforms/xilinx-zynqmp-common-v2022.2_10141622/xilinx-zynqmp-common-v2022.2
export SYSROOT=$ROOTFS/sysroots/cortexa72-cortexa53-xilinx-linux
export SDKTARGETSYSROOT=$SYSROOT