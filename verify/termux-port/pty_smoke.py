#!/usr/bin/env python3
# PTY 冒烟：真实终端路径 tuiLoop。参数: <binary> <data-dir> <profile>
# 校验：帮助文本 / 真彩前景背景 / 半块字符 / 搜索结果 / 光标恢复 / ANSI 清屏。
import os, pty, sys, time, select

bin_path, data, profile = sys.argv[1], sys.argv[2], sys.argv[3]
pid, fd = pty.fork()
if pid == 0:
    os.environ["TERM"] = "xterm-256color"
    os.execv(bin_path, [bin_path, "--data", data, "--profile", profile])

def read_for(t):
    end = time.time() + t; out = b""
    while time.time() < end:
        r, _, _ = select.select([fd], [], [], 0.1)
        if r:
            try: out += os.read(fd, 65536)
            except OSError: break
    return out

read_for(0.6)
os.write(fd, b"/help\r")
out = read_for(0.8)
os.write(fd, b"/learn\r")
out += read_for(0.8)
os.write(fd, b"1\r")
out += read_for(0.8)
os.write(fd, b"/search apple\r")
out += read_for(0.8)
os.write(fd, b"/quit\r")
out += read_for(0.8)
try: os.close(fd)
except OSError: pass
os.waitpid(pid, 0)

text = out.decode("utf-8", "replace")
checks = {
  "help_text": "可用命令" in text or "/learn" in text,
  "truecolor_fg": "38;2;" in text,
  "truecolor_bg": "48;2;" in text,
  "halfblock": ("▀" in text or "▄" in text),
  "search_result": "apple" in text and "pineapple" in text,
  "cursor_show": "?25h" in text,
  "ansi_clear": "[2J" in text or "[H" in text,
}
for k, v in checks.items():
    print(f"PTY {k}: {'OK' if v else 'MISSING'}")
print("PTY bytes:", len(out))
sys.exit(0 if all(checks.values()) else 1)
