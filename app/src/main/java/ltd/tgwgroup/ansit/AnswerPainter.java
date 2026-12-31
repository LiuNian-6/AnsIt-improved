package ltd.tgwgroup.ansit;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;

/**
 * Shared text fitting, padding, stroke and paging for the editor preview and the real root surface.
 * Answers are never truncated: the font shrinks to fit one page, and anything still too long is
 * split into pages the user turns with a single tap.
 */
final class AnswerPainter {
    static final String SAMPLE = "答案预览\n\n这里会显示本次识屏的解答。\n\n拖动框体改变位置，拖动四角改变大小。背景与文字透明度可以在下方调整。\n\n设置会保留，下次解答使用你保存的布局。\n\n超长答案会分页显示，底部有页码。";

    /** Collapsed mode shows at most this many content lines. */
    static final int COLLAPSED_LINES = 3;

    /** Smallest font size, in scale units, tried before an answer is split into pages. */
    private static final int MIN_SIZE = 28;

    /** Band reserved at the bottom for the page number, so it never overlaps the answer text. */
    private static final float PAGE_FOOTER = 30f;

    /** One fitted answer: its layout plus the geometry needed to page and draw it. */
    private record Fit(StaticLayout layout, TextPaint paint, int textWidth, int textHeight, int pages) { }

    /** Backwards-compatible entry: expanded, first page. */
    static void draw(Canvas canvas, String text, int width, int height, int screenWidth, int screenHeight, OverlayConfig config) {
        draw(canvas, text, width, height, screenWidth, screenHeight, config, 0, false);
    }

    static void draw(Canvas canvas, String text, int width, int height, int screenWidth, int screenHeight,
                     OverlayConfig config, int page, boolean collapsed) {
        if (width < 1 || height < 1) return;
        float scale = Math.min(screenWidth, screenHeight) / 1200f;
        float paddingX = 34 * scale, paddingY = 24 * scale;

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.rgb(34, 38, 48));
        paint.setAlpha(config.backgroundAlpha());
        canvas.drawRoundRect(0, 0, width, height, 28 * scale, 28 * scale, paint);

        Fit fit = fit(text, width, height, screenWidth, screenHeight, collapsed);
        fit.paint().setAlpha(config.textAlpha());
        int current = Math.max(0, Math.min(page, fit.pages() - 1));
        // The last page sticks to the bottom so it is never left half empty.
        int maxOffset = Math.max(0, fit.layout().getHeight() - fit.textHeight());
        int offset = Math.min(current * fit.textHeight(), maxOffset);

        int saved = canvas.save();
        try {
            canvas.clipRect(0, 0, width, height);
            canvas.translate(paddingX, paddingY - offset);
            if (config.textStroke && config.textAlpha() > 0) {
                TextPaint strokePaint = new TextPaint(fit.paint());
                strokePaint.setStyle(Paint.Style.STROKE);
                strokePaint.setStrokeWidth(3 * scale);
                strokePaint.setStrokeJoin(Paint.Join.ROUND);
                strokePaint.setStrokeCap(Paint.Cap.ROUND);
                strokePaint.setColor(Color.BLACK);
                // setColor resets alpha, so apply the text alpha after choosing the stroke color.
                strokePaint.setAlpha(config.textAlpha());
                drawLayout(canvas, fit.layout(), text, strokePaint);
            }
            if (config.textAlpha() > 0) drawLayout(canvas, fit.layout(), text, fit.paint());
        } finally { canvas.restoreToCount(saved); }

        if (fit.pages() > 1) {
            drawScrollHint(canvas, width, height, scale, offset, maxOffset);
            drawPageNumber(canvas, width, height, scale, current + 1, fit.pages());
        }
    }

    /**
     * Pages the text needs in this box, so the caller can wrap from the last page to the first.
     * Must agree with {@link #draw}: both read the same fit.
     */
    static int pageCount(String text, int width, int height, int screenWidth, int screenHeight) {
        if (width < 1 || height < 1) return 1;
        return fit(text, width, height, screenWidth, screenHeight, false).pages();
    }

    private static Fit fit(String text, int width, int height, int screenWidth, int screenHeight, boolean collapsed) {
        float scale = Math.min(screenWidth, screenHeight) / 1200f;
        float paddingX = 34 * scale, paddingY = 24 * scale;
        int textWidth = Math.max(1, (int)(width - paddingX * 2));
        int fullHeight = Math.max(1, (int)(height - paddingY * 2));

        TextPaint fillPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setTypeface(Typeface.DEFAULT);
        fillPaint.setColor(Color.WHITE);

        if (collapsed) {
            // Collapsed: a short ellipsized excerpt, never paged.
            StaticLayout layout = null;
            for (int size = 40; size >= 30; size -= 2) {
                fillPaint.setTextSize(size * scale);
                layout = layout(text, fillPaint, textWidth, scale).build();
                if (layout.getLineCount() <= COLLAPSED_LINES) break;
            }
            fillPaint.setTextSize(Math.max(28, fillPaint.getTextSize() / scale) * scale);
            layout = layout(text, fillPaint, textWidth, scale)
                .setMaxLines(COLLAPSED_LINES)
                .setEllipsize(TextUtils.TruncateAt.END).build();
            return new Fit(layout, fillPaint, textWidth, fullHeight, 1);
        }

        // Expanded: shrink the font until one page holds the whole answer.
        StaticLayout layout = null;
        for (int size = 40; size >= MIN_SIZE; size -= 2) {
            fillPaint.setTextSize(size * scale);
            layout = layout(text, fillPaint, textWidth, scale).build();
            if (layout.getHeight() <= fullHeight) break;
        }
        if (layout.getHeight() <= fullHeight) return new Fit(layout, fillPaint, textWidth, fullHeight, 1);

        // Too long even at the smallest size: reserve the footer band, then page it.
        int textHeight = Math.max(1, fullHeight - (int)(PAGE_FOOTER * scale));
        fillPaint.setTextSize(MIN_SIZE * scale);
        layout = layout(text, fillPaint, textWidth, scale).build();
        int pages = Math.max(1, (layout.getHeight() + textHeight - 1) / textHeight);
        return new Fit(layout, fillPaint, textWidth, textHeight, pages);
    }

    private static StaticLayout.Builder layout(String text, TextPaint paint, int textWidth, float scale) {
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, textWidth)
            .setIncludePad(false).setLineSpacing(6 * scale, 1);
    }

    /** Content height in pixels for the given text and width. */
    static int measureContentHeight(String text, int width, int screenWidth, int screenHeight) {
        float scale = Math.min(screenWidth, screenHeight) / 1200f;
        float paddingX = 34 * scale;
        int textWidth = Math.max(1, (int)(width - paddingX * 2));
        TextPaint fillPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setTypeface(Typeface.DEFAULT);
        StaticLayout layout = null;
        for (int size = 40; size >= MIN_SIZE; size -= 2) {
            fillPaint.setTextSize(size * scale);
            layout = layout(text, fillPaint, textWidth, scale).build();
            if (layout.getHeight() <= Integer.MAX_VALUE / 2) break;
        }
        return layout == null ? 0 : layout.getHeight();
    }

    private static void drawLayout(Canvas canvas, StaticLayout layout, String text, Paint paint) {
        for (int i = 0; i < layout.getLineCount(); i++) {
            int start = layout.getLineStart(i), end = layout.getLineEnd(i);
            if (start >= end) continue;
            canvas.drawText(text, start, end, layout.getLineLeft(i), layout.getLineBaseline(i), paint);
        }
    }

    /** Page number in the reserved footer band, e.g. {@code 1/10}. */
    private static void drawPageNumber(Canvas canvas, int width, int height, float scale, int page, int pages) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setColor(Color.WHITE);
        paint.setAlpha(170);
        paint.setTextSize(18 * scale);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(page + "/" + pages, width / 2f, height - 10 * scale, paint);
    }

    private static void drawScrollHint(Canvas canvas, int width, int height, float scale,
                                       int offset, int maxScroll) {
        Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        track.setColor(Color.WHITE);
        track.setAlpha(36);
        float barWidth = 6 * scale;
        float margin = 16 * scale;
        float top = margin, bottom = height - margin;
        float trackHeight = bottom - top;
        canvas.drawRoundRect(width - margin - barWidth, top, width - margin, bottom, barWidth / 2, barWidth / 2, track);
        Paint thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
        thumb.setColor(Color.WHITE);
        thumb.setAlpha(140);
        float thumbHeight = Math.max(24 * scale, trackHeight * (trackHeight / (trackHeight + maxScroll)));
        float thumbTop = top + (trackHeight - thumbHeight) * (maxScroll == 0 ? 0 : (float)offset / maxScroll);
        canvas.drawRoundRect(width - margin - barWidth, thumbTop, width - margin, thumbTop + thumbHeight,
            barWidth / 2, barWidth / 2, thumb);
    }

    private AnswerPainter() { }
}
