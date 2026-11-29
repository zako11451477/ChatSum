package com.workbuddy.chatsum;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * 平台无关的对话识别。
 *
 * 不认平台名，只认形状：一段消息通常有「谁说的」和「说了什么」两个字段。
 * 先把所有看起来像消息的对象找出来，再按容器拆成多个对话。
 * 这样 Grok / 豆包 / Kimi / 自建平台这类没见过的导出，也能先读出来。
 */
final class Generic {

    /** 一个对话：标题 + 该对话自己的 JSON 片段 + 消息条数。 */
    static final class Piece {
        String title;
        String json;
        int messages;
    }

    private static final String[] TITLE_KEYS =
            {"title", "name", "conversation_title", "chat_title", "subject", "topic"};
    private static final String[] ROLE_KEYS =
            {"role", "sender", "from", "speaker", "author_role", "author", "participant"};
    private static final String[] TEXT_KEYS =
            {"content", "text", "message", "parts", "body", "value", "content_text", "msg"};

    private Generic() {
    }

    /** 把各种写法的角色名归一到「用户 / AI / 空」。空表示不该出现在总结里。 */
    static String normRole(String raw) {
        if (raw == null) return "";
        String r = raw.trim().toLowerCase(Locale.ROOT);
        if (r.isEmpty() || r.length() > 24) return "";
        if (r.equals("user") || r.equals("human") || r.equals("me") || r.equals("customer")
                || r.equals("prompt") || r.equals("用户")) return "用户";
        if (r.equals("assistant") || r.equals("ai") || r.equals("bot") || r.equals("model")
                || r.equals("gpt") || r.equals("chatbot") || r.equals("ai助手")) return "AI";
        if (r.equals("system") || r.equals("tool") || r.equals("function")
                || r.equals("developer") || r.equals("system_message")) return "";
        if (r.contains("user") || r.contains("human") || r.contains("客户")) return "用户";
        if (r.contains("assist") || r.contains("bot") || r.contains("gpt")
                || r.contains("model") || r.contains("claude") || r.contains("grok")) return "AI";
        return "";
    }

    /** 角色字段可能在 role / sender / author.role 里，挨个试。 */
    static String role(JSONObject m) {
        if (m == null) return "";
        for (String k : ROLE_KEYS) {
            Object v = m.opt(k);
            if (v instanceof String) {
                String r = normRole((String) v);
                if (!r.isEmpty()) return r;
            } else if (v instanceof JSONObject) {
                String r = normRole(((JSONObject) v).optString("role", ""));
                if (r.isEmpty()) r = normRole(((JSONObject) v).optString("type", ""));
                if (!r.isEmpty()) return r;
            }
        }
        return "";
    }

    /** 消息正文：字符串、parts 数组、嵌套对象都试一遍。 */
    static String text(JSONObject m) {
        if (m == null) return null;
        for (String k : TEXT_KEYS) {
            if (!m.has(k)) continue;
            String t = valueToText(m.opt(k), 0);
            if (t != null && !t.trim().isEmpty()) return t.trim();
        }
        return null;
    }

    private static String valueToText(Object v, int depth) {
        if (v == null || v == JSONObject.NULL || depth > 4) return null;
        if (v instanceof String) {
            String s = ((String) v).trim();
            return s.isEmpty() ? null : s;
        }
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < a.length(); i++) {
                Object item = a.opt(i);
                if (item instanceof JSONObject) {
                    JSONObject o = (JSONObject) item;
                    String t = valueToText(o.opt("text"), depth + 1);
                    if (t == null) t = valueToText(o.opt("content"), depth + 1);
                    if (t != null) sb.append(t).append("\n");
                    else sb.append(placeholder(o)).append("\n");
                } else {
                    String t = valueToText(item, depth + 1);
                    if (t != null) sb.append(t).append("\n");
                }
            }
            String out = sb.toString().trim();
            return out.isEmpty() ? null : out;
        }
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            for (String k : new String[]{"text", "content", "value", "body", "message", "parts"}) {
                if (!o.has(k)) continue;
                String t = valueToText(o.opt(k), depth + 1);
                if (t != null) return t;
            }
            return null;
        }
        return null;
    }

    /** 图片/语音/附件占位，避免整条消息因为非文本而消失。 */
    private static String placeholder(JSONObject o) {
        String type = (o.optString("type", "") + " " + o.optString("content_type", ""))
                .toLowerCase(Locale.ROOT);
        if (type.contains("image") || o.has("asset_pointer") || o.has("image_url")) return "[图片]";
        if (type.contains("audio") || type.contains("voice")) return "[语音]";
        if (type.contains("file") || type.contains("attachment")) return "[附件]";
        if (type.contains("tool") || type.contains("function")) return "";
        return "";
    }

    static boolean isMessage(Object o) {
        if (!(o instanceof JSONObject)) return false;
        JSONObject m = (JSONObject) o;
        if (role(m).isEmpty()) return false;
        String t = text(m);
        return t != null && !t.trim().isEmpty();
    }

    /** 数一段 JSON 里有多少条像消息的对象（有上限，防止超大文件卡住）。 */
    static int messageCount(Object root) {
        int[] budget = {6000};
        return count(root, 0, budget);
    }

    /** 字符串入口：解析失败按 0 条算。 */
    static int messageCount(String json) {
        String t = json == null ? "" : json.trim();
        if (t.isEmpty()) return 0;
        try {
            Object root = t.startsWith("[") ? new JSONArray(t) : new JSONObject(t);
            return messageCount(root);
        } catch (Exception e) {
            return 0;
        }
    }

    /** 直接渲染一段 JSON 里的全部消息，给 extractDialogue 兜底用。 */
    static String renderFromJson(String json, int maxChars) {
        String t = json == null ? "" : json.trim();
        if (t.isEmpty()) return "";
        try {
            Object root = t.startsWith("[") ? new JSONArray(t) : new JSONObject(t);
            if (root instanceof JSONObject) {
                return render(messagesIn((JSONObject) root), maxChars);
            }
            JSONArray a = (JSONArray) root;
            List<JSONObject> msgs = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                Object item = a.opt(i);
                if (isMessage(item)) msgs.add((JSONObject) item);
            }
            if (!msgs.isEmpty()) return render(msgs, maxChars);
            // 数组里装的是对话：取第一个能读出消息的
            for (int i = 0; i < a.length(); i++) {
                Object item = a.opt(i);
                if (!(item instanceof JSONObject)) continue;
                List<JSONObject> m = messagesIn((JSONObject) item);
                if (!m.isEmpty()) return render(m, maxChars);
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static int count(Object o, int depth, int[] budget) {
        if (o == null || depth > 6 || budget[0] <= 0) return 0;
        budget[0]--;
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            int n = isMessage(j) ? 1 : 0;
            Iterator<String> it = j.keys();
            while (it.hasNext()) n += count(j.opt(it.next()), depth + 1, budget);
            return n;
        }
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            int n = 0;
            for (int i = 0; i < a.length() && i < 2000; i++) n += count(a.opt(i), depth + 1, budget);
            return n;
        }
        return 0;
    }

    /** 在一个对象里找「消息数组」：元素像消息、条数最多。深度限制 3。 */
    static List<JSONObject> messagesIn(JSONObject conv) {
        List<JSONObject> best = new ArrayList<>();
        if (conv == null) return best;
        collectBest(conv, 0, best);
        return best;
    }

    private static void collectBest(JSONObject o, int depth, List<JSONObject> best) {
        if (depth > 3) return;
        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            Object v = o.opt(it.next());
            if (v instanceof JSONArray) {
                JSONArray a = (JSONArray) v;
                int hits = 0;
                for (int i = 0; i < a.length(); i++) if (isMessage(a.opt(i))) hits++;
                if (hits > best.size() && hits * 2 >= a.length()) {
                    best.clear();
                    for (int i = 0; i < a.length(); i++) {
                        Object item = a.opt(i);
                        if (item instanceof JSONObject && isMessage(item)) best.add((JSONObject) item);
                    }
                }
            } else if (v instanceof JSONObject) {
                collectBest((JSONObject) v, depth + 1, best);
            }
        }
    }

    private static String titleOf(JSONObject o, String fallback) {
        for (String k : TITLE_KEYS) {
            String t = o.optString(k, "").trim();
            if (!t.isEmpty() && t.length() <= 80) return t;
        }
        return fallback;
    }

    /**
     * 把一个 JSON 文件拆成若干对话。
     * 返回空表示「这个文件不像对话记录」，交给上层跳过。
     */
    static List<Piece> split(String json, String fallbackTitle) {
        List<Piece> out = new ArrayList<>();
        String t = json == null ? "" : json.trim();
        if (t.isEmpty()) return out;
        Object root;
        try {
            root = t.startsWith("[") ? new JSONArray(t) : new JSONObject(t);
        } catch (Exception e) {
            return out;
        }

        if (root instanceof JSONArray) {
            JSONArray arr = (JSONArray) root;
            // 情况 A：整个文件就是一条对话的消息列表
            int msgs = 0;
            for (int i = 0; i < arr.length() && i < 2000; i++) if (isMessage(arr.opt(i))) msgs++;
            if (msgs >= 2 && msgs * 2 >= Math.max(1, arr.length())) {
                out.add(piece(fallbackTitle, arr.toString(), msgs));
                return out;
            }
            // 情况 B：数组里每个元素是一个对话
            for (int i = 0; i < arr.length() && i < 500; i++) {
                Object item = arr.opt(i);
                if (!(item instanceof JSONObject)) continue;
                JSONObject c = (JSONObject) item;
                List<JSONObject> m = messagesIn(c);
                if (m.isEmpty()) {
                    // 再深一层：有些平台套了 {conversation:{...}}
                    JSONObject inner = c.optJSONObject("conversation");
                    if (inner != null) {
                        m = messagesIn(inner);
                        if (!m.isEmpty()) c = inner;
                    }
                }
                if (m.size() >= 1) {
                    out.add(piece(titleOf(c, fallbackTitle + " " + (i + 1)), c.toString(), m.size()));
                }
            }
            return out;
        }

        JSONObject o = (JSONObject) root;
        JSONArray convs = o.optJSONArray("conversations");
        if (convs == null) convs = o.optJSONArray("chats");
        if (convs == null) convs = o.optJSONArray("threads");
        if (convs != null) {
            for (int i = 0; i < convs.length() && i < 500; i++) {
                Object item = convs.opt(i);
                if (!(item instanceof JSONObject)) continue;
                JSONObject c = (JSONObject) item;
                List<JSONObject> m = messagesIn(c);
                if (m.size() >= 1) {
                    out.add(piece(titleOf(c, fallbackTitle + " " + (i + 1)), c.toString(), m.size()));
                }
            }
            if (!out.isEmpty()) return out;
        }

        // 单体对话：messages 可能在任意一层
        List<JSONObject> m = messagesIn(o);
        if (!m.isEmpty()) out.add(piece(titleOf(o, fallbackTitle), o.toString(), m.size()));
        return out;
    }

    private static Piece piece(String title, String json, int messages) {
        Piece p = new Piece();
        p.title = title == null ? "" : title.trim();
        p.json = json;
        p.messages = messages;
        return p;
    }

    /** 按时间顺序渲染成「用户：… / AI：…」，与内置格式保持一致。 */
    static String render(List<JSONObject> msgs, int maxChars) {
        StringBuilder sb = new StringBuilder();
        for (JSONObject m : msgs) {
            String who = role(m);
            if (who.isEmpty()) continue;
            String body = text(m);
            if (body == null || body.trim().isEmpty()) continue;
            sb.append(who).append("：").append(body.trim()).append("\n\n");
            if (sb.length() >= maxChars) break;
        }
        String out = sb.toString().trim();
        return out.length() > maxChars ? out.substring(0, maxChars) : out;
    }
}
