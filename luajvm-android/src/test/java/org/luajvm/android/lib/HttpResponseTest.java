package org.luajvm.android.lib;

import org.junit.Test;
import org.luajvm.android.runtime.LuaConfig;
import org.luajvm.core.LuaTable;
import org.luajvm.core.LuaValue;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HttpResponseTest {
    @Test
    @SuppressWarnings("deprecation")
    public void legacyFlagKeepsPlatformCertificateChecks() {
        try {
            LuaConfig.setSslTrustAll(true);
            assertFalse(LuaConfig.isSslTrustAll());
        } finally {
            LuaConfig.setSslTrustAll(false);
        }
    }

    @Test
    public void textKeepsOriginalBytesWithoutBinaryClassification() {
        HttpCore.HttpResult result = HttpCore.HttpResult.from(new HttpCore.Response(200, new byte[]{65},
                "", Map.of("Content-Type", List.of("text/plain"))));
        assertTrue(result.isText());
        assertFalse(result.isBinary());
        assertEquals(65, result.bytes[0]);
    }

    @Test
    public void luaFormBodyIsSnapshottedBeforeDispatch() throws Exception {
        LuaTable data = new LuaTable();
        data.set("a key", LuaValue.valueOf(123));
        data.set("flag", LuaValue.TRUE);
        Object body = HttpCore.luaBody(data);
        data.set("flag", LuaValue.FALSE);
        String encoded = new String(HttpCore.RequestExecutor.formatBody(body), StandardCharsets.UTF_8);
        assertTrue(encoded.equals("a+key=123&flag=true") || encoded.equals("flag=true&a+key=123"));
    }

    @Test
    public void emptyErrorResponseKeepsStatus() throws Exception {
        HttpURLConnection connection = new HttpURLConnection(new URL("https://example.invalid")) {
            @Override public void connect() {}
            @Override public void disconnect() {}
            @Override public boolean usingProxy() { return false; }
            @Override public int getResponseCode() { return 404; }
            @Override public InputStream getInputStream() throws IOException { throw new IOException("404"); }
            @Override public InputStream getErrorStream() { return null; }
        };
        HttpCore.Response response = HttpCore.RequestExecutor.handleResponse(connection);
        assertEquals(404, response.code);
        assertEquals(0, response.rawBody.length);
    }
    private static String decode(String type) {
        byte[] bytes = "café".getBytes(StandardCharsets.ISO_8859_1);
        return new HttpCore.Response(200, bytes, "", Map.of("content-type", List.of(type))).textBody;
    }

    @Test
    public void charsetParameterIsCaseInsensitiveAndMayBeQuoted() {
        assertEquals("café", decode("text/plain; Charset = \"ISO-8859-1\"; format=flowed"));
        assertEquals("café", decode("text/plain; x-charset=utf-8; charset=ISO-8859-1"));
    }

    @Test
    public void mediaTypeIsIndependentOfDisplayLocale() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals("café", decode("APPLICATION/JAVASCRIPT; charset=ISO-8859-1"));
        } finally {
            Locale.setDefault(previous);
        }
    }
}
