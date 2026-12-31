package ltd.tgwgroup.ansit;

import org.junit.Test;
import static org.junit.Assert.*;

public class ThinkingProcessTest {
    @Test public void splitReasoningExtractsThinkBlocks() {
        assertEquals(new LlmCall.Result("1.B  2.D", "排除 A 和 C"),
            LlmCall.splitReasoning("<think>排除 A 和 C</think>1.B  2.D", ""));
    }

    @Test public void splitReasoningMergesReasoningFieldAndTagsWithoutDuplicates() {
        LlmCall.Result result = LlmCall.splitReasoning("<think>继续分析</think>答案", "先读题干");
        assertEquals("答案", result.answer());
        assertEquals("先读题干\n\n继续分析", result.reasoning());
    }

    @Test public void splitReasoningHandlesUnclosedThinkAndLeadingOrphanCloseTag() {
        LlmCall.Result unfinished = LlmCall.splitReasoning("<think>一直在想", "");
        assertEquals("", unfinished.answer());
        assertEquals("一直在想", unfinished.reasoning());
        LlmCall.Result orphan = LlmCall.splitReasoning("先推导几步</think>1.B", "");
        assertEquals("1.B", orphan.answer());
        assertEquals("先推导几步", orphan.reasoning());
    }

    @Test public void splitReasoningLeavesNormalAnswerUntouchedWhenNoThinkingMarkup() {
        assertEquals(new LlmCall.Result("1.A  2.C", ""), LlmCall.splitReasoning("1.A  2.C", null));
    }

    @Test public void splitReasoningTruncatesHugeReasoningSafely() {
        String huge = "<think>" + "想".repeat(70_000) + "</think>最终答案";
        LlmCall.Result result = LlmCall.splitReasoning(huge, "");
        assertEquals("最终答案", result.answer());
        assertEquals(LlmCall.MAX_REASONING_CHARS, result.reasoning().length());
    }

    @Test public void liveThinkingShowsThinkingHeaderAndBlankFallback() {
        assertEquals("正在思考…", ThinkingDisplay.liveThinking(""));
        assertEquals("正在思考…\n\n先看题\n排除 C", ThinkingDisplay.liveThinking("  先看题\n排除 C  "));
    }

    @Test public void liveAnswerNeverIncludesThinkingAndFallsBackWhileAnswerEmpty() {
        assertEquals("正在生成答案…", ThinkingDisplay.liveAnswer("  "));
        assertEquals("1.B  2.D", ThinkingDisplay.liveAnswer("  1.B  2.D "));
    }
}
