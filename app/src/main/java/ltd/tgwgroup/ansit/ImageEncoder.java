package ltd.tgwgroup.ansit;

import android.graphics.Bitmap;
import android.util.Base64;
import java.io.ByteArrayOutputStream;

/**
 * Image encoding with 2048px downsampling and three selectable formats.
 * PNG is lossless (default), WebP lossless is also lossless with smaller size,
 * JPEG 95 is near-lossless with the smallest size.
 */
final class ImageEncoder {

    enum Format {
        PNG("image/png"),
        WEBP_LOSSLESS("image/webp"),
        JPEG_95("image/jpeg");

        final String mimeType;
        Format(String mimeType) { this.mimeType = mimeType; }

        static Format fromName(String name) {
            if (name == null) return PNG;
            return switch (name.toUpperCase(java.util.Locale.ROOT)) {
                case "WEBP", "WEBP_LOSSLESS", "WEBP-LOSSLESS" -> WEBP_LOSSLESS;
                case "JPEG", "JPEG_95", "JPEG-95", "JPG" -> JPEG_95;
                default -> PNG;
            };
        }
    }

    /** Maximum dimension after downsampling; keeps request size bounded. */
    static final int MAX_DIMENSION = 2048;

    /** Result of encoding: base64 payload, MIME type, byte size and final dimensions. */
    record Encoded(String base64, String mimeType, int byteSize, int width, int height) { }

    /** Downsample so neither dimension exceeds MAX_DIMENSION, preserving aspect ratio. */
    static Bitmap downsample(Bitmap source) {
        int w = source.getWidth(), h = source.getHeight();
        int max = Math.max(w, h);
        if (max <= MAX_DIMENSION) return source;
        float scale = (float) MAX_DIMENSION / max;
        int nw = Math.max(1, Math.round(w * scale));
        int nh = Math.max(1, Math.round(h * scale));
        Bitmap scaled = Bitmap.createScaledBitmap(source, nw, nh, true);
        if (scaled != source) source.recycle();
        return scaled;
    }

    /** Encode with the given format after downsampling. Caller owns the returned bitmap lifecycle. */
    static Encoded encode(Bitmap source, Format format) throws LlmCall.Failure {
        Bitmap bitmap = downsample(source);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            boolean ok;
            int quality;
            switch (format) {
                case WEBP_LOSSLESS -> {
                    ok = bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out);
                    quality = 100;
                }
                case JPEG_95 -> {
                    ok = bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out);
                    quality = 95;
                }
                default -> {
                    ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                    quality = 100;
                }
            }
            if (!ok) throw new LlmCall.Failure("图像编码失败");
            byte[] bytes = out.toByteArray();
            String base64 = Base64.encodeToString(bytes, Base64.NO_WRAP);
            return new Encoded(base64, format.mimeType, bytes.length, bitmap.getWidth(), bitmap.getHeight());
        } finally {
            if (bitmap != source) bitmap.recycle();
        }
    }

    /** Convenience: encode to base64 only (backwards compatible with encodePng). */
    static String encodeBase64(Bitmap source, Format format) throws LlmCall.Failure {
        return encode(source, format).base64();
    }

    private ImageEncoder() { }
}
