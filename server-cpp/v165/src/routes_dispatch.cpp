#include "v165/routes.h"
#include <stdexcept>

namespace wd165 {

std::map<std::string, RouteFn>& registry() {
    static std::map<std::string, RouteFn> r;
    return r;
}

Result dispatch(const State& st, const std::string& route, const std::string& method,
                const json& body, const WordBank165* bank) {
    (void)method;
    auto it = registry().find(route);
    if (it == registry().end()) throw std::runtime_error("未知路由: " + route);
    Ctx ctx(bank, st.rng_state);
    Result res = it->second(st, body, ctx);
    res.rng_state = ctx.rnd.internalSeed();
    return res;
}

}  // namespace wd165