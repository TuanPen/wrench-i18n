package vip.changpeng.myi18n.api.util;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpCompressionSupportTest {

    private static final String SAMPLE = "{\"summary\":\"$i18n{order.items.summary; n=3}\"}";

    @Test
    void encodingClassification() {
        assertTrue(HttpCompressionSupport.isIdentity(null));
        assertTrue(HttpCompressionSupport.isIdentity(" identity "));
        assertTrue(HttpCompressionSupport.isDecodable("gzip"));
        assertTrue(HttpCompressionSupport.isDecodable("x-gzip"));
        assertTrue(HttpCompressionSupport.isDecodable("deflate"));
        assertTrue(HttpCompressionSupport.isCompressed("GZIP"));
        assertFalse(HttpCompressionSupport.isCompressed("identity"));
        assertFalse(HttpCompressionSupport.isDecodable("br"));
        assertFalse(HttpCompressionSupport.isDecodable("gzip, br"));
        assertNull(HttpCompressionSupport.decode(SAMPLE.getBytes(StandardCharsets.UTF_8), "br", 1024));
    }

    @Test
    void identityReturnsBodyWithinLimit() {
        byte[] body = SAMPLE.getBytes(StandardCharsets.UTF_8);
        assertArrayEquals(body, HttpCompressionSupport.decode(body, "identity", body.length));
        assertNull(HttpCompressionSupport.decode(body, "identity", body.length - 1));
    }

    @Test
    void decodesGzipWithinLimit() throws Exception {
        byte[] gz = gzip(SAMPLE);
        assertEquals(SAMPLE, new String(HttpCompressionSupport.decode(gz, "gzip", 4096), StandardCharsets.UTF_8));
        // 解压后超过上限返回 null，调用方透传原始压缩体
        assertNull(HttpCompressionSupport.decode(gz, "gzip", 5));
    }

    @Test
    void decodesDeflateAndRawDeflate() throws Exception {
        byte[] zlib = deflate(SAMPLE, false);
        assertEquals(SAMPLE, new String(HttpCompressionSupport.decode(zlib, "deflate", 4096), StandardCharsets.UTF_8));
        byte[] raw = deflate(SAMPLE, true);
        assertEquals(SAMPLE, new String(HttpCompressionSupport.decode(raw, "deflate", 4096), StandardCharsets.UTF_8));
    }

    @Test
    void corruptBodyReturnsNull() {
        assertNull(HttpCompressionSupport.decode("not gzip".getBytes(StandardCharsets.UTF_8), "gzip", 1024));
    }

    private static byte[] gzip(String text) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    private static byte[] deflate(String text, boolean raw) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, raw);
        try (DeflaterOutputStream stream = new DeflaterOutputStream(out, deflater)) {
            stream.write(text.getBytes(StandardCharsets.UTF_8));
        } finally {
            deflater.end();
        }
        return out.toByteArray();
    }
}
