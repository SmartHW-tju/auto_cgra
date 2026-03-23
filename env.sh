
export SBT_OPTS="-XX:+CMSClassUnloadingEnabled -XX:MaxPermSize=2G -Xmx2G -Xms1G"

export TVM_PATH=/home/mprl/fpga/wzz/tvm
export RSAT_HW_PATH=/home/mprl/fpga/wzz/auto_cgra/hdl
export RSAT_PATH=/home/mprl/fpga/wzz/tvm/rsat
export PYTHONPATH=$TVM_PATH/python:${PYTHONPATH}
export PYTHONPATH=/home/mprl/fpga/wzz/auto_cgra/python:${PYTHONPATH}
export TVM_LIBRARY_PATH=/home/mprl/fpga/wzz/tvm/build
export PYTHONPATH=/home/mprl/fpga/wzz/tvm/vta/python:${PYTHONPATH}
export RSAT_HW_CONFIG_FILE_TSIM_PATH="/home/mprl/fpga/wzz/auto_cgra/IR/rsat_config.json"