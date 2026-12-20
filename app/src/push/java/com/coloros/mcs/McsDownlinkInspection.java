package com.coloros.mcs;

import java.net.ProtocolException;
import java.util.Arrays;

/** Research metadata only; plaintext is erased and neither delivered nor acknowledged. */
final class McsDownlinkInspection {
    int messages, dataMessages, notificationMessages, revokeMessages, unsupportedMessages;
    int skippedVariants;
    int invalidMessages;
    boolean recipientMatches, registrationMatches;

    static McsDownlinkInspection inspect(byte[] key, byte[] encrypted, String client, String registration)
            throws Exception {
        if (key == null || key.length != 16 || encrypted == null || encrypted.length == 0
                || encrypted.length > 65536 || encrypted.length % 16 != 0)
            throw new ProtocolException("DOWNLINK_CIPHERTEXT");
        byte[] plaintext = SessionCrypto.decrypt(key, key, encrypted);
        try (var envelope = McsPushEnvelope.decode(plaintext)) {
            var result = new McsDownlinkInspection();
            result.messages = envelope.messages.size();
            result.skippedVariants = envelope.skippedItems;
            result.recipientMatches = result.registrationMatches = result.messages > 0;
            for (var push : envelope.messages) {
                if ("1".equals(push.type)) { result.notificationMessages++; continue; }
                if ("6".equals(push.type)) {
                    try (var revoke = McsRevokeMessage.decode(push.content)) {
                        result.revokeMessages++;
                    } catch (Exception invalid) { result.invalidMessages++; }
                    continue;
                }
                if (!"4".equals(push.type) && !"21".equals(push.type)) {
                    result.unsupportedMessages++;
                    continue;
                }
                try (var data = McsDataMessage.decode(push.content)) {
                    result.dataMessages++;
                    result.recipientMatches &= client.equals(data.appPackage);
                    result.registrationMatches &= !data.verifyRegistrationId
                            || !registration.isEmpty() && registration.equals(data.registrationId);
                } catch (Exception invalid) { result.invalidMessages++; }
            }
            result.recipientMatches &= result.dataMessages > 0;
            result.registrationMatches &= result.dataMessages > 0;
            return result;
        } finally { Arrays.fill(plaintext, (byte) 0); }
    }
}
