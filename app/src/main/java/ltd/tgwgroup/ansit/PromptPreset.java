package ltd.tgwgroup.ansit;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Named prompt presets that extend the existing free-form answer prompt.
 * Each preset carries a prompt text and an optional model override.
 */
final class PromptPreset {
    static final String FILE_NAME = "prompt-presets.json";
    static final int MAX_PRESETS = 20;

    record Preset(String name, String prompt, String modelOverride) {
        Preset {
            if (name == null || name.isBlank() || name.length() > 50) throw new IllegalArgumentException("模板名称须为 1-50 字符");
            if (prompt != null && prompt.length() > AnswerPromptConfig.MAX_LENGTH) throw new IllegalArgumentException("提示词最多 1000 个字符");
            if (modelOverride != null && modelOverride.length() > 200) throw new IllegalArgumentException("模型名过长");
        }
    }

    /** Built-in presets always available without configuration. */
    static List<Preset> builtins() {
        List<Preset> list = new ArrayList<>();
        list.add(new Preset("默认", "", null));
        list.add(new Preset("英文作答", "Answers must be written in English.", null));
        list.add(new Preset("只给答案", "Only give the final answer with no explanation or derivation.", null));
        return list;
    }

    private final File file;
    private final List<Preset> custom;

    PromptPreset(File dir) throws Exception {
        this.file = new File(dir, FILE_NAME);
        this.custom = load();
    }

    /** All presets: builtins first, then user-defined. */
    List<Preset> all() {
        List<Preset> all = new ArrayList<>(builtins());
        all.addAll(custom);
        return all;
    }

    List<Preset> custom() { return new ArrayList<>(custom); }

    void add(Preset preset) throws Exception {
        if (custom.size() >= MAX_PRESETS) throw new IllegalArgumentException("最多 " + MAX_PRESETS + " 个自定义模板");
        custom.add(preset);
        save();
    }

    void remove(String name) throws Exception {
        custom.removeIf(p -> p.name().equals(name));
        save();
    }

    /** Look up by name across builtins and custom. Returns null if not found. */
    Preset find(String name) {
        for (Preset p : all()) if (p.name().equals(name)) return p;
        return null;
    }

    private List<Preset> load() throws Exception {
        if (!file.isFile()) return new ArrayList<>();
        JSONArray array = PrivateSettings.read(file, 64 * 1024).getJSONArray("presets");
        List<Preset> list = new ArrayList<>();
        for (int i = 0; i < array.length() && i < MAX_PRESETS; i++) {
            JSONObject obj = array.getJSONObject(i);
            list.add(new Preset(obj.getString("name"), obj.optString("prompt", ""),
                obj.isNull("model") ? null : obj.getString("model")));
        }
        return list;
    }

    private void save() throws Exception {
        JSONArray array = new JSONArray();
        for (Preset p : custom) {
            array.put(new JSONObject().put("name", p.name()).put("prompt", p.prompt() == null ? "" : p.prompt())
                .put("model", p.modelOverride()));
        }
        PrivateSettings.write(file, new JSONObject().put("presets", array));
    }
}
