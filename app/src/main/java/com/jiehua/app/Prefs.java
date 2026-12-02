package com.jiehua.app;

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

    /** 思考强度：对应 reasoning_effort 的 low / medium / high。 */
    static final String[] THINK_LEVELS = {"low", "medium", "high"};
    static final String[] THINK_NAMES = {"低", "中", "高"};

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
    int segments = 5;              // 段数 2~100（只在文件超过 1MB 时生效，默认 5）
    int perSegChars = 600;         // 每段总结字数，0 表示不限制
    int totalChars = 3000;         // 合并大总结总字数，0 表示不限制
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
    boolean thinkingEnabled = false; // 思考设置：开启后发送 reasoning_effort
    int thinkingLevel = 1;           // 0 low / 1 medium / 2 high
    boolean webSearch = false;       // 总结时联网搜索
    /** 搜索通道：0 = 走服务商内置（web_search_options）；1 = 自建搜索 API。 */
    int searchMode = 0;
    /** 自建搜索通道：0 = Tavily（api_key 放 body）/ 1 = 通用（Bearer + query）。 */
    int searchKind = 0;
    String searchBase = "";          // 自建搜索 API 地址
    String searchKey = "";           // 自建搜索 API Key
    String appendPrompt = "";        // 追加提示词：在内置提示词后追加，不覆盖
    boolean roleplay = true;         // 保留角色扮演/虚构剧情的情节与设定
    boolean summarizeThink = false;   // 把模型思考内容一起交给总结模型（不推荐）
    boolean exportAttachments = true; // 在 TXT 末尾附上「发给 AI 的文件」清单
    String convTitles = "";          // 用户自定义的对话名（JSON：key -> 标题）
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
        p.segments = sp.getInt("segments", 5);
        // 2.1 起分段策略变了：超过 1MB 默认 5 段，未超过不分段。旧存档统一迁移一次。
        if (!sp.getBoolean("segRewrite21", false)) {
            p.segments = 5;
            p.segmentEnabled = true;
        }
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
        p.thinkingEnabled = sp.getBoolean("thinkingEnabled", false);
        p.thinkingLevel = sp.getInt("thinkingLevel", 1);
        p.webSearch = sp.getBoolean("webSearch", false);
        p.searchMode = sp.getInt("searchMode", 0);
        p.searchKind = sp.getInt("searchKind", 0);
        p.searchBase = sp.getString("searchBase", "");
        p.searchKey = sp.getString("searchKey", "");
        p.appendPrompt = sp.getString("appendPrompt", "");
        p.roleplay = sp.getBoolean("roleplay", true);
        p.summarizeThink = sp.getBoolean("summarizeThink", false);
        p.exportAttachments = sp.getBoolean("exportAttachments", true);
        p.convTitles = sp.getString("convTitles", "");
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
                .putBoolean("thinkingEnabled", thinkingEnabled)
                .putInt("thinkingLevel", thinkingLevel)
                .putBoolean("webSearch", webSearch)
                .putInt("searchMode", searchMode)
                .putInt("searchKind", searchKind)
                .putString("searchBase", searchBase)
                .putString("searchKey", searchKey)
                .putBoolean("segRewrite21", true)
                .putString("appendPrompt", appendPrompt)
                .putBoolean("roleplay", roleplay)
                .putBoolean("summarizeThink", summarizeThink)
                .putBoolean("exportAttachments", exportAttachments)
                .putString("convTitles", convTitles)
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

    /**
     * 实际使用的系统提示词：自定义提示词（没填就用内置）在前，追加提示词在后。
     * 追加内容不覆盖原提示词，只做补充；两者冲突时模型可能行为不一致。
     */
    String effectivePrompt() {
        String base = prompt == null || prompt.trim().isEmpty() ? DEFAULT_PROMPT : prompt;
        if (appendPrompt == null || appendPrompt.trim().isEmpty()) return base;
        return base + "\n\n" + appendPrompt.trim();
    }

    // ---------------- 对话自定义命名 ----------------

    private static String titleKey(String file, String original) {
        return (file == null ? "" : file) + "\u0001" + (original == null ? "" : original);
    }

    /** 用户在列表里改过的名字；没改过返回 null。 */
    String customTitle(String file, String original) {
        if (convTitles == null || convTitles.trim().isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(convTitles);
            String v = o.optString(titleKey(file, original), "");
            return v.trim().isEmpty() ? null : v;
        } catch (Exception ignored) {
            return null;
        }
    }

    /** 保存自定义名；传空串表示恢复原标题。 */
    void setCustomTitle(String file, String original, String title) {
        JSONObject o;
        try {
            o = convTitles == null || convTitles.trim().isEmpty()
                    ? new JSONObject() : new JSONObject(convTitles);
        } catch (Exception e) {
            o = new JSONObject();
        }
        try {
            String k = titleKey(file, original);
            if (title == null || title.trim().isEmpty()) o.remove(k);
            else o.put(k, title.trim());
            convTitles = o.toString();
        } catch (Exception ignored) {
        }
    }
}
