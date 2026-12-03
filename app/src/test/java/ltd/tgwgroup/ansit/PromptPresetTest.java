package ltd.tgwgroup.ansit;

import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class PromptPresetTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void builtinsAreAlwaysAvailable() throws Exception {
        PromptPreset presets = new PromptPreset(temporary.getRoot());
        List<PromptPreset.Preset> all = presets.all();
        assertTrue(all.size() >= 3);
        assertNotNull(presets.find("默认"));
        assertNotNull(presets.find("英文作答"));
        assertNotNull(presets.find("只给答案"));
    }

    @Test public void addAndFindCustomPreset() throws Exception {
        PromptPreset presets = new PromptPreset(temporary.getRoot());
        presets.add(new PromptPreset.Preset("数学", "保留完整推导步骤", null));
        assertNotNull(presets.find("数学"));
        assertEquals("保留完整推导步骤", presets.find("数学").prompt());
    }

    @Test public void removeCustomPreset() throws Exception {
        PromptPreset presets = new PromptPreset(temporary.getRoot());
        presets.add(new PromptPreset.Preset("临时", "temp", null));
        presets.remove("临时");
        assertNull(presets.find("临时"));
    }

    @Test public void persistenceAcrossInstances() throws Exception {
        PromptPreset writer = new PromptPreset(temporary.getRoot());
        writer.add(new PromptPreset.Preset("持久", "content", "model-x"));
        PromptPreset reader = new PromptPreset(temporary.getRoot());
        PromptPreset.Preset found = reader.find("持久");
        assertNotNull(found);
        assertEquals("content", found.prompt());
        assertEquals("model-x", found.modelOverride());
    }

    @Test public void modelOverrideIsOptional() throws Exception {
        PromptPreset.Preset p = new PromptPreset.Preset("测试", "prompt", null);
        assertNull(p.modelOverride());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsBlankName() {
        new PromptPreset.Preset("", "p", null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsOverlongPrompt() {
        new PromptPreset.Preset("x", "y".repeat(1001), null);
    }
}
