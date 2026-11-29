package com.workbuddy.chatsum;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * 把 JSON 压成一段「结构摘要」给模型看：只有字段名、类型、数组长度，
 * 不含正文。比截取原文前 1200 字有用得多——原文开头通常全是元数据。
 */
final class Inspector {

    private Inspector() {
    }

    /** 结构摘要：字段名 + 类型 + 数组长度 + 少量短标量值。 */
    static String skeleton(String json, int budget) {
        StringBuilder sb = new StringBuilder();
        try {
            String t = json == null ? "" : json.trim();
            if (t.isEmpty()) return "空文件";
            // 超大文件不解析：new JSONObject 会在内存里铺开整棵树，几十 MB 的对话容易直接 OOM。
            // 这种情况给模型一句结论就够了，具体判断交给本地规则。
            if (t.length() > 4 * 1024 * 1024) {
                return "文件过大（约 " + (t.length() / 1024 / 1024) + " MB），已跳过结构解析";
            }
            Object root = t.startsWith("[") ? new JSONArray(t) : new JSONObject(t);
            describe(root, sb, 0, budget, "");
        } catch (Exception e) {
            return "无法解析为 JSON（可能是 HTML 或纯文本）";
        }
        String out = sb.toString().trim();
        return out.isEmpty() ? "空结构" : out;
    }

    private static void describe(Object o, StringBuilder sb, int depth, int budget, String prefix) {
        if (sb.length() >= budget || depth > 3) return;
        String pad = depth == 0 ? "" : "  ";
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            Iterator<String> it = j.keys();
            int shown = 0;
            while (it.hasNext() && sb.length() < budget) {
                String k = it.next();
                Object v = j.opt(k);
                if (shown++ >= 14) {
                    sb.append(pad).append("…还有更多字段\n");
                    break;
                }
                sb.append(pad).append(prefix).append(k);
                if (v instanceof JSONArray) {
                    JSONArray a = (JSONArray) v;
                    sb.append("[数组 ").append(a.length()).append("]");
                    Object first = a.opt(0);
                    if (first instanceof JSONObject) {
                        sb.append(" 首元素：");
                        JSONObject f = (JSONObject) first;
                        Iterator<String> fit = f.keys();
                        int fi = 0;
                        while (fit.hasNext() && fi < 8) {
                            sb.append(fit.next());
                            if (++fi < 8 && fit.hasNext()) sb.append(",");
                        }
                        sb.append("\n");
                        if (depth < 2) describe(first, sb, depth + 1, budget, "");
                    } else {
                        sb.append("\n");
                    }
                } else if (v instanceof JSONObject) {
                    JSONObject c = (JSONObject) v;
                    sb.append("{对象 ").append(c.length()).append("} 键：");
                    Iterator<String> cit = c.keys();
                    int ci = 0;
                    while (cit.hasNext() && ci < 8) {
                        sb.append(cit.next());
                        if (++ci < 8 && cit.hasNext()) sb.append(",");
                    }
                    sb.append("\n");
                    if (depth < 2) describe(c, sb, depth + 1, budget, "");
                } else if (v instanceof String) {
                    String s = (String) v;
                    String flat = s.replace('\n', ' ').trim();
                    boolean scalar = flat.length() <= 32 && looksLikeLabel(k, flat);
                    if (scalar) sb.append("=\"").append(flat).append("\"");
                    else sb.append("(字符串 长度 ").append(s.length()).append(")");
                    sb.append("\n");
                } else {
                    sb.append("=").append(String.valueOf(v)).append("\n");
                }
            }
        } else if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            sb.append(pad).append("数组 ").append(a.length()).append("\n");
            Object first = a.opt(0);
            if (first != null && a.length() > 0) describe(first, sb, depth + 1, budget, "[0].");
        } else {
            sb.append(pad).append(String.valueOf(o)).append("\n");
        }
    }

    /** 只把标题/角色这类短字段的值打出来，正文一律只报长度。 */
    private static boolean looksLikeLabel(String key, String value) {
        String k = key.toLowerCase();
        if (k.contains("title") || k.contains("name") || k.contains("role")
                || k.contains("sender") || k.contains("from") || k.contains("speaker")
                || k.contains("type") || k.contains("model") || k.contains("id")) {
            return value.length() <= 48;
        }
        return false;
    }
}
