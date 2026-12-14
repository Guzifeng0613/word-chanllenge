#pragma once
// SQLite 持久层：Schema 与迁移逐条对齐 server/main.py init_db()。
// 每请求一个连接（对应 Python get_db 上下文管理器）。
#include <sqlite3.h>

#include <string>

#include "common.h"

namespace wd::db {

// 记录 DB 路径并建表/迁移（重复 ALTER 错误忽略，与 Python 一致）。
void init(const std::string& path);
const std::string& path();

class Conn {
 public:
  Conn();
  ~Conn();
  Conn(const Conn&) = delete;
  Conn& operator=(const Conn&) = delete;

  // params 为 json 数组，按序绑定：null/bool/int/float/string。
  void exec(const std::string& sql, const json& params = json::array());
  // 返回行对象数组（列名→值；INTEGER→int64，REAL→double，TEXT→string，NULL→null）。
  json query(const std::string& sql, const json& params = json::array());
  long long last_insert_rowid();
  sqlite3* handle() { return h_; }

 private:
  sqlite3* h_ = nullptr;
};

}  // namespace wd::db