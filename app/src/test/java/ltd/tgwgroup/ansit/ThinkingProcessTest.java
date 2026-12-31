package ltd.tgwgroup.ansit;

import org.junit.Test;
import static org.junit.Assert.*;

public class ThinkingProcessTest {
    @Test public void reasoningContentFieldIsSeparatedFromAnswer() {
        LlmCall.Result r = LlmCall.splitReasoning("1.B  2.C", "先读题，排除干扰项");
        assertEquals("1.B  2.C", r.answer());
        assertEquals("先读题，排除干扰项", r.reasoning());
    }

    @Test public void thinkTagsAreStrippedFromAnswerAndCollected() {
        LlmCall.Result r = LlmCall.splitReasoning("<think>第一步分析条件\n第二步计算</think>\n答案是 24", "");
        assertEquals("答案是 24", r.answer());
        assertEquals("第一步分析条件\n第二步计算", r.reasoning());
    }

    @Test public void multipleThinkBlocksAndSurroundingWhitespaceAreCleaned() {
        LlmCall.Result r = LlmCall.splitReasoning("前文 <think> 第一段 </think> 中间 <think>第二段</think> 答案", "字段思考");
        assertEquals("前文  中间  答案", r.answer());
        assertTrue(r.reasoning().startsWith("字段思考"));
        assertTrue(r.reasoning().contains("第一段"));
        assertTrue(r.reasoning().contains("第二段"));
        assertFalse(r.answer().contains("<think>"));
    }

    @Test public void orphanClosingThinkTagIsHandledForCompatibleEndpoints() {
        LlmCall.Result r = LlmCall.splitReasoning("只省略了开标签的思考\n</think>\n最终答案：A", null);
        assertEquals("最终答案：A", r.answer());
        assertEquals("只省略了开标签的思考", r.reasoning());
    }

    @Test public void unclosedThinkBlockDoesNotLeakMarkupIntoAnswer() {
        LlmCall.Result r = LlmCall.splitReasoning("<think>还没写完的思考", "");
        assertEquals("", r.answer());
        assertEquals("还没写完的思考", r.reasoning());
    }

    @Test public void alternativeReasoningFieldAndDuplicateAvoidanceWork() {
        LlmCall.Result alt = LlmCall.splitReasoning("B", "备用字段");
        assertEquals("B", alt.answer());
        assertEquals("备用字段", alt.reasoning());
        LlmCall.Result dup = LlmCall.splitReasoning("<think>同一段</think>答案", "同一段");
        assertEquals("同一段", dup.reasoning());
    }

    @Test public void veryLongReasoningIsBounded() {
        String longReasoning = "想".repeat(LlmCall.MAX_REASONING_CHARS + 500);
        LlmCall.Result r = LlmCall.splitReasoning("<think>" + longReasoning + "</think>短答案", "");
        assertEquals("短答案", r.answer());
        assertEquals(LlmCall.MAX_REASONING_CHARS, r.reasoning().length());
    }

    @Test public void overlayFormatOnlyAddsThinkingWhenEnabledAndPresent() {
        String plain = ThinkingDisplay.format("1.B", "过程", false);
        assertEquals("1.B", plain);
        String noReasoning = ThinkingDisplay.format("1.B", "  ", true);
        assertEquals("1.B", noReasoning);
        String shown = ThinkingDisplay.format("1.B", "先看题\n排除 C", true);
        assertEquals("【思考过程】\n先看题\n排除 C\n\n【答案】\n1.B", shown);
        // Final answer itself stays complete even with a long thinking section.
        String longAnswer = "答案".repeat(5000);
        assertTrue(ThinkingDisplay.format(longAnswer, "推理", true).endsWith(longAnswer));
    }
}
