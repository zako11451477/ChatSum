package com.workbuddy.chatsum;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 轻量多语言：以中文原文作为 key，查不到就原样返回中文。
 * 文案直接写在代码里，不走 resources，避免给几百条字符串编 key。
 */
class L {

    /** 语言代码，与 assets/i18n 下的文件名一致。 */
    static final String[] CODES = {"zh", "zh-TW", "en", "ja", "ru"};
    static final String[] NAMES = {"简体中文", "繁體中文", "English", "日本語", "Русский"};

    private static String code = "zh";
    private static final Map<String, String> dict = new HashMap<>();

    static String code() {
        return code;
    }

    static int indexOf(String lang) {
        for (int i = 0; i < CODES.length; i++) {
            if (CODES[i].equals(lang)) return i;
        }
        return 0;
    }

    static String nameOf(String lang) {
        return NAMES[indexOf(lang)];
    }

    /** 把「跟随系统」解析成具体语言代码。 */
    static String resolve(String setting) {
        if (setting == null || setting.trim().isEmpty()) return "zh";
        if (!"system".equals(setting)) return setting;
        java.util.Locale lo = java.util.Locale.getDefault();
        String lang = lo.getLanguage() == null ? "" : lo.getLanguage();
        if ("zh".equals(lang)) {
            String c = lo.getCountry() == null ? "" : lo.getCountry();
            if ("TW".equals(c) || "HK".equals(c) || "MO".equals(c)) return "zh-TW";
            return "zh";
        }
        if ("ja".equals(lang)) return "ja";
        if ("ru".equals(lang)) return "ru";
        return "en";
    }

    /** 界面语言设置的当前值（system / zh / zh-TW / en / ja / ru）。 */
    static String settingName(String setting) {
        if ("system".equals(setting)) return t("跟随系统") + " · " + nameOf(resolve(setting));
        return nameOf(setting);
    }

    /** 在 Application / Activity 启动时调用；zh 直接清空词典走原文。 */
    static void apply(Context c, String lang) {
        code = (lang == null || lang.trim().isEmpty()) ? "zh" : lang.trim();
        dict.clear();
        if ("zh".equals(code)) return;
        InputStream in = null;
        try {
            in = c.getAssets().open("i18n/" + code + ".json");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bo.write(buf, 0, n);
            JSONObject o = new JSONObject(new String(bo.toByteArray(), "UTF-8"));
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                String v = o.optString(k, "");
                if (v != null && !v.isEmpty()) dict.put(k, v);
            }
        } catch (Exception ignored) {
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
        }
    }

    /** 翻译一条文案。 */
    static String t(String zh) {
        if (zh == null || dict.isEmpty()) return zh;
        String s = dict.get(zh);
        return (s == null || s.isEmpty()) ? zh : s;
    }

    /** 带占位符的文案，例如 L.f("已导出 %d 个文件", n)。 */
    static String f(String zh, Object... args) {
        String tpl = t(zh);
        try {
            return String.format(tpl, args);
        } catch (Exception e) {
            return tpl;
        }
    }
}
