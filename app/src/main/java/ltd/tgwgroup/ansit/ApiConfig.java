package ltd.tgwgroup.ansit;

import java.io.File;
import java.net.URI;
import org.json.JSONObject;

final class ApiConfig {
    static final String FILE_NAME = "api-config.json";
    final String address, key, model, endpoint;
    static final class Invalid extends Exception { Invalid(String message) { super(message); } }
    ApiConfig(String address, String key, String model) throws Invalid {
        this.address = address.trim(); this.key = key.trim(); this.model = model.trim();
        if (this.address.isEmpty()) throw new Invalid("请填写接口地址");
        if (this.key.isEmpty() || this.key.chars().anyMatch(Character::isISOControl)) throw new Invalid("请填写有效的 API Key");
        if (this.model.isEmpty() || this.model.length() > 200 || this.model.chars().anyMatch(Character::isISOControl)) throw new Invalid("请填写模型名称");
        try {
            URI uri = new URI(this.address);
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) throw new Exception();
            // Screenshots and the API key travel in this request, so plaintext is only acceptable
            // for a loopback endpoint that never leaves the device.
            if ("http".equalsIgnoreCase(uri.getScheme()) && !isLoopback(uri.getHost()))
                throw new Invalid("明文 HTTP 会泄露截图与 API Key，请改用 HTTPS（仅本机回环地址可用 HTTP）");
            String base = this.address.replaceAll("/+$", "");
            if (base.endsWith("/chat/completions")) endpoint = base;
            else endpoint = base + (uri.getPath() == null || uri.getPath().isEmpty() || uri.getPath().equals("/") ? "/v1/chat/completions" : "/chat/completions");
        } catch (Invalid invalid) { throw invalid; }
        catch (Exception e) { throw new Invalid("地址须为 HTTP(S) 基础地址或完整 /chat/completions 地址，不含查询参数"); }
    }
    /** True for hosts that resolve to this device, so no traffic can be observed in transit. */
    static boolean isLoopback(String host) {
        if (host == null) return false;
        String name = host.toLowerCase(java.util.Locale.ROOT);
        if (name.startsWith("[") && name.endsWith("]")) name = name.substring(1, name.length() - 1);
        return name.equals("localhost") || name.equals("::1") || name.equals("0:0:0:0:0:0:0:1")
            || name.matches("127(\\.\\d{1,3}){3}");
    }
    JSONObject json() throws Exception { return new JSONObject().put("address", address).put("key", key).put("model", model); }
    static ApiConfig read(File file) throws Exception {
        if (!file.isFile()) throw new Invalid("请先在 AnsIt 保存地址、API Key 和模型名称");
        JSONObject json = PrivateSettings.read(file, 16_384);
        return new ApiConfig(json.getString("address"), json.getString("key"), json.getString("model"));
    }
}
