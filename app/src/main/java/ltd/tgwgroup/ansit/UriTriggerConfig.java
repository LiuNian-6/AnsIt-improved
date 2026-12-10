package ltd.tgwgroup.ansit;

import java.io.File;
import java.security.SecureRandom;
import org.json.JSONObject;

/**
 * Shared secret an {@code ansit://} link may carry, plus whether carrying it is mandatory.
 *
 * <p>The trigger activity is exported, so without a secret any installed app — or any web page
 * through a browser — could start a capture and spend the user's model quota. The token is
 * generated once and kept in the app's private directory.
 *
 * <p>{@link #required} defaults to {@code false} so links issued before this check existed keep
 * working. Turning it on makes every link carry the token; see
 * {@link UriTriggerActivity#actionOf} for how the two modes differ.
 */
final class UriTriggerConfig {
    static final String FILE_NAME = "uri-trigger.json";
    static final int TOKEN_BYTES = 16;

    final String token;
    final boolean required;

    static final class Invalid extends Exception { Invalid() { super("URI 触发令牌无效"); } }

    UriTriggerConfig(String token) throws Invalid { this(token, false); }

    UriTriggerConfig(String token, boolean required) throws Invalid {
        if (token == null || !token.matches("[0-9a-f]{" + (TOKEN_BYTES * 2) + "}")) throw new Invalid();
        this.token = token;
        this.required = required;
    }

    /** Read the config, generating and persisting a token the first time. An unreadable file rotates it. */
    static UriTriggerConfig read(File file) throws Exception {
        boolean required = false;
        if (file.isFile()) {
            JSONObject saved = PrivateSettings.read(file, 1024);
            if (saved.opt("required") instanceof Boolean flag) required = flag;
            Object token = saved.opt("token");
            if (token instanceof String text) {
                try { return new UriTriggerConfig(text, required); }
                catch (Invalid rotated) { /* fall through and issue a new token */ }
            }
        }
        byte[] raw = new byte[TOKEN_BYTES];
        new SecureRandom().nextBytes(raw);
        StringBuilder hex = new StringBuilder(TOKEN_BYTES * 2);
        for (byte value : raw) hex.append(String.format("%02x", value));
        UriTriggerConfig created = new UriTriggerConfig(hex.toString(), required);
        PrivateSettings.write(file, created.json());
        return created;
    }

    /** Same token, different requirement. Persisting is the caller's job. */
    UriTriggerConfig withRequired(boolean value) throws Invalid { return new UriTriggerConfig(token, value); }

    JSONObject json() throws Exception { return new JSONObject().put("token", token).put("required", required); }
}
