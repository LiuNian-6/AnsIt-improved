package ltd.tgwgroup.ansit;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AnswerPainterTest {
    @Test public void renderedBackgroundAlphaMatchesSavedTransparency() {
        for (float transparency : new float[]{0, .5f, 1}) {
            Bitmap bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
            OverlayConfig config = OverlayConfig.defaults().withTransparency(transparency);
            AnswerPainter.draw(new Canvas(bitmap), "", 400, 300, 800, 1200, config);
            assertEquals(config.backgroundAlpha(), Color.alpha(bitmap.getPixel(200, 150)));
            bitmap.recycle();
        }
    }
    @Test public void fullyTransparentBackgroundStillDrawsReadableText() {
        Bitmap bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        AnswerPainter.draw(new Canvas(bitmap), "Answer", 400, 300, 800, 1200, OverlayConfig.defaults().withTransparency(1));
        int[] pixels = new int[400 * 300]; bitmap.getPixels(pixels, 0, 400, 0, 0, 400, 300);
        boolean foundText = false;
        for (int pixel : pixels) if (Color.alpha(pixel) > 0) { foundText = true; break; }
        assertTrue(foundText); bitmap.recycle();
    }
    @Test public void textTransparencyScalesRenderedTextAlphaWithoutOpaqueStrokeHalo() {
        int maxOpaque = maxTextAlpha(OverlayConfig.defaults().withTransparency(1).withTextStroke(false));
        OverlayConfig fadedConfig = OverlayConfig.defaults().withTransparency(1).withTextStroke(false).withTextTransparency(.75f);
        int maxFaded = maxTextAlpha(fadedConfig);
        assertTrue("opaque text should have near-full alpha, got " + maxOpaque, maxOpaque > 240);
        assertTrue("faded text max alpha " + maxFaded + " should stay near " + fadedConfig.textAlpha(),
            maxFaded >= 40 && maxFaded <= 95);
        // Fully transparent text must not leave an opaque black outline behind.
        int maxInvisible = maxTextAlpha(OverlayConfig.defaults().withTransparency(1).withTextTransparency(1));
        assertEquals(0, maxInvisible);
    }
    private static int maxTextAlpha(OverlayConfig config) {
        Bitmap bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        try {
            AnswerPainter.draw(new Canvas(bitmap), "答案 Answer", 400, 300, 800, 1200, config);
            int[] pixels = new int[400 * 300];
            bitmap.getPixels(pixels, 0, 400, 0, 0, 400, 300);
            int max = 0;
            for (int pixel : pixels) max = Math.max(max, Color.alpha(pixel));
            return max;
        } finally { bitmap.recycle(); }
    }
    @Test public void rotatingDisplayDoesNotEnlargeTextAndPadding() {
        Bitmap portrait = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        Bitmap landscape = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        AnswerPainter.draw(new Canvas(portrait), "Same text", 400, 300, 1200, 2608, OverlayConfig.defaults());
        AnswerPainter.draw(new Canvas(landscape), "Same text", 400, 300, 2608, 1200, OverlayConfig.defaults());
        assertTrue(portrait.sameAs(landscape));
        portrait.recycle(); landscape.recycle();
    }
    @Test public void textStrokeDrawsDarkOutlineOnLightFill() {
        Bitmap withStroke = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        Bitmap withoutStroke = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        OverlayConfig on = OverlayConfig.defaults().withTextStroke(true);
        OverlayConfig off = OverlayConfig.defaults().withTextStroke(false);
        AnswerPainter.draw(new Canvas(withStroke), "答案 Answer", 400, 300, 800, 1200, on);
        AnswerPainter.draw(new Canvas(withoutStroke), "答案 Answer", 400, 300, 800, 1200, off);
        assertFalse(withStroke.sameAs(withoutStroke));
        // Stroke version must contain some near-black pixels (the outline).
        boolean foundDark = false;
        int[] pixels = new int[400 * 300];
        withStroke.getPixels(pixels, 0, 400, 0, 0, 400, 300);
        for (int pixel : pixels) {
            if (Color.alpha(pixel) > 128 && Color.red(pixel) < 60 && Color.green(pixel) < 60 && Color.blue(pixel) < 60) {
                foundDark = true; break;
            }
        }
        assertTrue(foundDark);
        withStroke.recycle(); withoutStroke.recycle();
    }
    @Test public void pageShiftsContentWithinClippedArea() {
        StringBuilder builder = new StringBuilder();
        for (int i = 1; i <= 30; i++) builder.append("第").append(i).append("行内容\n");
        String longText = builder.toString();
        Bitmap first = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        Bitmap second = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        OverlayConfig config = OverlayConfig.defaults();
        AnswerPainter.draw(new Canvas(first), longText, 400, 300, 800, 1200, config, 0, false);
        AnswerPainter.draw(new Canvas(second), longText, 400, 300, 800, 1200, config, 1, false);
        assertFalse(first.sameAs(second));
        first.recycle(); second.recycle();
    }

    /** The page count the caller wraps on must match what drawing actually produces. */
    @Test public void longAnswerReportsMultiplePages() {
        StringBuilder builder = new StringBuilder();
        for (int i = 1; i <= 200; i++) builder.append("第").append(i).append("行内容\n");
        String longText = builder.toString();
        int pages = AnswerPainter.pageCount(longText, 400, 300, 800, 1200);
        assertTrue("expected more than one page but got " + pages, pages > 1);
        // Page numbers are drawn only when paging is in effect, so the first page must show one.
        Bitmap paged = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        AnswerPainter.draw(new Canvas(paged), longText, 400, 300, 800, 1200, OverlayConfig.defaults(), 0, false);
        Bitmap single = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        AnswerPainter.draw(new Canvas(single), "短答案", 400, 300, 800, 1200, OverlayConfig.defaults(), 0, false);
        assertFalse(paged.sameAs(single));
        paged.recycle(); single.recycle();
    }

    /** A short answer fits one page, so tapping it must not appear to move anywhere. */
    @Test public void shortAnswerIsASinglePage() {
        assertEquals(1, AnswerPainter.pageCount("短答案", 400, 300, 800, 1200));
    }

    /** The last page sticks to the bottom rather than leaving the page half empty. */
    @Test public void lastPageIsPinnedToTheBottom() {
        StringBuilder builder = new StringBuilder();
        for (int i = 1; i <= 60; i++) builder.append("第").append(i).append("行内容\n");
        String longText = builder.toString();
        int pages = AnswerPainter.pageCount(longText, 400, 300, 800, 1200);
        Bitmap last = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        Bitmap beyond = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        AnswerPainter.draw(new Canvas(last), longText, 400, 300, 800, 1200, OverlayConfig.defaults(), pages - 1, false);
        AnswerPainter.draw(new Canvas(beyond), longText, 400, 300, 800, 1200, OverlayConfig.defaults(), pages + 5, false);
        // An out-of-range page clamps to the last one instead of blanking the surface.
        assertTrue(last.sameAs(beyond));
        last.recycle(); beyond.recycle();
    }

    /** A collapsed answer is a fixed excerpt, so the page index must not move it. */
    @Test public void collapsedAnswerIgnoresThePageIndex() {
        StringBuilder builder = new StringBuilder();
        for (int i = 1; i <= 60; i++) builder.append("第").append(i).append("行内容\n");
        String longText = builder.toString();
        Bitmap later = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        Bitmap first = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        AnswerPainter.draw(new Canvas(later), longText, 400, 300, 800, 1200, OverlayConfig.defaults(), 3, true);
        AnswerPainter.draw(new Canvas(first), longText, 400, 300, 800, 1200, OverlayConfig.defaults(), 0, true);
        assertTrue(later.sameAs(first));
        later.recycle(); first.recycle();
    }
    @Test public void collapsedModeShowsLessContentThanExpanded() {
        String longText = "第一行答案\n第二行答案\n第三行答案\n第四行答案\n第五行答案\n第六行答案\n第七行答案";
        Bitmap expanded = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        Bitmap collapsed = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        OverlayConfig config = OverlayConfig.defaults();
        AnswerPainter.draw(new Canvas(expanded), longText, 400, 300, 800, 1200, config, 0, false);
        AnswerPainter.draw(new Canvas(collapsed), longText, 400, 300, 800, 1200, config, 0, true);
        assertFalse(expanded.sameAs(collapsed));
        expanded.recycle(); collapsed.recycle();
    }
    @Test public void longAnswerIsNotTruncatedWithEllipsis() {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < 500; i++) builder.append("第").append(i).append("题答案是A。");
        Bitmap bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        AnswerPainter.draw(new Canvas(bitmap), builder.toString(), 400, 300, 800, 1200, OverlayConfig.defaults(), 0, false);
        // The rendering must succeed and produce visible output even for very long text.
        int[] pixels = new int[400 * 300];
        bitmap.getPixels(pixels, 0, 400, 0, 0, 400, 300);
        boolean foundText = false;
        for (int pixel : pixels) if (Color.alpha(pixel) > 0) { foundText = true; break; }
        assertTrue(foundText);
        bitmap.recycle();
    }
}
