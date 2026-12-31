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

public class LlmStreamTest {
    private static final String MODEL_KEY = "test-model-credential", SEARCH_KEY = "test-search-credential";

    private static String sseDelta(JSONObject delta) throws Exception {
        return "data: " + new JSONObject().put("choices",
            new JSONArray().put(new JSONObject().put("delta", delta))).toString() + "\n\n";
    }

    private static String chunk(String reasoning, String content) throws Exception {
        JSONObject delta = new JSONObject();
        if (reasoning != null) delta.put("reasoning_content", reasoning);
        if (content != null) delta.put("content", content);
        return sseDelta(delta);
    }

    private static String toolChunk(String id, String name, String arguments) throws Exception {
        JSONObject function = new JSONObject();
        if (name != null) function.put("name", name);
        if (arguments != null) function.put("arguments", arguments);
        JSONObject call = new JSONObject().put("index", 0).put("function", function);
        if (id != null) call.put("id", id);
        call.put("type", "function");
        return sseDelta(new JSONObject().put("tool_calls", new JSONArray().put(call)));
    }

    @Test public void parserAccumulatesReasoningContentAndFragmentedToolCalls() throws Exception {
        LlmStream stream = new LlmStream();
        stream.acceptLine(": keep-alive");
        stream.acceptLine("data: {not-json}");
        stream.acceptLine(chunk("先算", null).trim());
        stream.acceptLine(chunk("后想", "答案前"));
        stream.acceptLine(toolChunk("call_1", "web_search", "{\"query\":").trim());
        stream.acceptLine(toolChunk(null, null, "\"公历\"}").trim());
        stream.acceptLine("data: [DONE]");
        assertTrue(stream.done());
        JSONObject message = stream.toMessage();
        assertEquals("答案前", message.getString("content"));
        assertEquals("先算后想", message.getString("reasoning_content"));
        JSONObject tool = message.getJSONArray("tool_calls").getJSONObject(0);
        assertEquals("call_1", tool.getString("id"));
        assertEquals("web_search", tool.getJSONObject("function").getString("name"));
        assertEquals("公历", new JSONObject(tool.getJSONObject("function").getString("arguments")).getString("query"));
    }

    @Test public void answerDetailedStreamsThinkingLiveAndReturnsOnlyCleanAnswer() throws Exception {
        try (MockWebServer model = new MockWebServer()) {
            String sse = chunk("第一步看条件", null) + ": ping\n\n" + chunk("，再计算", null)
                + chunk(null, "1.B  ") + chunk(null, "2.D") + "data: [DONE]\n\n";
            model.enqueue(new MockResponse().setHeader("Content-Type", "text/event-stream; charset=utf-8").setBody(sse));
            model.start();
            LlmCall call = new LlmCall();
            List<String> thinkingUpdates = Collections.synchronizedList(new ArrayList<>());
            List<String> answerUpdates = Collections.synchronizedList(new ArrayList<>());
            LlmCall.Result result = call.answerDetailed(
                new ApiConfig(model.url("/v1/chat/completions").toString(), MODEL_KEY, "vision"),
                SearchConfig.disabled(), "frame", "image/png", Collections.emptyList(), AnswerPromptConfig.DEFAULT,
                (thinking, answer) -> { thinkingUpdates.add(thinking); answerUpdates.add(answer); });
            assertEquals("1.B  2.D", result.answer());
            assertEquals("第一步看条件，再计算", result.reasoning());
            assertFalse(thinkingUpdates.isEmpty());
            assertTrue(thinkingUpdates.stream().anyMatch(t -> t.contains("第一步看条件") && !t.contains("1.B")));
            assertEquals("1.B  2.D", answerUpdates.get(answerUpdates.size() - 1));
            JSONObject request = new JSONObject(model.takeRequest(2, TimeUnit.SECONDS).getBody().readUtf8());
            assertTrue(request.getBoolean("stream"));
        }
    }

    @Test public void streamingThinkTagsSplitAcrossChunksAreParsedWithoutLeakingMarkup() throws Exception {
        try (MockWebServer model = new MockWebServer()) {
            String sse = chunk(null, "<th") + chunk(null, "ink>先核对单位</th") + chunk(null, "ink>")
                + chunk(null, "1.A  2.C") + "data: [DONE]\n\n";
            model.enqueue(new MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sse));
            model.start();
            LlmCall call = new LlmCall();
            List<String> liveThinking = Collections.synchronizedList(new ArrayList<>());
            LlmCall.Result result = call.answerDetailed(
                new ApiConfig(model.url("/v1").toString(), MODEL_KEY, "vision"),
                SearchConfig.disabled(), "frame", "image/png", Collections.emptyList(), AnswerPromptConfig.DEFAULT,
                (thinking, answer) -> liveThinking.add(thinking));
            assertEquals("1.A  2.C", result.answer());
            assertEquals("先核对单位", result.reasoning());
            assertTrue(liveThinking.stream().anyMatch(t -> t.contains("先核对单位")));
        }
    }

    @Test public void nonSseJsonResponseFallsBackCleanlyWhenProviderIgnoresStreamFlag() throws Exception {
        try (MockWebServer model = new MockWebServer()) {
            JSONObject body = new JSONObject().put("choices", new JSONArray().put(new JSONObject()
                .put("message", new JSONObject().put("role", "assistant")
                    .put("reasoning_content", "接口不支持流式").put("content", "最终 42"))));
            model.enqueue(new MockResponse().setHeader("Content-Type", "application/json").setBody(body.toString()));
            model.start();
            LlmCall call = new LlmCall();
            List<String> answers = Collections.synchronizedList(new ArrayList<>());
            LlmCall.Result result = call.answerDetailed(
                new ApiConfig(model.url("/v1").toString(), MODEL_KEY, "vision"),
                SearchConfig.disabled(), "frame", "image/png", Collections.emptyList(), AnswerPromptConfig.DEFAULT,
                (thinking, answer) -> answers.add(thinking + "|" + answer));
            assertEquals("最终 42", result.answer());
            assertEquals("接口不支持流式", result.reasoning());
            assertFalse(answers.isEmpty());
        }
    }

    @Test public void streamedToolCallFragmentsTriggerSearchAndCarryReasoningIntoNextRound() throws Exception {
        try (MockWebServer model = new MockWebServer(); MockWebServer search = new MockWebServer()) {
            String roundOne = chunk("需要查一下", null) + toolChunk("call_s1", "web_search", "{\"query\":")
                + toolChunk(null, null, "\"最新政策\"}") + "data: [DONE]\n\n";
            model.enqueue(new MockResponse().setHeader("Content-Type", "text/event-stream").setBody(roundOne));
            model.enqueue(new MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(chunk("查到资料了", null) + chunk(null, "最终答案") + "data: [DONE]\n\n"));
            search.enqueue(new MockResponse().setBody("""
                {"results":[{"title":"Official","url":"https://example.com","summary":"Verified facts","content":""}]}
                """));
            model.start(); search.start();
            LlmCall call = new LlmCall();
            List<String> thinkingSeen = Collections.synchronizedList(new ArrayList<>());
            LlmCall.Result result = call.answerDetailed(
                new ApiConfig(model.url("/v1").toString(), MODEL_KEY, "vision"),
                new DeepSeekSearch(call, SEARCH_KEY, search.url("/v1/tools/search").toString()), "frame",
                Collections.emptyList(), (thinking, answer) -> thinkingSeen.add(thinking));
            assertEquals("最终答案", result.answer());
            model.takeRequest(2, TimeUnit.SECONDS);
            JSONObject second = new JSONObject(model.takeRequest(2, TimeUnit.SECONDS).getBody().readUtf8());
            JSONArray messages = second.getJSONArray("messages");
            assertTrue(second.getBoolean("stream"));
            assertEquals("需要查一下", messages.getJSONObject(2).getString("reasoning_content"));
            assertEquals("call_s1", messages.getJSONObject(3).getString("tool_call_id"));
            assertEquals(1, search.getRequestCount());
            assertFalse(thinkingSeen.isEmpty());
        }
    }
}
