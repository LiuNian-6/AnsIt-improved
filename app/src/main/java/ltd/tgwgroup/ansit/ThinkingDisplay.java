package ltd.tgwgroup.ansit;

/** Live overlay text while thinking streams; after completion the overlay shows only the final answer. */
final class ThinkingDisplay {
    static final String THINKING_STATUS = "正在思考…";
    static final String ANSWER_STATUS = "正在生成答案…";

    static String liveThinking(String reasoning) {
        String clean = reasoning == null ? "" : reasoning.trim();
        return clean.isEmpty() ? THINKING_STATUS : THINKING_STATUS + "\n\n" + clean;
    }

    static String liveAnswer(String answer) {
        return answer == null || answer.isBlank() ? ANSWER_STATUS : answer.trim();
    }

    private ThinkingDisplay() { }
}
