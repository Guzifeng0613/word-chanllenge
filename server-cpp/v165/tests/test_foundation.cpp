// 基础层自检：JavaRandom 对拍 java.util.Random + WordBank165 解析 + SrsEngine。
// 用法: test_foundation <random_ref.json> <wordbooks.json> <confuse-groups.json>
#include "v165/common.h"
#include "v165/game_config.h"
#include "v165/word_bank165.h"
#include "v165/srs_engine.h"
#include "v165/state.h"
#include <cstdio>
#include <fstream>
#include <sstream>
#include <iostream>

using namespace wd165;
static int failures = 0, checks = 0;
#define CHECK(cond) do{ ++checks; if(!(cond)){ ++failures; std::printf("FAIL %s:%d %s\n",__FILE__,__LINE__,#cond);} }while(0)
#define CHECK_EQ(a,b) do{ ++checks; if(!((a)==(b))){ ++failures; std::printf("FAIL %s:%d %s != %s\n",__FILE__,__LINE__,#a,#b);} }while(0)
#define CHECK_NEAR(a,b,tol) do{ ++checks; if(std::abs((double)(a)-(double)(b))>(tol)){ ++failures; std::printf("FAIL %s:%d %s ~ %s (%.17g vs %.17g)\n",__FILE__,__LINE__,#a,#b,(double)(a),(double)(b));} }while(0)

static std::string readfile(const char* p){ std::ifstream f(p); std::stringstream ss; ss<<f.rdbuf(); return ss.str(); }

static void testRandom(const char* refPath){
    json ref = json::parse(readfile(refPath));
    for (const auto& o : ref){
        long ctor = o["ctorSeed"].get<long>();
        // 主序列：8 nextInt, 8 nextDouble, 4 nextLong, 8 nextBoolean, 4 nextGaussian（同一实例连续）
        JavaRandom r = JavaRandom::fromCtorSeed(ctor);
        for (int i=0;i<8;i++) CHECK_EQ(r.nextInt(), o["nextInt"][i].get<int>());
        for (int i=0;i<8;i++) CHECK_EQ(r.nextDouble(), o["nextDouble"][i].get<double>());
        for (int i=0;i<4;i++) CHECK_EQ(r.nextLong(), o["nextLong"][i].get<long>());
        for (int i=0;i<8;i++) CHECK_EQ(r.nextBoolean(), o["nextBoolean"][i].get<bool>());
        for (int i=0;i<4;i++) CHECK_NEAR(r.nextGaussian(), o["nextGaussian"][i].get<double>(), 1e-12);
        // nextInt(bound)：每 bound 新实例
        for (auto it=o["nextIntBound"].begin(); it!=o["nextIntBound"].end(); ++it){
            int bound = std::stoi(it.key());
            JavaRandom r2 = JavaRandom::fromCtorSeed(ctor);
            for (int i=0;i<8;i++) CHECK_EQ(r2.nextInt(bound), it.value()[i].get<int>());
        }
        // shuffle15：新实例
        JavaRandom r3 = JavaRandom::fromCtorSeed(ctor);
        std::vector<int> v; for(int i=0;i<15;i++) v.push_back(i);
        r3.shuffle(v);
        for (int i=0;i<15;i++) CHECK_EQ(v[i], o["shuffle15"][i].get<int>());
    }
}

static void testBank(const char* wbPath, const char* cgPath){
    WordBank165 bank; bank.parse(readfile(wbPath), readfile(cgPath));
    CHECK_EQ((int)bank.words.size(), 8920);
    CHECK(bank.meta.contains("total"));
    CHECK_EQ(bank.meta["total"].get<int>(), 8920);
    const WordEntry* apple = bank.entry("apple");
    CHECK(apple != nullptr);
    // cs 书存在
    bool hasCs=false; for(auto& e:bank.words) if(e.inBook("cs")){hasCs=true;break;}
    CHECK(hasCs);
    // formPools 非空
    CHECK(!bank.formPools.empty());
    // effM：找一个有 cm 的跨书词验证
    for(auto& e:bank.words){ if(!e.cm.empty() && e.b.size()>1){ CHECK_EQ(e.effM("cs"), e.cm); CHECK_EQ(e.effM("cet4"), e.m); break; } }
    // distractorWords 确定性（同 seed 同结果）
    JavaRandom r1 = JavaRandom::fromCtorSeed(42), r2 = JavaRandom::fromCtorSeed(42);
    auto d1 = bank.distractorWords("apple", 3, "cet4", false, r1);
    auto d2 = bank.distractorWords("apple", 3, "cet4", false, r2);
    CHECK_EQ((int)d1.size(), 3);
    CHECK(d1 == d2);
    CHECK_EQ(r1.internalSeed(), r2.internalSeed());
}

static void testSrs(){
    CHECK_EQ(srs::gradeOf(0),1); CHECK_EQ(srs::gradeOf(2),2); CHECK_EQ(srs::gradeOf(3),3); CHECK_EQ(srs::gradeOf(9),3);
    CHECK_NEAR(srs::updateTheta(1.5,true,false),1.55,1e-9);
    CHECK_NEAR(srs::updateTheta(1.5,true,true),1.60,1e-9);
    CHECK_NEAR(srs::updateTheta(1.5,false,false),1.40,1e-9);
    CHECK_NEAR(srs::updateTheta(1.0,false,false),1.0,1e-9);  // clamp min
    CHECK_EQ(srs::advanceState("NEW"),"LEARNING");
    CHECK_EQ(srs::advanceState("MASTERED"),"MASTERED");
    WordRec rec; rec.state="NEW";
    srs::schedule(rec,true,false,1000000);
    CHECK_EQ(rec.step,1); CHECK_EQ(rec.state,"LEARNING"); CHECK_EQ(rec.due,1000000+2*60000LL);
    // 毕业路径 step3 答对
    WordRec g; g.graduated=false; g.step=3;
    srs::schedule(g,true,false,0);
    CHECK(g.graduated); CHECK_EQ(g.state,"FAMILIAR"); CHECK_EQ(g.due,10*60000LL);
    // due 列表（有序）
    Progress p;
    WordRec a; a.due=500; a.graduated=false; p.emplace_back("a",a);
    WordRec b; b.due=500; b.graduated=true; p.emplace_back("b",b);
    WordRec c; c.due=9999; c.graduated=false; p.emplace_back("c",c);
    auto dl=srs::dueLearning(p,1000); auto dg=srs::dueGraduated(p,1000);
    CHECK_EQ((int)dl.size(),1); CHECK_EQ(dl[0],"a");
    CHECK_EQ((int)dg.size(),1); CHECK_EQ(dg[0],"b");
    CHECK_EQ(gc::titleStage(10),3); CHECK_EQ(gc::sparkStage(30),3);
    CHECK_EQ(gc::titleStage(1),0); CHECK_EQ(gc::sparkStage(0),0);
    CHECK(!gc::isIrregular("go","plural","goes"));
    CHECK(gc::isIrregular("go","past","went"));
    CHECK(!gc::isIrregular("make","ing","making"));
    CHECK(gc::isIrregular("run","ing","running")==false);
}

int main(int argc,char**argv){
    const char* ref = argc>1?argv[1]:"tests/jvm/random_ref.json";
    const char* wb  = argc>2?argv[2]:"../../android/app/src/main/assets/data/wordbooks.json";
    const char* cg  = argc>3?argv[3]:"../../android/app/src/main/assets/data/confuse-groups.json";
    testRandom(ref); testBank(wb,cg); testSrs();
    std::printf("test_foundation: %d checks, %d failures\n", checks, failures);
    return failures?1:0;
}