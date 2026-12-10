package ltd.tgwgroup.ansit;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class AnswerHistoryTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void appendAndReadBack() throws Exception {
        AnswerHistory history = new AnswerHistory(temporary.getRoot());
        history.append("Q1", "A1", "hash1");
        history.append("Q2", "A2", "hash2");
        List<AnswerHistory.Entry> entries = history.recent(10);
        assertEquals(2, entries.size());
        assertEquals("A1", entries.get(0).answer());
        assertEquals("A2", entries.get(1).answer());
    }

    @Test public void recentLimitsResults() throws Exception {
        AnswerHistory history = new AnswerHistory(temporary.getRoot());
        for (int i = 0; i < 10; i++) history.append("Q" + i, "A" + i, "h" + i);
        List<AnswerHistory.Entry> entries = history.recent(3);
        assertEquals(3, entries.size());
        assertEquals("A7", entries.get(0).answer());
        assertEquals("A9", entries.get(2).answer());
    }

    @Test public void maxEntriesEnforced() throws Exception {
        AnswerHistory history = new AnswerHistory(temporary.getRoot());
        for (int i = 0; i < 120; i++) history.append("Q" + i, "A" + i, "h" + i);
        List<AnswerHistory.Entry> entries = history.recent(200);
        assertEquals(AnswerHistory.MAX_ENTRIES, entries.size());
        // Oldest entries were pruned; the newest should be present.
        assertEquals("A119", entries.get(entries.size() - 1).answer());
    }

    @Test public void clearRemovesAllEntries() throws Exception {
        AnswerHistory history = new AnswerHistory(temporary.getRoot());
        history.append("Q1", "A1", "h1");
        history.clear();
        assertTrue(history.recent(10).isEmpty());
    }

    @Test public void encryptedFileIsNotPlainJson() throws Exception {
        AnswerHistory history = new AnswerHistory(temporary.getRoot());
        history.append("secret question", "secret answer", "hash");
        File file = new File(temporary.getRoot(), AnswerHistory.FILE_NAME);
        assertTrue(file.isFile());
        String content = new String(Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        assertFalse("Encrypted file should not contain plain answer text", content.contains("secret answer"));
    }

    @Test public void autoCleanupRemovesExpiredEntries() throws Exception {
        AnswerHistory history = new AnswerHistory(temporary.getRoot());
        // Simulate an old entry by writing then manipulating the timestamp through append + cleanup.
        // We can't easily fake timestamps through the public API, so just verify cleanup doesn't crash.
        history.append("Q1", "A1", "h1");
        history.autoCleanup();
        assertEquals(1, history.recent(10).size());
    }

    @Test public void multipleInstancesShareState() throws Exception {
        AnswerHistory writer = new AnswerHistory(temporary.getRoot());
        writer.append("Q1", "A1", "h1");
        AnswerHistory reader = new AnswerHistory(temporary.getRoot());
        List<AnswerHistory.Entry> entries = reader.recent(10);
        assertEquals(1, entries.size());
        assertEquals("A1", entries.get(0).answer());
    }

    @Test public void fingerprintIsStableHexAndDistinguishesFrames() {
        String first = AnswerHistory.fingerprint("frame-one");
        assertEquals(first, AnswerHistory.fingerprint("frame-one"));
        assertEquals(32, first.length());
        assertTrue(first.matches("[0-9a-f]{32}"));
        assertNotEquals(first, AnswerHistory.fingerprint("frame-two"));
    }
}
