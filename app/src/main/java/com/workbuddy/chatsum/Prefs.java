package com.workbuddy.chatsum;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

/** 全部设置，SharedPreferences 持久化。 */
class Prefs {

    static final String[] PROVIDERS = {"OpenAI", "DeepSeek", "Kimi (Moonshot)", "智谱 GLM", "自定义"};
    static final String[] BASES = {
            "https://api.openai.com/v1",
            "https://api.deepseek.com/v1",
            "https://api.moonshot.cn/v1",
            "https://open.bigmodel.cn/api/paas/v4",
            ""
    };
    static final String[] MODELS = {"gpt-4o-mini", "deepseek-chat", "moonshot-v1-8k", "glm-4-flash", ""};

    /** 自定义供应商：可以存多个，随时切换。 */
    static class Profile {
        String name = "";
        String base = "";
        String key = "";
        String model = "";

        Profile() {
        }

        Profile(String name, String base, String key, String model) {
            this.name = name;
            this.base = base;
            this.key = key;
            this.model = model;
        }
    }

    static final int CUSTOM_INDEX = PROVIDERS.length - 1;

    /** 总结精细度：0 粗略 / 1 较为细致 / 2 精确。 */
    static final String[] DETAIL_NAMES = {"粗略", "较为细致", "精确"};

    static final String DEFAULT_PROMPT =
            "你是对话总结助手。请根据用户消息中的标签指令总结 AI 对话记录：\n"
                    + "- 提炼主要话题与目标、关键结论与重要信息；普通聊天没有实际任务时写“无明确待办事项”\n"
                    + "- 只有用户明确提出且直到所给内容结束都没有收到任何回应的请求，才能列为未回应；"
                    + "不得把剧情发展、情感诉求或对未来请求的猜测列为待办\n"
                    + "- 当前最终分支代表现状；已废弃历史版本只用于说明修改过程，不得把旧错误或旧结论当作当前事实\n"
                    + "- 用户明确陈述的事实优先于 AI 的推算或推测；两者冲突时标注“存在不一致”，按时间或语境并列说明，不得擅自取舍\n"
                    + "- 年龄、年级、住址、设备、行程等个人信息只在有明确依据时保留，不要把角色设定当成用户现实信息\n"
                    + "- 用简洁中文分点输出，遵守 <output_length> 标签的字数要求\n"
                    + "- 只总结所给内容本身，不要评论内容是否完整，不要复述原文，不要编造后续倾向";

    int provider = 1;
    String base = BASES[1];
    String key = "";
    String model = MODELS[1];
    String prompt;
    String promptName;

    boolean autoAiAnalyze = false; // 上传后自动 AI 分析 zip 结构
    boolean includeHistory = false; // 包含已废弃的修改历史（不推荐）

    boolean extractStyle = false;  // 提取最终分支末尾的 AI 说话风格
    boolean includeProfile = false; // 提取最终分支明确提到的用户信息、偏好与计划

    boolean segmentEnabled = true; // 分段启用开关
    int segments = 1;              // 段数 1~50
    int perSegChars = 600;         // 每段总结字数 100~10000
    int totalChars = 3000;         // 合并大总结总字数 1000~100000
    boolean mergeResults = true;   // 分段合并为大总结
    boolean keepAlive = true;      // 总结时启用前台服务与唤醒锁，降低后台断网概率
    boolean wizardDone = false;    // 首次设置向导是否已完成
    boolean contentLoose = false;  // 内容宽松：降低模型对成人向/敏感内容的拒答与删减
    boolean coherence = true;      // 对话连贯性：总结末尾写清「接着聊」的落点
    int styleMode = 1;             // 说话性格：0 近期 / 1 通常
    String customProfiles = "";    // 自定义供应商列表（JSON）
    String profileName = "";       // 当前选中的自定义供应商名称
    boolean detailEnabled = false; // 精细度控制开关：关闭时沿用原有总结风格
    int detail = 1;                // 0 粗略 / 1 较为细致 / 2 精确
    String theme = Theme.AUTO;     // 主题：auto / violet / ocean / forest / sunset / sakura
    String lang = "system";        // 界面语言：system / zh / zh-TW / en / ja / ru
    int wallpaper = 0;             // 0 无壁纸 / 1 已启用（图片来自相册或导入的 ZIP）
    String wallPath = "";          // 当前壁纸文件路径（应用私有目录，重启后仍有效）

    static Prefs load(Context c) {
        SharedPreferences sp = c.getSharedPreferences("cfg", Context.MODE_PRIVATE);
        Prefs p = new Prefs();
        p.provider = sp.getInt("provider", 1);
        p.base = sp.getString("base", BASES[p.provider]);
        p.key = sp.getString("key", "");
        p.model = sp.getString("model", MODELS[p.provider]);
        p.prompt = sp.getString("prompt", null);
        p.promptName = sp.getString("promptName", null);
        p.autoAiAnalyze = sp.getBoolean("autoAiAnalyze", false);
        p.includeHistory = sp.getBoolean("includeHistory", false);
        p.extractStyle = sp.getBoolean("extractStyle", false);
        p.includeProfile = sp.getBoolean("includeProfile", false);
        p.segmentEnabled = sp.getBoolean("segmentEnabled", true);
        p.segments = sp.getInt("segments", 1);
        p.perSegChars = sp.getInt("perSegChars", 600);
        p.totalChars = sp.getInt("totalChars", 3000);
        p.mergeResults = sp.getBoolean("mergeResults", true);
        p.keepAlive = sp.getBoolean("keepAlive", true);
        p.wizardDone = sp.getBoolean("wizardDone", false);
        p.contentLoose = sp.getBoolean("contentLoose", false);
        p.coherence = sp.getBoolean("coherence", true);
        p.styleMode = sp.getInt("styleMode", 1);
        p.customProfiles = sp.getString("customProfiles", "");
        p.profileName = sp.getString("profileName", "");
        p.detailEnabled = sp.getBoolean("detailEnabled", false);
        p.detail = sp.getInt("detail", 1);
        p.theme = sp.getString("theme", Theme.AUTO);
        p.lang = sp.getString("lang", "system");
        p.wallpaper = sp.getInt("wallpaper", 0);
        p.wallPath = sp.getString("wallPath", "");
        // 旧版把壁纸图打进包里（1/2），现已移除：找不到文件就回落到纯色背景
        if (p.wallPath == null) p.wallPath = "";
        if (p.wallpaper == 0 || p.wallPath.trim().isEmpty()
                || !new java.io.File(p.wallPath).exists()) {
            p.wallpaper = 0;
            p.wallPath = "";
        } else {
            p.wallpaper = 1;
        }
        return p;
    }

    void save(Context c) {
        c.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit()
                .putInt("provider", provider)
                .putString("base", base)
                .putString("key", key)
                .putString("model", model)
                .putString("prompt", prompt)
                .putString("promptName", promptName)
                .putBoolean("autoAiAnalyze", autoAiAnalyze)
                .putBoolean("includeHistory", includeHistory)
                .putBoolean("extractStyle", extractStyle)
                .putBoolean("includeProfile", includeProfile)
                .putBoolean("segmentEnabled", segmentEnabled)
                .putInt("segments", segments)
                .putInt("perSegChars", perSegChars)
                .putInt("totalChars", totalChars)
                .putBoolean("mergeResults", mergeResults)
                .putBoolean("keepAlive", keepAlive)
                .putBoolean("wizardDone", wizardDone)
                .putBoolean("contentLoose", contentLoose)
                .putBoolean("coherence", coherence)
                .putInt("styleMode", styleMode)
                .putString("customProfiles", customProfiles)
                .putString("profileName", profileName)
                .putBoolean("detailEnabled", detailEnabled)
                .putInt("detail", detail)
                .putString("theme", theme)
                .putString("lang", lang)
                .putInt("wallpaper", wallpaper)
                .putString("wallPath", wallPath)
                .apply();
    }

    /** 已保存的自定义供应商；解析失败时当作空列表，不让一条坏数据毁掉整个设置页。 */
    ArrayList<Profile> profiles() {
        ArrayList<Profile> list = new ArrayList<>();
        if (customProfiles == null || customProfiles.trim().isEmpty()) return list;
        try {
            JSONArray arr = new JSONArray(customProfiles);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Profile pf = new Profile();
                pf.name = o.optString("name", "");
                pf.base = o.optString("base", "");
                pf.key = o.optString("key", "");
                pf.model = o.optString("model", "");
                if (!pf.name.trim().isEmpty()) list.add(pf);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    void setProfiles(ArrayList<Profile> list) {
        JSONArray arr = new JSONArray();
        for (Profile pf : list) {
            JSONObject o = new JSONObject();
            try {
                o.put("name", pf.name);
                o.put("base", pf.base);
                o.put("key", pf.key);
                o.put("model", pf.model);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        customProfiles = arr.toString();
    }

    /** 按名称找已保存的供应商，找不到返回 null。 */
    Profile profile(String name) {
        for (Profile pf : profiles()) {
            if (pf.name.equals(name)) return pf;
        }
        return null;
    }

    String effectivePrompt() {
        return prompt == null || prompt.trim().isEmpty() ? DEFAULT_PROMPT : prompt;
    }
}
