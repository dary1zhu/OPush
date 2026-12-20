package com.coloros.mcs;

import static org.junit.Assert.*;
import static com.coloros.mcs.McsPushEnvelopeTest.*;
import java.net.ProtocolException;
import org.junit.Test;

public class McsDownlinkInspectionTest {
    @Test public void independentDecryptRecognizesNotificationTypeWithoutLeakingBody() throws Exception {
        // IPushMessageList -> IPushMessage field 3 -> required PushMessage fields 1,4,5.
        byte[] wire = {10, 9, 26, 7, 8, 0, 34, 1, 49, 42, 0};
        byte[] key = new byte[16];
        byte[] encrypted = SessionCrypto.encrypt(key, key, wire);
        var result = McsDownlinkInspection.inspect(key, encrypted, "example.synthetic", "");
        assertEquals(1, result.messages);
        assertEquals(1, result.notificationMessages);
        assertEquals(0, result.dataMessages);
        assertArrayEquals(wire, SessionCrypto.decrypt(key, key, encrypted));
    }

    @Test public void rejectsNonBlockCiphertextBeforeParsing() throws Exception {
        assertThrows(ProtocolException.class, () -> McsDownlinkInspection.inspect(
                new byte[16], new byte[15], "example.synthetic", ""));
        assertThrows(ProtocolException.class, () -> McsDownlinkInspection.inspect(
                new byte[16], new byte[0], "example.synthetic", ""));
    }

    @Test public void unsupportedPushTypeDoesNotBlockInspection() throws Exception {
        // Same envelope as above, with the push type changed from "1" to "5".
        byte[] wire = {10, 9, 26, 7, 8, 0, 34, 1, 53, 42, 0};
        byte[] key = new byte[16];
        byte[] encrypted = SessionCrypto.encrypt(key, key, wire);
        var result = McsDownlinkInspection.inspect(key, encrypted, "example.synthetic", "");
        assertEquals(1, result.messages);
        assertEquals(1, result.unsupportedMessages);
    }

    @Test public void unsupportedEnvelopeVariantDoesNotBlockInspection() throws Exception {
        byte[] wire = field(1, field(4, new byte[0]));
        byte[] key = new byte[16];
        var result = McsDownlinkInspection.inspect(key,
                SessionCrypto.encrypt(key, key, wire), "example.synthetic", "");
        assertEquals(0, result.messages);
        assertEquals(1, result.skippedVariants);
    }

    @Test public void type21IsRecognizedAsDataMessage() throws Exception {
        byte[] content = join(text(1, "example.synthetic"), text(2, "synthetic-app"),
                text(3, "payload"), text(4, "description"), number(19, 4));
        byte[] push = join(varint(8), varint(0), field(2, "message".getBytes()),
                field(3, "task".getBytes()), field(4, "21".getBytes()), field(5, content));
        byte[] key = new byte[16];
        var result = McsDownlinkInspection.inspect(key,
                SessionCrypto.encrypt(key, key, wrap(push)), "example.synthetic", "");
        assertEquals(1, result.messages);
        assertEquals(1, result.dataMessages);
        assertEquals(0, result.unsupportedMessages);
    }

    @Test public void malformedInnerPayloadDoesNotBlockInspectionBeforeReceipt() throws Exception {
        byte[] push = join(varint(8), varint(0), field(2, "message".getBytes()),
                field(3, "task".getBytes()), field(4, "6".getBytes()), field(5, new byte[0]));
        byte[] key = new byte[16];
        var result = McsDownlinkInspection.inspect(key,
                SessionCrypto.encrypt(key, key, wrap(push)), "example.synthetic", "");
        assertEquals(1, result.messages);
        assertEquals(1, result.invalidMessages);
    }

    @Test public void recognizesRevokeMessage() throws Exception {
        byte[] content = join(varint(8), varint(3), field(4, "example.synthetic".getBytes()));
        byte[] push = join(varint(8), varint(0), field(2, "message".getBytes()),
                field(3, "task".getBytes()), field(4, "6".getBytes()), field(5, content));
        byte[] wire = wrap(push);
        byte[] key = new byte[16];
        var result = McsDownlinkInspection.inspect(key,
                SessionCrypto.encrypt(key, key, wire), "example.synthetic", "");
        assertEquals(1, result.messages);
        assertEquals(0, result.dataMessages);
        assertEquals(0, result.notificationMessages);
        assertEquals(1, result.revokeMessages);
    }
}
