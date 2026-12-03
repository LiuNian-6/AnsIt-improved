package ltd.tgwgroup.ansit;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AnswerExporterTest {

    @Test public void plainTextReturnsAnswerAsIs() {
        assertEquals("Hello", AnswerExporter.toPlainText("Hello"));
        assertEquals("", AnswerExporter.toPlainText(null));
        assertEquals("", AnswerExporter.toPlainText(""));
    }

    @Test public void markdownSingleEntryContainsQuestionAndAnswer() {
        String md = AnswerExporter.toMarkdown("1+1=?", "答案是 2");
        assertTrue(md.contains("# AnsIt 答案"));
        assertTrue(md.contains("1+1=?"));
        assertTrue(md.contains("答案是 2"));
    }

    @Test public void markdownSingleEntryWithoutQuestion() {
        String md = AnswerExporter.toMarkdown(null, "Just the answer");
        assertTrue(md.contains("Just the answer"));
        assertFalse(md.contains("**题目**"));
    }

    @Test public void markdownHistoryListFormatsAllEntries() {
        List<AnswerHistory.Entry> entries = Arrays.asList(
            new AnswerHistory.Entry("Q1", "A1", 1700000000000L, "h1"),
            new AnswerHistory.Entry("Q2", "A2", 1700000100000L, "h2")
        );
        String md = AnswerExporter.toMarkdown(entries);
        assertTrue(md.contains("# AnsIt 答案记录"));
        assertTrue(md.contains("Q1"));
        assertTrue(md.contains("A1"));
        assertTrue(md.contains("Q2"));
        assertTrue(md.contains("A2"));
    }

    @Test public void markdownEmptyListIsHeaderOnly() {
        String md = AnswerExporter.toMarkdown(List.of());
        assertTrue(md.contains("# AnsIt 答案记录"));
        assertFalse(md.contains("---"));
    }
}
