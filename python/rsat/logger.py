import logging
import os

class Logger:
    def __init__(self, log_name, log_file):
        self.logger = logging.getLogger(log_name)
        self.logger.setLevel(logging.DEBUG)

        fh = logging.FileHandler(log_file, mode='w')

        formatter = logging.Formatter('[%(levelname)s] %(message)s')
        fh.setFormatter(formatter)

        self.logger.addHandler(fh)

    def log(self, level, msg):
        if level.lower() == "info":
            self.logger.info(msg)
        elif level.lower() == "debug":
            self.logger.debug(msg)
        elif level.lower() == "warning":
            self.logger.warning(msg)
        elif level.lower() == "error":
            self.logger.error(msg)
        elif level.lower() == "title":
            msg_ = "\n\n\n"+"-"*110+"\n"+"-"*110 + "\n" + f'{msg:^110}' + "\n" + "-"*110 + "\n" + "-"*110
            self.logger.info(msg_)
        elif level.lower() == "subtitle":
            msg_ = "\n" + "-"*110 + "\n" + f'{"-"*35:^35}{msg:^40}{"-"*35:^35}'
            self.logger.info(msg_)
        else:
            print("Invalid log level. Please use 'info', 'debug' or 'warning'.")
            
path = os.path.join(os.getcwd(), 'tmp')
os.makedirs(path, exist_ok=True)
LOG = Logger("run.log", path+"/run.log")
LOGP = Logger("run_pnr.log", path+"/run_pnr.log")
LOGA = Logger("run_affine.log", path+"/run_affine.log")

