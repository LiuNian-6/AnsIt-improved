package ltd.tgwgroup.ansit;

import java.util.Collections;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class LlmThinkingTest {
    private static final String KEY = "test-only-credential";

    private static String envelope(JSONObject message) throws Exception {
        return new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("message", message))).toString();
    }

    @Test public void answerDetailedReturnsReasoningAndCleanAnswer() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setBody(envelope(new JSONObject()
                .put("role", "assistant").put("content", "1.B").put("reasoning_content", "先排除 A 和 C"))));
            server.start();
            ApiConfig config = new ApiConfig(server.url("/v1").toString(), KEY, "vision");
            LlmCall.Result r = new LlmCall().answerDetailed(config, SearchConfig.disabled(), "frame",
                "image/png", Collections.emptyList(), AnswerPromptConfig.DEFAULT);
            assertEquals("1.B", r.answer());
            assertEquals("先排除 A 和 C", r.reasoning());
        }
    }

    @Test public void plainAnswerAlsoStripsThinkTagsWhenThinkingHidden() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setBody(envelope(new JSONObject()
                .put("role", "assistant").put("content", "<think>内部推理</think>最终选 D"))));
            server.start();
            ApiConfig config = new ApiConfig(server.url("/v1").toString(), KEY, "vision");
            assertEquals("最终选 D", new LlmCall().answerImage(config, "frame"));
        }
    }

    @Test public void multiRoundSearchCollectsReasoningAndKeepsToolMetadata() throws Exception {
        try (MockWebServer model = new MockWebServer(); MockWebServer search = new MockWebServer()) {
            JSONObject toolCall = new JSONObject().put("id", "call_think").put("type", "function")
                .put("function", new JSONObject().put("name", "web_search")
                    .put("arguments", new JSONObject().put("query", "公开定义").toString()));
            JSONObject roundOne = new JSONObject().put("role", "assistant").put("content", JSONObject.NULL)
                .put("reasoning_content", "第一步思考：需要查证").put("tool_calls", new JSONArray().put(toolCall));
            model.enqueue(new MockResponse().setBody(envelope(roundOne)));
            model.enqueue(new MockResponse().setBody(envelope(new JSONObject()
                .put("role", "assistant").put("content", "最终答案 42")
                .put("reasoning_content", "第二步思考：结合资料核对"))));
            search.enqueue(new MockResponse().setBody("{\"results\":[{\"title\":\"ref\",\"url\":\"https://example.com\",\"summary\":\"ok\"}]}"));
            model.start(); search.start();
            LlmCall call = new LlmCall();
            DeepSeekSearch client = new DeepSeekSearch(call, "search-key", search.url("/search").toString());
            LlmCall.Result r = call.answerDetailed(
                new ApiConfig(model.url("/v1").toString(), KEY, "vision"), client, "frame", Collections.emptyList());
            assertEquals("最终答案 42", r.answer());
            int first = r.reasoning().indexOf("第一步思考：需要查证");
            int second = r.reasoning().indexOf("第二步思考：结合资料核对");
            assertTrue(first >= 0 && second > first);
            assertEquals(2, model.getRequestCount());
            model.takeRequest(2, TimeUnit.SECONDS);
            RecordedRequest secondReq = model.takeRequest(2, TimeUnit.SECONDS);
            assertNotNull(secondReq);
            JSONObject continued = new JSONObject(secondReq.getBody().readUtf8());
            assertEquals("第一步思考：需要查证", continued.getJSONArray("messages").getJSONObject(2).getString("reasoning_content"));
        }
    }

    @Test public void reasoningOnlyWithoutFinalAnswerStillFails() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setBody(envelope(new JSONObject()
                .put("role", "assistant").put("content", "<think>只想了这些，没给结论</think>"))));
            server.start();
            ApiConfig config = new ApiConfig(server.url("/v1").toString(), KEY, "vision");
            LlmCall.Failure failure = assertThrows(LlmCall.Failure.class,
                () -> new LlmCall().answerImage(config, "frame"));
            assertTrue(failure.getMessage().contains("文字答案"));
        }
    }
}
