package ltd.tgwgroup.ansit;

import java.util.Map;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONObject;

/** Assembles streamed Chat Completions deltas (and non-SSE fallback bodies) into one message. */
final class LlmStream {
    private static final int MAX_CONTENT_CHARS = 2_000_000;
    private static final int MAX_TOOL_ARGUMENT_CHARS = 64_000;

    private static final class ToolAcc {
        final StringBuilder id = new StringBuilder();
        String type = "function";
        final StringBuilder name = new StringBuilder();
        final StringBuilder arguments = new StringBuilder();
    }

    private final StringBuilder reasoning = new StringBuilder();
    private final StringBuilder content = new StringBuilder();
    private final StringBuilder refusal = new StringBuilder();
    private final JSONArray reasoningDetails = new JSONArray();
    private final TreeMap<Integer, ToolAcc> tools = new TreeMap<>();
    private boolean done;

    boolean done() { return done; }
    boolean hasVisibleText() { return reasoning.length() > 0 || content.length() > 0; }

    String reasoningText() { return reasoning.toString(); }
    String contentText() { return content.toString(); }

    void acceptLine(String line) throws LlmCall.Failure {
        if (line == null) return;
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.startsWith(":")) return;
        if (!trimmed.startsWith("data:")) return;
        String payload = trimmed.substring(5).trim();
        if (payload.isEmpty()) return;
        if ("[DONE]".equals(payload)) { done = true; return; }
        try { absorbRoot(new JSONObject(payload)); }
        catch (org.json.JSONException ignored) { /* Ignore provider keep-alive pings or non-JSON frames. */ }
    }

    void acceptNonStreamResponse(JSONObject response) throws LlmCall.Failure {
        absorbRoot(response);
        done = true;
    }

    private void absorbRoot(JSONObject root) throws LlmCall.Failure {
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            if (root.has("error")) throw new LlmCall.Failure("模型接口流式返回错误，请稍后重试或检查模型配置");
            return;
        }
        for (int i = 0; i < choices.length(); i++) {
            JSONObject choice = choices.optJSONObject(i);
            if (choice == null) continue;
            JSONObject delta = choice.optJSONObject("delta");
            if (delta == null) delta = choice.optJSONObject("message");
            if (delta != null) absorbDelta(delta);
        }
    }

    private void absorbDelta(JSONObject delta) {
        String r = stringValue(delta.opt("reasoning_content"));
        if (r.isEmpty()) r = stringValue(delta.opt("reasoning"));
        appendRolling(reasoning, r, LlmCall.MAX_REASONING_CHARS);
        appendCapped(content, contentPart(delta.opt("content")), MAX_CONTENT_CHARS);
        appendCapped(refusal, stringValue(delta.opt("refusal")), MAX_CONTENT_CHARS);
        JSONArray details = delta.optJSONArray("reasoning_details");
        if (details != null) {
            for (int i = 0; i < details.length() && reasoningDetails.length() < 200; i++)
                reasoningDetails.put(details.opt(i));
        }
        JSONArray calls = delta.optJSONArray("tool_calls");
        if (calls != null) {
            for (int i = 0; i < calls.length(); i++) {
                JSONObject call = calls.optJSONObject(i);
                if (call == null) continue;
                int index = call.has("index") ? call.optInt("index", i) : i;
                ToolAcc acc = tools.computeIfAbsent(index, ignored -> new ToolAcc());
                String id = stringValue(call.opt("id"));
                if (acc.id.length() == 0 && !id.isEmpty()) acc.id.append(id);
                String type = stringValue(call.opt("type"));
                if (!type.isEmpty()) acc.type = type;
                JSONObject function = call.optJSONObject("function");
                if (function != null) {
                    String name = stringValue(function.opt("name"));
                    if (!name.isEmpty() && (acc.name.length() == 0 || acc.name.indexOf(name) < 0)) acc.name.append(name);
                    appendCapped(acc.arguments, stringValue(function.opt("arguments")), MAX_TOOL_ARGUMENT_CHARS);
                }
            }
        }
    }

    JSONObject toMessage() throws Exception {
        JSONObject message = new JSONObject().put("role", "assistant");
        if (content.length() > 0) message.put("content", content.toString());
        else if (refusal.length() > 0) message.put("content", refusal.toString());
        else message.put("content", JSONObject.NULL);
        if (reasoning.length() > 0) message.put("reasoning_content", reasoning.toString());
        if (reasoningDetails.length() > 0) message.put("reasoning_details", new JSONArray(reasoningDetails.toString()));
        if (!tools.isEmpty()) {
            JSONArray array = new JSONArray();
            for (Map.Entry<Integer, ToolAcc> entry : tools.entrySet()) {
                ToolAcc acc = entry.getValue();
                JSONObject function = new JSONObject().put("name", acc.name.toString())
                    .put("arguments", acc.arguments.toString());
                array.put(new JSONObject().put("id", acc.id.toString()).put("type", acc.type).put("function", function));
            }
            message.put("tool_calls", array);
        }
        return message;
    }

    private static String contentPart(Object value) {
        if (value instanceof String text) return text;
        if (value instanceof JSONArray parts) {
            StringBuilder joined = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part != null) joined.append(stringValue(part.opt("text")));
            }
            return joined.toString();
        }
        return "";
    }

    private static String stringValue(Object value) {
        return value instanceof String text ? text : "";
    }

    private static void appendCapped(StringBuilder target, String addition, int maxChars) {
        if (addition == null || addition.isEmpty() || target.length() >= maxChars) return;
        int room = maxChars - target.length();
        target.append(addition, 0, Math.min(room, addition.length()));
    }

    /** Keeps the newest reasoning characters so the live tail never freezes on long thoughts. */
    private static void appendRolling(StringBuilder target, String addition, int maxChars) {
        if (addition == null || addition.isEmpty()) return;
        target.append(addition);
        int overflow = target.length() - maxChars;
        if (overflow > 0) target.delete(0, overflow);
    }
}
