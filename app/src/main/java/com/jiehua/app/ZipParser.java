package com.jiehua.app;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 解析 zip 内的对话 json 文件。
 * 支持三种格式：
 * 1. 新版 DeepSeek 导出（root.title + messages[].role + fragments[type=REQUEST/RESPONSE/THINK]）；
 * 2. 旧版导出（mapping 消息树 + current_node，ChatGPT 同源结构，可能打包成 conversations.json 数组）；
 * 3. 通用 role/content。
 */
class ZipParser {

    static class Conv {
        String title;
        String origTitle;   // 解析出的原始标题（去重后），自定义命名的 key
        String fileName;
        String text;
        long size;
        boolean selected = true;
    }

    private static final int MAX_FILE_BYTES = 64 * 1024 * 1024;

    /** 最近一次解析的提示（超出体积上限、跳过异常条目等），供界面展示。 */
    static String lastWarning;

    /**
     * 没被本地规则认出来、但体积不大且形似 JSON 的文件。
     * 只在整包一个对话都没识别到时保留，用于「让 AI 再看一眼」，避免误判成非聊天记录。
     */
    static class Pending {
        String fileName;
        String json;
        long size;
    }

    static final ArrayList<Pending> pending = new ArrayList<>();

    private static final int MAX_PENDING_FILES = 6;
    private static final int MAX_PENDING_BYTES = 2 * 1024 * 1024;

    static ArrayList<Conv> parse(Context c, Uri uri) throws Exception {
        ArrayList<Conv> list = new ArrayList<>();
        lastWarning = null;
        lastJsonCount = 0;
        pending.clear();
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("无法打开文件");
        ZipInputStream zis = new ZipInputStream(in);
        ZipEntry entry;
        byte[] buf = new byte[16384];
        while ((entry = zis.getNextEntry()) != null) {
            String name = entry.getName();
            if (entry.isDirectory() || !name.toLowerCase(Locale.ROOT).endsWith(".json")) continue;
            String base = name.substring(name.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
            lastJsonCount++;
            // 非对话文件：DeepSeek 导出的元数据/索引
            if (base.equals("manifest.json") || base.equals("user.json")
                    || base.equals("chat_session_index.json")) continue;

            // 声明体积就超上限的条目直接跳过，避免解压炸弹
            if (entry.getSize() > MAX_FILE_BYTES) {
                lastWarning = "部分文件超过 64 MB，已跳过";
                continue;
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            int n, total = 0;
            boolean truncated = false;
            while ((n = zis.read(buf)) != -1) {
                total += n;
                if (total > MAX_FILE_BYTES) {
                    truncated = true;
                    break;
                }
                bos.write(buf, 0, n);
            }
            if (truncated) {
                lastWarning = "部分文件超过 64 MB，已跳过";
                continue;
            }
            byte[] data = bos.toByteArray();
            if (data.length == 0) continue;

            String text = new String(data, "UTF-8");
            String baseName = name.substring(name.lastIndexOf('/') + 1);

            // 旧版导出：单个文件里打包多条会话（conversations.json 或其分片）
            if (base.startsWith("conversations") || text.trim().startsWith("[")) {
                if (parseLegacyBag(text, list, baseName)) continue;
            }

            // 通用识别：只看「角色 + 正文」的形状，不认平台，能把一个文件拆成多个对话。
            java.util.List<Generic.Piece> pieces = Generic.split(text, stripJsonSuffix(baseName));
            if (!pieces.isEmpty()) {
                for (Generic.Piece pc : pieces) {
                    Conv conv = new Conv();
                    conv.fileName = baseName;
                    conv.text = pc.json;
                    conv.size = pc.json.getBytes("UTF-8").length;
                    conv.title = pc.title == null || pc.title.trim().isEmpty()
                            || looksLikeFileName(pc.title, baseName)
                            ? fallbackTitle(pc.json, baseName) : pc.title.trim();
                    list.add(conv);
                }
                continue;
            }

            // 新版 DeepSeek 用 fragments 而不是 content，不属于通用形状，走原来的判断
            if (!looksLikeConversation(text)) {
                // 认不出来：留下骨架级候选，交给用户决定要不要让 AI 再看一眼
                String head = text.trim();
                if (pending.size() < MAX_PENDING_FILES && data.length <= MAX_PENDING_BYTES
                        && (head.startsWith("{") || head.startsWith("["))) {
                    Pending pd = new Pending();
                    pd.fileName = baseName;
                    pd.json = text;
                    pd.size = data.length;
                    pending.add(pd);
                }
                continue;
            }

            Conv conv = new Conv();
            conv.fileName = baseName;
            conv.text = text;
            conv.size = data.length;
            conv.title = extractTitle(text, conv.fileName);
            list.add(conv);
        }
        zis.close();
        dedupeTitles(list);
        return list;
    }

    /** 最近一次解析遇到的 json 文件数；用于区分「压缩包不对」和「格式不认识」。 */
    static int lastJsonCount;

    /**
     * 单个 txt / json 文件：不打包也能直接解析。
     * txt 整份当作一个对话；json 先走已知结构，认不出再按通用形状拆分。
     */
    static ArrayList<Conv> parseFile(Context c, Uri uri, String name) throws Exception {
        ArrayList<Conv> list = new ArrayList<>();
        lastWarning = null;
        lastJsonCount = 0;
        pending.clear();

        byte[] data = readAll(c, uri);
        if (data == null || data.length == 0) return list;
        lastJsonCount = 1;
        String text = new String(data, "UTF-8");
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String base = name == null || name.trim().isEmpty() ? "data.json" : name;

        if (lower.endsWith(".txt") || lower.endsWith(".md")) {
            String t = text.trim();
            if (t.isEmpty()) return list;
            Conv conv = new Conv();
            conv.fileName = base;
            conv.text = t;
            conv.size = data.length;
            conv.title = plainTitle(t);
            list.add(conv);
            return list;
        }

        String dialogue = extractDialogue(text, 4000, false);
        if (dialogue != null && !dialogue.trim().isEmpty()) {
            Conv conv = new Conv();
            conv.fileName = base;
            conv.text = text;
            conv.size = data.length;
            conv.title = extractTitle(text, base);
            list.add(conv);
            return list;
        }

        java.util.List<Generic.Piece> pieces = Generic.split(text, stripJsonSuffix(base));
        for (Generic.Piece pc : pieces) {
            Conv conv = new Conv();
            conv.fileName = base;
            conv.text = pc.json;
            try {
                conv.size = pc.json.getBytes("UTF-8").length;
            } catch (Exception ignored) {
                conv.size = pc.json.length();
            }
            conv.title = pc.title == null || pc.title.trim().isEmpty()
                    || looksLikeFileName(pc.title, base)
                    ? fallbackTitle(pc.json, base) : pc.title;
            list.add(conv);
        }
        if (list.isEmpty()) {
            // 认不出结构也先留着，用户还能点「AI 分析」再看一眼
            Pending pd = new Pending();
            pd.fileName = base;
            pd.json = text;
            pd.size = data.length;
            if (data.length <= MAX_PENDING_BYTES) pending.add(pd);
        }
        dedupeTitles(list);
        return list;
    }

    private static byte[] readAll(Context c, Uri uri) throws Exception {
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) return null;
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n, total = 0;
        try {
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > MAX_FILE_BYTES) throw new Exception(L.t("文件超过 64 MB，无法解析"));
                bos.write(buf, 0, n);
            }
        } finally {
            in.close();
        }
        return bos.toByteArray();
    }

    /** txt 标题：第一行非空文本，去掉 markdown 井号，过长截断。 */
    private static String plainTitle(String text) {
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String s = line.trim();
            if (s.isEmpty()) continue;
            s = s.replaceAll("^#+\\s*", "").trim();
            if (s.isEmpty()) continue;
            if (s.length() > 40) s = s.substring(0, 40) + "…";
            return s;
        }
        return L.t("对话");
    }

    private static String stripJsonSuffix(String name) {
        return name.replaceAll("(?i)\\.json$", "");
    }

    /** 这个「标题」其实只是文件名吗？（含去后缀后加序号的形态） */
    private static boolean looksLikeFileName(String title, String fileName) {
        String b = stripJsonSuffix(fileName == null ? "" : fileName).trim();
        if (b.isEmpty()) return false;
        String t = title.trim();
        if (t.equals(b)) return true;
        return t.matches(java.util.regex.Pattern.quote(b) + "\\s+\\d+");
    }

    /**
     * 标题缺失时的兜底：先看对话内容的第一句用户发言，实在没有才退回文件名。
     * 之前直接拿文件名顶替，列表里就出现一串「xxx.json」，看不出是哪个对话。
     */
    private static String fallbackTitle(String json, String fileName) {
        String fromText = titleFromText(json);
        if (fromText != null && !fromText.trim().isEmpty()) return fromText;
        return stripJsonSuffix(fileName == null ? "" : fileName);
    }

    /** 从对话 JSON 里取第一句用户发言做标题；超过 2MB 不解析，避免拖慢导入。 */
    private static String titleFromText(String json) {
        if (json == null || json.length() > 2 * 1024 * 1024) return null;
        try {
            String d = extractDialogue(json, 1500, false);
            if (d == null) return null;
            for (String line : d.split("\\r?\\n")) {
                String s = line.trim();
                if (s.isEmpty()) continue;
                s = s.replaceAll("^(用户|User|user|Human|human)\\s*[:：]\\s*", "");
                s = s.replaceAll("^#+\\s*", "").trim();
                if (s.isEmpty()) continue;
                if (s.length() > 30) s = s.substring(0, 30) + "…";
                return s;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** 同一平台常把多个对话叫同一个名字，加序号避免导出时互相覆盖。 */
    private static void dedupeTitles(ArrayList<Conv> list) {
        HashMap<String, Integer> seen = new HashMap<>();
        for (Conv c : list) {
            String key = c.title == null ? "" : c.title.trim();
            Integer n = seen.get(key);
            if (n == null) {
                seen.put(key, 1);
                continue;
            }
            seen.put(key, n + 1);
            c.title = key + " (" + (n + 1) + ")";
        }
        // 去重后的标题才是「原始标题」，作为用户自定义命名的稳定 key
        for (Conv c : list) c.origTitle = c.title;
    }

    /**
     * 旧版导出的会话容器：顶层是数组，或 {"conversations":[...]}，
     * 每个元素都是带 mapping 消息树的独立会话。解析成功返回 true。
     */
    private static boolean parseLegacyBag(String json, ArrayList<Conv> out, String fileName) {
        try {
            String t = json.trim();
            JSONArray arr;
            if (t.startsWith("[")) {
                arr = new JSONArray(t);
            } else {
                JSONObject o = new JSONObject(t);
                arr = o.optJSONArray("conversations");
                if (arr == null && o.optJSONObject("mapping") != null) {
                    arr = new JSONArray();
                    arr.put(o);
                }
            }
            if (arr == null) return false;
            int fallback = 0;
            boolean any = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject c = arr.optJSONObject(i);
                if (c == null || c.optJSONObject("mapping") == null) continue;
                String title = c.optString("title").trim();
                if (title.isEmpty()) title = "对话 " + (++fallback);
                String raw = c.toString();
                Conv conv = new Conv();
                conv.title = title;
                conv.fileName = fileName;
                conv.text = raw;
                conv.size = raw.getBytes("UTF-8").length;
                out.add(conv);
                any = true;
            }
            return any;
        } catch (Exception e) {
            return false;
        }
    }

    /** 判断 json 是否像对话：有 messages 数组、mapping 消息树，或能数出成对的消息。 */
    private static boolean looksLikeConversation(String json) {
        try {
            String t = json.trim();
            if (t.startsWith("{")) {
                JSONObject o = new JSONObject(t);
                if (o.optJSONArray("messages") != null) return true;
                if (o.optJSONObject("mapping") != null) return true;
                if (o.optJSONArray("conversations") != null) return true;
            }
            if (Generic.messageCount(json) >= 2) return true;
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

    /** 提取对话纯文本：默认只读取当前最终分支，且不带模型思考内容。 */
    static String extractDialogue(String raw, int maxChars) {
        return extractDialogue(raw, maxChars, false, false);
    }

    static String extractDialogue(String raw, int maxChars, boolean includeHistory) {
        return extractDialogue(raw, maxChars, includeHistory, false);
    }

    /**
     * 提取对话纯文本。
     * includeHistory=false：从 current_message_id 沿 parent_id 回溯，只保留最终生效分支；
     * includeHistory=true：最终分支之外，再附上被编辑/重新生成后废弃的消息，共同前缀不重复。
     * keepThink=true：把 THINK 片段与 &lt;think&gt; 块一起带上，供模型参考推理过程。
     */
    static String extractDialogue(String raw, int maxChars, boolean includeHistory, boolean keepThink) {
        String deepseek = extractDeepSeek(raw, maxChars, includeHistory, keepThink);
        if (deepseek != null && !deepseek.isEmpty()) return stripThink(deepseek, keepThink);

        String legacy = extractLegacy(raw, maxChars, includeHistory);
        if (legacy != null && !legacy.isEmpty()) return stripThink(legacy, keepThink);

        // 通用兜底：不认识的平台，只要字段形状对得上就能读
        String generic = Generic.renderFromJson(raw, maxChars);
        if (generic != null && !generic.isEmpty()) return stripThink(generic, keepThink);

        StringBuilder sb = new StringBuilder();
        try {
            Object o = raw.trim().startsWith("[") ? new JSONArray(raw) : new JSONObject(raw);
            walk(o, sb, maxChars);
        } catch (Exception ignored) {
        }
        if (sb.length() == 0) {
            return raw.length() > maxChars ? raw.substring(0, maxChars) : raw;
        }
        String out = sb.length() > maxChars ? sb.substring(0, maxChars) : sb.toString();
        return stripThink(out, keepThink);
    }

    /**
     * 去掉模型的思考块。默认不总结思考：它大多是自我纠错、反复权衡和内心戏，
     * 既占了篇幅，又容易把「想过但没做的事」写进结论。
     */
    static String stripThink(String text, boolean keep) {
        if (text == null || text.isEmpty() || keep) return text;
        String s = text.replaceAll("(?is)<think(?:ing)?\\b[^>]*>.*?</think(?:ing)?>", "");
        s = s.replaceAll("(?is)<\\|?reasoning\\|?>.*?<\\|?/?reasoning\\|?>", "");
        s = s.replace("<｜end▁of▁thinking｜>", "").replace("<|end_of_thinking|>", "");
        return s.replaceAll("\\n{3,}", "\\n\\n").trim();
    }

    /**
     * 会话里发过的附件。name 是原始文件名（不截断），用来在压缩包里找回文件本体；
     * placeholder 表示只有「[图片]」这类占位，没有名字，找不回来。
     */
    static class Att {
        String name;
        String mime;
        int turn;
        String who;
        boolean placeholder;
    }

    /**
     * 会话里发给 AI 的文件清单（只取名字与类型，不取内容）。
     * 导出包里一般没有原文件，能还原的是「第几轮发了什么」，够用来对照与检索。
     */
    static ArrayList<String> extractAttachments(String raw) {
        ArrayList<String> out = new ArrayList<>();
        for (Att a : scanAttachments(raw)) {
            String name = a.name.length() > 80 ? a.name.substring(0, 80) + "…" : a.name;
            String disp = name + (a.mime == null || a.mime.trim().isEmpty()
                    ? "" : "（" + shortMime(a.mime) + "）");
            out.add(L.f("第 %d 轮 · %s · %s", a.turn,
                    a.who == null || a.who.isEmpty() ? "对话" : a.who, disp));
        }
        return out;
    }

    /** 结构化的附件列表，导出时按名字去压缩包里找文件本体。 */
    static ArrayList<Att> attachmentList(String raw) {
        return scanAttachments(raw);
    }

    private static ArrayList<Att> scanAttachments(String raw) {
        ArrayList<Att> out = new ArrayList<>();
        try {
            String t = raw == null ? "" : raw.trim();
            if (!t.startsWith("{") && !t.startsWith("[")) return out;
            Object root = t.startsWith("[") ? new JSONArray(t) : new JSONObject(t);
            ArrayList<JSONObject> path = new ArrayList<>();
            if (root instanceof JSONObject) {
                JSONObject o = (JSONObject) root;
                if (o.optJSONArray("messages") != null) path = activePath(o);
                else if (o.optJSONObject("mapping") != null) path = legacyPath(o);
            }
            if (path == null) path = new ArrayList<>();
            if (path.isEmpty()) return out;

            HashMap<String, Boolean> seen = new HashMap<>();
            int turn = 0;
            for (JSONObject msg : path) {
                turn++;
                String role = roleOf(msg);
                if (role.isEmpty()) role = msg.optString("role");
                String who = "user".equalsIgnoreCase(role) ? "用户"
                        : "assistant".equalsIgnoreCase(role) ? "AI" : "";
                ArrayList<Att> names = new ArrayList<>();
                collectFiles(msg, 0, names);
                for (Att a : names) {
                    // 只有明确文件名才去重；[图片]/[附件] 是占位，同类多张应当分别计数
                    String key = turn + "|" + a.name;
                    if (!a.placeholder && seen.containsKey(key)) continue;
                    if (!a.placeholder) seen.put(key, true);
                    a.turn = turn;
                    a.who = who;
                    out.add(a);
                }
                if (out.size() >= 300) break;
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** 在一条消息里找附件名。只认明确的文件字段，避免把标题、角色名当成文件。 */
    private static void collectFiles(Object node, int depth, ArrayList<Att> out) {
        if (node == null || depth > 4 || out.size() >= 100) return;
        if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length() && i < 120; i++) collectFiles(a.opt(i), depth + 1, out);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject o = (JSONObject) node;

        String name = "";
        for (String k : new String[]{"filename", "file_name", "original_name", "attachment_name"}) {
            String v = o.optString(k, "");
            if (v != null && !v.trim().isEmpty() && !"null".equals(v)) {
                name = v.trim();
                break;
            }
        }
        if (name.isEmpty() && o.has("name")
                && (o.has("mime_type") || o.has("mimeType") || o.has("file_id")
                || o.has("size") || o.has("file_size") || o.has("url"))) {
            String v = o.optString("name", "");
            if (v != null && !v.trim().isEmpty() && !"null".equals(v)) name = v.trim();
        }
        String type = o.optString("mime_type", "");
        if (type.trim().isEmpty()) type = o.optString("mimeType", "");
        String kind = (type + " " + o.optString("content_type", "") + " "
                + o.optString("type", "")).toLowerCase(Locale.ROOT);

        if (!name.isEmpty()) {
            Att a = new Att();
            a.name = name;
            a.mime = type.trim();
            out.add(a);
        } else if (o.has("asset_pointer") || kind.contains("image")) {
            if (kind.contains("image")) {
                Att a = new Att();
                a.name = "[图片]";
                a.placeholder = true;
                out.add(a);
            }
        } else if (kind.contains("file") || kind.contains("attachment")) {
            Att a = new Att();
            a.name = "[附件]";
            a.placeholder = true;
            out.add(a);
        }

        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            // 正文字段里不会有文件对象，跳过可以少走很多路
            if ("content".equals(k) || "text".equals(k) || "parts".equals(k)) {
                Object v = o.opt(k);
                if (v instanceof String) continue;
            }
            collectFiles(o.opt(k), depth + 1, out);
        }
    }

    private static String shortMime(String mime) {
        String m = mime.toLowerCase(Locale.ROOT);
        int slash = m.indexOf('/');
        String sub = slash >= 0 ? m.substring(slash + 1) : m;
        return sub.isEmpty() ? m : sub.toUpperCase(Locale.ROOT);
    }

    /**
     * 二次扫描压缩包，把文件名命中的条目解到 dir。
     *
     * <p>第一次解析只读了 .json，非 JSON 条目全被跳过；这里专门回去把附件本体捞出来。
     * 具体扫描逻辑在 {@link ZipAttachments}，那边不依赖 Android，可以单独跑测试。
     *
     * @param wantedLower 小写文件名集合（按 basename 比，压缩包里可能带目录）
     * @return 真正解出来的条目全路径；包里没有本体的不会出现在结果里
     */
    static ArrayList<String> extractMatchedFiles(Context c, Uri uri, Set<String> wantedLower, File dir)
            throws Exception {
        if (wantedLower == null || wantedLower.isEmpty() || dir == null) return new ArrayList<>();
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) return new ArrayList<>();
        return ZipAttachments.extract(in, wantedLower, dir);
    }

    /** 说话风格样本：只取最终分支最后 12 条消息，绝不混入废弃版本。 */
    static String extractStyleSample(String raw, int maxChars) {
        try {
            JSONObject root = new JSONObject(raw);
            boolean legacy = root.optJSONArray("messages") == null;
            ArrayList<JSONObject> path = legacy ? legacyPath(root) : activePath(root);
            if (path == null) return null;
            StringBuilder sb = new StringBuilder("【最终分支末尾样本】\n");
            int start = Math.max(0, path.size() - 12);
            for (int i = start; i < path.size(); i++) {
                if (legacy) appendLegacyMessage(sb, path.get(i));
                else appendMessage(sb, path.get(i), false);
            }
            String out = sb.toString().trim();
            // 风格看最近内容，超限时保留尾部而不是开头。
            return out.length() > maxChars ? out.substring(out.length() - maxChars) : out;
        } catch (Exception e) {
            return null;
        }
    }

    /** DeepSeek：按消息树解析，USER 取 REQUEST，ASSISTANT 取 RESPONSE，跳过 THINK。 */
    private static String extractDeepSeek(String raw, int maxChars, boolean includeHistory, boolean keepThink) {
        try {
            JSONObject root = new JSONObject(raw);
            JSONArray messages = root.optJSONArray("messages");
            if (messages == null) return null;
            ArrayList<JSONObject> path = activePath(root);
            if (path == null) return null;

            Set<JSONObject> active = Collections.newSetFromMap(new IdentityHashMap<JSONObject, Boolean>());
            active.addAll(path);
            StringBuilder current = new StringBuilder();
            for (JSONObject msg : path) appendMessage(current, msg, keepThink);

            StringBuilder out = new StringBuilder();
            if (includeHistory) {
                out.append("【当前最终分支】\n").append(current.toString().trim()).append("\n\n");
                StringBuilder history = new StringBuilder();
                for (int i = 0; i < messages.length(); i++) {
                    JSONObject msg = messages.optJSONObject(i);
                    if (msg != null && !active.contains(msg)) appendMessage(history, msg, keepThink);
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

    // ---------------- 旧版导出（mapping 消息树） ----------------

    /**
     * 旧版导出把消息存成 mapping: {id -> node}，节点用 parent 串起来，
     * current_node 指向当前看到的那条。先从 current_node 回溯，缺失时取最晚的叶子节点。
     */
    private static ArrayList<JSONObject> legacyPath(JSONObject root) {
        JSONObject mapping = root.optJSONObject("mapping");
        if (mapping == null) return null;
        JSONObject node = null;
        String cur = idString(root.opt("current_node"));
        if (cur.isEmpty()) cur = idString(root.opt("current_node_id"));
        if (!cur.isEmpty()) node = mapping.optJSONObject(cur);
        if (node == null) node = legacyLeaf(mapping);
        if (node == null) return null;

        ArrayList<JSONObject> reversed = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        while (node != null && seen.size() < 100000) {
            String nid = idString(node.opt("id"));
            if (!nid.isEmpty() && !seen.add(nid)) break;
            JSONObject msg = node.optJSONObject("message");
            String role = roleOf(msg);
            if (msg != null && !"system".equalsIgnoreCase(role) && !"tool".equalsIgnoreCase(role)) {
                reversed.add(msg);
            }
            String parent = idString(node.opt("parent"));
            node = parent.isEmpty() ? null : mapping.optJSONObject(parent);
        }
        Collections.reverse(reversed);
        return reversed;
    }

    /** 没有 current_node 时，找 create_time 最大、且没有子节点的消息节点。 */
    private static JSONObject legacyLeaf(JSONObject mapping) {
        JSONObject best = null;
        double bestTime = -1;
        Iterator<String> it = mapping.keys();
        while (it.hasNext()) {
            JSONObject node = mapping.optJSONObject(it.next());
            if (node == null) continue;
            JSONObject msg = node.optJSONObject("message");
            if (msg == null) continue;
            JSONArray children = node.optJSONArray("children");
            if (children != null && children.length() > 0) continue;
            double t = msg.optDouble("create_time", 0);
            if (t >= bestTime) {
                bestTime = t;
                best = node;
            }
        }
        return best;
    }

    private static String roleOf(JSONObject msg) {
        if (msg == null) return "";
        JSONObject author = msg.optJSONObject("author");
        String role = author == null ? "" : author.optString("role");
        if (role == null || role.isEmpty()) role = msg.optString("role");
        return role == null ? "" : role;
    }

    private static void appendLegacyMessage(StringBuilder sb, JSONObject msg) {
        String role = roleOf(msg);
        String who = "user".equalsIgnoreCase(role) ? "用户"
                : "assistant".equalsIgnoreCase(role) ? "AI" : null;
        if (who == null) return;
        String text = null;
        JSONObject content = msg.optJSONObject("content");
        if (content != null) {
            // 不限制 content_type：多模态（multimodal_text）、code 等同样带 parts，
            // 只认 text 会把带图片的消息整条丢掉。
            text = partsToText(content.optJSONArray("parts"));
            if (text == null || text.trim().isEmpty()) {
                String flat = content.optString("text");
                if (flat != null && !flat.trim().isEmpty()) text = flat;
            }
        }
        if (text == null) {
            Object raw = msg.opt("content");
            if (raw instanceof String) text = (String) raw;
        }
        if (text == null || text.trim().isEmpty()) return;
        sb.append(who).append("：").append(text.trim()).append("\n\n");
    }

    /** 旧版导出的正文提取，逻辑与新版一致：默认只取最终分支，可选附带废弃分支。 */
    private static String extractLegacy(String raw, int maxChars, boolean includeHistory) {
        try {
            JSONObject root = new JSONObject(raw);
            JSONObject mapping = root.optJSONObject("mapping");
            if (mapping == null) return null;
            ArrayList<JSONObject> path = legacyPath(root);
            if (path == null || path.isEmpty()) return null;

            Set<JSONObject> active = Collections.newSetFromMap(new IdentityHashMap<JSONObject, Boolean>());
            active.addAll(path);
            StringBuilder current = new StringBuilder();
            for (JSONObject msg : path) appendLegacyMessage(current, msg);

            StringBuilder out = new StringBuilder();
            if (includeHistory) {
                out.append("【当前最终分支】\n").append(current.toString().trim()).append("\n\n");
                ArrayList<JSONObject> discarded = new ArrayList<>();
                Iterator<String> it = mapping.keys();
                while (it.hasNext()) {
                    JSONObject node = mapping.optJSONObject(it.next());
                    JSONObject msg = node == null ? null : node.optJSONObject("message");
                    if (msg == null || active.contains(msg)) continue;
                    String role = roleOf(msg);
                    if ("system".equalsIgnoreCase(role) || "tool".equalsIgnoreCase(role)) continue;
                    discarded.add(msg);
                }
                Collections.sort(discarded, new java.util.Comparator<JSONObject>() {
                    @Override
                    public int compare(JSONObject a, JSONObject b) {
                        return Double.compare(a.optDouble("create_time", 0), b.optDouble("create_time", 0));
                    }
                });
                StringBuilder history = new StringBuilder();
                for (JSONObject msg : discarded) appendLegacyMessage(history, msg);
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
            if (result.isEmpty()) return null;
            return result.length() > maxChars ? result.substring(0, maxChars) : result;
        } catch (Exception e) {
            return null;
        }
    }

    private static void appendMessage(StringBuilder sb, JSONObject msg, boolean keepThink) {
        String role = msg.optString("role");
        JSONArray fragments = msg.optJSONArray("fragments");
        if (fragments == null) return;
        String want = "USER".equalsIgnoreCase(role) ? "REQUEST"
                : "ASSISTANT".equalsIgnoreCase(role) ? "RESPONSE" : "";
        String who = "USER".equalsIgnoreCase(role) ? "用户" : "AI";
        // 思考在前、回复在后，顺序与模型实际生成一致；单独成段，免得被当成台词
        if (keepThink && "ASSISTANT".equalsIgnoreCase(role)) {
            StringBuilder think = new StringBuilder();
            for (int j = 0; j < fragments.length(); j++) {
                JSONObject f = fragments.optJSONObject(j);
                if (f != null && "THINK".equalsIgnoreCase(f.optString("type"))) {
                    String c = fragmentText(f.opt("content"));
                    if (!c.isEmpty()) think.append(c).append("\n");
                }
            }
            if (think.length() > 0) {
                sb.append("【思考】").append(think.toString().trim()).append("\n\n");
            }
        }
        if (!want.isEmpty()) {
            StringBuilder content = new StringBuilder();
            for (int j = 0; j < fragments.length(); j++) {
                JSONObject f = fragments.optJSONObject(j);
                if (f != null && want.equals(f.optString("type"))) {
                    String c = fragmentText(f.opt("content"));
                    if (!c.isEmpty()) content.append(c).append("\n");
                }
            }
            if (content.length() > 0) {
                sb.append(who).append("：").append(content.toString().trim()).append("\n\n");
            }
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

    /** 新版导出 fragments[].content 可能是字符串，也可能是 {"text": ...} 或内容块数组。 */
    private static String fragmentText(Object content) {
        if (content == null || content == JSONObject.NULL) return "";
        if (content instanceof String) return ((String) content).trim();
        if (content instanceof JSONObject) {
            JSONObject o = (JSONObject) content;
            String t = o.optString("text");
            if (t != null && !t.trim().isEmpty()) return t.trim();
            String c = o.optString("content");
            if (c != null && !c.trim().isEmpty()) return c.trim();
            return "";
        }
        if (content instanceof JSONArray) return partsToText((JSONArray) content).trim();
        return String.valueOf(content).trim();
    }

    private static String partsToText(JSONArray a) {
        if (a == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length(); i++) {
            Object v = a.opt(i);
            if (v instanceof String) {
                sb.append(v).append("\n");
            } else if (v instanceof JSONObject) {
                JSONObject o = (JSONObject) v;
                String t = o.optString("text");
                if (t != null && !t.trim().isEmpty()) {
                    sb.append(t).append("\n");
                    continue;
                }
                // 非文本内容块：保留占位，避免整条消息消失，也不让模型误以为在说文字
                String ct = o.optString("content_type").toLowerCase(Locale.ROOT);
                if (ct.contains("image") || o.has("asset_pointer")) sb.append("[图片]").append("\n");
                else if (ct.contains("audio") || ct.contains("voice")) sb.append("[语音]").append("\n");
                else if (ct.contains("file") || ct.contains("attachment")) sb.append("[附件]").append("\n");
            }
        }
        return sb.toString();
    }
}
