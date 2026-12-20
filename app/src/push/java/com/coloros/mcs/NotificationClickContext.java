package com.coloros.mcs;

/** Envelope identifiers that are outside the notification protobuf but required by SDK clicks. */
final class NotificationClickContext {
    final int sequence;
    final String messageId;

    NotificationClickContext(int sequence, String messageId) {
        this.sequence = sequence;
        this.messageId = messageId == null ? "" : messageId;
    }
}
