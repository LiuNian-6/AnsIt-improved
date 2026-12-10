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

    @Test public void bareAndNamedLinksResolveToTheWindowlessTrigger() {
        for (String value : new String[]{"ansit://", "ansit://trigger", "ansit://trigger/"}) {
            assertRoute(value, TriggerProtocol.UriAction.TOGGLE);
        }
    }

    @Test public void nextLinksChooseExplicitContextBehavior() {
        for (String value : new String[]{"ansit://next", "ansit://next/"}) {
            assertRoute(value, TriggerProtocol.UriAction.NEXT);
        }
        for (String value : new String[]{"ansit://next-context", "ansit://next-context/"}) {
            assertRoute(value, TriggerProtocol.UriAction.NEXT_CONTEXT);
        }
        assertEquals("TRIGGER_URI_NEXT", TriggerProtocol.UriAction.fromArgument("next").socketCommand);
        assertEquals("TRIGGER_URI_NEXT_CONTEXT", TriggerProtocol.UriAction.fromArgument("next-context").socketCommand);
    }

    @Test public void onlyTheSupportedViewLinksCanTrigger() {
        for (String value : new String[]{"ansit://settings?token=" + TOKEN, "ansit://trigger/other?token=" + TOKEN,
            "ansit://trigger?token=" + TOKEN + "&mode=next", "ansit://next/context?token=" + TOKEN,
            "ansit://trigger?token=" + TOKEN + "#stop", "ansit://role@trigger?token=" + TOKEN,
            "https://trigger?token=" + TOKEN}) {
            assertNull(value, UriTriggerActivity.actionOf(link(value), TOKEN));
        }
        assertNull(UriTriggerActivity.actionOf(new Intent(Intent.ACTION_VIEW), TOKEN));
        assertNull(UriTriggerActivity.actionOf(new Intent(Intent.ACTION_SEND, Uri.parse("ansit://trigger?token=" + TOKEN)), TOKEN));
    }

    @Test public void linksWithoutTheDeviceTokenAreRejected() {
        for (String value : new String[]{"ansit://trigger", "ansit://next", "ansit://copy",
            "ansit://trigger?token=", "ansit://trigger?token=wrong", "ansit://trigger?token=" + TOKEN.toUpperCase()}) {
            assertNull(value, UriTriggerActivity.actionOf(link(value), TOKEN));
        }
        assertNull("an unknown device token must never resolve",
            UriTriggerActivity.actionOf(link("ansit://trigger?token=" + TOKEN), null));
    }

    @Test public void tokenIsGeneratedOnceAndReused() throws Exception {
        java.io.File file = new java.io.File(RuntimeEnvironment.getApplication().getFilesDir(), UriTriggerConfig.FILE_NAME);
        assertTrue(!file.exists() || file.delete());
        String first = UriTriggerConfig.read(file).token;
        assertTrue(first.matches("[0-9a-f]{32}"));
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

    private static void assertRoute(String value, TriggerProtocol.UriAction expected) {
        Intent intent = link(withToken(value));
        assertEquals(value, expected, UriTriggerActivity.actionOf(intent, TOKEN));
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
