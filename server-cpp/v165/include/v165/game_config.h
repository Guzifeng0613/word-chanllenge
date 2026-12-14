// GameConfig 移植（V16.5 权威常量）。冻结，勿改。对应 core/GameConfig.java。
#pragma once
#include "common.h"
#include <string>
#include <vector>

namespace wd165 {
namespace gc {

constexpr int BASE_DAMAGE = 10;

inline const std::vector<int>& TITLE_LV() { static std::vector<int> v{1,3,6,10}; return v; }
inline const std::vector<std::string>& TITLE_NAMES() { static std::vector<std::string> v{"词灵使","词灵行者","词灵领主","词灵圣者"}; return v; }
inline const std::vector<int>& SPARK_STREAK() { static std::vector<int> v{0,3,7,30}; return v; }

inline int titleStage(int level) { int s=0; for (size_t i=0;i<TITLE_LV().size();++i) if (level>=TITLE_LV()[i]) s=(int)i; return s; }
inline int sparkStage(int streak) { int s=0; for (size_t i=0;i<SPARK_STREAK().size();++i) if (streak>=SPARK_STREAK()[i]) s=(int)i; return s; }

constexpr double FAST_T = 3.0, NORMAL_T = 6.0, FAST_M = 1.5, NORMAL_M = 1.2;
constexpr int SPELL_BASE = 4, SPELL_PER_CHAR = 2;
inline const std::vector<std::pair<double,double>>& SPELL_SPEED() { static std::vector<std::pair<double,double>> v{{60,2.0},{40,1.6},{25,1.25},{0,1.0}}; return v; }
constexpr double COMBO_STEP = 0.05, COMBO_CAP = 1.0;
constexpr int FLOW_BASE_COMBO=5, FLOW_HIGH_COMBO=8, FLOW_MAX_COMBO=12;
constexpr int FLOW_SOUL_BASE=1, FLOW_SOUL_HIGH=2, FLOW_SOUL_MAX=3;
constexpr double FLOW_MAX_CRIT=0.05, FOCUS_REVENGE_BONUS=0.25;
constexpr double PROF_NEW=1.0, PROF_LEARNING=1.05, PROF_FAMILIAR=1.2, PROF_MASTERED=1.4;
constexpr double REVENGE_BASE=1.5, REVENGE_PER_MISS=0.25, REVENGE_CAP=2.0;
constexpr double THETA_MIN=1.0, THETA_MAX=3.0, THETA_FAST_GAIN=0.10, THETA_GAIN=0.05, THETA_PENALTY=0.10;
constexpr double ADAPT_MATCH=0.70, ADAPT_STRETCH=0.15;
constexpr int NEW_CAP=150, REVIEW_QUOTA_DEFAULT=50;
constexpr double ENDLESS_HP_STEP=0.15, ENDLESS_ATK_STEP=0.10;
constexpr int ENDLESS_TIER_EVERY=3, ENDLESS_CHAMPION_EVERY=5;
constexpr double ENDLESS_CHAMPION_HP=1.25, ENDLESS_CHAMPION_ATK=3;

inline const std::vector<std::string>& QUICK_LEVELS() { static std::vector<std::string> v{"normal","hard","hell"}; return v; }
inline const std::vector<double>& QUICK_FREQ_POW() { static std::vector<double> v{1.0,0.5,0.2}; return v; }
inline const std::vector<double>& QUICK_SPELL_BIAS() { static std::vector<double> v{0.0,0.15,0.35}; return v; }
inline const std::vector<int>& QUICK_SPELL_TIME_ADD() { static std::vector<int> v{0,1,3}; return v; }
inline const std::vector<double>& QUICK_BASE_FREQ() { static std::vector<double> v{1.0,0.6,0.3}; return v; }
inline const std::vector<double>& QUICK_LEVEL_FACTOR() { static std::vector<double> v{1.0,1.5,2.0}; return v; }
inline const std::vector<double>& QUICK_QTYPE_FACTOR() { static std::vector<double> v{1.0,1.0,1.3,1.6}; return v; }
constexpr double QUICK_ERROR_COEFF=1.0, QUICK_PASS_SUPPRESS_HARD=0.08, QUICK_PASS_SUPPRESS_HELL=0.05, QUICK_CAROUSEL=0.03;
constexpr int QUICK_FREQ_REF=10000;
constexpr double QUICK_NO_FREQ_SCORE=0.05;
inline const std::vector<double>& QUICK_FLOOR() { static std::vector<double> v{0.05,0.02,0.01}; return v; }
inline const std::vector<double>& QUICK_ADV_PICK() { static std::vector<double> v{0.30,0.35,0.40}; return v; }
inline const std::vector<double>& QUICK_NEW_PICK() { static std::vector<double> v{0.50,0.55,0.55}; return v; }
inline const std::vector<double>& QUICK_NEW_BOOST() { static std::vector<double> v{1.30,1.40,1.50}; return v; }
constexpr int QUICK_ADV_QUEUE_MAX=12;
inline const std::vector<int>& QUICK_ENEMY_HP() { static std::vector<int> v{30,45,60}; return v; }
constexpr int QUICK_CHOICE_T=8;

inline const std::vector<int>& SRS_LADDER() { static std::vector<int> v{10,1440,4320,10080,23040,43200}; return v; }
inline const std::vector<std::string>& TYPE_LADDER() { static std::vector<std::string> v{"judge","en2cn","cn2en","spell"}; return v; }
inline const std::vector<int>& STEP_DELAY_MIN() { static std::vector<int> v{2,3,5}; return v; }
inline const std::vector<std::string>& GRAD_REVIEW_TYPE() { static std::vector<std::string> v{"cn2en","spell","en2cn","cn2en","en2cn","spell"}; return v; }

constexpr int LAYER_COUNT=5;
inline const std::vector<int>& CAMPAIGN_TIER() { static std::vector<int> v{1,2,3,3,3}; return v; }
inline const std::vector<int>& CAMPAIGN_MINIONS() { static std::vector<int> v{2,2,3,2,1}; return v; }
inline const std::vector<std::string>& CAMPAIGN_CLIMBER() { static std::vector<std::string> v{"none","elite","none","elite","boss"}; return v; }
inline const std::vector<int>& CAMPAIGN_CHOICE_TIME() { static std::vector<int> v{8,7,6,5,5}; return v; }
inline const std::vector<double>& CAMPAIGN_SPELL_BIAS() { static std::vector<double> v{0.0,0.10,0.25,0.40,0.60}; return v; }
inline const std::vector<int>& CAMPAIGN_SPELL_TIME_ADD() { static std::vector<int> v{0,0,0,1,2}; return v; }
inline const std::vector<std::string>& CAMPAIGN_LAYER_NAME() { static std::vector<std::string> v{"热身回廊","精英哨站","词难断层","精英殿卫","深渊王座"}; return v; }

inline double proficiencyOf(const std::string& state) {
    if (state=="LEARNING") return PROF_LEARNING;
    if (state=="FAMILIAR") return PROF_FAMILIAR;
    if (state=="MASTERED") return PROF_MASTERED;
    return PROF_NEW;
}

constexpr int WRONG_REVIEW_GAP=4, WRONG_STUBBORN=2;
constexpr int FORM_REVIEW_GAP=9; constexpr double FORM_QUESTION_PROB=0.5;
constexpr int EN2EN_REVIEW_GAP=8; constexpr double EN2EN_PROB=0.4; constexpr int EN2EN_TIME=13;
constexpr int SENSE_GAP=10; constexpr double SENSE_PROB=0.3;

inline std::string formLabel(const std::string& key) {
    if (key=="plural") return "复数";
    if (key=="past") return "过去式";
    if (key=="ing") return "现在分词";
    if (key=="third") return "第三人称单数";
    if (key=="comparative") return "比较级";
    if (key=="superlative") return "最高级";
    return "变形";
}
inline std::vector<std::string> formKeysForPos(const std::string& pos) {
    std::vector<std::string> out; std::string p = to_lower(pos);
    auto starts=[&](const char* pre){ return p.rfind(pre,0)==0; };
    if (starts("n")) out.push_back("plural");
    else if (starts("v")) { out.push_back("past"); out.push_back("ing"); out.push_back("third"); }
    else if (starts("adj")||starts("adv")) { out.push_back("comparative"); out.push_back("superlative"); }
    return out;
}

inline bool isVowel(char c){ return c=='a'||c=='e'||c=='i'||c=='o'||c=='u'; }
inline bool endsConsY(const std::string& w){ return w.size()>=2 && w.back()=='y' && !isVowel(w[w.size()-2]); }
inline bool isCvc(const std::string& w){
    if (w.size()<3) return false;
    char a=w[w.size()-3],b=w[w.size()-2],c=w[w.size()-1];
    if (c=='w'||c=='x'||c=='y') return false;
    return !isVowel(a)&&isVowel(b)&&!isVowel(c);
}
inline bool endsSibilant(const std::string& w){
    auto end=[&](const char* s){ size_t n=std::string(s).size(); return w.size()>=n && w.compare(w.size()-n,n,s)==0; };
    return end("s")||end("x")||end("z")||end("ch")||end("sh");
}
inline bool isIrregular(const std::string& base, const std::string& key, const std::string& form) {
    std::string b = trim(to_lower(base)), f = trim(to_lower(form));
    if (b.empty()||f.empty()||b==f) return false;
    auto sub=[&](size_t n){ return b.substr(0,b.size()-n); };
    if (key=="plural"||key=="third") {
        if (f==b+"s") return false;
        if (endsSibilant(b)&&f==b+"es") return false;
        if (!b.empty()&&b.back()=='o'&&f==b+"es") return false;
        if (endsConsY(b)&&f==sub(1)+"ies") return false;
        return true;
    }
    if (key=="past"||key=="pastp") {
        if (f==b+"ed") return false;
        if (!b.empty()&&b.back()=='e'&&f==b+"d") return false;
        if (endsConsY(b)&&f==sub(1)+"ied") return false;
        if (isCvc(b)&&f==b+b.back()+"ed") return false;
        return true;
    }
    if (key=="ing") {
        if (f==b+"ing") return false;
        if (!b.empty()&&b.back()=='e'&&f==sub(1)+"ing") return false;
        if (isCvc(b)&&f==b+b.back()+"ing") return false;
        return true;
    }
    if (key=="comparative"||key=="superlative") {
        std::string suf = key=="superlative"?"est":"er";
        if (f==b+suf) return false;
        if (!b.empty()&&b.back()=='e'&&f==b+suf) return false;
        if (endsConsY(b)&&f==sub(1)+"i"+suf) return false;
        if (isCvc(b)&&f==b+b.back()+suf) return false;
        return true;
    }
    return false;
}

}  // namespace gc
}  // namespace wd165