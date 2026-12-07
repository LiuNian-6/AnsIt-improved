package ltd.tgwgroup.ansit;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;

/**
 * Shared text fitting, padding, stroke and scroll rendering for the editor preview
 * and the real root surface. Answers are never truncated; overflow scrolls instead.
 */
final class AnswerPainter {
    static final String SAMPLE = "答案预览\n\n这里会显示本次识屏的解答。\n\n拖动框体改变位置，拖动四角改变大小。背景透明度可以在下方调整。\n\n设置会保留，下次解答使用你保存的布局。\n\n超长答案会自动滚动，不再截断丢内容。";

    /** Collapsed mode shows at most this many content lines. */
    static final int COLLAPSED_LINES = 3;

    /** Backwards-compatible entry: expanded, scrolled to top. */
    static void draw(Canvas canvas, String text, int width, int height, int screenWidth, int screenHeight, OverlayConfig config) {
        draw(canvas, text, width, height, screenWidth, screenHeight, config, 0, false);
    }

    static void draw(Canvas canvas, String text, int width, int height, int screenWidth, int screenHeight,
                     OverlayConfig config, int scrollOffset, boolean collapsed) {
        if (width < 1 || height < 1) return;
        float scale = Math.min(screenWidth, screenHeight) / 1200f;
        float paddingX = 34 * scale, paddingY = 24 * scale;

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.rgb(34, 38, 48));
        paint.setAlpha(config.backgroundAlpha());
        canvas.drawRoundRect(0, 0, width, height, 28 * scale, 28 * scale, paint);

        int contentTop = 0;
        int textWidth = Math.max(1, (int)(width - paddingX * 2));
        int textHeight = Math.max(1, (int)(height - contentTop - paddingY * 2));

        TextPaint fillPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setTypeface(Typeface.DEFAULT);
        fillPaint.setColor(Color.WHITE);

        // Fit the font to the visible area without truncating: shrink first, then scroll.
        StaticLayout layout = null;
        int minSize = collapsed ? 30 : 28;
        for (int size = 40; size >= minSize; size -= 2) {
            fillPaint.setTextSize(size * scale);
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), fillPaint, textWidth)
                .setIncludePad(false).setLineSpacing(6 * scale, 1).build();
            if (collapsed ? layout.getLineCount() <= COLLAPSED_LINES : layout.getHeight() <= textHeight) break;
        }
        if (collapsed) {
            fillPaint.setTextSize(Math.max(28, fillPaint.getTextSize() / scale) * scale);
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), fillPaint, textWidth)
                .setIncludePad(false).setLineSpacing(6 * scale, 1)
                .setMaxLines(COLLAPSED_LINES)
                .setEllipsize(TextUtils.TruncateAt.END).build();
        }

        int maxScroll = Math.max(0, layout.getHeight() - textHeight);
        int offset = Math.max(0, Math.min(scrollOffset, maxScroll));

        int saved = canvas.save();
        try {
            canvas.clipRect(0, contentTop, width, height);
            canvas.translate(paddingX, contentTop + paddingY - offset);
            if (config.textStroke) {
                TextPaint strokePaint = new TextPaint(fillPaint);
                strokePaint.setStyle(Paint.Style.STROKE);
                strokePaint.setStrokeWidth(3 * scale);
                strokePaint.setStrokeJoin(Paint.Join.ROUND);
                strokePaint.setStrokeCap(Paint.Cap.ROUND);
                strokePaint.setColor(Color.BLACK);
                drawLayout(canvas, layout, text, strokePaint);
            }
            drawLayout(canvas, layout, text, fillPaint);
        } finally { canvas.restoreToCount(saved); }

        if (!collapsed && maxScroll > 0) {
            drawScrollHint(canvas, width, height, scale, offset, maxScroll);
        }
    }

    /** Content height in pixels for the given text and width. */
    static int measureContentHeight(String text, int width, int screenWidth, int screenHeight) {
        float scale = Math.min(screenWidth, screenHeight) / 1200f;
        float paddingX = 34 * scale;
        int textWidth = Math.max(1, (int)(width - paddingX * 2));
        TextPaint fillPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setTypeface(Typeface.DEFAULT);
        StaticLayout layout = null;
        for (int size = 40; size >= 28; size -= 2) {
            fillPaint.setTextSize(size * scale);
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), fillPaint, textWidth)
                .setIncludePad(false).setLineSpacing(6 * scale, 1).build();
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
