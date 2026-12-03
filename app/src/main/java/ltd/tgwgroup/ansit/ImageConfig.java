package ltd.tgwgroup.ansit;

import java.io.File;
import org.json.JSONObject;

/** Persistent image encoding preference. */
final class ImageConfig {
    static final String FILE_NAME = "image-config.json";
    final ImageEncoder.Format format;

    ImageConfig(ImageEncoder.Format format) {
        this.format = format == null ? ImageEncoder.Format.PNG : format;
    }
    static ImageConfig defaults() { return new ImageConfig(ImageEncoder.Format.PNG); }

    JSONObject json() throws Exception {
        return new JSONObject().put("format", format.name());
    }
    static ImageConfig read(File file) throws Exception {
        if (!file.isFile()) return defaults();
        JSONObject json = PrivateSettings.read(file, 1024);
        return new ImageConfig(ImageEncoder.Format.fromName(json.optString("format", "PNG")));
    }
}
