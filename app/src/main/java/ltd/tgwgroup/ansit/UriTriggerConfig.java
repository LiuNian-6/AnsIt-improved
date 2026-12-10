package ltd.tgwgroup.ansit;

import java.io.File;
import java.security.SecureRandom;
import org.json.JSONObject;

/**
 * Shared secret every {@code ansit://} link must carry.
 *
 * <p>The trigger activity is exported, so without a secret any installed app — or any web page
 * through a browser — could start a capture and spend the user's model quota. The token is
 * generated once, kept in the app's private directory and shown in the app so automation tools
 * can be configured with it.
 */
final class UriTriggerConfig {
    static final String FILE_NAME = "uri-trigger.json";
    static final int TOKEN_BYTES = 16;

    final String token;

    static final class Invalid extends Exception { Invalid() { super("URI 触发令牌无效"); } }

    UriTriggerConfig(String token) throws Invalid {
        if (token == null || !token.matches("[0-9a-f]{" + (TOKEN_BYTES * 2) + "}")) throw new Invalid();
        this.token = token;
    }

    /** Read the token, generating and persisting one the first time. An unreadable file rotates it. */
    static UriTriggerConfig read(File file) throws Exception {
        if (file.isFile()) {
            Object saved = PrivateSettings.read(file, 1024).opt("token");
            if (saved instanceof String text) {
                try { return new UriTriggerConfig(text); }
                catch (Invalid rotated) { /* fall through and issue a new token */ }
            }
        }
        byte[] raw = new byte[TOKEN_BYTES];
        new SecureRandom().nextBytes(raw);
        StringBuilder hex = new StringBuilder(TOKEN_BYTES * 2);
        for (byte value : raw) hex.append(String.format("%02x", value));
        UriTriggerConfig created = new UriTriggerConfig(hex.toString());
        PrivateSettings.write(file, created.json());
        return created;
    }

    JSONObject json() throws Exception { return new JSONObject().put("token", token); }
}
