// SQLite 持久层实现。Schema/迁移与 server/main.py init_db() 完全一致。
#include "db.h"

#include <stdexcept>

namespace wd::db {

namespace {
std::string g_path;

void bind_params(sqlite3_stmt* st, const json& params) {
  for (std::size_t i = 0; i < params.size(); ++i) {
    const json& v = params[i];
    int idx = static_cast<int>(i) + 1;
    int rc;
    if (v.is_null())
      rc = sqlite3_bind_null(st, idx);
    else if (v.is_boolean())
      rc = sqlite3_bind_int(st, idx, v.get<bool>() ? 1 : 0);
    else if (v.is_number_integer())
      rc = sqlite3_bind_int64(st, idx, v.get<long long>());
    else if (v.is_number_unsigned())
      rc = sqlite3_bind_int64(st, idx, static_cast<long long>(v.get<unsigned long long>()));
    else if (v.is_number_float())
      rc = sqlite3_bind_double(st, idx, v.get<double>());
    else if (v.is_string()) {
      std::string s = v.get<std::string>();
      rc = sqlite3_bind_text(st, idx, s.c_str(), static_cast<int>(s.size()), SQLITE_TRANSIENT);
    } else
      throw std::runtime_error("db: unsupported param type");
    if (rc != SQLITE_OK) throw std::runtime_error("db: bind failed");
  }
}

sqlite3_stmt* prepare(sqlite3* h, const std::string& sql, const json& params) {
  sqlite3_stmt* st = nullptr;
  if (sqlite3_prepare_v2(h, sql.c_str(), -1, &st, nullptr) != SQLITE_OK)
    throw std::runtime_error(std::string("db prepare: ") + sqlite3_errmsg(h) + " | " + sql);
  bind_params(st, params);
  return st;
}
}  // namespace

void init(const std::string& path) {
  g_path = path;
  Conn c;
  // 建表（与 main.py executescript 相同）
  const char* schema = R"SQL(
CREATE TABLE IF NOT EXISTS users(
  id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, token TEXT UNIQUE,
  created INTEGER);
CREATE TABLE IF NOT EXISTS progress(
  user_id INTEGER, word TEXT, state TEXT DEFAULT 'NEW',
  interval_min INTEGER DEFAULT 10, wrong_count INTEGER DEFAULT 0,
  last_review INTEGER, due INTEGER,
  PRIMARY KEY(user_id, word));
CREATE TABLE IF NOT EXISTS answers(
  id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER, word TEXT,
  qtype TEXT, correct INTEGER, damage INTEGER, ts INTEGER);
)SQL";
  char* err = nullptr;
  if (sqlite3_exec(c.handle(), schema, nullptr, nullptr, &err) != SQLITE_OK) {
    std::string msg = err ? err : "schema failed";
    sqlite3_free(err);
    throw std::runtime_error("db init: " + msg);
  }
  // V4.2 / V4.3 迁移：重复列错误忽略
  for (const char* stmt : {
           "ALTER TABLE users ADD COLUMN theta REAL DEFAULT 1.5",
           "ALTER TABLE progress ADD COLUMN stage INTEGER DEFAULT 0",
           "ALTER TABLE progress ADD COLUMN lapses INTEGER DEFAULT 0",
           "ALTER TABLE progress ADD COLUMN streak INTEGER DEFAULT 0",
           "ALTER TABLE progress ADD COLUMN step INTEGER DEFAULT 0",
           "ALTER TABLE progress ADD COLUMN graduated INTEGER DEFAULT 0",
           "ALTER TABLE progress ADD COLUMN created INTEGER DEFAULT 0",
       }) {
    sqlite3_exec(c.handle(), stmt, nullptr, nullptr, nullptr);
  }
}

const std::string& path() { return g_path; }

Conn::Conn() {
  if (sqlite3_open(g_path.c_str(), &h_) != SQLITE_OK) {
    std::string msg = h_ ? sqlite3_errmsg(h_) : "open failed";
    if (h_) sqlite3_close(h_);
    h_ = nullptr;
    throw std::runtime_error("db open: " + msg);
  }
  sqlite3_busy_timeout(h_, 5000);
}

Conn::~Conn() {
  if (h_) sqlite3_close(h_);
}

void Conn::exec(const std::string& sql, const json& params) {
  sqlite3_stmt* st = prepare(h_, sql, params);
  int rc = sqlite3_step(st);
  if (rc != SQLITE_DONE && rc != SQLITE_ROW) {
    std::string msg = sqlite3_errmsg(h_);
    sqlite3_finalize(st);
    throw std::runtime_error("db exec: " + msg + " | " + sql);
  }
  sqlite3_finalize(st);
}

json Conn::query(const std::string& sql, const json& params) {
  sqlite3_stmt* st = prepare(h_, sql, params);
  json out = json::array();
  int n = sqlite3_column_count(st);
  while (sqlite3_step(st) == SQLITE_ROW) {
    json row = json::object();
    for (int i = 0; i < n; ++i) {
      const char* name = sqlite3_column_name(st, i);
      switch (sqlite3_column_type(st, i)) {
        case SQLITE_INTEGER: row[name] = sqlite3_column_int64(st, i); break;
        case SQLITE_FLOAT: row[name] = sqlite3_column_double(st, i); break;
        case SQLITE_NULL: row[name] = nullptr; break;
        default: {
          const unsigned char* t = sqlite3_column_text(st, i);
          row[name] = t ? reinterpret_cast<const char*>(t) : "";
        }
      }
    }
    out.push_back(row);
  }
  sqlite3_finalize(st);
  return out;
}

long long Conn::last_insert_rowid() { return sqlite3_last_insert_rowid(h_); }

}  // namespace wd::db