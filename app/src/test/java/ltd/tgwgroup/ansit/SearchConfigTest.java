package ltd.tgwgroup.ansit;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SearchConfigTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void newConfigurationDefaultsToYuanbao() throws Exception {
        SearchConfig config = new SearchConfig(true, "sk-abc");
        assertEquals(SearchConfig.ENGINE_YUANBAO, config.engine);
        assertEquals("元宝搜索", config.label());
        assertEquals(YuanbaoSearch.ENDPOINT, config.endpoint());
        assertTrue(config.client(new LlmCall()) instanceof YuanbaoSearch);
    }
    @Test public void deepSeekEngineKeepsItsOwnEndpointAndClient() throws Exception {
        SearchConfig config = new SearchConfig(true, SearchConfig.ENGINE_DEEPSEEK, "sk-abc");
        assertEquals(SearchConfig.ENGINE_DEEPSEEK, config.engine);
        assertEquals("DeepSeek", config.label());
        assertEquals(DeepSeekSearch.ENDPOINT, config.endpoint());
        assertTrue(config.client(new LlmCall()) instanceof DeepSeekSearch);
    }
    @Test public void legacyConfigWithoutEngineStaysOnDeepSeek() throws Exception {
        File file = temporary.newFile();
        Files.write(file.toPath(), new JSONObject().put("enabled", true).put("key", "legacy-key")
            .toString().getBytes(StandardCharsets.UTF_8));
        SearchConfig config = SearchConfig.read(file);
        assertEquals(SearchConfig.ENGINE_DEEPSEEK, config.engine);
        assertEquals("legacy-key", config.key);
    }
    @Test public void savedEngineIsPreservedOnReload() throws Exception {
        for (String engine : new String[] {SearchConfig.ENGINE_YUANBAO, SearchConfig.ENGINE_DEEPSEEK}) {
            File file = temporary.newFile();
            Files.write(file.toPath(), new JSONObject().put("enabled", true).put("engine", engine).put("key", "k")
                .toString().getBytes(StandardCharsets.UTF_8));
            assertEquals(engine, SearchConfig.read(file).engine);
        }
    }
    @Test public void jsonRoundTripCarriesEngine() throws Exception {
        JSONObject json = new SearchConfig(true, SearchConfig.ENGINE_DEEPSEEK, "k").json();
        assertEquals("deepseek", json.getString("engine"));
        SearchConfig restored = new SearchConfig(json.getBoolean("enabled"), json.getString("engine"), json.getString("key"));
        assertEquals(SearchConfig.ENGINE_DEEPSEEK, restored.engine); assertEquals("k", restored.key);
    }
    @Test public void enabledSearchRequiresAKeyForTheChosenEngine() {
        assertThrows(SearchConfig.Invalid.class, () -> new SearchConfig(true, ""));
        assertThrows(SearchConfig.Invalid.class, () -> new SearchConfig(true, SearchConfig.ENGINE_YUANBAO, "   "));
        assertThrows(SearchConfig.Invalid.class, () -> new SearchConfig(true, SearchConfig.ENGINE_DEEPSEEK, "k\nv"));
        assertThrows(SearchConfig.Invalid.class, () -> new SearchConfig(true, SearchConfig.ENGINE_YUANBAO, "k".repeat(5000)));
    }
}
