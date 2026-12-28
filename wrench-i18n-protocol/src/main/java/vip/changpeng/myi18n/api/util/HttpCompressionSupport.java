package vip.changpeng.myi18n.api.util;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * 响应体压缩协商与有界解压（gzip / deflate）。仅用于接入侧在转换前还原响应体，
 * 超过上限、格式不支持或损坏时返回 null，由调用方回退为原样透传。
 */
public final class HttpCompressionSupport {

    private HttpCompressionSupport() {
    }

    public static boolean isIdentity(String contentEncoding) {
        return contentEncoding == null || contentEncoding.isBlank()
                || "identity".equalsIgnoreCase(contentEncoding.trim());
    }

    public static boolean isCompressed(String contentEncoding) {
        return "gzip".equals(normalize(contentEncoding)) || "deflate".equals(normalize(contentEncoding));
    }

    public static boolean isDecodable(String contentEncoding) {
        if (isIdentity(contentEncoding)) {
            return true;
        }
        String value = normalize(contentEncoding);
        return "gzip".equals(value) || "deflate".equals(value);
    }

    /**
     * 解压响应体；identity 直接返回原字节。返回 null 表示不支持、解压失败或超过 maxBytes。
     */
    public static byte[] decode(byte[] body, String contentEncoding, int maxBytes) {
        if (body == null || maxBytes <= 0) {
            return null;
        }
        if (isIdentity(contentEncoding)) {
            return body.length <= maxBytes ? body : null;
        }
        if (!isDecodable(contentEncoding)) {
            return null;
        }
        String value = normalize(contentEncoding);
        try {
            if ("gzip".equals(value)) {
                try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(body))) {
                    return readBounded(in, maxBytes);
                }
            }
            try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(body))) {
                byte[] decoded = readBounded(in, maxBytes);
                if (decoded != null) {
                    return decoded;
                }
                // 超过上限时不再尝试 raw deflate，避免重复解压放大
                return null;
            } catch (IOException zlibError) {
                // 部分服务端 deflate 为裸流（无 zlib 头），回退 raw inflate
                try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(body), new Inflater(true))) {
                    return readBounded(in, maxBytes);
                }
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static byte[] readBounded(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(8192, maxBytes));
        byte[] buffer = new byte[4096];
        int total = 0;
        int n;
        while ((n = in.read(buffer)) != -1) {
            total += n;
            if (total > maxBytes) {
                return null;
            }
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static String normalize(String contentEncoding) {
        if (contentEncoding == null) {
            return "";
        }
        String value = contentEncoding.trim().toLowerCase(Locale.ROOT);
        if (value.contains(",")) {
            return "";
        }
        return "x-gzip".equals(value) ? "gzip" : value;
    }
}
