package vip.changpeng.myi18n.trigger.http.common;

import jakarta.annotation.Resource;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import vip.changpeng.myi18n.api.constant.I18nProtocolConstants;
import vip.changpeng.myi18n.infrastructure.config.SidecarProperties;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 数据面内部接口令牌拦截：配置 wrench.i18n.sidecar.internal-token 后，
 * /inner/v1/{transform,simulate,locale/resolve,status} 必须带 X-Internal-Token，否则 401。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class InternalTokenFilter extends OncePerRequestFilter {

    private static final String UNAUTHORIZED_BODY =
            "{\"success\":false,\"code\":\"4001\",\"info\":\"invalid internal token\",\"data\":null}";

    @Resource
    private SidecarProperties sidecarProperties;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!InternalTokenVerifier.requiresToken(path)) {
            chain.doFilter(request, response);
            return;
        }
        String provided = request.getHeader(I18nProtocolConstants.HEADER_INTERNAL_TOKEN);
        if (!InternalTokenVerifier.isAllowed(sidecarProperties.getInternalToken(), provided)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(UNAUTHORIZED_BODY);
            return;
        }
        chain.doFilter(request, response);
    }
}
