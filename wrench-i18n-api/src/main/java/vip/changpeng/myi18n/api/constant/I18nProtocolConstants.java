package vip.changpeng.myi18n.api.constant;

/**
 * 数据面协议 v1 常量：头名称、默认端口、判定结果。
 * <p>
 * 该协议是控制面 / 数据面 / 接入壳（网关钩子或代理）之间的冻结契约，破坏性修改需升主版本。
 */
public final class I18nProtocolConstants {

    private I18nProtocolConstants() {
    }

    public static final String PROTOCOL_VERSION = "v1";

    // ===== 数据面端口 / 路径 =====
    public static final int SIDECAR_DEFAULT_PORT = 18080;
    public static final int CONTROL_DEFAULT_PORT = 18081;
    public static final String TRANSFORM_PATH = "/inner/v1/transform";
    public static final String LOCALE_RESOLVE_PATH = "/inner/v1/locale/resolve";
    public static final String STATUS_PATH = "/inner/v1/status";

    // ===== 分发接口路径 =====
    public static final String DISTRIBUTION_POINTER_PATH = "/inner/v1/distribution/pointer";
    public static final String DISTRIBUTION_MANIFEST_PATH = "/inner/v1/distribution/manifests/{version}";
    public static final String DISTRIBUTION_BLOB_PATH = "/inner/v1/distribution/blobs/{sha256}";

    // ===== 请求 / 响应头 =====
    public static final String HEADER_PROTOCOL = "X-I18n-Protocol";
    public static final String HEADER_REQUEST_ID = "X-Request-Id";
    public static final String HEADER_ROUTE = "X-I18n-Route";
    public static final String HEADER_TENANT = "X-I18n-Tenant";
    public static final String HEADER_CHANNEL = "X-I18n-Channel";
    public static final String HEADER_USER_KEY = "X-I18n-User-Key";
    public static final String HEADER_LOCALE = "X-I18n-Locale";
    public static final String HEADER_LOCALE_SIGNALS = "X-I18n-Locale-Signals";
    public static final String HEADER_RESP_STATUS = "X-I18n-Resp-Status";
    public static final String HEADER_RESP_CONTENT_TYPE = "X-I18n-Resp-Content-Type";
    public static final String HEADER_RESP_ENCODING = "X-I18n-Resp-Encoding";
    public static final String HEADER_RESP_BYTES = "X-I18n-Resp-Bytes";
    public static final String HEADER_APPLIED = "X-I18n-Applied";
    public static final String HEADER_OPT_OUT = "X-I18n";
    public static final String HEADER_INTERNAL_TOKEN = "X-Internal-Token";

    public static final String HEADER_CHANGED = "X-I18n-Changed";
    public static final String HEADER_VERDICT = "X-I18n-Verdict";
    public static final String HEADER_VERSION = "X-I18n-Version";
    public static final String HEADER_DELTA = "X-I18n-Delta";
    public static final String HEADER_CHECKSUM = "X-Checksum";

    // ===== verdict =====
    public static final String VERDICT_HIT = "hit";
    public static final String VERDICT_MISS = "miss";
    public static final String VERDICT_SKIP = "skip";
    public static final String VERDICT_DEGRADED = "degraded";

    // ===== 默认值 =====
    public static final int DEFAULT_MAX_BODY_BYTES = 262_144;
    public static final int DEFAULT_LOCAL_READ_TIMEOUT_MS = 30;
    public static final int DEFAULT_REMOTE_READ_TIMEOUT_MS = 50;

    public static final String MARKER_PREFIX_I18N = "$i18n{";
}
