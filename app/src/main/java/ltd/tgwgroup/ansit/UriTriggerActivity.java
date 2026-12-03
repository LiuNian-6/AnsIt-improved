package ltd.tgwgroup.ansit;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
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
        TriggerProtocol.UriAction action = savedInstanceState == null ? actionOf(getIntent()) : null;
        Context app = getApplicationContext();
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

    static TriggerProtocol.UriAction actionOf(Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())) return null;
        String uri = intent.getDataString();
        if (uri == null) return null;
        return switch (uri) {
            case "ansit://", "ansit://trigger", "ansit://trigger/" -> TriggerProtocol.UriAction.TOGGLE;
            case "ansit://next", "ansit://next/" -> TriggerProtocol.UriAction.NEXT;
            case "ansit://next-context", "ansit://next-context/" -> TriggerProtocol.UriAction.NEXT_CONTEXT;
            case "ansit://copy", "ansit://copy/" -> TriggerProtocol.UriAction.COPY;
            case "ansit://toggle-expand", "ansit://toggle-expand/" -> TriggerProtocol.UriAction.TOGGLE_EXPAND;
            case "ansit://scroll-up", "ansit://scroll-up/" -> TriggerProtocol.UriAction.SCROLL_UP;
            case "ansit://scroll-down", "ansit://scroll-down/" -> TriggerProtocol.UriAction.SCROLL_DOWN;
            default -> null;
        };
    }
}
