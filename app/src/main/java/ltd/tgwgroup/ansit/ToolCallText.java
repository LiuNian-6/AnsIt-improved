package ltd.tgwgroup.ansit;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Handles models that emit tool invocations as plain text in {@code content} instead of (or alongside)
 * native {@code tool_calls}: Qwen/DeepSeek {@code <tool_call>}, Anthropic {@code <function_calls>/<invoke>},
 * DeepSeek {@code <｜tool▁call▁begin｜>} special tokens, Kimi {@code <|tool_call_begin|>} tokens, and bare
 * tool JSON objects. Extracted calls can be executed like native ones; markup is never shown to the user.
 */
final class ToolCallText {
    private ToolCallText() { }

    static final class Call {
        final String name;
        final String argumentsJson;
        Call(String name, String argumentsJson) { this.name = name; this.argumentsJson = argumentsJson; }
    }
    static final class Parsed {
        final String text;
        final List<Call> calls;
        final boolean hadMarkup;
        Parsed(String text, List<Call> calls, boolean hadMarkup) { this.text = text; this.calls = calls; this.hadMarkup = hadMarkup; }
        JSONArray toToolCalls(int round) {
            JSONArray array = new JSONArray();
            for (int i = 0; i < calls.size(); i++) {
                Call call = calls.get(i);
                try {
                    String id = "call_txt_" + round + "_" + i + "_" + Integer.toHexString((call.name + call.argumentsJson + i).hashCode());
                    array.put(new JSONObject().put("id", id).put("type", "function")
                        .put("function", new JSONObject().put("name", call.name).put("arguments", call.argumentsJson)));
                } catch (org.json.JSONException ignored) { }
            }
            return array;
        }
    }

    private static final class Marker {
        final String open, close;
        Marker(String open, String close) { this.open = open; this.close = close; }
    }
    private static final Marker[] MARKERS = {
        new Marker("<tool_calls", "</tool_calls>"),
        new Marker("<tool_call", "</tool_call>"),
        new Marker("<function_calls", "</function_calls>"),
        new Marker("<function_call", "</function_call>"),
        new Marker("<｜tool▁calls▁begin｜>", "<｜tool▁calls▁end｜>"),
        new Marker("<｜tool▁call▁begin｜>", "<｜tool▁call▁end｜>"),
        new Marker("<|tool_calls_section_begin|>", "<|tool_calls_section_end|>"),
        new Marker("<|tool_call_begin|>", "<|tool_call_end|>"),
        new Marker("[TOOL_CALL]", "[/TOOL_CALL]"),
    };
    private static final String[] STRAY_TAGS = {
        "</tool_call>", "</tool_calls>", "</function_call>", "</function_calls>",
        "<｜tool▁calls▁begin｜>", "<｜tool▁calls▁end｜>", "<｜tool▁call▁begin｜>", "<｜tool▁call▁end｜>",
        "<｜tool▁sep｜>", "<|tool_calls_section_begin|>", "<|tool_calls_section_end|>",
        "<|tool_call_begin|>", "<|tool_call_end|>", "[TOOL_CALL]", "[/TOOL_CALL]", "<|python_tag|>",
    };
    private static final String[] OPENING_PREFIXES = {
        "<tool_call", "<tool_calls", "<function_call", "<function_calls", "<invoke",
        "<｜tool▁call", "<｜tool▁calls", "<|tool_call", "<|tool_calls", "[TOOL_CALL",
    };
    private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z_][A-Za-z0-9_.:-]{0,63}");
    private static final Pattern PYTHON_CALL = Pattern.compile("(?s)^\\s*(?:function\\s+)?([A-Za-z_][A-Za-z0-9_.]{0,63})\\s*\\((.*)\\)\\s*;?\\s*$");
    private static final Pattern NAME_THEN_JSON = Pattern.compile("(?s)^([A-Za-z_][A-Za-z0-9_.]{0,63})\\s*[:\\n]\\s*(\\{.*\\})\\s*$");
    private static final Pattern INVOKE_NAME = Pattern.compile("<invoke\\s+[^>]*name\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>");
    private static final Pattern INVOKE_PARAM = Pattern.compile("(?s)<parameter\\s+[^>]*name\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</parameter\\s*>");
    private static final Pattern PY_QUERY = Pattern.compile("query\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");

    /** Removes tool-call markup (including unclosed tail blocks during streaming) from answer text. */
    static String strip(String content) { return stripAngleTags(parse(content).text); }

    private static String normalizeBrackets(String value) {
        return value.replace("&lt;", "<").replace("&gt;", ">").replace("&#60;", "<").replace("&#62;", ">")
            .replace('＜', '<').replace('＞', '>');
    }

    static Parsed parse(String content) {
        // Normalize bracket entities/full-width forms up front so escaped tool blocks are recognized as blocks.
        String raw = normalizeBrackets(content == null ? "" : content);
        StringBuilder clean = new StringBuilder(raw.length());
        List<Call> calls = new ArrayList<>();
        boolean blockMatched = false;
        int pos = 0;
        while (pos < raw.length()) {
            int next = -1, bodyStart = -1;
            Marker hit = null;
            for (Marker marker : MARKERS) {
                int idx = findTagOpen(raw, marker.open, pos);
                if (idx >= 0 && (next < 0 || idx < next)) {
                    next = idx; hit = marker;
                    bodyStart = tagBodyStart(raw, marker.open, idx);
                }
            }
            int invokeIdx = raw.indexOf("<invoke", pos);
            boolean isInvoke = false;
            if (invokeIdx >= 0 && (next < 0 || invokeIdx < next)) {
                next = invokeIdx; isInvoke = true; hit = null;
                int gt = raw.indexOf('>', invokeIdx + 7);
                bodyStart = gt < 0 ? raw.length() : gt + 1;
            }
            if (next < 0) { clean.append(raw, pos, raw.length()); break; }
            clean.append(raw, pos, next);
            blockMatched = true;
            String openTag = raw.substring(next, bodyStart);
            if (openTag.endsWith("/>") || openTag.trim().endsWith("/>")) {
                // Self-closing tag such as <tool_calls/> must not swallow following answer text.
                pos = bodyStart;
                continue;
            }
            String[] closeCandidates = closeCandidates(isInvoke ? "</invoke>" : hit.close);
            int closeIdx = -1, closeEnd = 0;
            for (String candidate : closeCandidates) {
                int endPos = closeTagEnd(raw, candidate, bodyStart);
                if (endPos >= 0) {
                    int startPos = endPos - candidate.length();
                    // Find actual start by lastIndexOf before endPos to handle internal spacing safely.
                    startPos = raw.lastIndexOf(candidate.substring(0, candidate.length() - 1), endPos - 1);
                    if (closeIdx < 0 || startPos < closeIdx) { closeIdx = startPos; closeEnd = endPos; }
                }
            }
            String body;
            if (closeIdx < 0) {
                body = raw.substring(bodyStart);
                pos = raw.length();
            } else {
                body = raw.substring(bodyStart, closeIdx);
                pos = closeEnd;
            }
            boolean isWrapper = !isInvoke && (hit.open.equals("<tool_calls") || hit.open.equals("<function_calls")
                || hit.open.equals("<｜tool▁calls▁begin｜>") || hit.open.equals("<|tool_calls_section_begin|>"));
            if (isInvoke) {
                extractInvoke(openTag, body, calls);
            } else if (isWrapper) {
                Parsed nested = parse(body);
                calls.addAll(nested.calls);
                if (nested.calls.isEmpty()) extractLooseItems(body, calls);
            } else {
                extractLooseItems(body, calls);
            }
        }
        String strayCleaned = removeStrayTags(clean.toString());
        int beforeBare = calls.size();
        String visible = stripBareJsonCalls(strayCleaned, calls);
        boolean bareChanged = calls.size() > beforeBare;
        visible = hidePartialTailTag(visible);
        return new Parsed(visible.trim(), calls, blockMatched || bareChanged || !strayCleaned.equals(clean.toString()));
    }

    private static int tagBodyStart(String raw, String openPrefix, int idx) {
        if (openPrefix.endsWith(">")) return idx + openPrefix.length();
        int gt = raw.indexOf('>', idx + openPrefix.length());
        return gt < 0 ? raw.length() : gt + 1;
    }

    private static int findTagOpen(String raw, String openPrefix, int from) {
        if (openPrefix.endsWith(">")) return raw.indexOf(openPrefix, from);
        int idx = raw.indexOf(openPrefix, from);
        while (idx >= 0) {
            int after = idx + openPrefix.length();
            // Must be followed by '>', '/', or whitespace so "<tool_call" does not match "<tool_calls".
            if (after < raw.length()) {
                char c = raw.charAt(after);
                if (c == '>' || c == '/' || Character.isWhitespace(c) || Character.isSpaceChar(c)) return idx;
            }
            idx = raw.indexOf(openPrefix, idx + 1);
        }
        return -1;
    }

    private static String[] closeCandidates(String closeTag) {
        if (closeTag.equals("</tool_call>")) return new String[]{"</tool_call>", "</tool_calls>"};
        if (closeTag.equals("</tool_calls>")) return new String[]{"</tool_calls>", "</tool_call>"};
        if (closeTag.equals("</function_call>")) return new String[]{"</function_call>", "</function_calls>"};
        if (closeTag.equals("</function_calls>")) return new String[]{"</function_calls>", "</function_call>"};
        return new String[]{closeTag};
    }

    /** Finds closing tag position allowing optional spaces before '>', e.g. "</tool_calls >". */
    private static int closeTagEnd(String raw, String candidate, int from) {
        String bare = candidate.substring(0, candidate.length() - 1); // drop '>'
        int idx = raw.indexOf(bare, from);
        while (idx >= 0) {
            int p = idx + bare.length();
            while (p < raw.length() && raw.charAt(p) == ' ') p++;
            if (p < raw.length() && raw.charAt(p) == '>') return p + 1;
            idx = raw.indexOf(bare, idx + 1);
        }
        return -1;
    }

    private static String hidePartialTailTag(String text) {
        int cut = -1;
        for (String prefix : OPENING_PREFIXES) {
            for (int keep = 1; keep <= prefix.length(); keep++) {
                int idx = text.lastIndexOf(prefix.substring(0, keep));
                if (idx >= 0 && idx + keep == text.length() && (cut < 0 || idx < cut)) cut = idx;
            }
        }
        for (String close : new String[]{"</tool_call", "</tool_calls", "</function_call", "</function_calls"}) {
            for (int keep = 2; keep < close.length(); keep++) {
                int idx = text.lastIndexOf(close.substring(0, keep));
                if (idx >= 0 && idx + keep == text.length() && (cut < 0 || idx < cut)) cut = idx;
            }
        }
        return cut >= 0 ? text.substring(0, cut).stripTrailing() : text;
    }

    private static String removeStrayTags(String text) {
        String value = text;
        for (String tag : STRAY_TAGS) {
            if (value.contains(tag)) value = value.replace(tag, "");
        }
        return value;
    }

    private static void extractLooseItems(String body, List<Call> calls) {
        String cleaned = stripFences(body).trim();
        if (cleaned.isEmpty()) return;
        if (cleaned.contains("<｜tool▁sep｜>")) {
            int sep = cleaned.indexOf("<｜tool▁sep｜>");
            String after = cleaned.substring(sep + "<｜tool▁sep｜>".length()).trim();
            String firstLine = after.split("\\R", 2)[0].trim();
            String rest = after.length() > firstLine.length() ? stripFences(after.substring(firstLine.length())).trim() : "";
            Call call = callFromParts(cleanFunctionName(firstLine), rest);
            if (call != null) calls.add(call);
            return;
        }
        if (cleaned.contains("<|tool_call_argument_begin|>")) {
            int sep = cleaned.indexOf("<|tool_call_argument_begin|>");
            String name = cleanFunctionName(cleaned.substring(0, sep));
            String rest = stripFences(cleaned.substring(sep + "<|tool_call_argument_begin|>".length())).trim();
            Call call = callFromParts(name, rest);
            if (call != null) calls.add(call);
            return;
        }
        int before = calls.size();
        if (extractJsonAny(cleaned, calls) && calls.size() > before) return;
        Matcher named = NAME_THEN_JSON.matcher(stripTrailingComma(cleaned));
        if (named.matches()) {
            Call call = callFromParts(cleanFunctionName(named.group(1)), named.group(2));
            if (call != null) { calls.add(call); return; }
        }
        Matcher pm = PYTHON_CALL.matcher(stripTrailingComma(cleaned));
        if (pm.matches()) {
            Call call = fromPythonMatch(pm);
            if (call != null) { calls.add(call); return; }
        }
        // Multiple calls separated by lines.
        for (String line : cleaned.split("\\R")) {
            String part = stripTrailingComma(line.trim());
            if (part.isEmpty() || part.startsWith("//") || part.equals("{") || part.equals("}")) continue;
            int mark = calls.size();
            if (extractJsonAny(part, calls) && calls.size() > mark) continue;
            Matcher lineCall = PYTHON_CALL.matcher(part);
            if (lineCall.matches()) {
                Call call = fromPythonMatch(lineCall);
                if (call != null) calls.add(call);
            }
        }
    }

    private static Call fromPythonMatch(Matcher pm) {
        String name = cleanFunctionName(pm.group(1));
        if (!isValidName(name)) return null;
        String inner = stripFences(pm.group(2)).trim();
        if (inner.startsWith("{")) return callFromParts(name, inner);
        Matcher qm = PY_QUERY.matcher(inner);
        if (qm.find()) {
            String q = qm.group(1) != null ? qm.group(1) : qm.group(2);
            return callFromParts(name, safeQueryJson(q));
        }
        if (!inner.isEmpty() && "web_search".equals(name)) return callFromParts(name, safeQueryJson(inner.replaceAll("^[\"']|[\"']$", "")));
        return null;
    }

    private static String safeQueryJson(String query) {
        try { return new JSONObject().put("query", query).toString(); }
        catch (Exception ignored) { return "{}"; }
    }

    private static void extractInvoke(String openTag, String body, List<Call> calls) {
        Matcher m = INVOKE_NAME.matcher(openTag);
        if (!m.find()) return;
        String name = cleanFunctionName(m.group(1));
        if (!isValidName(name)) return;
        JSONObject args = new JSONObject();
        Matcher pm = INVOKE_PARAM.matcher(body);
        boolean any = false;
        try {
            while (pm.find()) {
                any = true;
                String key = pm.group(1), value = pm.group(2).trim();
                try { args.put(key, new JSONObject("{\"v\":" + value + "}").get("v")); }
                catch (Exception notJsonLiteral) { args.put(key, value); }
            }
            if (!any && !body.trim().isEmpty()) args.put("query", body.trim());
        } catch (org.json.JSONException ignored) { }
        calls.add(new Call(name, args.toString()));
    }

    private static String stripBareJsonCalls(String text, List<Call> calls) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return "";
        int beforeWhole = calls.size();
        if (extractJsonAny(trimmed, calls) && calls.size() > beforeWhole) return "";
        if (!trimmed.contains("\n") && !trimmed.contains("\r")) return text;
        StringBuilder out = new StringBuilder(text.length());
        for (String line : text.split("\\R", -1)) {
            String t = line.trim();
            int before = calls.size();
            if (t.startsWith("{") && extractJsonAny(t, calls) && calls.size() > before) continue;
            out.append(line).append('\n');
        }
        if (out.length() > 0) out.setLength(out.length() - 1);
        return out.toString();
    }

    private static boolean extractJsonAny(String text, List<Call> out) {
        String s = stripTrailingComma(text.trim());
        if ((!s.startsWith("{") && !s.startsWith("[")) || s.length() > 128_000) return false;
        try {
            if (s.startsWith("{")) {
                JSONObject obj = new JSONObject(s);
                boolean found = addToolObject(obj, out);
                JSONArray many = obj.optJSONArray("tool_calls");
                if (many != null) {
                    for (int i = 0; i < many.length(); i++) {
                        JSONObject item = many.optJSONObject(i);
                        if (item != null) found |= addToolObject(item, out);
                    }
                }
                return found;
            }
            JSONArray arr = new JSONArray(s);
            boolean found = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item != null) found |= addToolObject(item, out);
            }
            return found;
        } catch (Exception ignored) { return false; }
    }

    private static boolean addToolObject(JSONObject obj, List<Call> out) {
        boolean hasToolShape = obj.has("name") || obj.optJSONObject("function") != null;
        boolean hasArgs = obj.has("arguments") || obj.has("parameters") || obj.optJSONObject("function") != null;
        if (!hasToolShape || !hasArgs) return false;
        Call call = fromToolObject(obj);
        if (call != null) { out.add(call); return true; }
        return false;
    }

    private static Call fromToolObject(JSONObject obj) {
        JSONObject fn = obj.optJSONObject("function");
        if (fn != null) {
            Object rawArgs = fn.opt("arguments");
            if (rawArgs == null) rawArgs = fn.opt("parameters");
            return callFromParts(fn.optString("name", ""), rawArgs);
        }
        Object rawArgs = obj.opt("arguments");
        if (rawArgs == null) rawArgs = obj.opt("parameters");
        if (rawArgs == null && obj.has("query")) rawArgs = obj;
        return callFromParts(obj.optString("name", ""), rawArgs);
    }

    private static Call callFromParts(String rawName, Object rawArgs) {
        String name = cleanFunctionName(rawName);
        if (!isValidName(name)) return null;
        String args;
        if (rawArgs instanceof JSONObject) args = rawArgs.toString();
        else if (rawArgs instanceof String s && !s.isBlank()) {
            String trimmed = stripFences(s).trim();
            if (trimmed.startsWith("{")) {
                try { args = new JSONObject(trimmed).toString(); }
                catch (Exception invalid) { args = safeQueryJson(trimmed); }
            } else args = "web_search".equals(name) ? safeQueryJson(trimmed) : new JSONObject().toString();
        } else args = new JSONObject().toString();
        return new Call(name, args);
    }

    private static String cleanFunctionName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.startsWith("function.")) name = name.substring("function.".length()).trim();
        else if (name.startsWith("function ")) name = name.substring("function".length()).trim();
        while (name.startsWith(".") || name.startsWith(":")) name = name.substring(1).trim();
        int bracket = name.indexOf('(');
        if (bracket >= 0) name = name.substring(0, bracket).trim();
        if (name.startsWith("functions.")) name = name.substring("functions.".length());
        name = name.replaceAll(":\\d+$", "").trim();
        return name;
    }

    private static boolean isValidName(String name) { return name != null && NAME_PATTERN.matcher(name).matches(); }

    private static String stripFences(String value) {
        String s = value == null ? "" : value.trim();
        if (s.startsWith("```")) {
            int nl = s.indexOf('\n');
            if (nl >= 0) s = s.substring(nl + 1).trim();
            else s = s.substring(3).trim();
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3).trim();
        }
        return s;
    }

    private static String stripTrailingComma(String value) {
        String s = value.trim();
        if (s.endsWith(",")) s = s.substring(0, s.length() - 1).trim();
        return s;
    }

    /**
     * Hard fallback filter requested for models that still emit raw angle-bracket tags:
     * removes every tag-like &lt;...&gt; token (attributes, self-closing, full-width ＜＞, HTML entities).
     * Content inside non-tool tags such as &lt;answer&gt;...&lt;/answer&gt; is kept (only the tags are stripped);
     * tool/function blocks and their bodies are removed. Plain math like "a &lt; b" or "x&lt;5" is preserved.
     */
    static String stripAngleTags(String input) {
        if (input == null || input.isEmpty()) return input == null ? "" : input;
        String s = input.replace("&lt;", "<").replace("&gt;", ">").replace("&#60;", "<").replace("&#62;", ">");
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != '<' && c != '＜') { out.append(c); i++; continue; }
            if (i + 1 >= s.length() || !isTagStartChar(s.charAt(i + 1))) {
                out.append(c); i++; continue;
            }
            // Tag-like '<'. Scan for its closing '>' without crossing into another '<'.
            int end = -1;
            for (int j = i + 1; j < s.length() && j - i <= 2000; j++) {
                char cj = s.charAt(j);
                if (cj == '>' || cj == '＞') { end = j; break; }
                if (cj == '<' || cj == '＜') break;
            }
            if (end < 0) {
                String tail = s.substring(i + 1, Math.min(s.length(), i + 16)).toLowerCase(java.util.Locale.ROOT);
                if (tail.startsWith("tool") || tail.startsWith("/tool") || tail.startsWith("function") || tail.startsWith("｜tool")) {
                    // Unclosed tool tag with no '>' anywhere ahead: drop the tool tag tail entirely.
                    break;
                }
                // Stray '<' that never closes: drop just the bracket, keep readable text after it.
                i++;
                continue;
            }
            i = end + 1;
        }
        return out.toString();
    }

    private static boolean isTagStartChar(char c) {
        return Character.isLetter(c) || c == '/' || c == '!' || c == '?' || c == '|' || c == '｜';
    }

    /** Cleans reasoning text for live thinking display as well. */
    static String cleanReasoning(String reasoning) {
        if (reasoning == null || reasoning.isEmpty()) return "";
        return stripAngleTags(reasoning).trim();
    }
}