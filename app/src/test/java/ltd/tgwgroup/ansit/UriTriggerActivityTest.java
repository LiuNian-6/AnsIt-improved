package ltd.tgwgroup.ansit;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class UriTriggerActivityTest {
    private static final String TOKEN = "0123456789abcdef0123456789abcdef";

    private static UriTriggerConfig config(boolean required) throws Exception {
        return new UriTriggerConfig(TOKEN, required);
    }

    @Test public void bareAndNamedLinksResolveToTheWindowlessTrigger() throws Exception {
        for (String value : new String[]{"ansit://", "ansit://trigger", "ansit://trigger/"}) {
            assertRoute(value, TriggerProtocol.UriAction.TOGGLE);
        }
    }

    @Test public void nextLinksChooseExplicitContextBehavior() throws Exception {
        for (String value : new String[]{"ansit://next", "ansit://next/"}) {
            assertRoute(value, TriggerProtocol.UriAction.NEXT);
        }
        for (String value : new String[]{"ansit://next-context", "ansit://next-context/"}) {
            assertRoute(value, TriggerProtocol.UriAction.NEXT_CONTEXT);
        }
        assertEquals("TRIGGER_URI_NEXT", TriggerProtocol.UriAction.fromArgument("next").socketCommand);
        assertEquals("TRIGGER_URI_NEXT_CONTEXT", TriggerProtocol.UriAction.fromArgument("next-context").socketCommand);
    }

    @Test public void onlyTheSupportedViewLinksCanTrigger() throws Exception {
        for (String value : new String[]{"ansit://settings?token=" + TOKEN, "ansit://trigger/other?token=" + TOKEN,
            "ansit://trigger?token=" + TOKEN + "&mode=next", "ansit://next/context?token=" + TOKEN,
            "ansit://trigger?token=" + TOKEN + "#stop", "ansit://role@trigger?token=" + TOKEN,
            "https://trigger?token=" + TOKEN}) {
            assertNull(value, UriTriggerActivity.actionOf(link(value), config(true)));
        }
        assertNull(UriTriggerActivity.actionOf(new Intent(Intent.ACTION_VIEW), config(true)));
        assertNull(UriTriggerActivity.actionOf(new Intent(Intent.ACTION_SEND, Uri.parse("ansit://trigger?token=" + TOKEN)), config(true)));
    }

    /** With the requirement on, an unauthenticated link is treated exactly like an unsupported one. */
    @Test public void requiredTokenRejectsLinksWithoutIt() throws Exception {
        for (String value : new String[]{"ansit://trigger", "ansit://next", "ansit://copy",
            "ansit://trigger?token=", "ansit://trigger?token=wrong", "ansit://trigger?token=" + TOKEN.toUpperCase()}) {
            assertNull(value, UriTriggerActivity.actionOf(link(value), config(true)));
        }
    }

    /** Links issued before the check existed must keep working while the requirement is off. */
    @Test public void tokenlessLinksKeepWorkingUntilTheRequirementIsOn() throws Exception {
        for (String value : new String[]{"ansit://", "ansit://trigger", "ansit://next", "ansit://next-context",
            "ansit://copy", "ansit://toggle-expand", "ansit://scroll-up", "ansit://scroll-down"}) {
            assertNotNull(value, UriTriggerActivity.actionOf(link(value), config(false)));
        }
        // A wrong token is still refused: carrying one means claiming to be authenticated.
        for (String value : new String[]{"ansit://trigger?token=wrong", "ansit://trigger?token=",
            "ansit://trigger?token=" + TOKEN.toUpperCase()}) {
            assertNull(value, UriTriggerActivity.actionOf(link(value), config(false)));
        }
        // Unknown actions stay refused in both modes.
        assertNull(UriTriggerActivity.actionOf(link("ansit://settings"), config(false)));
        assertNull(UriTriggerActivity.actionOf(link("ansit://trigger?mode=next"), config(false)));
    }

    /** An unreadable config must not be guessed, or a requirement the user turned on would be undone. */
    @Test public void unreadableConfigNeverResolves() throws Exception {
        assertNull(UriTriggerActivity.actionOf(link("ansit://trigger"), null));
        assertNull(UriTriggerActivity.actionOf(link("ansit://trigger?token=" + TOKEN), null));
    }

    @Test public void tokenIsGeneratedOnceAndReused() throws Exception {
        java.io.File file = new java.io.File(RuntimeEnvironment.getApplication().getFilesDir(), UriTriggerConfig.FILE_NAME);
        assertTrue(!file.exists() || file.delete());
        String first = UriTriggerConfig.read(file).token;
        assertTrue(first.matches("[0-9a-f]{32}"));
        assertEquals(first, UriTriggerConfig.read(file).token);
        // Default keeps existing links working; the choice survives a restart.
        assertFalse(UriTriggerConfig.read(file).required);
        PrivateSettings.write(file, UriTriggerConfig.read(file).withRequired(true).json());
        assertTrue(UriTriggerConfig.read(file).required);
        assertEquals(first, UriTriggerConfig.read(file).token);
    }

    @Test public void unsupportedLinkFinishesWithoutOpeningSettings() {
        try (var controller = Robolectric.buildActivity(UriTriggerActivity.class, link("ansit://settings?token=" + TOKEN))) {
            controller.create();
            assertTrue(controller.get().isFinishing());
        }
    }

    private static Intent link(String value) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(value)).addCategory(Intent.CATEGORY_BROWSABLE);
    }

    private static void assertRoute(String value, TriggerProtocol.UriAction expected) throws Exception {
        Intent intent = link(withToken(value));
        assertEquals(value, expected, UriTriggerActivity.actionOf(intent, config(true)));
        PackageManager packages = RuntimeEnvironment.getApplication().getPackageManager();
        var activity = packages.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        assertNotNull(activity);
        assertEquals(UriTriggerActivity.class.getName(), activity.activityInfo.name);
        assertEquals(android.R.style.Theme_NoDisplay, activity.activityInfo.theme);
    }

    /** Append the device token the way the app issues links. */
    private static String withToken(String value) {
        return value + (value.contains("?") ? "&" : "?") + "token=" + TOKEN;
    }
}
