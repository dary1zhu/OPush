package com.coloros.mcs;

import android.content.Context;
import java.io.File;
import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;

/** Installs only pinned native libraries and the public session key; never imports Java code. */
final class ReleaseRuntime {
    static final String VERSION = "5.36.4-native";
    static final String DEX_DIR = "mcs-crypto-research", NATIVE_DIR = "mcs-native-research";
    static final String[] NAMES = {"libheytap_mcs_cipheralgo_fixed.so", "libmmkv.so", "session-public.der"};
    static final String[] HASHES = {NativeCipher.SHA,
            "a1bdce55eedb05341b0703f99d2050d497d329c03de6e5be21af8feb6254251f",
            "0a4433ab2ffcb20690aa6e65e7711e763480cfbd9d86b726d6bdf513a553c7f0"};

    static File target(Context context, int index) {
        return new File(context.getFilesDir(), (index == 2 ? DEX_DIR : NATIVE_DIR) + "/" + NAMES[index]);
    }
    static void require(File file, String hash) throws Exception {
        if (!file.isFile() || file.length() <= 0 || file.length() > 1048576 || file.canWrite())
            throw new IOException("NATIVE_INPUT_FILE");
        if (!hash.equals(McsSessionMaterial.hex(MessageDigest.getInstance("SHA-256")
                .digest(Files.readAllBytes(file.toPath())), false))) throw new IOException("NATIVE_INPUT_HASH");
    }
    static void validate(Context context) throws Exception {
        for (int i = 0; i < NAMES.length; i++) require(target(context, i), HASHES[i]);
    }
    static boolean hasBundledRuntime(Context context) {
        try {
            for (String name : NAMES) try (InputStream ignored = context.getAssets().open("mcs-runtime/" + name)) { }
            return true;
        } catch (IOException missing) { return false; }
    }
    static synchronized void prepare(Context context) throws Exception {
        for (int i = 0; i < NAMES.length; i++) {
            File destination = target(context, i);
            try { require(destination, HASHES[i]); continue; } catch (Exception invalid) { }
            Files.createDirectories(destination.getParentFile().toPath());
            File staging = Files.createTempFile(destination.getParentFile().toPath(), "native-input-", ".tmp").toFile();
            try {
                try (InputStream input = context.getAssets().open("mcs-runtime/" + NAMES[i])) { copy(input, staging, 1048576); }
                require(staging, HASHES[i]);
                Files.move(staging.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } finally { if (staging.exists()) { staging.setWritable(true, true); Files.deleteIfExists(staging.toPath()); } }
        }
        validate(context);
        PushMigration.prepare(context);
    }
    static void copy(InputStream input, File destination, long limit) throws IOException {
        if (input == null) throw new IOException("NATIVE_INPUT_MISSING");
        try (var output = new java.io.FileOutputStream(destination)) {
            if (!destination.setReadOnly()) throw new IOException("NATIVE_FILE_MODE");
            byte[] buffer = new byte[8192];
            long length = 0;
            for (int count; (count = input.read(buffer)) != -1;) {
                length += count;
                if (length > limit) throw new IOException("NATIVE_INPUT_SIZE");
                output.write(buffer, 0, count);
            }
            if (length == 0) throw new IOException("NATIVE_INPUT_EMPTY");
            output.getFD().sync();
        }
    }
}
