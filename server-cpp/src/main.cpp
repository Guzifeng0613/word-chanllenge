// 单词地下城 C++ 后端入口。
// 用法：word_dungeon_server [--host 0.0.0.0] [--port 8000] [--data DIR] [--db PATH]
// 默认数据目录自动探测（WD_DATA / ../server/data / server/data），DB 默认 word_dungeon.db。
#include <httplib.h>

#include <cstdio>
#include <cstdlib>
#include <string>

#include "db.h"
#include "handlers.h"
#include "wordbank.h"

int main(int argc, char** argv) {
  std::string host = "0.0.0.0";
  int port = 8000;
  std::string data = wd::bank::default_data_dir();
  std::string db = "word_dungeon.db";
  for (int i = 1; i < argc; ++i) {
    std::string a = argv[i];
    auto next = [&](const char* name) -> std::string {
      if (i + 1 >= argc) {
        std::fprintf(stderr, "missing value for %s\n", name);
        std::exit(2);
      }
      return argv[++i];
    };
    if (a == "--host") host = next("--host");
    else if (a == "--port") port = std::atoi(next("--port").c_str());
    else if (a == "--data") data = next("--data");
    else if (a == "--db") db = next("--db");
    else if (a == "-h" || a == "--help") {
      std::printf("usage: word_dungeon_server [--host H] [--port P] [--data DIR] [--db PATH]\n");
      return 0;
    } else {
      std::fprintf(stderr, "unknown arg: %s\n", a.c_str());
      return 2;
    }
  }
  if (!wd::bank::load(data)) {
    std::fprintf(stderr, "failed to load word bank from %s\n", data.c_str());
    return 1;
  }
  try {
    wd::db::init(db);
  } catch (std::exception& e) {
    std::fprintf(stderr, "db init failed: %s\n", e.what());
    return 1;
  }
  httplib::Server svr;
  wd::http::register_routes(svr);
  std::printf("word_dungeon_server (C++) listening on %s:%d, data=%s db=%s\n",
              host.c_str(), port, data.c_str(), db.c_str());
  std::fflush(stdout);
  if (!svr.listen(host, port)) {
    std::fprintf(stderr, "listen failed on %s:%d\n", host.c_str(), port);
    return 1;
  }
  return 0;
}