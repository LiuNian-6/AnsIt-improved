package ltd.tgwgroup.ansit;

import java.io.File;
import org.json.JSONObject;

final class SearchConfig {
    static final String FILE_NAME = "search-config.json";
    static final String ENGINE_YUANBAO = "yuanbao", ENGINE_DEEPSEEK = "deepseek", DEFAULT_ENGINE = ENGINE_YUANBAO;
    /** Default endpoint of the default engine; tests inject an override through ConfigurationChecks. */
    static final String ENDPOINT = YuanbaoSearch.ENDPOINT;
    final String engine, key;
    final boolean enabled;
    static final class Invalid extends Exception { Invalid(String message) { super(message); } }
    SearchConfig(boolean enabled, String key) throws Invalid { this(enabled, DEFAULT_ENGINE, key); }
    SearchConfig(boolean enabled, String engine, String key) throws Invalid {
        this.enabled = enabled;
        this.engine = ENGINE_DEEPSEEK.equals(engine) ? ENGINE_DEEPSEEK : ENGINE_YUANBAO;
        this.key = key.trim();
        if ((enabled && this.key.isEmpty()) || this.key.length() > 4096 || this.key.chars().anyMatch(Character::isISOControl))
            throw new Invalid("请填写有效的" + label() + " API Key");
    }
    static SearchConfig disabled() {
        try { return new SearchConfig(false, ""); } catch (Invalid impossible) { throw new AssertionError(impossible); }
    }
    static SearchConfig read(File file) throws Exception {
        if (!file.isFile()) return disabled();
        JSONObject json = PrivateSettings.read(file, 8192);
        String saved = json.optString("engine", "");
        // Legacy configs (no engine field) belong to DeepSeek; anything else defaults to Yuanbao.
        String engine = saved.isEmpty() && !json.optString("key", "").isEmpty() ? ENGINE_DEEPSEEK : saved;
        return new SearchConfig(json.getBoolean("enabled"), engine, json.getString("key"));
    }
    JSONObject json() throws Exception {
        return new JSONObject().put("enabled", enabled).put("engine", engine).put("key", key);
    }
    String label() { return ENGINE_DEEPSEEK.equals(engine) ? "DeepSeek" : "元宝搜索"; }
    String endpoint() { return ENGINE_DEEPSEEK.equals(engine) ? DeepSeekSearch.ENDPOINT : YuanbaoSearch.ENDPOINT; }
    WebSearch client(LlmCall http) { return client(http, endpoint()); }
    WebSearch client(LlmCall http, String endpoint) {
        return ENGINE_DEEPSEEK.equals(engine)
            ? new DeepSeekSearch(http, key, endpoint) : new YuanbaoSearch(http, key, endpoint);
    }
}
