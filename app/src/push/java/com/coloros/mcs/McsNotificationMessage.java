package com.coloros.mcs;

import java.net.ProtocolException;

/** Owned notification wire fields; click actions are resolved separately without executing code. */
final class McsNotificationMessage implements AutoCloseable {
    String appPackage = "", hostPackage = "", appId = "", title = "", content = "", registrationId = "";
    int clickActionType;
    String clickActionActivity = "", clickActionUrl = "", actionParameters = "";
    int secondaryActionType;
    String secondaryActionActivity = "", secondaryActionUrl = "", secondaryActionParameters = "";
    String channelId = "", logoUrl = "", wireFields = "";
    String optionIconUrl = "", optionFields = "", optionImageTypes = "";
    String firstClassify = "", secondClassify = "", classifyChannelId = "", serviceChannelId = "";
    boolean isCommercial;
    boolean verifyRegistrationId;
    boolean distinctByContent, filterMessagesContent, appNotificationVerify;
    int notifyId;

    static McsNotificationMessage decode(byte[] input) throws ProtocolException {
        var message = new McsNotificationMessage();
        boolean[] seen = new boolean[80];
        var fields = new java.util.TreeSet<Integer>();
        try {
            var reader = new McsPushEnvelope.Reader(input);
            while (reader.next()) {
                int field = reader.field();
                fields.add(field);
                boolean selected = field >= 1 && field <= 10 || field == 13 || field == 14
                        || field == 19 || field == 23 || field == 24 || field == 30 || field == 39
                        || field == 40 || field == 41 || field == 42 || field == 49 || field == 63 || field == 64
                        || field == 65 || field == 67 || field == 72 || field == 74
                        || field >= 56 && field <= 59 || field == 79;
                if (selected && field != 39) {
                    if (seen[field]) throw new ProtocolException("NOTIFICATION_DUPLICATE");
                    seen[field] = true;
                }
                switch (field) {
                    case 1 -> message.appPackage = reader.text();
                    case 2 -> message.appId = reader.text();
                    case 3 -> message.title = reader.text();
                    case 4 -> message.content = reader.text();
                    case 5, 13 -> reader.text();
                    case 14 -> message.logoUrl = reader.text();
                    case 6 -> {
                        long value = reader.number();
                        if (value < 0 || value > Integer.MAX_VALUE) throw new ProtocolException("NOTIFICATION_CLICK_TYPE");
                        message.clickActionType = (int) value;
                    }
                    case 7 -> message.clickActionActivity =
                            text(reader, 8192, "NOTIFICATION_ACTIVITY");
                    case 8 -> message.clickActionUrl =
                            text(reader, 8192, "NOTIFICATION_URL");
                    case 9 -> message.actionParameters =
                            text(reader, 16384, "NOTIFICATION_PARAMETERS");
                    case 56 -> {
                        long value = reader.number();
                        if (value < 0 || value > Integer.MAX_VALUE)
                            throw new ProtocolException("NOTIFICATION_SECONDARY_TYPE");
                        message.secondaryActionType = (int) value;
                    }
                    case 57 -> message.secondaryActionActivity =
                            text(reader, 8192, "NOTIFICATION_SECONDARY_ACTIVITY");
                    case 58 -> message.secondaryActionUrl =
                            text(reader, 8192, "NOTIFICATION_SECONDARY_URL");
                    case 59 -> message.secondaryActionParameters =
                            text(reader, 16384, "NOTIFICATION_SECONDARY_PARAMETERS");
                    case 10, 23 -> {
                        if (reader.number() < 0) throw new ProtocolException("NOTIFICATION_NUMBER");
                    }
                    case 24 -> {
                        message.hostPackage = reader.text();
                        if (!message.hostPackage.isEmpty() && !message.hostPackage.matches("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+"))
                            throw new ProtocolException("NOTIFICATION_HOST");
                    }
                    case 30 -> message.channelId =
                            text(reader, 1000, "NOTIFICATION_CHANNEL");
                    case 39 -> {
                        if (!reader.text().isEmpty()) throw new ProtocolException("NOTIFICATION_ROUTING_UNSUPPORTED");
                    }
                    case 40 -> message.verifyRegistrationId = reader.number() != 0;
                    case 41 -> message.registrationId = reader.text();
                    case 19 -> message.distinctByContent = reader.number() != 0;
                    case 42 -> message.notifyId = int32(reader.number());
                    case 49 -> message.appNotificationVerify = reader.number() != 0;
                    case 65 -> message.readOption(reader.child());
                    case 63 -> message.firstClassify = reader.text();
                    case 64 -> message.secondClassify = reader.text();
                    case 67 -> message.isCommercial = reader.number() != 0;
                    case 72 -> message.classifyChannelId =
                            text(reader, 1000, "NOTIFICATION_CHANNEL");
                    case 74 -> message.filterMessagesContent = reader.number() != 0;
                    case 79 -> message.serviceChannelId = text(reader, 1000, "NOTIFICATION_CHANNEL");
                    default -> reader.skip();
                }
            }
            for (int field : new int[]{1, 2, 3, 4, 5, 6, 10, 13, 23})
                if (!seen[field]) throw new ProtocolException("NOTIFICATION_REQUIRED_FIELD");
            message.wireFields = fields.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
            return message;
        } catch (ProtocolException | RuntimeException e) {
            message.close();
            throw e;
        }
    }

    private static String text(McsPushEnvelope.Reader reader, int max, String error) throws ProtocolException {
        String value = reader.text();
        if (value.length() > max || value.indexOf('\u0000') >= 0) throw new ProtocolException(error);
        return value;
    }

    private void readOption(McsPushEnvelope.Reader option) throws ProtocolException {
        var fields = new java.util.TreeSet<Integer>();
        var types = new java.util.TreeSet<String>();
        boolean iconSeen = false;
        while (option.next()) {
            int field = option.field(); fields.add(field);
            if (field == 1) {
                if (iconSeen) throw new ProtocolException("NOTIFICATION_OPTION_ICON_DUPLICATE");
                iconSeen = true; optionIconUrl = option.text();
            } else if (field == 18) {
                var image = option.child(); long type = 0; boolean hasUrl = false;
                while (image.next()) {
                    if (image.field() == 1) type = image.number();
                    else if (image.field() == 3) hasUrl = !image.text().isEmpty();
                    else image.skip();
                }
                if (type >= 0 && type <= Integer.MAX_VALUE) types.add(type + ":" + (hasUrl ? "1" : "0"));
            } else option.skip();
        }
        optionFields = fields.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
        optionImageTypes = String.join(",", types);
    }

    void requireRecipient(String client, String ownRegistration) throws ProtocolException {
        if (!client.equals(appPackage) || ownRegistration == null || ownRegistration.isEmpty()
                || ((verifyRegistrationId || !registrationId.isEmpty())
                && !ownRegistration.equals(registrationId)))
            throw new ProtocolException("NOTIFICATION_RECIPIENT");
    }

    String targetPackage() { return hostPackage.isEmpty() ? appPackage : hostPackage; }
    String miniPackage() { return hostPackage.isEmpty() ? "" : appPackage; }
    int notificationId(int sequence) { return notifyId == 0 ? sequence + 4096 : notifyId; }
    String notificationTag() throws Exception {
        return "opush:" + SdkRequest.hash(targetPackage() + "\u0000" + miniPackage());
    }
    static int int32(long value) throws ProtocolException {
        if (value != (int) value && (value < 0 || value > 0xffffffffL))
            throw new ProtocolException("MESSAGE_INT32");
        return (int) value;
    }
    @Override public void close() {
        appPackage = hostPackage = appId = title = content = registrationId = "";
        clickActionActivity = clickActionUrl = actionParameters = channelId = logoUrl = wireFields = "";
        secondaryActionActivity = secondaryActionUrl = secondaryActionParameters = "";
        optionIconUrl = optionFields = optionImageTypes = "";
        firstClassify = secondClassify = classifyChannelId = serviceChannelId = "";
        isCommercial = false;
        clickActionType = secondaryActionType = 0;
    }
}
