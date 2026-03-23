"""RSAT specific bitstream program library."""
import os
import argparse
import logging

def main():
    """Main function"""
    parser = argparse.ArgumentParser()
    parser.add_argument("target", type=str, default="", help="target")
    parser.add_argument("bitstream", type=str, default="", help="bitstream path")
    args = parser.parse_args()

    if args.target not in ("rsat", "sim", "tsim"):
        raise RuntimeError("Unknown target {}".format(args.target))

    curr_path = os.path.dirname(os.path.abspath(os.path.expanduser(__file__)))
    path_list = [
        os.path.join(curr_path, "/{}".format(args.bitstream)),
        os.path.join("./", "{}".format(args.bitstream)),
    ]
    ok_path_list = [p for p in path_list if os.path.exists(p)]
    if not ok_path_list:
        raise RuntimeError("Cannot find bitstream file in %s" % str(path_list))

    bitstream_program(args.target, args.bitstream)


def xrt_bitstream_program(bitstream_path, mem_size=1024 * 1024):
    # pylint: disable=import-outside-toplevel
    from tvm import get_global_func

    logging.info("[xrt_bitstream_program] mem_size is %d ", mem_size)
    program = get_global_func("rsat.fpga.program")
    program(bitstream_path, mem_size)


def bitstream_program(target, bitstream, *args):
    """program bitstream to devices"""

    logging.info("[bitstream_program] target is %s ", target)
    if target in ["rsat"]:
        xrt_bitstream_program(bitstream)
    elif target in ["sim", "tsim"]:
        # In simulation, bit stream programming is a no-op
        return
    else:
        raise RuntimeError("Unknown target {}".format(target))


if __name__ == "__main__":
    main()
