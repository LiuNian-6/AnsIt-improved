package ltd.tgwgroup.ansit;

import org.junit.Test;
import static org.junit.Assert.*;

public class AnsItErrorTest {
    @Test public void networkErrorsMapToNetworkCategory() {
        AnsItError e = AnsItError.classify(new java.net.SocketTimeoutException("connect timed out"));
        assertTrue(e instanceof AnsItError.Network);
        assertTrue(e.toUserMessage().contains("网络"));
    }
    @Test public void apiResponseTimeoutAndDropDoNotBlameNetworkConnectivity() {
        AnsItError timeout = AnsItError.classify(new LlmCall.Failure("模型接口响应超时（模型可能仍在后台生成），请重试或开启思考过程可视化"));
        assertEquals("模型接口响应超时（模型可能仍在后台生成），请重试或开启思考过程可视化", timeout.toUserMessage());
        AnsItError drop = AnsItError.classify(new LlmCall.Failure("模型接口响应传输中断（模型可能仍在后台生成），请重试"));
        assertFalse(drop.toUserMessage().contains("网络连接失败"));
        assertEquals("模型接口响应传输中断（模型可能仍在后台生成），请重试", drop.toUserMessage());
    }
    @Test public void authErrorsMapToApiAuth() {
        AnsItError e = AnsItError.classify(new LlmCall.Failure("模型接口认证或访问失败，请检查对应的 API Key 和权限（HTTP 401）"));
        assertTrue(e instanceof AnsItError.Api);
        assertEquals(AnsItError.Api.Kind.AUTH, ((AnsItError.Api) e).kind);
        assertTrue(e.toUserMessage().contains("认证"));
    }
    @Test public void rateLimitErrorsMapToApiRateLimit() {
        AnsItError e = AnsItError.classify(new LlmCall.Failure("模型接口限流或额度不足（HTTP 429）"));
        assertTrue(e instanceof AnsItError.Api);
        assertEquals(AnsItError.Api.Kind.RATE_LIMIT, ((AnsItError.Api) e).kind);
        assertTrue(e.toUserMessage().contains("频繁") || e.toUserMessage().contains("额度"));
    }
    @Test public void balanceErrorsMapToApiBalance() {
        AnsItError e = AnsItError.classify(new LlmCall.Failure("余额不足（HTTP 402）"));
        assertTrue(e instanceof AnsItError.Api);
        assertEquals(AnsItError.Api.Kind.BALANCE, ((AnsItError.Api) e).kind);
        assertTrue(e.toUserMessage().contains("余额"));
    }
    @Test public void contextFullMapsToApiContextFull() {
        AnsItError e = AnsItError.classify(new LlmCall.ContextFull());
        assertTrue(e instanceof AnsItError.Api);
        assertEquals(AnsItError.Api.Kind.CONTEXT_FULL, ((AnsItError.Api) e).kind);
        assertTrue(e.toUserMessage().contains("上下文"));
    }
    @Test public void invalidConfigMapsToApiBadRequest() {
        AnsItError e = AnsItError.classify(new ApiConfig.Invalid("地址无效"));
        assertTrue(e instanceof AnsItError.Api);
        assertEquals(AnsItError.Api.Kind.BAD_REQUEST, ((AnsItError.Api) e).kind);
    }
    @Test public void rootErrorsMapToRootCategory() {
        AnsItError e = AnsItError.classify(new IllegalStateException("Root service did not stop"));
        assertTrue(e instanceof AnsItError.Root);
    }
    @Test public void unknownErrorsMapToUnknownCategory() {
        AnsItError e = AnsItError.classify(new RuntimeException("boom"));
        assertTrue(e instanceof AnsItError.Unknown);
        assertTrue(e.toUserMessage().contains("未知") || e.toUserMessage().contains("boom"));
    }
    @Test public void nullThrowableMapsToUnknown() {
        assertTrue(AnsItError.classify(null) instanceof AnsItError.Unknown);
    }
    @Test public void connectionIoExceptionMapsToNetwork() {
        AnsItError e = AnsItError.classify(new java.io.IOException("Connection refused"));
        assertTrue(e instanceof AnsItError.Network);
    }
    @Test public void eachCategoryHasChineseUserMessage() {
        assertTrue(new AnsItError.Network(null).toUserMessage().length() > 0);
        assertTrue(new AnsItError.Api(AnsItError.Api.Kind.SERVER, null).toUserMessage().length() > 0);
        assertTrue(new AnsItError.Root(null).toUserMessage().length() > 0);
        assertTrue(new AnsItError.Hook(null).toUserMessage().length() > 0);
        assertTrue(new AnsItError.Unknown(null).toUserMessage().length() > 0);
    }
}
