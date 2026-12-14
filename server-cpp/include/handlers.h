#pragma once
// REST 路由层：13 个端点 + 认证 + CORS + 错误格式，对齐 server/main.py。
#include <httplib.h>

namespace wd::http {
void register_routes(httplib::Server& svr);
}