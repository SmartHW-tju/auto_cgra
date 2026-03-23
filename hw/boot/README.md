Build Boot Loader for ZCU104
====================================================================================

## Reference

* https://github.com/Xilinx/Vitis-Tutorials/blob/2022.1/Getting_Started/Vitis/Getting_Started_Vitis.rst


## Copy BOOT.BIN

```
shell$ cp Vitis-Tutorials/Getting_Started/Vitis/example/zcu104/hw/package/sd_card/BOOT.BIN     boot/files/
shell$ cp Vitis-Tutorials/Getting_Started/Vitis/example/zcu104/hw/package/sd_card/boot.src     boot/files/
```

## Copy kernel

**Note: Downloading the entire repository is time consuming, so download only the branch you need.**

```console
shell$ wget https://github.com/ikwzm/ZynqMP-FPGA-Ubuntu22.04-Console/archive/refs/tags/v1.1.2.tar.gz
shell$ tar xfz v1.1.2.tar.gz
shell$ cd ZynqMP-FPGA-Ubuntu22.04-Console-1.1.2
```

shell# gzip -d -c files/vmlinuz-5.15.108-zynqmp-fpga-trial-2 > boot/files/image


## Reference

* https://github.com/ikwzm/ZynqMP-U-Boot-Ultra96.git

