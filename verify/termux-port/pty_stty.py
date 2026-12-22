#!/usr/bin/env python3
# 终端模式恢复校验：退出后 ECHO / ICANON 应被 Tui::shutdown 恢复。
import os, pty, sys, time, termios

bin_path, data, profile = sys.argv[1], sys.argv[2], sys.argv[3]
pid, fd = pty.fork()
if pid == 0:
    os.execv(bin_path, [bin_path, "--data", data, "--profile", profile])
time.sleep(0.5)
os.write(fd, b"/quit\r")
time.sleep(0.6)
after = termios.tcgetattr(fd)
echo_on = bool(after[3] & termios.ECHO)
icanon = bool(after[3] & termios.ICANON)
print("ECHO restored:", echo_on, "| ICANON restored:", icanon)
os.waitpid(pid, 0)
sys.exit(0 if echo_on and icanon else 1)
