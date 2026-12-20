package com.coloros.mcs;

import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;

final class PushHttp {
    static void configure(HttpURLConnection connection) {
        connection.setConnectTimeout(15000); connection.setReadTimeout(20000);
        connection.setInstanceFollowRedirects(false);
    }

    static String read(InputStream input) throws java.io.IOException {
        try (input; var bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int n; (n = input.read(buffer)) != -1;) {
                if (bytes.size() + n > 1048576) throw new java.io.IOException("RESPONSE_SIZE");
                bytes.write(buffer, 0, n);
            }
            return bytes.toString(java.nio.charset.StandardCharsets.UTF_8.name());
        }
    }
}
