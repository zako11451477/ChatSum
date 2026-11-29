package com.workbuddy.chatsum;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 解析 zip 内的对话 json 文件。
 * 已适配 DeepSeek 导出格式（root.title + messages[].role + fragments[type=REQUEST/RESPONSE/THINK]），
 * 其他格式回退到通用 role/content 提取。
 */
class ZipParser {

    static class Conv {
        String title;
        String fileName;
        String text;
        long size;
        boolean selected = true;
    }

    private static final int MAX_FILE_BYTES = 64 * 1024 * 1024;

    static ArrayList<Conv> parse(Context c, Uri uri) throws Exception {
        ArrayList<Conv> list = new ArrayList<>();
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("无法打开文件");
        ZipInputStream zis = new ZipInputStream(in);
        ZipEntry entry;
        byte[] buf = new byte[16384];
        while ((entry = zis.getNextEntry()) != null) {
            String name = entry.getName();
            if (entry.isDirectory() || !name.toLowerCase(Locale.ROOT).endsWith(".json")) continue;
            String base = name.substring(name.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
            // 非对话文件：DeepSeek 导出的元数据/索引
            if (base.equals("manifest.json") || base.equals("user.json")
                    || base.equals("chat_session_index.json")) continue;

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            int n, total = 0;
            while ((n = zis.read(buf)) != -1) {
                total += n;
                if (total > MAX_FILE_BYTES) break;
                bos.write(buf, 0, n);
            }
            byte[] data = bos.toByteArray();
            if (data.length == 0) continue;

            String text = new String(data, "UTF-8");
            if (!looksLikeConversation(text)) continue; // 跳过其它元数据 json

            Conv conv = new Conv();
            conv.fileName = name.substring(name.lastIndexOf('/') + 1);
            conv.text = text;
            conv.size = data.length;
            conv.title = extractTitle(text, conv.fileName);
            list.add(conv);
        }
        zis.close();
        return list;
    }

    /** 判断 json 是否像对话：有 messages 数组，或能提取到 role/content 消息。 */
    private static boolean looksLikeConversation(String json) {
        try {
            String t = json.trim();
            if (t.startsWith("{")) {
                JSONObject o = new JSONObject(t);
                if (o.optJSONArray("messages") != null) return true;
            }
            String probe = extractDialogue(json, 4000);
            return probe.contains("用户：") || probe.contains("AI：");
        } catch (Exception e) {
            return false;
        }
    }

    private static String extractTitle(String json, String fallback) {
        try {
            JSONObject o = new JSONObject(json);
            String t = o.optString("title");
            if (t == null || t.trim().isEmpty()) t = o.optString("name");
            if (t != null && !t.trim().isEmpty()) return t.trim();
        } catch (Exception ignored) {
        }
        return fallback.replaceAll("(?i)\\.json$", "");
    }

    static String fmtSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / 1024.0 / 1024.0);
    }

    /** 提取对话纯文本：默认只读取当前最终分支。 */
    static String extractDialogue(String raw, int maxChars) {
        return extractDialogue(raw, maxChars, false);
    }

    /**
     * 提取对话纯文本。
     * includeHistory=false：从 current_message_id 沿 parent_id 回溯，只保留最终生效分支；
     * includeHistory=true：最终分支之外，再附上被编辑/重新生成后废弃的消息，共同前缀不重复。
     */
    static String extractDialogue(String raw, int maxChars, boolean includeHistory) {
        String deepseek = extractDeepSeek(raw, maxChars, includeHistory);
        if (deepseek != null && !deepseek.isEmpty()) return deepseek;

        StringBuilder sb = new StringBuilder();
        try {
            Object o = raw.trim().startsWith("[") ? new JSONArray(raw) : new JSONObject(raw);
            walk(o, sb, maxChars);
        } catch (Exception ignored) {
        }
        if (sb.length() == 0) {
            return raw.length() > maxChars ? raw.substring(0, maxChars) : raw;
        }
        return sb.length() > maxChars ? sb.substring(0, maxChars) : sb.toString();
    }

    /** 说话风格样本：只取最终分支最后 12 条消息，绝不混入废弃版本。 */
    static String extractStyleSample(String raw, int maxChars) {
        try {
            JSONObject root = new JSONObject(raw);
            ArrayList<JSONObject> path = activePath(root);
            if (path == null) return null;
            StringBuilder sb = new StringBuilder("【最终分支末尾样本】\n");
            int start = Math.max(0, path.size() - 12);
            for (int i = start; i < path.size(); i++) appendMessage(sb, path.get(i));
            String out = sb.toString().trim();
            // 风格看最近内容，超限时保留尾部而不是开头。
            return out.length() > maxChars ? out.substring(out.length() - maxChars) : out;
        } catch (Exception e) {
            return null;
        }
    }

    /** DeepSeek：按消息树解析，USER 取 REQUEST，ASSISTANT 取 RESPONSE，跳过 THINK。 */
    private static String extractDeepSeek(String raw, int maxChars, boolean includeHistory) {
        try {
            JSONObject root = new JSONObject(raw);
            JSONArray messages = root.optJSONArray("messages");
            if (messages == null) return null;
            ArrayList<JSONObject> path = activePath(root);
            if (path == null) return null;

            Set<JSONObject> active = Collections.newSetFromMap(new IdentityHashMap<JSONObject, Boolean>());
            active.addAll(path);
            StringBuilder current = new StringBuilder();
            for (JSONObject msg : path) appendMessage(current, msg);

            StringBuilder out = new StringBuilder();
            if (includeHistory) {
                out.append("【当前最终分支】\n").append(current.toString().trim()).append("\n\n");
                StringBuilder history = new StringBuilder();
                for (int i = 0; i < messages.length(); i++) {
                    JSONObject msg = messages.optJSONObject(i);
                    if (msg != null && !active.contains(msg)) appendMessage(history, msg);
                }
                if (history.length() > 0) {
                    out.append("【已废弃的历史修改版本】\n")
                            .append("以下是编辑或重新生成后被替换的消息，仅供追溯版本变化；")
                            .append("其中的错误与旧结论不代表当前事实。\n\n")
                            .append(history.toString().trim());
                }
            } else {
                out.append(current);
            }
            String result = out.toString().trim();
            return result.length() > maxChars ? result.substring(0, maxChars) : result;
        } catch (Exception e) {
            return null;
        }
    }

    /** 从当前叶节点回溯最终路径；旧导出没有 current_message_id 时以最后一条消息为叶节点。 */
    private static ArrayList<JSONObject> activePath(JSONObject root) {
        JSONArray messages = root.optJSONArray("messages");
        if (messages == null) return null;
        ArrayList<JSONObject> ordered = new ArrayList<>();
        Map<String, JSONObject> byId = new HashMap<>();
        for (int i = 0; i < messages.length(); i++) {
            JSONObject msg = messages.optJSONObject(i);
            if (msg == null) continue;
            ordered.add(msg);
            String id = idString(msg.opt("id"));
            if (!id.isEmpty()) byId.put(id, msg);
        }
        if (ordered.isEmpty()) return new ArrayList<>();

        JSONObject cursor = byId.get(idString(root.opt("current_message_id")));
        if (cursor == null) cursor = ordered.get(ordered.size() - 1);
        ArrayList<JSONObject> reversed = new ArrayList<>();
        Set<JSONObject> visiting = Collections.newSetFromMap(new IdentityHashMap<JSONObject, Boolean>());
        while (cursor != null && !visiting.contains(cursor)) {
            visiting.add(cursor);
            reversed.add(cursor);
            String parent = idString(cursor.opt("parent_id"));
            if (parent.isEmpty()) break;
            cursor = byId.get(parent);
        }
        Collections.reverse(reversed);
        return reversed;
    }

    private static String idString(Object value) {
        return value == null || value == JSONObject.NULL ? "" : String.valueOf(value);
    }

    private static void appendMessage(StringBuilder sb, JSONObject msg) {
        String role = msg.optString("role");
        JSONArray fragments = msg.optJSONArray("fragments");
        if (fragments == null) return;
        String want = "USER".equalsIgnoreCase(role) ? "REQUEST"
                : "ASSISTANT".equalsIgnoreCase(role) ? "RESPONSE" : "";
        if (want.isEmpty()) return;
        StringBuilder content = new StringBuilder();
        for (int j = 0; j < fragments.length(); j++) {
            JSONObject f = fragments.optJSONObject(j);
            if (f != null && want.equals(f.optString("type"))) {
                String c = f.optString("content").trim();
                if (!c.isEmpty()) content.append(c).append("\n");
            }
        }
        if (content.length() > 0) {
            sb.append("USER".equalsIgnoreCase(role) ? "用户" : "AI")
                    .append("：").append(content.toString().trim()).append("\n\n");
        }
    }

    private static void walk(Object o, StringBuilder sb, int max) {
        if (sb.length() >= max) return;
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            if (j.has("role") && j.has("content")) {
                String role = j.optString("role");
                if ("user".equalsIgnoreCase(role)) role = "用户";
                else if ("assistant".equalsIgnoreCase(role)) role = "AI";
                String content = contentToText(j.opt("content"));
                if (content != null && !content.trim().isEmpty()) {
                    sb.append(role).append("：").append(content.trim()).append("\n\n");
                    return;
                }
            }
            Iterator<String> it = j.keys();
            while (it.hasNext()) {
                walk(j.opt(it.next()), sb, max);
            }
        } else if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) walk(a.opt(i), sb, max);
        }
    }

    private static String contentToText(Object content) {
        if (content instanceof String) return (String) content;
        if (content instanceof JSONObject) {
            Object parts = ((JSONObject) content).opt("parts");
            if (parts instanceof JSONArray) return partsToText((JSONArray) parts);
        }
        if (content instanceof JSONArray) return partsToText((JSONArray) content);
        return null;
    }

    private static String partsToText(JSONArray a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length(); i++) {
            Object v = a.opt(i);
            if (v instanceof String) sb.append(v).append("\n");
            else if (v instanceof JSONObject) {
                String t = ((JSONObject) v).optString("text");
                if (!t.isEmpty()) sb.append(t).append("\n");
            }
        }
        return sb.toString();
    }
}
