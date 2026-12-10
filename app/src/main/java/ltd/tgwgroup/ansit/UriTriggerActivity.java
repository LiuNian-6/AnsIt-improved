package ltd.tgwgroup.ansit;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The launcher or automation returns to its current screen before the Root service captures it. */
public final class UriTriggerActivity extends Activity {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Context app = getApplicationContext();
        UriTriggerConfig config = null;
        try { config = UriTriggerConfig.read(new java.io.File(app.getFilesDir(), UriTriggerConfig.FILE_NAME)); }
        catch (Exception unavailable) { config = null; }
        TriggerProtocol.UriAction action = savedInstanceState == null ? actionOf(getIntent(), config) : null;
        finish();
        if (action == null) return;

        // Give the preceding activity time to regain the foreground after this windowless hop.
        MAIN.postDelayed(() -> WORKER.execute(() -> {
            try {
                switch (action) {
                    case COPY -> copyAnswer(app);
                    case TOGGLE_EXPAND -> RootServiceStarter.toggleExpand(app.getApplicationInfo().sourceDir);
                    case SCROLL_UP, SCROLL_DOWN -> RootServiceStarter.scroll(app.getApplicationInfo().sourceDir, action);
                    default -> RootServiceStarter.triggerUri(app.getApplicationInfo().sourceDir, action);
                }
            }
            catch (IOException failure) {
                MAIN.post(() -> Toast.makeText(app, failure.getMessage(), Toast.LENGTH_SHORT).show());
            } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        }), 150);
    }

    private static void copyAnswer(Context app) throws IOException, InterruptedException {
        RootServiceStarter.copyAnswer(app.getApplicationInfo().sourceDir);
        java.io.File clip = new java.io.File(app.getFilesDir(), RootMain.CLIP_FILE);
        if (!clip.isFile()) throw new IOException("没有可复制的答案");
        String text;
        try (var in = new java.io.FileInputStream(clip)) {
            text = new String(StreamCompat.readNBytes(in, 512 * 1024), StandardCharsets.UTF_8);
        } catch (IOException unreadable) { throw new IOException("读取答案失败，请重试"); }
        finally { clip.delete(); }
        if (text.isEmpty()) throw new IOException("没有可复制的答案");
        String finalText = text;
        MAIN.post(() -> {
            ClipboardManager clipboard = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("AnsIt 答案", finalText));
                Toast.makeText(app, "答案已复制", Toast.LENGTH_SHORT).show();
            }
        });
    }

    /**
     * Resolve a link only when it names a supported action and satisfies the device's token rule.
     *
     * <p>The activity is exported, so an unauthenticated link can be fired by any installed app or
     * any web page, starting a capture and spending the user's model quota. Requiring the token
     * closes that, but it also breaks every link issued before the check existed, so the rule is
     * configurable:
     *
     * <ul>
     *   <li>token not required (default): a link without a token resolves, keeping existing
     *       automation working. A link that does carry a token must carry the right one.</li>
     *   <li>token required: only links carrying the device's own token resolve.</li>
     * </ul>
     *
     * <p>An unreadable config is refused rather than guessed: it could be hiding a requirement the
     * user turned on, and silently downgrading to the permissive mode would undo it.
     */
    static TriggerProtocol.UriAction actionOf(Intent intent, UriTriggerConfig config) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())) return null;
        if (config == null) return null;
        Uri uri = intent.getData();
        if (uri == null || !"ansit".equals(uri.getScheme())) return null;
        // Only the token may appear in the query; anything else is not a link this app issues.
        if (uri.getFragment() != null || uri.getUserInfo() != null) return null;
        java.util.Set<String> parameters = uri.getQueryParameterNames();
        if (parameters.size() > 1 || (parameters.size() == 1 && !parameters.contains("token"))) return null;
        if (parameters.isEmpty()) {
            if (config.required) return null;
        } else if (!config.token.equals(uri.getQueryParameter("token"))) return null;
        String path = uri.getPath();
        if (path != null && !path.isEmpty() && !path.equals("/")) return null;
        String action = uri.getHost();
        if (action == null || action.isEmpty()) return TriggerProtocol.UriAction.TOGGLE;
        return switch (action) {
            case "trigger" -> TriggerProtocol.UriAction.TOGGLE;
            case "next" -> TriggerProtocol.UriAction.NEXT;
            case "next-context" -> TriggerProtocol.UriAction.NEXT_CONTEXT;
            case "copy" -> TriggerProtocol.UriAction.COPY;
            case "toggle-expand" -> TriggerProtocol.UriAction.TOGGLE_EXPAND;
            case "scroll-up" -> TriggerProtocol.UriAction.SCROLL_UP;
            case "scroll-down" -> TriggerProtocol.UriAction.SCROLL_DOWN;
            default -> null;
        };
    }
}
