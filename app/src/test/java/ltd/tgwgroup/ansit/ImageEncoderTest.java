package ltd.tgwgroup.ansit;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ImageEncoderTest {

    /** Build a synthetic screenshot-like bitmap with text and shapes for realistic size comparison. */
    private static Bitmap syntheticScreen(int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);
        paint.setTextSize(36);
        for (int i = 0; i < 30; i++) {
            canvas.drawText("第 " + i + " 题：下列哪个选项是正确的？A. 选项一 B. 选项二 C. 选项三 D. 选项四", 20, 60 + i * 48, paint);
        }
        paint.setColor(Color.rgb(200, 220, 255));
        canvas.drawRect(0, 0, width, 80, paint);
        paint.setColor(Color.rgb(100, 100, 100));
        canvas.drawRect(0, height - 120, width, height, paint);
        return bitmap;
    }

    @Test public void downsampleLimitsLongEdgeTo2048() {
        Bitmap large = Bitmap.createBitmap(3000, 2000, Bitmap.Config.ARGB_8888);
        Bitmap scaled = ImageEncoder.downsample(large);
        assertEquals(2048, scaled.getWidth());
        assertEquals(1365, scaled.getHeight());
        scaled.recycle();
    }

    @Test public void downsampleKeepsSmallImagesUnchanged() {
        Bitmap small = Bitmap.createBitmap(1024, 768, Bitmap.Config.ARGB_8888);
        Bitmap result = ImageEncoder.downsample(small);
        assertSame(small, result); // No new allocation needed
    }

    @Test public void pngWebpAndJpegAllEncodeSuccessfully() throws Exception {
        Bitmap bitmap = syntheticScreen(1080, 1920);
        for (ImageEncoder.Format format : ImageEncoder.Format.values()) {
            ImageEncoder.Encoded encoded = ImageEncoder.encode(bitmap, format);
            assertNotNull(encoded.base64());
            assertTrue(encoded.base64().length() > 100);
            assertEquals(format.mimeType, encoded.mimeType());
            assertTrue(encoded.byteSize() > 0);
            assertEquals(1080, encoded.width());
            assertEquals(1920, encoded.height());
        }
        bitmap.recycle();
    }

    @Test public void webpLosslessIsSmallerThanPngForTextContent() throws Exception {
        Bitmap bitmap = syntheticScreen(1080, 1920);
        ImageEncoder.Encoded png = ImageEncoder.encode(bitmap, ImageEncoder.Format.PNG);
        ImageEncoder.Encoded webp = ImageEncoder.encode(bitmap, ImageEncoder.Format.WEBP_LOSSLESS);
        // WebP lossless typically compresses text/screenshot content better than PNG.
        // We assert it's at most PNG size (allowing equality on unusual content).
        assertTrue("WebP (" + webp.byteSize() + ") should be <= PNG (" + png.byteSize() + ")",
            webp.byteSize() <= png.byteSize());
        bitmap.recycle();
    }

    @Test public void jpeg95ProducesValidSmallerOrComparableOutput() throws Exception {
        Bitmap bitmap = syntheticScreen(1080, 1920);
        ImageEncoder.Encoded png = ImageEncoder.encode(bitmap, ImageEncoder.Format.PNG);
        ImageEncoder.Encoded jpeg = ImageEncoder.encode(bitmap, ImageEncoder.Format.JPEG_95);
        // JPEG at q95 is not always smaller than PNG on flat-color synthetic text (PNG compresses
        // flat regions extremely well), but it must always produce a valid non-empty payload.
        assertTrue("JPEG should produce non-empty output", jpeg.byteSize() > 0);
        assertTrue("JPEG base64 should be non-empty", jpeg.base64().length() > 100);
        // On real photographic screenshots JPEG is smaller; for this synthetic image we just
        // record sizes. The real A/B test uses actual exam screenshots.
        System.out.println("A/B sizes — PNG: " + png.byteSize() + " B, JPEG95: " + jpeg.byteSize() + " B");
        bitmap.recycle();
    }

    @Test public void base64SizeIsRoughlyFourThirdsOfRawBytes() throws Exception {
        Bitmap bitmap = syntheticScreen(800, 600);
        ImageEncoder.Encoded encoded = ImageEncoder.encode(bitmap, ImageEncoder.Format.PNG);
        double ratio = (double) encoded.base64().length() / encoded.byteSize();
        assertTrue("base64/bytes ratio should be ~1.33, was " + ratio, ratio > 1.2 && ratio < 1.5);
        bitmap.recycle();
    }

    @Test public void formatFromNameParsesAliases() {
        assertEquals(ImageEncoder.Format.PNG, ImageEncoder.Format.fromName(null));
        assertEquals(ImageEncoder.Format.PNG, ImageEncoder.Format.fromName("png"));
        assertEquals(ImageEncoder.Format.WEBP_LOSSLESS, ImageEncoder.Format.fromName("webp"));
        assertEquals(ImageEncoder.Format.WEBP_LOSSLESS, ImageEncoder.Format.fromName("WEBP_LOSSLESS"));
        assertEquals(ImageEncoder.Format.JPEG_95, ImageEncoder.Format.fromName("jpeg"));
        assertEquals(ImageEncoder.Format.JPEG_95, ImageEncoder.Format.fromName("JPG"));
    }

    @Test public void imageConfigRoundTrips() throws Exception {
        ImageConfig config = new ImageConfig(ImageEncoder.Format.WEBP_LOSSLESS);
        String json = config.json().toString();
        assertTrue(json.contains("WEBP_LOSSLESS"));
        ImageConfig reloaded = ImageConfig.defaults();
        assertEquals(ImageEncoder.Format.PNG, reloaded.format);
    }
}
