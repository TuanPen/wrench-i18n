package vip.changpeng.myi18n.trigger.http.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

/**
 * 数据面内部接口令牌校验：配置了 internal-token 时，核心内部接口必须携带一致的 X-Internal-Token。
 * 未配置令牌（本地开发）时放行，生产由启动检查强制配置。
 */
public final class InternalTokenVerifier {

    /** 需要令牌的运行时内部接口（分发接口由控制面自行校验） */
    private static final Set<String> PROTECTED_PATHS = Set.of(
            "/inner/v1/transform",
            "/inner/v1/simulate",
            "/inner/v1/locale/resolve",
            "/inner/v1/status");

    private InternalTokenVerifier() {
    }

    public static boolean requiresToken(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        String normalized = path.length() > 1 && path.endsWith("/")
                ? path.substring(0, path.length() - 1) : path;
        return PROTECTED_PATHS.contains(normalized);
    }

    public static boolean isAllowed(String configuredToken, String providedToken) {
        if (configuredToken == null || configuredToken.isBlank()) {
            return true;
        }
        if (providedToken == null || providedToken.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                configuredToken.trim().getBytes(StandardCharsets.UTF_8),
                providedToken.trim().getBytes(StandardCharsets.UTF_8));
    }
}
