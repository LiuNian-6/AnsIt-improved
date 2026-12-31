package ltd.tgwgroup.ansit;

/**
 * Unified error classification for user-facing messages.
 * Categories: Network / Api / Root / Hook / Unknown.
 * Api further distinguishes auth, rate-limit and balance failures.
 */
public abstract sealed class AnsItError permits AnsItError.Network, AnsItError.Api, AnsItError.Root, AnsItError.Hook, AnsItError.Unknown {

    /** Connection failure, timeout, DNS or TLS error. */
    public static final class Network extends AnsItError {
        public Network(String detail) { super(detail); }
        @Override public String toUserMessage() {
            if (detail == null) return "网络连接失败，请检查网络后重试";
            // Already-localized messages from LlmCall describe timeouts or mid-response drops, not a dead network.
            return detail.matches("(?s).*[\\u4e00-\\u9fff].*") ? detail : "网络连接失败：" + detail;
        }
    }

    /** HTTP-level or protocol-level API error. */
    public static final class Api extends AnsItError {
        public enum Kind { AUTH, RATE_LIMIT, BALANCE, CONTEXT_FULL, BAD_REQUEST, SERVER, INVALID_RESPONSE, OTHER }
        public final Kind kind;
        public Api(Kind kind, String detail) { super(detail); this.kind = kind; }
        @Override public String toUserMessage() {
            return switch (kind) {
                case AUTH -> "认证失败，请检查 API Key 与权限" + (detail == null ? "" : "（" + detail + "）");
                case RATE_LIMIT -> "请求过于频繁或额度不足，请稍后重试";
                case BALANCE -> "账户余额不足，请充值后重试";
                case CONTEXT_FULL -> "上下文已满，请开启新会话";
                case BAD_REQUEST -> "请求格式有误，请检查模型与接口配置";
                case SERVER -> "服务端暂时不可用，请稍后重试";
                case INVALID_RESPONSE -> "返回数据格式异常，请确认接口兼容 Chat Completions";
                case OTHER -> detail == null ? "模型接口请求失败" : "模型接口请求失败：" + detail;
            };
        }
    }

    /** Root service not running, permission denied or bootstrap failure. */
    public static final class Root extends AnsItError {
        public Root(String detail) { super(detail); }
        @Override public String toUserMessage() {
            return detail == null ? "Root 服务不可用，请检查 Root 授权" : detail;
        }
    }

    /** LSPosed / SystemUI hook not loaded or outdated. */
    public static final class Hook extends AnsItError {
        public Hook(String detail) { super(detail); }
        @Override public String toUserMessage() {
            return detail == null ? "系统界面 Hook 未加载，请在 LSPosed 启用模块并重启系统界面" : detail;
        }
    }

    /** Anything that does not fit the categories above. */
    public static final class Unknown extends AnsItError {
        public Unknown(String detail) { super(detail); }
        @Override public String toUserMessage() {
            return detail == null ? "发生未知错误，请重试" : detail;
        }
    }

    protected final String detail;
    protected AnsItError(String detail) { this.detail = detail; }

    /** Friendly Chinese message for display in the overlay or toast. */
    public abstract String toUserMessage();

    /**
     * Map an arbitrary throwable to a classified error.
     * Recognises LlmCall.Failure / ContextFull, ApiConfig.Invalid and RootServiceStarter IO failures.
     */
    public static AnsItError classify(Throwable t) {
        if (t == null) return new Unknown(null);
        if (t instanceof LlmCall.ContextFull) return new Api(Api.Kind.CONTEXT_FULL, t.getMessage());
        if (t instanceof LlmCall.Failure) {
            String msg = t.getMessage() == null ? "" : t.getMessage();
            if (msg.contains("认证") || msg.contains("HTTP 401") || msg.contains("HTTP 403"))
                return new Api(Api.Kind.AUTH, msg);
            if (msg.contains("限流") || msg.contains("HTTP 429"))
                return new Api(Api.Kind.RATE_LIMIT, msg);
            if (msg.contains("余额") || msg.contains("HTTP 402"))
                return new Api(Api.Kind.BALANCE, msg);
            if (msg.contains("超时")) return new Network(msg);
            if (msg.contains("传输中断") || msg.contains("中途断开")) return new Unknown(msg);
            if (msg.contains("连接失败")) return new Network(msg);
            if (msg.contains("返回格式"))
                return new Api(Api.Kind.INVALID_RESPONSE, msg);
            if (msg.contains("HTTP 5"))
                return new Api(Api.Kind.SERVER, msg);
            return new Api(Api.Kind.OTHER, msg);
        }
        if (t instanceof ApiConfig.Invalid) return new Api(Api.Kind.BAD_REQUEST, t.getMessage());
        if (t instanceof java.net.SocketTimeoutException || t instanceof java.net.UnknownHostException
            || t instanceof java.io.IOException && t.getMessage() != null
                && (t.getMessage().contains("Connection") || t.getMessage().contains("timeout")
                    || t.getMessage().contains("网络") || t.getMessage().contains("连接")))
            return new Network(t.getMessage());
        if (t instanceof SecurityException && t.getMessage() != null && t.getMessage().contains("Root"))
            return new Root(t.getMessage());
        if (t instanceof IllegalStateException && t.getMessage() != null
            && (t.getMessage().contains("Root") || t.getMessage().contains("service") || t.getMessage().contains("Service")))
            return new Root(t.getMessage());
        return new Unknown(t.getMessage());
    }
}
