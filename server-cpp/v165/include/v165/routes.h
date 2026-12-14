// 路由注册表 + 分发。冻结。各模块用 WD165_ROUTE 注册自己的路由。
#pragma once
#include "state.h"
#include <map>
#include <string>

namespace wd165 {

using RouteFn = Result (*)(const State&, const json&, Ctx&);

std::map<std::string, RouteFn>& registry();

struct Registrar {
    Registrar(const char* name, RouteFn fn) { registry()[name] = fn; }
};

// 在各 routes_*.cpp 末尾：WD165_ROUTE("/quiz/draw", route_quiz_draw)
#define WD165_ROUTE(name, fn) static ::wd165::Registrar wd165_reg_##fn(name, fn)

// 分发：未知路由抛 std::runtime_error（Java 侧转 RuntimeException）
Result dispatch(const State& st, const std::string& route, const std::string& method,
                const json& body, const WordBank165* bank);

}  // namespace wd165