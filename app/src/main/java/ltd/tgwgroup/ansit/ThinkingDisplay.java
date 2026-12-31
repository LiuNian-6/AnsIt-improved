package ltd.tgwgroup.ansit;

/** Formats model reasoning above the final answer for the overlay when visualization is enabled. */
final class ThinkingDisplay {
    static final String THINKING_HEADER = "【思考过程】";
    static final String ANSWER_HEADER = "【答案】";

    static String format(String answer, String reasoning, boolean showThinking) {
        String cleanAnswer = answer == null ? "" : answer;
        String cleanReasoning = reasoning == null ? "" : reasoning.trim();
        if (!showThinking || cleanReasoning.isEmpty()) return cleanAnswer;
        return THINKING_HEADER + "\n" + cleanReasoning + "\n\n" + ANSWER_HEADER + "\n" + cleanAnswer;
    }

    private ThinkingDisplay() { }
}
