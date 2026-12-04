package ltd.tgwgroup.ansit;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class YuanbaoSearchTest {
    static final String KEY = "sk-test-search-credential";
    private static String page(String title, String url, String passage, String date, String site) throws Exception {
        return new JSONObject().put("title", title).put("url", url).put("passage", passage)
            .put("date", date).put("site", site).put("images", new JSONArray()).put("favicon", "").put("score", 0.9).toString();
    }
    private static MockResponse pages(String... entries) throws Exception {
        JSONArray values = new JSONArray();
        for (String entry : entries) values.put(entry);
        return new MockResponse().setBody(new JSONObject().put("Response", new JSONObject()
            .put("Pages", values).put("Query", "q").put("RequestId", "req")).toString());
    }
    @Test public void queryIsSentAsQueryFieldAndPagesAreParsed() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(pages(page("官方文档", "https://docs.example.com/api", "<strong>API</strong> 使用说明", "2026-01-02", "示例站")));
            server.start();
            JSONObject result = new YuanbaoSearch(new LlmCall(), KEY, server.url("/SearchPro").toString()).search("API 文档");
            var request = server.takeRequest();
            assertEquals("POST", request.getMethod());
            assertEquals("Bearer " + KEY, request.getHeader("Authorization"));
            assertEquals("/SearchPro", request.getPath());
            JSONObject body = new JSONObject(request.getBody().readUtf8());
            assertEquals("API 文档", body.getString("Query"));
            assertFalse(body.has("count")); assertFalse(body.has("need_content"));
            JSONArray results = result.getJSONArray("results");
            assertEquals(1, results.length());
            JSONObject first = results.getJSONObject(0);
            assertEquals("官方文档", first.getString("title"));
            assertEquals("https://docs.example.com/api", first.getString("url"));
            assertEquals("API 使用说明（来源：示例站）", first.getString("summary"));
            assertEquals("2026-01-02", first.getString("date"));
            assertTrue(result.getString("notice").contains("参考资料"));
            assertFalse(result.toString().contains(KEY));
        }
    }
    @Test public void resultCountHonorsRequestedLimit() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(pages(page("一", "https://a.example.com", "a", "", ""), page("二", "https://b.example.com", "b", "", ""),
                page("三", "https://c.example.com", "c", "", ""))); server.start();
            JSONObject result = new YuanbaoSearch(new LlmCall(), KEY, server.url("/SearchPro").toString()).search("查询", 2);
            assertEquals(2, result.getJSONArray("results").length());
        }
    }
    @Test public void errorCodesMapToActionableMessages() throws Exception {
        for (String[] pair : new String[][] {
            {"UnauthorizedOperation", "API Key 无效"},
            {"ResourceNotFound", "服务未开通"},
            {"ResourceUnavailable", "欠费"},
            {"RequestLimitExceeded", "频率限制"}}) {
            try (MockWebServer server = new MockWebServer()) {
                server.enqueue(new MockResponse().setBody(new JSONObject().put("Response", new JSONObject()
                    .put("Error", new JSONObject().put("Code", pair[0]).put("Message", "detail")).put("RequestId", "r")).toString()));
                server.start();
                LlmCall.Failure error = org.junit.Assert.assertThrows(LlmCall.Failure.class,
                    () -> new YuanbaoSearch(new LlmCall(), KEY, server.url("/SearchPro").toString()).search("查询"));
                assertTrue(pair[0] + " -> " + error.getMessage(), error.getMessage().contains(pair[1]));
            }
        }
    }
    @Test public void unsafeUrlsAndEchoedCredentialsAreDropped() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(pages(
                page("危险", "javascript:alert(1)", "x", "", ""),
                page("带凭据", "https://example.com/" + KEY, "x", "", ""),
                page("用户信息", "https://user:pass@example.com/a", "x", "", ""),
                page("正常", "https://ok.example.com", "x", "", "")));
            server.start();
            JSONObject result = new YuanbaoSearch(new LlmCall(), KEY, server.url("/SearchPro").toString()).search("查询");
            JSONArray results = result.getJSONArray("results");
            assertEquals(1, results.length());
            assertEquals("正常", results.getJSONObject(0).getString("title"));
            assertFalse(result.toString().contains(KEY));
        }
    }
    @Test public void markupIsStrippedAndWhitespaceCollapsed() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(pages(page("<em>标题</em>  多空格", "https://example.com",
                "<p>第<strong>一</strong>段\n\n第二段</p>", "", "")));
            server.start();
            JSONObject first = new YuanbaoSearch(new LlmCall(), KEY, server.url("/SearchPro").toString()).search("查询")
                .getJSONArray("results").getJSONObject(0);
            assertEquals("标题 多空格", first.getString("title"));
            assertEquals("第一段 第二段", first.getString("summary"));
        }
    }
    @Test public void invalidQueriesAreRejectedBeforeAnyNetwork() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            YuanbaoSearch client = new YuanbaoSearch(new LlmCall(), KEY, server.url("/SearchPro").toString());
            assertThrows(LlmCall.Failure.class, () -> client.search("   "));
            assertThrows(LlmCall.Failure.class, () -> client.search("a".repeat(129)));
            assertThrows(LlmCall.Failure.class, () -> client.search("a\nb"));
            assertThrows(LlmCall.Failure.class, () -> client.search("关键词" + KEY));
            assertEquals(0, server.getRequestCount());
        }
    }
    @Test public void malformedPagesAreSkippedAndTotalFailureIsReported() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(pages("{not-json", page("好", "https://example.com", "x", "", ""))); server.start();
            JSONObject result = new YuanbaoSearch(new LlmCall(), KEY, server.url("/SearchPro").toString()).search("查询");
            assertEquals(1, result.getJSONArray("results").length());
        }
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(pages("{not-json", "{also-broken")); server.start();
            LlmCall.Failure error = assertThrows(LlmCall.Failure.class,
                () -> new YuanbaoSearch(new LlmCall(), KEY, server.url("/SearchPro").toString()).search("查询"));
            assertEquals("搜索结果格式异常", error.getMessage());
        }
    }
    @Test public void missingPagesReportsFormatError() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setBody(new JSONObject().put("Response", new JSONObject().put("Query", "q")).toString()));
            server.start();
            assertThrows(LlmCall.Failure.class,
                () -> new YuanbaoSearch(new LlmCall(), KEY, server.url("/SearchPro").toString()).search("查询"));
        }
    }
}
