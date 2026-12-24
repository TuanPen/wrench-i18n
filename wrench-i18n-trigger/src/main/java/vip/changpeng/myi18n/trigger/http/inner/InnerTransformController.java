package vip.changpeng.myi18n.trigger.http.inner;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import vip.changpeng.myi18n.api.constant.I18nProtocolConstants;
import vip.changpeng.myi18n.api.dto.inner.LocaleResolveResultDTO;
import vip.changpeng.myi18n.api.dto.inner.SidecarStatusDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformCommandDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformResultDTO;
import vip.changpeng.myi18n.api.dto.admin.SimulateRequestDTO;
import vip.changpeng.myi18n.api.dto.admin.SimulateResultDTO;
import vip.changpeng.myi18n.cases.runtime.ISnapshotCase;
import vip.changpeng.myi18n.cases.runtime.ITransformCase;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数据面内部接口：标准转换入口、语言协商、状态查询。
 * /transform：body 为原始响应字节，元数据在 X-I18n-* 头；返回新 body（未改则为空）与头改写说明。
 */
@RestController
@RequestMapping("/inner/v1")
public class InnerTransformController {

    @Resource
    private ITransformCase transformCase;
    @Resource
    private ISnapshotCase snapshotCase;
    @Resource
    private ObjectMapper objectMapper;

    @PostMapping("/transform")
    public ResponseEntity<byte[]> transform(HttpServletRequest request) throws IOException {
        byte[] body = request.getInputStream().readAllBytes();
        TransformCommandDTO command = TransformCommandDTO.builder()
                .requestId(request.getHeader(I18nProtocolConstants.HEADER_REQUEST_ID))
                .route(request.getHeader(I18nProtocolConstants.HEADER_ROUTE))
                .tenant(request.getHeader(I18nProtocolConstants.HEADER_TENANT))
                .channel(request.getHeader(I18nProtocolConstants.HEADER_CHANNEL))
                .userKey(request.getHeader(I18nProtocolConstants.HEADER_USER_KEY))
                .responseStatus(parseInt(request.getHeader(I18nProtocolConstants.HEADER_RESP_STATUS)))
                .contentType(request.getHeader(I18nProtocolConstants.HEADER_RESP_CONTENT_TYPE))
                .contentEncoding(request.getHeader(I18nProtocolConstants.HEADER_RESP_ENCODING))
                .appliedVersion(request.getHeader(I18nProtocolConstants.HEADER_APPLIED))
                .optOut(optOut(request.getHeader(I18nProtocolConstants.HEADER_OPT_OUT)))
                .explicitLocale(request.getHeader(I18nProtocolConstants.HEADER_LOCALE))
                .userLocale(request.getHeader("X-I18n-User-Locale"))
                .cookieLocale(cookieLocale(request.getHeader("Cookie")))
                .acceptLanguage(request.getHeader("Accept-Language"))
                .routeDefaultLocale(request.getHeader("X-I18n-Route-Locale"))
                .body(body)
                .build();
        TransformResultDTO result = transformCase.transform(command);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.set(I18nProtocolConstants.HEADER_CHANGED, String.valueOf(result.isChanged()));
        headers.set(I18nProtocolConstants.HEADER_VERDICT, nullToEmpty(result.getVerdict()));
        if (notBlank(result.getLocale())) {
            headers.set(I18nProtocolConstants.HEADER_LOCALE, result.getLocale());
        }
        if (notBlank(result.getVersion())) {
            headers.set(I18nProtocolConstants.HEADER_VERSION, result.getVersion());
        }
        String delta = encodeDelta(result);
        if (delta != null) {
            headers.set(I18nProtocolConstants.HEADER_DELTA, delta);
        }
        byte[] responseBody = result.isChanged() && result.getBody() != null ? result.getBody() : new byte[0];
        return ResponseEntity.ok().headers(headers).body(responseBody);
    }

    @PostMapping("/simulate")
    public SimulateResultDTO simulate(@RequestBody SimulateRequestDTO request) {
        byte[] bodyBytes = (request.getBody() == null ? "" : request.getBody())
                .getBytes(StandardCharsets.UTF_8);
        TransformCommandDTO command = TransformCommandDTO.builder()
                .requestId("simulate")
                .route(blankToNull(request.getRoute()))
                .responseStatus(request.getResponseStatus())
                .contentType(request.getContentType() == null || request.getContentType().isBlank()
                        ? "application/json" : request.getContentType())
                .contentEncoding("identity")
                .optOut(Boolean.TRUE.equals(request.getOptOut()))
                .explicitLocale(blankToNull(request.getLocale()))
                .userLocale(blankToNull(request.getUserLocale()))
                .cookieLocale(blankToNull(request.getCookieLocale()))
                .acceptLanguage(blankToNull(request.getAcceptLanguage()))
                .routeDefaultLocale(blankToNull(request.getRouteDefaultLocale()))
                .body(bodyBytes)
                .build();
        TransformResultDTO result = transformCase.transform(command);
        String finalBody = result.isChanged() && result.getBody() != null
                ? new String(result.getBody(), StandardCharsets.UTF_8)
                : new String(bodyBytes, StandardCharsets.UTF_8);
        return SimulateResultDTO.builder()
                .changed(result.isChanged())
                .verdict(result.getVerdict())
                .locale(result.getLocale())
                .version(result.getVersion())
                .body(finalBody)
                .setHeaders(result.getSetHeaders() == null ? new LinkedHashMap<>() : result.getSetHeaders())
                .addVary(result.getAddVary() == null ? new java.util.ArrayList<>() : result.getAddVary())
                .removeHeaders(result.getRemoveHeaders() == null ? new java.util.ArrayList<>() : result.getRemoveHeaders())
                .markersResolved(result.getMarkersResolved())
                .missingCount(result.getMissingCount())
                .missingKeys(result.getMissingKeys() == null ? new java.util.ArrayList<>() : result.getMissingKeys())
                .resolvedKeys(result.getResolvedKeys() == null ? new java.util.ArrayList<>() : result.getResolvedKeys())
                .mappingHits(result.getMappingHits())
                .formatHits(result.getFormatHits())
                .ruleId(result.getRuleId())
                .ruleName(result.getRuleName())
                .mode(result.getMode())
                .namespaces(result.getNamespaces() == null ? new java.util.ArrayList<>() : result.getNamespaces())
                .elapsedMs(result.getElapsedMs())
                .build();
    }

    @RequestMapping(path = "/locale/resolve", method = {RequestMethod.GET, RequestMethod.POST})
    public LocaleResolveResultDTO resolveLocale(HttpServletRequest request) {
        String explicit = request.getParameter("locale");
        if (explicit == null || explicit.isBlank()) {
            explicit = request.getParameter("lang");
        }
        if (explicit == null || explicit.isBlank()) {
            explicit = request.getHeader(I18nProtocolConstants.HEADER_LOCALE);
        }
        return transformCase.resolveLocale(
                explicit,
                request.getHeader("X-I18n-User-Locale"),
                cookieLocale(request.getHeader("Cookie")),
                request.getHeader("Accept-Language"),
                request.getHeader("X-I18n-Route-Locale"));
    }

    @GetMapping("/status")
    public SidecarStatusDTO status() {
        return snapshotCase.status();
    }

    private String encodeDelta(TransformResultDTO result) {
        boolean empty = result.getSetHeaders() == null || result.getSetHeaders().isEmpty();
        boolean noVary = result.getAddVary() == null || result.getAddVary().isEmpty();
        boolean noRemove = result.getRemoveHeaders() == null || result.getRemoveHeaders().isEmpty();
        if (empty && noVary && noRemove) {
            return null;
        }
        Map<String, Object> delta = new LinkedHashMap<>();
        delta.put("set", result.getSetHeaders());
        delta.put("addVary", result.getAddVary());
        delta.put("remove", result.getRemoveHeaders());
        try {
            String json = objectMapper.writeValueAsString(delta);
            return URLEncoder.encode(json, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private static Integer parseInt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean optOut(String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim();
        return "off".equalsIgnoreCase(v) || "false".equalsIgnoreCase(v) || "0".equals(v);
    }

    static String cookieLocale(String cookieHeader) {
        if (cookieHeader == null || cookieHeader.isBlank()) {
            return null;
        }
        String lang = null;
        for (String part : cookieHeader.split(";")) {
            String item = part.trim();
            int eq = item.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String name = item.substring(0, eq).trim();
            String value = item.substring(eq + 1).trim();
            if ("locale".equalsIgnoreCase(name)) {
                return value;
            }
            if ("lang".equalsIgnoreCase(name) && lang == null) {
                lang = value;
            }
        }
        return lang;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
