// REST 路由实现：逐端点对齐 server/main.py（FastAPI）。
// 错误格式：HTTPException → {"detail": "..."}；参数校验 → 422 {"detail":[...]}（pydantic 风格）。
#include "handlers.h"

#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <random>
#include <stdexcept>
#include <string>
#include <unordered_set>

#include "db.h"
#include "quiz.h"
#include "srs.h"
#include "wordbank.h"

namespace wd::http {
namespace {

struct HttpError {
  int status;
  json detail;  // string 或 array
};

json detail_msg(const std::string& m) {
  json j = json::object();
  j["detail"] = m;
  return j;
}

void send_json(httplib::Response& res, int status, const json& body) {
  res.status = status;
  res.set_content(body.dump(), "application/json");
}

// ---------------- 校验工具 ----------------
void add_err(json& errs, const std::string& type,
             std::initializer_list<const char*> loc, const std::string& msg,
             const json& input) {
  json e = json::object();
  e["type"] = type;
  json l = json::array();
  for (const char* s : loc) l.push_back(s);
  e["loc"] = l;
  e["msg"] = msg;
  e["input"] = input;
  errs.push_back(e);
}

bool parse_int_str(const std::string& raw, long long& out) {
  std::string t = strip(raw);
  if (t.empty()) return false;
  std::size_t i = (t[0] == '+' || t[0] == '-') ? 1 : 0;
  if (i >= t.size()) return false;
  for (std::size_t j = i; j < t.size(); ++j)
    if (t[j] < '0' || t[j] > '9') return false;
  errno = 0;
  char* end = nullptr;
  out = std::strtoll(t.c_str(), &end, 10);
  return errno != ERANGE && end && *end == '\0';
}

bool parse_num_str(const std::string& raw, double& out) {
  std::string t = strip(raw);
  if (t.empty()) return false;
  errno = 0;
  char* end = nullptr;
  out = std::strtod(t.c_str(), &end);
  return errno != ERANGE && end && *end == '\0' && std::isfinite(out);
}

long long query_int(const httplib::Request& req, const char* name, long long def) {
  if (!req.has_param(name)) return def;
  std::string raw = req.get_param_value(name);
  long long v = 0;
  if (!parse_int_str(raw, v)) {
    json errs = json::array();
    add_err(errs, "int_parsing", {"query", name},
            "Input should be a valid integer, unable to parse string as an integer", raw);
    throw HttpError{422, errs};
  }
  return v;
}

std::string query_str_required(const httplib::Request& req, const char* name) {
  if (!req.has_param(name)) {
    json errs = json::array();
    add_err(errs, "missing", {"query", name}, "Field required", nullptr);
    throw HttpError{422, errs};
  }
  return req.get_param_value(name);
}

json parse_body(const httplib::Request& req) {
  // FastAPI：无 body / null → missing ["body"]；非对象 → model_attributes_type
  if (req.body.empty()) {
    json errs = json::array();
    add_err(errs, "missing", {"body"}, "Field required", nullptr);
    throw HttpError{422, errs};
  }
  json b;
  try {
    b = json::parse(req.body);
  } catch (...) {
    json errs = json::array();
    json e = json::object();
    e["type"] = "json_invalid";
    e["loc"] = json::array({"body", 0});
    e["msg"] = "JSON decode error";
    e["input"] = json::object();
    json ctx = json::object();
    ctx["error"] = "Expecting value";
    e["ctx"] = ctx;
    errs.push_back(e);
    throw HttpError{422, errs};
  }
  if (b.is_null()) {
    json errs = json::array();
    add_err(errs, "missing", {"body"}, "Field required", nullptr);
    throw HttpError{422, errs};
  }
  if (!b.is_object()) {
    json errs = json::array();
    add_err(errs, "model_attributes_type", {"body"},
            "Input should be a valid dictionary or object to extract fields from", b);
    throw HttpError{422, errs};
  }
  return b;
}

// 请求体字段提取（pydantic lax 语义的实用近似）
struct Body {
  json o;
  json errs = json::array();

  bool present(const char* k) const { return o.contains(k) && !o[k].is_null(); }

  std::string str_req(const char* k) {
    if (!o.contains(k) || o[k].is_null()) {
      add_err(errs, "missing", {"body", k}, "Field required", o);
      return "";
    }
    if (!o[k].is_string()) {
      add_err(errs, "string_type", {"body", k}, "Input should be a valid string", o[k]);
      return "";
    }
    return o[k].get<std::string>();
  }
  std::string str_opt(const char* k, const std::string& def) {
    if (!present(k)) return def;
    if (!o[k].is_string()) {
      add_err(errs, "string_type", {"body", k}, "Input should be a valid string", o[k]);
      return def;
    }
    return o[k].get<std::string>();
  }
  long long int_opt(const char* k, long long def) {
    if (!present(k)) return def;
    const json& v = o[k];
    if (v.is_boolean()) return v.get<bool>() ? 1 : 0;  // pydantic lax: bool→int
    if (v.is_number_integer() || v.is_number_unsigned()) return v.get<long long>();
    if (v.is_number_float()) {
      double d = v.get<double>();
      if (std::floor(d) == d) return static_cast<long long>(d);
    }
    if (v.is_string()) {
      long long out;
      if (parse_int_str(v.get<std::string>(), out)) return out;
      add_err(errs, "int_parsing", {"body", k},
              "Input should be a valid integer, unable to parse string as an integer", v);
      return def;
    }
    add_err(errs, "int_type", {"body", k}, "Input should be a valid integer", v);
    return def;
  }
  double num_req(const char* k) {
    if (!o.contains(k) || o[k].is_null()) {
      add_err(errs, "missing", {"body", k}, "Field required", o);
      return 0;
    }
    return num(k, 0);
  }
  double num_opt(const char* k, double def) {
    if (!present(k)) return def;
    return num(k, def);
  }
  double num(const char* k, double def) {
    const json& v = o[k];
    if (v.is_boolean()) return v.get<bool>() ? 1.0 : 0.0;  // pydantic lax: bool→number
    if (v.is_number_integer() || v.is_number_unsigned()) return static_cast<double>(v.get<long long>());
    if (v.is_number_float()) return v.get<double>();
    if (v.is_string()) {
      double d;
      if (parse_num_str(v.get<std::string>(), d)) return d;
      add_err(errs, "float_parsing", {"body", k},
              "Input should be a valid number, unable to parse string as a number", v);
      return def;
    }
    add_err(errs, "float_type", {"body", k}, "Input should be a valid number", v);
    return def;
  }
  bool bool_req(const char* k) {
    if (!o.contains(k) || o[k].is_null()) {
      add_err(errs, "missing", {"body", k}, "Field required", o);
      return false;
    }
    return bool_opt(k, false);
  }
  bool bool_opt(const char* k, bool def) {
    if (!present(k)) return def;
    if (!o[k].is_boolean()) {
      add_err(errs, "bool_type", {"body", k}, "Input should be a valid boolean", o[k]);
      return def;
    }
    return o[k].get<bool>();
  }
  json dict_opt(const char* k) {
    if (!present(k)) return nullptr;
    if (!o[k].is_object()) {
      add_err(errs, "dict_type", {"body", k},
              "Input should be a valid dictionary or object to extract fields from", o[k]);
      return nullptr;
    }
    return o[k];
  }
  json dict_req(const char* k) {
    if (!o.contains(k) || o[k].is_null()) {
      add_err(errs, "missing", {"body", k}, "Field required", o);
      return json::object();
    }
    if (!o[k].is_object()) {
      add_err(errs, "dict_type", {"body", k},
              "Input should be a valid dictionary or object to extract fields from", o[k]);
      return json::object();
    }
    return o[k];
  }
  void finish() {
    if (!errs.empty()) throw HttpError{422, errs};
  }
};

// ---------------- 认证与进度 ----------------
json current_user(const httplib::Request& req) {
  std::string auth = req.get_header_value("Authorization");
  // httplib 会修剪头值两端空白："Bearer "（空 token）被修剪为 "Bearer"，
  // 对应 Python token="" 查库失败 → 无效 token。
  if (auth.empty() || (auth.rfind("Bearer ", 0) != 0 && auth != "Bearer"))
    throw HttpError{401, "缺少 Bearer token"};
  std::string token = (auth == "Bearer") ? "" : auth.substr(7);
  db::Conn c;
  json rows = c.query("SELECT * FROM users WHERE token=?", json::array({token}));
  if (rows.empty()) throw HttpError{401, "无效 token"};
  return rows[0];
}

long long ll_at(const json& r, const char* k) {
  auto it = r.find(k);
  if (it == r.end() || it->is_null()) return 0;
  if (it->is_number_integer() || it->is_number_unsigned()) return it->get<long long>();
  if (it->is_number_float()) return static_cast<long long>(it->get<double>());
  return 0;
}

json progress_map(db::Conn& c, long long uid) {
  json rows = c.query("SELECT * FROM progress WHERE user_id=?", json::array({uid}));
  json out = json::object();
  for (auto& r : rows) {
    long long due = ll_at(r, "due");
    r["due"] = due ? due * 1000 : 0;
    r["graduated"] = ll_at(r, "graduated") != 0;
    out[r["word"].get<std::string>()] = r;
  }
  return out;
}

long long new_today_count(db::Conn& c, long long uid, long long today0) {
  json rows = c.query("SELECT COUNT(*) c FROM progress WHERE user_id=? AND created>=?",
                      json::array({uid, today0}));
  return rows[0]["c"].get<long long>();
}

long long floor_div(long long a, long long b) {
  long long q = a / b;
  if ((a % b != 0) && ((a < 0) != (b < 0))) --q;
  return q;
}

std::string gen_token() {
  std::random_device rd;
  static const char* hex = "0123456789abcdef";
  std::string out;
  for (int i = 0; i < 20; ++i) {
    unsigned b = rd() & 0xFF;
    out += hex[b >> 4];
    out += hex[b & 0xF];
  }
  return out;
}

template <class F>
auto wrap(F f) {
  return [f](const httplib::Request& req, httplib::Response& res) {
    try {
      f(req, res);
    } catch (HttpError& e) {
      json b = json::object();
      b["detail"] = e.detail;
      send_json(res, e.status, b);
    } catch (std::exception&) {
      send_json(res, 500, detail_msg("Internal Server Error"));
    }
  };
}

}  // namespace

void register_routes(httplib::Server& svr) {
  // ---- CORS（对齐 FastAPI CORSMiddleware allow_*=["*"]；仅在带 Origin 时加 CORS 头） ----
  svr.set_post_routing_handler([](const httplib::Request& req, httplib::Response& res) {
    if (req.has_header("Origin")) {
      res.set_header("Access-Control-Allow-Origin", "*");
      res.set_header("Vary", "Origin");
    }
  });
  svr.Options(R"(.*)", [](const httplib::Request& req, httplib::Response& res) {
    if (!req.has_header("Origin") || !req.has_header("Access-Control-Request-Method")) {
      send_json(res, 405, detail_msg("Method Not Allowed"));
      return;
    }
    res.set_header("Access-Control-Allow-Methods", "DELETE, GET, HEAD, OPTIONS, PATCH, POST, PUT, QUERY");
    std::string rh = req.get_header_value("Access-Control-Request-Headers");
    res.set_header("Access-Control-Allow-Headers", rh.empty() ? "*" : rh);
    res.set_header("Access-Control-Max-Age", "600");
    res.status = 200;
  });
  svr.set_error_handler([](const httplib::Request&, httplib::Response& res) {
    if (res.body.empty()) {
      const char* msg = res.status == 405 ? "Method Not Allowed" : "Not Found";
      res.set_content(detail_msg(msg).dump(), "application/json");
    }
  });

  // ---------------- 认证 ----------------
  svr.Post("/auth/guest", wrap([](const httplib::Request&, httplib::Response& res) {
    std::string token = gen_token();
    long long now = now_s();
    long long uid;
    {
      db::Conn c;
      c.exec("INSERT INTO users(name,token,created) VALUES(?,?,?)",
             json::array({"词灵使", token, now}));
      uid = c.last_insert_rowid();
    }
    json out = json::object();
    out["token"] = token;
    out["user_id"] = uid;
    out["name"] = "词灵使";
    send_json(res, 200, out);
  }));

  // ---------------- 词库 ----------------
  svr.Get("/bank/meta", wrap([](const httplib::Request&, httplib::Response& res) {
    send_json(res, 200, bank::meta());
  }));

  svr.Get("/bank/tier", wrap([](const httplib::Request& req, httplib::Response& res) {
    long long tier = query_int(req, "tier", 1);
    json out = json::object();
    out["tier"] = tier;
    json words = json::array();
    for (auto& o : bank::by_tier(static_cast<int>(tier))) words.push_back(o);
    out["words"] = words;
    send_json(res, 200, out);
  }));

  svr.Get("/bank/book", wrap([](const httplib::Request& req, httplib::Response& res) {
    std::string book = query_str_required(req, "book");
    if (!bank::has_book(book))
      throw HttpError{400, "未知词书，可用：" + bank::books_csv()};
    json difficulty = nullptr;
    if (req.has_param("difficulty")) {
      long long d = query_int(req, "difficulty", 0);
      if (d != 0 && !bank::has_diff(static_cast<int>(d)))
        throw HttpError{400, "难度需为 1/2/3"};
      difficulty = d;
    }
    json out = json::object();
    out["book"] = book;
    out["difficulty"] = difficulty;
    json words = json::array();
    for (auto& o : bank::by_book(book, difficulty.is_null() ? 0 : static_cast<int>(difficulty.get<long long>())))
      words.push_back(o);
    out["words"] = words;
    send_json(res, 200, out);
  }));

  svr.Get("/bank/word", wrap([](const httplib::Request& req, httplib::Response& res) {
    std::string word = query_str_required(req, "word");
    const json* o = bank::find(word);
    if (!o) throw HttpError{404, "词条不存在"};
    json out = json::object();
    out["word"] = (*o)["w"];
    out["pos"] = o->contains("p") ? (*o)["p"] : json("");
    out["mean"] = (*o)["m"];
    out["tier"] = (*o)["t"];
    out["books"] = o->contains("b") ? (*o)["b"] : json::array();
    json ds = json::array();
    for (auto& m : bank::distractor_means(word)) ds.push_back(m);
    out["distractors"] = ds;
    send_json(res, 200, out);
  }));

  // ---------------- 组卷 ----------------
  svr.Post("/quiz/draw", wrap([](const httplib::Request& req, httplib::Response& res) {
    json user = current_user(req);
    Body b{parse_body(req)};
    long long layer = b.int_opt("layer", 1);
    std::string force = b.str_opt("force", "");
    std::string book = b.str_opt("book", "");
    long long difficulty = b.int_opt("difficulty", 0);
    bool adaptive = b.bool_opt("adaptive", true);
    std::string mode = b.str_opt("mode", "campaign");
    json run_state = b.dict_opt("run_state");
    std::string quick_level = b.str_opt("quick_level", "");
    b.finish();

    long long uid = user["id"].get<long long>();
    long long now = now_s();
    long long today0 = now / 86400 * 86400;
    json prog;
    long long nt;
    {
      db::Conn c;
      prog = progress_map(c, uid);
      nt = new_today_count(c, uid, today0);
    }
    if (mode == "quick" && !quick_level.empty()) {
      send_json(res, 200, quiz::draw_quick(quick_level, prog, book, run_state));
      return;
    }
    double theta = user["theta"].get<double>();
    json q = quiz::draw_question(static_cast<int>(layer), prog, force, book,
                                 static_cast<int>(difficulty), adaptive ? &theta : nullptr,
                                 static_cast<int>(nt), -1, run_state, mode);
    send_json(res, 200, q);
  }));

  // ---------------- 到期复习 ----------------
  svr.Get("/review/due", wrap([](const httplib::Request& req, httplib::Response& res) {
    json user = current_user(req);
    long long uid = user["id"].get<long long>();
    long long t_ms = now_ms();
    long long today0 = now_s() / 86400 * 86400;
    json prog;
    long long nt;
    {
      db::Conn c;
      prog = progress_map(c, uid);
      nt = new_today_count(c, uid, today0);
    }
    bool has_book_filter = req.has_param("book");
    std::unordered_set<std::string> bookset;
    if (has_book_filter) {
      for (auto& o : bank::by_book(req.get_param_value("book")))
        bookset.insert(o["w"].get<std::string>());
    }
    json dl = json::array(), dg = json::array();
    for (auto& w : due_learning(prog, t_ms))
      if (!has_book_filter || bookset.count(w)) dl.push_back(w);
    for (auto& w : due_graduated(prog, t_ms))
      if (!has_book_filter || bookset.count(w)) dg.push_back(w);
    json out = json::object();
    out["due_learning"] = dl;
    out["due_graduated"] = dg;
    out["learning_count"] = static_cast<long long>(dl.size());
    out["review_count"] = static_cast<long long>(dg.size());
    out["new_today"] = nt;
    out["theta"] = user["theta"];
    out["new_cap"] = config()["daily"]["newCap"];
    out["target_rate"] = config()["adaptive"]["targetRate"];
    send_json(res, 200, out);
  }));

  // ---------------- 答题结算 ----------------
  svr.Post("/quiz/answer", wrap([](const httplib::Request& req, httplib::Response& res) {
    json user = current_user(req);
    Body b{parse_body(req)};
    std::string word = b.str_req("word");
    std::string qtype = b.str_req("qtype");
    std::string answer = b.str_req("answer");
    double time_limit = b.num_req("time_limit");
    double remain = b.num_req("remain");
    long long combo = b.int_opt("combo", 0);
    bool crit = b.bool_opt("crit", false);
    double card_mult = b.num_opt("card_mult", 1.0);
    std::string shown = b.str_opt("shown", "");
    json run_state = b.dict_opt("run_state");
    std::string mode = b.str_opt("mode", "campaign");
    std::string quick_level = b.str_opt("quick_level", "");
    b.finish();

    const json* entry = bank::find(word);
    if (!entry) throw HttpError{404, "词条不存在"};
    std::string mean = (*entry)["m"].get<std::string>();
    std::string w = (*entry)["w"].get<std::string>();

    bool is_correct;
    if (qtype == "judge") {
      std::string truth = (shown == mean) ? "yes" : "no";
      is_correct = (answer == truth);
    } else {
      const std::string& correct_val = (qtype == "en2cn") ? mean : w;
      is_correct = lower(strip(answer)) == lower(strip(correct_val));
    }
    bool fast = is_correct && srs::is_fast(qtype, time_limit, remain);
    long long t_ms = now_ms();
    long long now = now_s();

    if (!run_state.is_object() || run_state.empty()) run_state = quiz::empty_run_state();
    if (!is_correct) run_state = quiz::mark_run_wrong(run_state, word);

    long long uid = user["id"].get<long long>();
    json new_rec;
    int dmg = 0;
    json detail = json::object();
    double new_theta;
    long long interval_min, new_wrong, created;
    {
      db::Conn c;
      json rows = c.query("SELECT * FROM progress WHERE user_id=? AND word=?",
                          json::array({uid, word}));
      json old_rec = nullptr;
      std::string state = "NEW";
      long long wrong_count = 0;
      created = now;
      if (!rows.empty()) {
        const json& r = rows[0];
        old_rec = json::object();
        old_rec["state"] = r["state"];
        old_rec["step"] = ll_at(r, "step");
        old_rec["graduated"] = ll_at(r, "graduated") != 0;
        old_rec["stage"] = ll_at(r, "stage");
        old_rec["lapses"] = ll_at(r, "lapses");
        old_rec["streak"] = ll_at(r, "streak");
        old_rec["wrong_count"] = ll_at(r, "wrong_count");
        long long due = ll_at(r, "due");
        old_rec["due"] = due ? due * 1000 : 0;
        state = r["state"].get<std::string>();
        wrong_count = ll_at(r, "wrong_count");
        created = ll_at(r, "created");
      }
      if (is_correct) {
        auto d = srs::calc_damage(word, state, static_cast<int>(combo), qtype,
                                  time_limit, remain,
                                  static_cast<int>(wrong_count ? wrong_count : 0), crit, card_mult);
        dmg = d.first;
        detail = d.second;
      }
      new_rec = srs::schedule(old_rec, is_correct, fast, t_ms);
      if (mode == "quick" && !quick_level.empty()) {
        if (!is_correct)
          new_rec = srs::mark_quick_wrong(new_rec, quick_level, qtype);
        else if (quick_level == "normal")
          new_rec = srs::mark_quick_pass(new_rec);
      }
      new_theta = srs::update_theta(user["theta"].get<double>(), is_correct, fast);
      interval_min = std::max(1LL, floor_div(new_rec["due"].get<long long>() - t_ms, 60000));
      new_wrong = new_rec["wrong_count"].get<long long>();
      long long due_s = floor_div(new_rec["due"].get<long long>(), 1000);
      long long grad = new_rec["graduated"].get<bool>() ? 1 : 0;

      c.exec("INSERT INTO progress(user_id,word,state,interval_min,wrong_count,"
             "last_review,due,stage,lapses,streak,step,graduated,created) "
             "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?) "
             "ON CONFLICT(user_id,word) DO UPDATE SET state=?,interval_min=?,"
             "wrong_count=?,last_review=?,due=?,stage=?,lapses=?,streak=?,"
             "step=?,graduated=?,created=?",
             json::array({uid, word, new_rec["state"], interval_min, new_wrong, now, due_s,
                          new_rec["stage"], new_rec["lapses"], new_rec["streak"], new_rec["step"],
                          grad, created,
                          new_rec["state"], interval_min, new_wrong, now, due_s,
                          new_rec["stage"], new_rec["lapses"], new_rec["streak"], new_rec["step"],
                          grad, created}));
      c.exec("UPDATE users SET theta=? WHERE id=?", json::array({new_theta, uid}));
      c.exec("INSERT INTO answers(user_id,word,qtype,correct,damage,ts) VALUES(?,?,?,?,?,?)",
             json::array({uid, word, qtype, is_correct ? 1 : 0, dmg, now}));
    }

    json out = json::object();
    out["correct"] = is_correct;
    out["fast"] = fast;
    out["damage"] = dmg;
    out["detail"] = detail;
    out["correct_answer"] = (qtype == "spell") ? w : mean;
    out["state"] = new_rec["state"];
    out["wrong_count"] = new_wrong;
    out["grade"] = new_wrong ? grade_of(static_cast<int>(new_wrong)) : 0;
    out["theta"] = new_theta;
    out["due_min"] = interval_min;
    out["step"] = new_rec["step"];
    out["graduated"] = new_rec["graduated"];
    out["stage"] = new_rec["stage"];
    out["run_state"] = run_state;
    send_json(res, 200, out);
  }));

  // ---------------- 错词本 ----------------
  svr.Get("/wrongbook", wrap([](const httplib::Request& req, httplib::Response& res) {
    json user = current_user(req);
    json prog;
    {
      db::Conn c;
      prog = progress_map(c, user["id"].get<long long>());
    }
    json rows = srs::wrong_book(prog);
    long long hard = 0, easy = 0, fresh = 0;
    for (auto& r : rows) {
      long long g = r["grade"].get<long long>();
      if (g == 3) ++hard;
      else if (g == 2) ++easy;
      else if (g == 1) ++fresh;
    }
    json summary = json::object();
    summary["total"] = static_cast<long long>(rows.size());
    summary["hard"] = hard;
    summary["easy"] = easy;
    summary["new"] = fresh;
    json out = json::object();
    out["summary"] = summary;
    out["words"] = rows;
    send_json(res, 200, out);
  }));

  svr.Post("/wrongbook/review", wrap([](const httplib::Request& req, httplib::Response& res) {
    json user = current_user(req);
    Body b{parse_body(req)};
    std::string word = b.str_req("word");
    bool remembered = b.bool_req("remembered");
    b.finish();
    long long now = now_s();
    long long uid = user["id"].get<long long>();
    std::string new_state;
    long long interval, wrong_count;
    {
      db::Conn c;
      json rows = c.query("SELECT * FROM progress WHERE user_id=? AND word=?",
                          json::array({uid, word}));
      bool has_row = !rows.empty();
      wrong_count = has_row ? ll_at(rows[0], "wrong_count") : 0;
      if (remembered) {
        auto nm = srs::next_memory(has_row ? rows[0]["state"].get<std::string>() : "LEARNING", true);
        new_state = nm.first;
        interval = nm.second;
        wrong_count = 0;
      } else {
        wrong_count += 1;
        new_state = "LEARNING";
        interval = interval_learning();
      }
      c.exec("INSERT INTO progress(user_id,word,state,interval_min,wrong_count,"
             "last_review,due) VALUES(?,?,?,?,?,?,?) "
             "ON CONFLICT(user_id,word) DO UPDATE SET state=?,interval_min=?,"
             "wrong_count=?,last_review=?,due=?",
             json::array({uid, word, new_state, interval, wrong_count, now, now + interval * 60,
                          new_state, interval, wrong_count, now, now + interval * 60}));
    }
    json out = json::object();
    out["word"] = word;
    out["state"] = new_state;
    out["wrong_count"] = wrong_count;
    out["grade"] = wrong_count ? grade_of(static_cast<int>(wrong_count)) : 0;
    send_json(res, 200, out);
  }));

  // ---------------- 进度同步与统计 ----------------
  svr.Post("/progress/sync", wrap([](const httplib::Request& req, httplib::Response& res) {
    json user = current_user(req);
    Body b{parse_body(req)};
    json words = b.dict_req("words");
    b.finish();
    long long now = now_s();
    long long uid = user["id"].get<long long>();
    json merged = json::object();
    {
      db::Conn c;
      for (auto it = words.begin(); it != words.end(); ++it) {
        const std::string& word = it.key();
        const json& p = it.value();
        if (!p.is_object()) throw std::runtime_error("sync: progress entry must be object");
        json rows = c.query("SELECT * FROM progress WHERE user_id=? AND word=?",
                            json::array({uid, word}));
        bool has_row = !rows.empty();
        long long local_wc = has_row ? ll_at(rows[0], "wrong_count") : 0;
        long long client_wc = p.contains("wrong_count") && p["wrong_count"].is_number()
                                  ? p["wrong_count"].get<long long>() : 0;
        long long wc = std::max(local_wc, client_wc);
        json state;
        if (p.contains("state")) state = p["state"];
        else state = has_row ? rows[0]["state"] : json("NEW");
        long long interval = p.contains("interval_min") && p["interval_min"].is_number()
                                 ? p["interval_min"].get<long long>() : 10;
        c.exec("INSERT INTO progress(user_id,word,state,interval_min,"
               "wrong_count,last_review,due) VALUES(?,?,?,?,?,?,?) "
               "ON CONFLICT(user_id,word) DO UPDATE SET state=?,"
               "interval_min=?,wrong_count=?,last_review=?,due=?",
               json::array({uid, word, state, interval, wc, now, now + interval * 60,
                            state, interval, wc, now, now + interval * 60}));
        json m = json::object();
        m["state"] = state;
        m["wrong_count"] = wc;
        merged[word] = m;
      }
    }
    json out = json::object();
    out["merged"] = merged;
    send_json(res, 200, out);
  }));

  svr.Get("/stats/daily", wrap([](const httplib::Request& req, httplib::Response& res) {
    json user = current_user(req);
    long long today0 = now_s() / 86400 * 86400;
    long long total = 0, correct = 0;
    {
      db::Conn c;
      json rows = c.query("SELECT * FROM answers WHERE user_id=? AND ts>=?",
                          json::array({user["id"].get<long long>(), today0}));
      total = static_cast<long long>(rows.size());
      for (auto& r : rows) correct += ll_at(r, "correct");
    }
    json out = json::object();
    out["questions"] = total;
    out["correct"] = correct;
    out["accuracy"] = total ? json(py_round(static_cast<double>(correct) / total, 3)) : json(0);
    out["daily_goal"] = 40;
    send_json(res, 200, out);
  }));

  svr.Get("/stats/book", wrap([](const httplib::Request& req, httplib::Response& res) {
    json user = current_user(req);
    std::string book = req.has_param("book") ? req.get_param_value("book") : "gaokao";
    if (!bank::has_book(book))
      throw HttpError{400, "未知词书，可用：" + bank::books_csv()};
    std::unordered_set<std::string> book_words;
    for (auto& o : bank::by_book(book)) book_words.insert(o["w"].get<std::string>());
    long long seen = 0, mastered = 0;
    {
      db::Conn c;
      json rows = c.query("SELECT word, graduated FROM progress WHERE user_id=?",
                          json::array({user["id"].get<long long>()}));
      for (auto& r : rows) {
        if (!book_words.count(r["word"].get<std::string>())) continue;
        ++seen;
        if (ll_at(r, "graduated") != 0) ++mastered;
      }
    }
    json out = json::object();
    out["book"] = book;
    out["total"] = static_cast<long long>(book_words.size());
    out["seen"] = seen;
    out["mastered"] = mastered;
    send_json(res, 200, out);
  }));

  // ---- 方法不匹配 → 405（FastAPI 行为；cpp-httplib 默认 404，需显式注册） ----
  auto mna = [](const httplib::Request&, httplib::Response& res) {
    send_json(res, 405, detail_msg("Method Not Allowed"));
  };
  static const char* kApiPaths[] = {
      "/auth/guest", "/quiz/draw", "/quiz/answer", "/wrongbook/review", "/progress/sync",
      "/bank/meta", "/bank/tier", "/bank/book", "/bank/word",
      "/review/due", "/wrongbook", "/stats/daily", "/stats/book"};
  // cpp-httplib 把 HEAD 分发给 GET 处理器；FastAPI 对 HEAD 一律 405 → 前置拦截
  svr.set_pre_routing_handler([](const httplib::Request& req, httplib::Response& res) {
    if (req.method == "HEAD") {
      for (const char* p : kApiPaths) {
        if (req.path == p) {
          send_json(res, 405, detail_msg("Method Not Allowed"));
          return httplib::Server::HandlerResponse::Handled;
        }
      }
    }
    return httplib::Server::HandlerResponse::Unhandled;
  });
  for (const char* p : {"/auth/guest", "/quiz/draw", "/quiz/answer",
                        "/wrongbook/review", "/progress/sync"}) {
    svr.Get(p, mna);
    svr.Put(p, mna);
    svr.Delete(p, mna);
    svr.Patch(p, mna);
  }
  for (const char* p : {"/bank/meta", "/bank/tier", "/bank/book", "/bank/word",
                        "/review/due", "/wrongbook", "/stats/daily", "/stats/book"}) {
    svr.Post(p, mna);
    svr.Put(p, mna);
    svr.Delete(p, mna);
    svr.Patch(p, mna);
  }
}

}  // namespace wd::http