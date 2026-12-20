package com.coloros.mcs;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

public class DeviceEnrollmentFormTest {
    @Test public void omitsNullAndEmptyFieldsWithoutChangingTheMap() throws Exception {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("empty", ""); fields.put("missing", null); fields.put("", "ignored");
        fields.put("present", "fixture");
        assertEquals("present=fixture", new String(DeviceEnrollmentForm.encode(fields), StandardCharsets.UTF_8));
        assertEquals(4, fields.size());
    }

    @Test public void escapesReservedCharactersAndUnicode() throws Exception {
        assertEquals("a+b=%26%3D%E6%B5%8B%E8%AF%95", new String(
                DeviceEnrollmentForm.encode(Map.of("a b", "&=测试")), StandardCharsets.UTF_8));
    }

    @Test public void rejectsUnexpectedTypesAndOversizedBody() {
        assertThrows(IllegalArgumentException.class, () -> DeviceEnrollmentForm.encode(Map.of("value", 123)));
        assertThrows(IllegalArgumentException.class, () -> DeviceEnrollmentForm.encode(Map.of("value", "x".repeat(262145))));
    }
}
