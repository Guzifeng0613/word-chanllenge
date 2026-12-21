// JNI 桥：NativeCore.java ↔ libwdcore.so。仅 Android 构建编译。
#include <jni.h>
#include <string>
#include "v165/routes.h"
#include "v165/word_bank165.h"
#include "v165/search.h"

using namespace wd165;

static std::string jstr(JNIEnv* env, jstring s) {
    if (!s) return "";
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_guzifeng_worddungeon_server_NativeCore_nativeInit(JNIEnv* env, jclass, jstring wordbooks, jstring groups) {
    try {
        auto* bank = new WordBank165();
        bank->parse(jstr(env, wordbooks), jstr(env, groups));
        return reinterpret_cast<jlong>(bank);
    } catch (...) {
        return 0;
    }
}

JNIEXPORT jstring JNICALL
Java_com_guzifeng_worddungeon_server_NativeCore_nativeDispatch(JNIEnv* env, jclass, jlong handle,
                                                               jstring route, jstring method,
                                                               jstring bodyJson, jstring stateJson) {
    std::string out;
    try {
        auto* bank = reinterpret_cast<WordBank165*>(handle);
        if (!bank) throw std::runtime_error("native 未初始化");
        json body = json::parse(jstr(env, bodyJson));
        State st = State::fromJson(json::parse(jstr(env, stateJson)));
        Result res = dispatch(st, jstr(env, route), jstr(env, method), body, bank);
        out = res.toJson().dump();
    } catch (const std::exception& e) {
        json err; err["error"] = e.what(); out = err.dump();
    } catch (...) {
        out = "{\"error\":\"native unknown exception\"}";
    }
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT void JNICALL
Java_com_guzifeng_worddungeon_server_NativeCore_nativeRelease(JNIEnv*, jclass, jlong handle) {
    delete reinterpret_cast<WordBank165*>(handle);
}

// 主页搜索（只读）：复用现有 WordBank165* handle，不出 State/mutations/RNG。
JNIEXPORT jstring JNICALL
Java_com_guzifeng_worddungeon_server_NativeCore_nativeSearch(JNIEnv* env, jclass, jlong handle,
                                                            jstring query, jstring book,
                                                            jint limit) {
    std::string out;
    try {
        auto* bank = reinterpret_cast<WordBank165*>(handle);
        if (!bank) throw std::runtime_error("native 未初始化");
        json res = searchWords(*bank, jstr(env, query), jstr(env, book), limit);
        out = res.dump();
    } catch (const std::exception& e) {
        json err; err["error"] = e.what(); out = err.dump();
    } catch (...) {
        out = "{\"error\":\"native unknown exception\"}";
    }
    return env->NewStringUTF(out.c_str());
}

}  // extern "C"