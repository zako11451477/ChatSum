package com.workbuddy.chatsum;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** OpenAI 兼容接口调用（chat/completions），以及部分供应商的余额查询。 */
class Summarizer {

    /** 单个对话的总结，同步方法，请在子线程调用。 */
    static String chat(Prefs p, String dialogue) throws Exception {
        return chatWithSystem(p, p.effectivePrompt(), dialogue);
    }

    /** 使用独立系统提示词的迁移信息提取任务。 */
    static String chatWithSystem(Prefs p, String systemPrompt, String userContent) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", p.model);
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
        messages.put(new JSONObject().put("role", "user").put("content", userContent));
        body.put("messages", messages);
        body.put("stream", false);

        String resp = request("POST", trimSlash(p.base) + "/chat/completions", p.key, body.toString());
        JSONObject json = new JSONObject(resp);
        return json.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim();
    }

    /** 余额查询：按 Base URL 自动识别供应商；DeepSeek 响应无 data 包裹，做兼容解析。 */
    static String balance(Prefs p) throws Exception {
        String base = trimSlash(p.base);
        String lower = base.toLowerCase();
        if (lower.contains("deepseek")) {
            String root = base.endsWith("/v1") ? base.substring(0, base.length() - 3) : base;
            String resp = request("GET", root + "/user/balance", p.key, null);
            JSONObject json = new JSONObject(resp);
            JSONObject data = json.optJSONObject("data") != null ? json.optJSONObject("data") : json;
            JSONArray infos = data.getJSONArray("balance_infos");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < infos.length(); i++) {
                JSONObject info = infos.getJSONObject(i);
                if (sb.length() > 0) sb.append("\n");
                sb.append(info.optString("currency")).append(" ")
                        .append(info.optString("total_balance"));
            }
            return "账户余额：" + sb;
        }
        if (lower.contains("moonshot")) {
            String resp = request("GET", base + "/users/me/balance", p.key, null);
            JSONObject json = new JSONObject(resp);
            JSONObject data = json.optJSONObject("data") != null ? json.optJSONObject("data") : json;
            return "账户余额：¥" + data.optString("available_balance");
        }
        return "该供应商暂不支持自动查询余额";
    }

    /** 标签化请求构造：字数/分段/模式等以标签形式发给模型（内部实现）。 */
    static String taggedRequest(String task, String mode, int segIdx, int segTotal,
                                int targetChars, String bodyTag, String body) {
        return taggedRequest(task, mode, segIdx, segTotal, targetChars, bodyTag, body, "");
    }

    static String taggedRequest(String task, String mode, int segIdx, int segTotal,
                                int targetChars, String bodyTag, String body, String extraTags) {
        StringBuilder sb = new StringBuilder();
        sb.append("<request>\n");
        sb.append("<task>").append(task).append("</task>\n");
        sb.append("<mode>").append(mode).append("</mode>\n");
        if (segTotal > 1) {
            sb.append("<segment index=\"").append(segIdx + 1).append("\" total=\"")
                    .append(segTotal).append("\"/>\n");
        }
        sb.append("<output_length target=\"").append(targetChars)
                .append("\" unit=\"字\">总结篇幅约为 ").append(targetChars)
                .append(" 字</output_length>\n");
        if (extraTags != null && !extraTags.isEmpty()) sb.append(extraTags).append("\n");
        sb.append("<").append(bodyTag).append(">\n").append(body)
                .append("\n</").append(bodyTag).append(">\n");
        sb.append("</request>");
        return sb.toString();
    }

    static String featureTags(Prefs p) {
        return "<features include_history=\"" + p.includeHistory
                + "\" extract_style=\"" + p.extractStyle
                + "\" include_profile=\"" + p.includeProfile + "\"/>\n"
                + (p.includeHistory
                ? "<history_policy>区分当前最终分支与已废弃版本；旧版本仅用于说明修改，不得作为当前事实。</history_policy>"
                : "<history_policy>仅总结最终生效分支。</history_policy>");
    }

    /** AI 分析 zip 结构：识别哪些文件是对话、标题是什么。返回模型原始文本。 */
    static String analyzeStructure(Prefs p, String sample) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", p.model);
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content",
                "你是文件结构分析助手。用户会给你 AI 聊天平台导出的 zip 文件清单与内容样本。"
                        + "请判断每个 json 文件是否为对话记录，并给出对话标题（优先使用样本中的 title 字段，"
                        + "否则根据内容概括一个不超过 20 字的标题）。"
                        + "只返回 JSON 数组，不要输出任何其他文字，格式："
                        + "[{\"file\":\"文件名\",\"is_conversation\":true,\"title\":\"标题\"}]"));
        messages.put(new JSONObject().put("role", "user").put("content", sample));
        body.put("messages", messages);
        body.put("stream", false);
        String resp = request("POST", trimSlash(p.base) + "/chat/completions", p.key, body.toString());
        return new JSONObject(resp).getJSONArray("choices")
                .getJSONObject(0).getJSONObject("message").getString("content").trim();
    }

    /** 拉取供应商模型列表（OpenAI 兼容 GET /models）。 */
    static java.util.ArrayList<String> models(Prefs p) throws Exception {
        String resp = request("GET", trimSlash(p.base) + "/models", p.key, null);
        JSONArray data = new JSONObject(resp).getJSONArray("data");
        java.util.ArrayList<String> ids = new java.util.ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject m = data.optJSONObject(i);
            if (m != null) {
                String id = m.optString("id");
                if (!id.isEmpty()) ids.add(id);
            }
        }
        java.util.Collections.sort(ids);
        if (ids.isEmpty()) throw new Exception("接口未返回任何模型");
        return ids;
    }

    private static String request(String method, String url, String key, String body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(120000);
        conn.setRequestProperty("Authorization", "Bearer " + key);
        conn.setRequestProperty("Accept", "application/json");
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            OutputStream os = conn.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.close();
        }
        int code = conn.getResponseCode();
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String resp = readAll(in);
        conn.disconnect();
        if (code >= 400) {
            String shortBody = resp == null ? "" : resp.replaceAll("\\s+", " ");
            if (shortBody.length() > 200) shortBody = shortBody.substring(0, 200);
            throw new Exception("HTTP " + code + "：" + shortBody);
        }
        return resp;
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line);
        r.close();
        return sb.toString();
    }

    private static String trimSlash(String s) {
        String t = s == null ? "" : s.trim();
        while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
        return t;
    }
}
