package ltd.tgwgroup.ansit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class ToolCallTextTest {
    private static final String MODEL_KEY = "test-model-key", SEARCH_KEY = "test-search-key";
    private static final String LT = String.valueOf('<');

    private static String tag(String name) { return LT + name + ">"; }
    private static String closeTag(String name) { return LT + "/" + name + ">"; }

    private static String envelope(JSONObject message) throws Exception {
        return new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("message", message))).toString();
    }

    private static String chunk(String content) throws Exception {
        return "data: " + new JSONObject().put("choices",
            new JSONArray().put(new JSONObject().put("delta", new JSONObject().put("content", content)))).toString() + "\n\n";
    }

    @Test public void stripsQwenDeepSeekKimiAndAnthropicMarkupFromAnswerText() throws Exception {
        String qwen = "1.B  2.C\n" + tag("tool_call") + "\n{\"name\": \"web_search\", \"arguments\": {\"query\": \"汇率\"}}\n" + closeTag("tool_call");
        assertEquals("1.B  2.C", LlmCall.splitReasoning(qwen, "").answer());

        String deepseek = tag("｜tool▁calls▁begin｜") + tag("｜tool▁call▁begin｜")
            + "function<｜tool▁sep｜>web_search\n```json\n{\"query\":\"春节\"}\n```"
            + tag("｜tool▁call▁end｜") + tag("｜tool▁calls▁end｜");
        ToolCallText.Parsed ds = ToolCallText.parse(deepseek);
        assertEquals("", ds.text);
        assertEquals(1, ds.calls.size());
        assertEquals("web_search", ds.calls.get(0).name);
        assertEquals("春节", new JSONObject(ds.calls.get(0).argumentsJson).getString("query"));

        String kimi = tag("|tool_calls_section_begin|") + tag("|tool_call_begin|")
            + "functions.web_search:0<|tool_call_argument_begin|>{\"query\":\"天气\"}"
            + tag("|tool_call_end|") + tag("|tool_calls_section_end|");
        ToolCallText.Parsed km = ToolCallText.parse(kimi);
        assertEquals("", km.text);
        assertEquals(1, km.calls.size());
        assertEquals("web_search", km.calls.get(0).name);

        String anthropic = "答案A" + tag("function_calls")
            + LT + "invoke name=\"web_search\">"
            + LT + "parameter name=\"query\">最新汇率" + closeTag("parameter")
            + closeTag("invoke") + closeTag("function_calls") + "答案B";
        ToolCallText.Parsed an = ToolCallText.parse(anthropic);
        assertEquals("答案A答案B", an.text);
        assertEquals(1, an.calls.size());
        assertEquals("最新汇率", new JSONObject(an.calls.get(0).argumentsJson).getString("query"));
    }

    @Test public void bareToolJsonAndUnclosedToolTagsAreRemovedWithoutTouchingNormalText() {
        String bare = "先给结论：选 B。\n{\"name\":\"web_search\",\"arguments\":{\"query\":\"测试\"}}\n";
        ToolCallText.Parsed bareParsed = ToolCallText.parse(bare);
        assertEquals("先给结论：选 B。", bareParsed.text);
        assertEquals(1, bareParsed.calls.size());

        String unclosed = "正在分析\n" + tag("tool_call") + "{\"name\":\"web_search\",\"arguments\":{\"query\":\"半截";
        ToolCallText.Parsed unclosedParsed = ToolCallText.parse(unclosed);
        assertEquals("正在分析", unclosedParsed.text);

        String partialStream = "1.A " + LT + "tool_c";
        assertEquals("1.A", LlmCall.splitReasoning(partialStream, "").answer());

        String strayClose = "答案是 42" + closeTag("tool_call") + "。";
        assertEquals("答案是 42。", LlmCall.splitReasoning(strayClose, "").answer());

        String normal = "公式：f(x)=x^2，JSON 示例 {\"name\":\"Tom\",\"age\":18}";
        assertEquals(normal, LlmCall.splitReasoning(normal, "").answer());
    }

    @Test public void textEmbeddedQwenToolCallExecutesRealSearchAndReturnsPureAnswer() throws Exception {
        try (MockWebServer model = new MockWebServer(); MockWebServer search = new MockWebServer()) {
            String markup = tag("tool_call") + "\n{\"name\":\"web_search\",\"arguments\":{\"query\":\"2026 春节安排\"}}\n" + closeTag("tool_call");
            model.enqueue(new MockResponse().setBody(envelope(new JSONObject().put("role", "assistant").put("content", markup))));
            model.enqueue(new MockResponse().setBody(envelope(new JSONObject().put("role", "assistant").put("content", "最终答案：除夕放假"))));
            search.enqueue(new MockResponse().setBody("{\"results\":[{\"title\":\"官方\",\"url\":\"https://example.com\",\"summary\":\"假期安排\",\"content\":\"\"}]}"));
            model.start(); search.start();

            LlmCall call = new LlmCall();
            LlmCall.Result result = call.answerDetailed(
                new ApiConfig(model.url("/v1").toString(), MODEL_KEY, "vision"),
                new DeepSeekSearch(call, SEARCH_KEY, search.url("/search").toString()), "frame", Collections.emptyList());

            assertEquals("最终答案：除夕放假", result.answer());
            assertEquals(1, search.getRequestCount());
            assertEquals("2026 春节安排", new JSONObject(search.takeRequest(2, TimeUnit.SECONDS).getBody().readUtf8()).getString("query"));
            model.takeRequest(2, TimeUnit.SECONDS);
            JSONObject second = new JSONObject(model.takeRequest(2, TimeUnit.SECONDS).getBody().readUtf8());
            JSONArray messages = second.getJSONArray("messages");
            JSONObject assistant = messages.getJSONObject(2);
            JSONObject toolMsg = messages.getJSONObject(3);
            String toolCallId = assistant.getJSONArray("tool_calls").getJSONObject(0).getString("id");
            assertEquals(toolCallId, toolMsg.getString("tool_call_id"));
            assertFalse(toolMsg.getString("content").isEmpty());
        }
    }

    @Test public void textToolCallWhenSearchDisabledReturnsCleanAnswerWithoutTagsOrJson() throws Exception {
        try (MockWebServer model = new MockWebServer()) {
            String mixed = "1.B  2.D\n" + tag("tool_call") + "{\"name\":\"web_search\",\"arguments\":{\"query\":\"多余查询\"}}" + closeTag("tool_call");
            model.enqueue(new MockResponse().setBody(envelope(new JSONObject().put("role", "assistant").put("content", mixed))));
            model.start();
            LlmCall call = new LlmCall();
            String answer = call.answerImage(new ApiConfig(model.url("/v1").toString(), MODEL_KEY, "vision"), "frame");
            assertEquals("1.B  2.D", answer);
            assertEquals(1, model.getRequestCount());
        }
    }

    @Test public void streamedToolMarkupSplitAcrossChunksNeverAppearsInLiveOrFinalAnswer() throws Exception {
        try (MockWebServer model = new MockWebServer(); MockWebServer search = new MockWebServer()) {
            String sse1 = chunk(LT + "tool_") + chunk("call" + ">")
                + chunk("{\"name\":\"web_search\",\"arguments\":{\"query\":\"abc\"}}")
                + chunk(closeTag("tool_call")) + "data: [DONE]\n\n";
            model.enqueue(new MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sse1));
            model.enqueue(new MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(chunk("核对后答案是 ") + chunk("D") + "data: [DONE]\n\n"));
            search.enqueue(new MockResponse().setBody("{\"results\":[{\"title\":\"T\",\"url\":\"https://e.com\",\"summary\":\"S\",\"content\":\"\"}]}"));
            model.start(); search.start();

            List<String> liveAnswers = Collections.synchronizedList(new ArrayList<>());
            LlmCall call = new LlmCall();
            LlmCall.Result result = call.answerDetailed(
                new ApiConfig(model.url("/v1").toString(), MODEL_KEY, "vision"),
                new DeepSeekSearch(call, SEARCH_KEY, search.url("/search").toString()), "frame", Collections.emptyList(),
                (thinking, answer) -> liveAnswers.add(answer));

            assertEquals("核对后答案是 D", result.answer());
            assertEquals("核对后答案是 D", liveAnswers.get(liveAnswers.size() - 1));
            for (String update : liveAnswers) {
                assertFalse(update.contains("tool_call"));
                assertFalse(update.contains("tool_"));
                assertFalse(update.contains("arguments"));
                assertFalse(update.contains("\"query\""));
            }
            assertEquals(1, search.getRequestCount());
        }
    }

    @Test public void unparseableToolMarkupAloneTriggersPlainTextRetryInsteadOfShowingGarbage() throws Exception {
        try (MockWebServer model = new MockWebServer()) {
            model.enqueue(new MockResponse().setBody(envelope(new JSONObject().put("role", "assistant")
                .put("content", tag("tool_call") + "{broken json with no name" + closeTag("tool_call")))));
            model.enqueue(new MockResponse().setBody(envelope(new JSONObject().put("role", "assistant").put("content", "1.C"))));
            model.start();
            LlmCall call = new LlmCall();
            String answer = call.answerImage(new ApiConfig(model.url("/v1").toString(), MODEL_KEY, "vision"), "frame",
                new DeepSeekSearch(call, SEARCH_KEY, "http://127.0.0.1:1/unused"));
            assertEquals("1.C", answer);
            assertEquals(2, model.getRequestCount());
        }
    }

    @Test public void hardAngleBracketFilterRemovesAllToolTagVariantsAndKeepsInnerAnswerText() {
        // Self-closing tag must not swallow subsequent text.
        String selfClosing = "答案：A\n" + tag("tool_calls/").substring(0, tag("tool_calls/").length() - 1) + "/>";
        assertEquals("答案：A", LlmCall.splitReasoning("答案：A\n<tool_calls/>", "").answer());
        assertEquals("答案：A", LlmCall.splitReasoning("答案：A\n" + LT + "tool_calls/>", "").answer());

        // Attributes + mismatched plural open / singular close + space before close bracket.
        String attr = "选 B" + LT + "tool_calls id=\"1\">{\"query\":\"x\"}" + LT + "/tool_calls > 说明：无";
        assertEquals("选 B 说明：无", LlmCall.splitReasoning(attr, "").answer());

        // HTML-escaped angle brackets and full-width brackets.
        String escaped = "答案 C &lt;tool_calls&gt;{\"a\":1}&lt;/tool_calls&gt;";
        assertEquals("答案 C", LlmCall.splitReasoning(escaped, "").answer());
        String fullWidth = "答案 D ＜tool_calls＞secret＜/tool_calls＞";
        assertEquals("答案 D", LlmCall.splitReasoning(fullWidth, "").answer());

        // Unclosed tool tag with no '>' at all.
        String noGt = "答案 E\n" + LT + "tool_calls\n{\"name\":\"web_search\",\"arguments\":{\"query\":\"abc\"}}";
        assertEquals("答案 E", LlmCall.splitReasoning(noGt, "").answer());

        // Generic answer wrapper tags are removed while their inner answer text survives.
        assertEquals("1.B  2.D", LlmCall.splitReasoning(tag("answer") + "1.B  2.D" + closeTag("answer"), "").answer());

        // Unknown tags like <tool_calls_extra> still have their brackets/tags removed.
        String unknown = LlmCall.splitReasoning("值 " + LT + "tool_calls_extra>2" + closeTag("tool_calls_extra"), "").answer();
        assertFalse(unknown.contains("<"));

        // Math inequalities without tag-like start are preserved.
        assertEquals("条件 a < b 且 x<5", LlmCall.splitReasoning("条件 a < b 且 x<5", "").answer());

        // Reasoning text also gets angle-bracket tool markup cleaned for live display.
        LlmCall.Result r = LlmCall.splitReasoning("1.A", "思考" + tag("tool_calls") + "内部工具调用" + closeTag("tool_calls"));
        assertEquals("1.A", r.answer());
        assertFalse(r.reasoning().contains("<"));
    }
}
