package ltd.tgwgroup.ansit;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Tencent Yuanbao web search (WSA "SearchPro" service API).
 * POST {endpoint} with {"Query": "..."} and Authorization: Bearer &lt;service API key&gt;;
 * the reply carries {@code Response.Pages}, one JSON string per page.
 */
final class YuanbaoSearch implements WebSearch {
    static final String ENDPOINT = "https://api.wsa.cloud.tencent.com/SearchPro";
    private final LlmCall http;
    private final String key, endpoint;
    YuanbaoSearch(LlmCall http, String key) { this(http, key, ENDPOINT); }
    // The endpoint is injectable for local protocol tests, never exposed in settings or tool arguments.
    YuanbaoSearch(LlmCall http, String key, String endpoint) { this.http = http; this.key = key; this.endpoint = endpoint; }

    @Override public JSONObject search(String rawQuery) throws Exception {
        return search(rawQuery, 5);
    }
    @Override public JSONObject search(String rawQuery, int count) throws Exception {
        if (count < 1 || count > 5) throw new LlmCall.Failure("搜索条数超出限制");
        String query = rawQuery.trim();
        WebSearch.checkQuery(query, key);
        JSONObject response = http.post(endpoint, key, new JSONObject().put("Query", query), true, 25_000);
        JSONObject envelope = response.has("Response") ? response.getJSONObject("Response") : response;
        if (envelope.has("Error")) throw new LlmCall.Failure("元宝搜索" + describe(envelope.getJSONObject("Error")));
        JSONArray pages = envelope.optJSONArray("Pages");
        if (pages == null) throw new LlmCall.Failure("搜索接口返回格式异常");
        JSONArray safe = new JSONArray();
        for (int i = 0; i < pages.length() && safe.length() < count; i++) {
            JSONObject page;
            try { page = new JSONObject(pages.getString(i)); } catch (JSONException malformed) { continue; }
            String url = WebSearch.redact(page.optString("url", ""), key);
            if (!WebSearch.isSafeUrl(url, key)) continue;
            String title = WebSearch.cleanText(page.optString("title", ""), key);
            String passage = WebSearch.cleanText(page.optString("passage", ""), key);
            if (title.isEmpty() && passage.isEmpty()) continue;
            String site = WebSearch.cleanText(page.optString("site", ""), key);
            String date = WebSearch.cleanText(page.isNull("date") ? "" : page.optString("date", ""), key);
            String summary = site.isEmpty() ? passage : passage + "（来源：" + site + "）";
            safe.put(WebSearch.result(title, url, summary, date));
        }
        if (pages.length() > 0 && safe.length() == 0) throw new LlmCall.Failure("搜索结果格式异常");
        return WebSearch.envelope(query, safe);
    }
    private static String describe(JSONObject error) {
        String detail = switch (error.optString("Code", "")) {
            case "UnauthorizedOperation" -> "API Key 无效或未授权，请检查服务密钥";
            case "ResourceNotFound" -> "服务未开通，请先在腾讯云控制台开通元宝搜索";
            case "ResourceUnavailable" -> "服务不可用，请检查账号是否欠费";
            case "RequestLimitExceeded" -> "请求次数超过频率限制，请稍后重试";
            case "InvalidParameter" -> "参数错误";
            case "InternalError" -> "服务内部错误，请稍后重试";
            default -> "请求失败，请稍后重试";
        };
        String message = WebSearch.cleanText(error.optString("Message", ""), "");
        return message.isEmpty() || message.equals(detail) ? detail : detail + "（" + message + "）";
    }
}
