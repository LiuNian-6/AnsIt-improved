package ltd.tgwgroup.ansit;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Encrypted answer history with auto-cleanup. Entries are AES-GCM encrypted at rest.
 * Both the root service and the app process share the same key file in the app's files dir.
 *
 * <p>The question is a screenshot, which must never reach disk, so {@link Entry#question()}
 * stays empty for entries written by the root service. Export and display therefore treat a
 * blank question as "not recorded" rather than emitting an empty heading.
 */
final class AnswerHistory {
    static final String FILE_NAME = "answer-history.enc";
    static final String KEY_FILE = "answer-history.key";
    static final int MAX_ENTRIES = 100;
    static final long MAX_AGE_MILLIS = 30L * 24 * 60 * 60 * 1000; // 30 days
    private static final int GCM_TAG_BITS = 128;
    private static final int GCM_IV_BYTES = 12;
    private static final int FINGERPRINT_HEX = 32;

    record Entry(String question, String answer, long timestamp, String imageHash) { }

    /**
     * Stable content fingerprint of one captured frame. Unlike {@link String#hashCode()} this is
     * collision-resistant, never negative and identical across processes and releases, so it can
     * identify a frame without persisting the frame itself.
     */
    static String fingerprint(String base64) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(base64.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(FINGERPRINT_HEX);
            for (int i = 0; i < FINGERPRINT_HEX / 2; i++) hex.append(String.format("%02x", digest[i]));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private final File dataFile;
    private final File keyFile;

    AnswerHistory(File dir) {
        this.dataFile = new File(dir, FILE_NAME);
        this.keyFile = new File(dir, KEY_FILE);
    }

    synchronized void append(String question, String answer, String imageHash) throws Exception {
        List<Entry> entries = load();
        entries.add(new Entry(question == null ? "" : question,
            answer == null ? "" : answer, System.currentTimeMillis(),
            imageHash == null ? "" : imageHash));
        autoCleanup(entries);
        save(entries);
    }

    synchronized List<Entry> recent(int limit) throws Exception {
        List<Entry> entries = load();
        autoCleanup(entries);
        if (entries.size() > limit) entries = entries.subList(entries.size() - limit, entries.size());
        return entries;
    }

    synchronized void clear() throws Exception {
        save(new ArrayList<>());
    }

    synchronized void autoCleanup() throws Exception {
        List<Entry> entries = load();
        autoCleanup(entries);
        save(entries);
    }

    private void autoCleanup(List<Entry> entries) {
        long cutoff = System.currentTimeMillis() - MAX_AGE_MILLIS;
        entries.removeIf(e -> e.timestamp() < cutoff);
        while (entries.size() > MAX_ENTRIES) entries.remove(0);
    }

    // --- AES-GCM encryption at rest ---

    private SecretKey loadOrCreateKey() throws Exception {
        if (keyFile.isFile()) {
            byte[] raw = Files.readAllBytes(keyFile.toPath());
            if (raw.length == 32) return new SecretKeySpec(raw, "AES");
        }
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        Files.write(keyFile.toPath(), key);
        try { android.system.Os.chmod(keyFile.getPath(), 0600); }
        catch (Throwable ignored) { /* best effort */ }
        return new SecretKeySpec(key, "AES");
    }

    private byte[] encrypt(byte[] plaintext, SecretKey key) throws Exception {
        byte[] iv = new byte[GCM_IV_BYTES];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] ciphertext = cipher.doFinal(plaintext);
        byte[] out = new byte[iv.length + ciphertext.length];
        System.arraycopy(iv, 0, out, 0, iv.length);
        System.arraycopy(ciphertext, 0, out, iv.length, ciphertext.length);
        return out;
    }

    private byte[] decrypt(byte[] data, SecretKey key) throws Exception {
        if (data.length < GCM_IV_BYTES + 16) throw new IllegalArgumentException("History file corrupted");
        byte[] iv = new byte[GCM_IV_BYTES];
        System.arraycopy(data, 0, iv, 0, GCM_IV_BYTES);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        return cipher.doFinal(data, GCM_IV_BYTES, data.length - GCM_IV_BYTES);
    }

    private List<Entry> load() throws Exception {
        if (!dataFile.isFile()) return new ArrayList<>();
        byte[] raw = Files.readAllBytes(dataFile.toPath());
        if (raw.length == 0) return new ArrayList<>();
        SecretKey key = loadOrCreateKey();
        byte[] plain = decrypt(raw, key);
        JSONArray array = new JSONArray(new String(plain, StandardCharsets.UTF_8));
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.getJSONObject(i);
            entries.add(new Entry(obj.optString("q", ""), obj.optString("a", ""),
                obj.optLong("t", 0), obj.optString("h", "")));
        }
        return entries;
    }

    private void save(List<Entry> entries) throws Exception {
        JSONArray array = new JSONArray();
        for (Entry e : entries) {
            array.put(new JSONObject().put("q", e.question()).put("a", e.answer())
                .put("t", e.timestamp()).put("h", e.imageHash()));
        }
        SecretKey key = loadOrCreateKey();
        byte[] encrypted = encrypt(array.toString().getBytes(StandardCharsets.UTF_8), key);
        // Write via temp + rename for atomicity.
        File tmp = new File(dataFile.getPath() + ".tmp");
        Files.write(tmp.toPath(), encrypted);
        try { android.system.Os.chmod(tmp.getPath(), 0600); }
        catch (Throwable ignored) { }
        if (!tmp.renameTo(dataFile)) {
            Files.write(dataFile.toPath(), encrypted);
            tmp.delete();
        }
    }
}
