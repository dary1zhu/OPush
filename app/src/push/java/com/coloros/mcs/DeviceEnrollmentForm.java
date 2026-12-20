package com.coloros.mcs;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Form values follow the observed original transport's null/empty omission rule. */
final class DeviceEnrollmentForm {
    static byte[] encode(Map<?, ?> fields) throws java.io.UnsupportedEncodingException {
        StringBuilder form = new StringBuilder();
        for (Map.Entry<?, ?> field : fields.entrySet()) {
            Object key = field.getKey(), value = field.getValue();
            if (key == null || value == null || "".equals(key) || "".equals(value)) continue;
            if (!(key instanceof String) || !(value instanceof String)) throw new IllegalArgumentException();
            if (form.length() > 0) form.append('&');
            form.append(URLEncoder.encode((String) key, "UTF-8")).append('=')
                    .append(URLEncoder.encode((String) value, "UTF-8"));
            if (form.length() > 256 * 1024) throw new IllegalArgumentException();
        }
        return form.toString().getBytes(StandardCharsets.UTF_8);
    }
}
