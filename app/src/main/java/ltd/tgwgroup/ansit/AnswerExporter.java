package ltd.tgwgroup.ansit;

import java.util.List;

/** Export answers to plain text and Markdown formats. */
final class AnswerExporter {

    /** Format a single answer entry as plain text. */
    static String toPlainText(String answer) {
        return answer == null ? "" : answer;
    }

    /** Format one or more history entries as Markdown. */
    static String toMarkdown(List<AnswerHistory.Entry> entries) {
        StringBuilder md = new StringBuilder();
        md.append("# AnsIt 答案记录\n\n");
        for (AnswerHistory.Entry entry : entries) {
            md.append("---\n\n");
            if (entry.timestamp() > 0) {
                md.append("**时间**：`").append(formatTime(entry.timestamp())).append("`\n\n");
            }
            if (entry.question() != null && !entry.question().isBlank()) {
                md.append("**题目**：").append(entry.question()).append("\n\n");
            }
            md.append("**答案**：\n\n").append(entry.answer() == null ? "" : entry.answer()).append("\n\n");
        }
        return md.toString();
    }

    /** Format a single answer as Markdown with optional question context. */
    static String toMarkdown(String question, String answer) {
        StringBuilder md = new StringBuilder();
        md.append("# AnsIt 答案\n\n");
        if (question != null && !question.isBlank()) md.append("**题目**：").append(question).append("\n\n");
        md.append("**答案**：\n\n").append(answer == null ? "" : answer).append("\n");
        return md.toString();
    }

    private static String formatTime(long millis) {
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault());
        return fmt.format(new java.util.Date(millis));
    }

    private AnswerExporter() { }
}
