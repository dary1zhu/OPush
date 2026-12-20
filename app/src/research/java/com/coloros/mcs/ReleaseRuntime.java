package com.coloros.mcs;

import android.content.Context;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.zip.ZipFile;

/**
 * Installs the pinned 5.36.4 pieces: two original and two class-pruned dex files, the
 * cipher/mmkv libraries and the session public key. The release never ships the OEM
 * APK; importing one explicitly stays available for local research.
 */
final class ReleaseRuntime {
    static final String APK_SHA = "0afd85622d57744f442a5980c353812df0a3d77a852b0fb5526407c0ded65646";
    static final String VERSION = "5.36.4";
    static final String LIB_SHA = RuntimeInputsProbeActivity.LIB_SHA;
    static final String MMKV_SHA = "a1bdce55eedb05341b0703f99d2050d497d329c03de6e5be21af8feb6254251f";
    static final String PUBLIC_SHA = "0a4433ab2ffcb20690aa6e65e7711e763480cfbd9d86b726d6bdf513a553c7f0";

    static final String DEX_DIR = "mcs-crypto-research";
    static final String NATIVE_DIR = "mcs-native-research";
    static final String[] DEX_NAMES = {"classes.dex", "classes2.dex", "classes3.dex", "classes4.dex"};

    private static final String ASSET_DIR = "mcs-runtime/";
    private static final String[] NAMES = {DEX_NAMES[0], DEX_NAMES[1], DEX_NAMES[2], DEX_NAMES[3],
            "libheytap_mcs_cipheralgo_fixed.so", "libmmkv.so", "session-public.der"};
    private static final String[] PATHS = {DEX_DIR + "/" + DEX_NAMES[0], DEX_DIR + "/" + DEX_NAMES[1],
            DEX_DIR + "/" + DEX_NAMES[2], DEX_DIR + "/" + DEX_NAMES[3],
            NATIVE_DIR + "/libheytap_mcs_cipheralgo_fixed.so", NATIVE_DIR + "/libmmkv.so",
            DEX_DIR + "/session-public.der"};
    static final String[] HASHES = {
            "131fe1498ad5098da2ca1df6e208bd205ebc0027d03003526123cf18a26b37a2",
            "49fecf6bc8839d776417af4d11264c384b0d439d03f4e2c9ad2aad1fd9c515bb",
            "c0b51591ccbfef8856d29ab5a31d6eee653503816af3f2841c1d5bfe6cac6111",
            "c6b7d2b6e2d48e3e6045dbfcbeceebad1c26b4282831adbb08750fbefecd32f2",
            LIB_SHA, MMKV_SHA, PUBLIC_SHA};
    private static final long[] LIMITS = {8L << 20, 8L << 20, 12L << 20, 12L << 20,
            1L << 20, 1L << 20, 1024};

    private ReleaseRuntime() {}

    /** Colon separated dex list for DexClassLoader; ART accepts bare dex files. */
    static String dexPath(Context context) {
        StringBuilder path = new StringBuilder();
        for (String name : DEX_NAMES) {
            if (path.length() > 0) path.append(File.pathSeparator);
            path.append(new File(new File(context.getFilesDir(), DEX_DIR), name).getAbsolutePath());
        }
        return path.toString();
    }

    static void validate(Context context) throws Exception {
        for (int i = 0; i < PATHS.length; i++)
            RuntimeInputsProbeActivity.requireSample(new File(context.getFilesDir(), PATHS[i]),
                    LIMITS[i], HASHES[i]);
    }

    static boolean hasBundledRuntime(Context context) {
        try (InputStream ignored = context.getAssets().open(ASSET_DIR + NAMES[0])) { return true; }
        catch (IOException missing) { return false; }
    }

    static void prepare(Context context) throws Exception {
        try {
            validate(context);
            return;
        } catch (Exception missingOrInvalid) {
            File staging = Files.createTempDirectory(context.getCacheDir().toPath(), "runtime-import-").toFile();
            try {
                for (int i = 0; i < NAMES.length; i++) {
                    try (InputStream input = context.getAssets().open(ASSET_DIR + NAMES[i])) {
                        copy(input, new File(staging, NAMES[i]), LIMITS[i]);
                    }
                }
                install(context, staging);
            } finally {
                clear(staging);
            }
        }
    }

    /** Explicit local import of a supported APK; not reachable from the release UI. */
    static void importApk(Context context, InputStream input) throws Exception {
        File staging = Files.createTempDirectory(context.getCacheDir().toPath(), "runtime-import-").toFile();
        try {
            File apk = new File(staging, "MCS.apk");
            copy(input, apk, 64L << 20);
            RuntimeInputsProbeActivity.requireSample(apk, 64L << 20, APK_SHA);
            File cipher = new File(staging, NAMES[4]), mmkv = new File(staging, NAMES[5]);
            try (var zip = new ZipFile(apk)) {
                // The original APK's DEX3/4 do not match the pruned Release pins.
                // Only the verified bundled result may enter the executable path.
                for (int i = 0; i < DEX_NAMES.length; i++) {
                    try (InputStream dex = context.getAssets().open(ASSET_DIR + DEX_NAMES[i])) {
                        copy(dex, new File(staging, DEX_NAMES[i]), LIMITS[i]);
                    }
                }
                extract(zip, "lib/arm64-v8a/libheytap_mcs_cipheralgo_fixed.so", cipher);
                extract(zip, "lib/arm64-v8a/libmmkv.so", mmkv);
            }
            File key = new File(staging, NAMES[6]);
            byte[] library = Files.readAllBytes(cipher.toPath());
            byte[] publicKey = null;
            try {
                publicKey = publicParameters(library);
                copy(new ByteArrayInputStream(publicKey), key, LIMITS[6]);
                RuntimeInputsProbeActivity.requireSample(key, LIMITS[6], PUBLIC_SHA);
            } finally {
                Arrays.fill(library, (byte) 0);
                if (publicKey != null) Arrays.fill(publicKey, (byte) 0);
            }
            install(context, staging);
        } finally {
            clear(staging);
        }
    }

    /** Verifies every staged file before replacing anything; names never come from ZIP paths. */
    private static void install(Context context, File staging) throws Exception {
        for (int i = 0; i < PATHS.length; i++)
            RuntimeInputsProbeActivity.requireSample(new File(staging, NAMES[i]), LIMITS[i], HASHES[i]);
        for (int i = 0; i < PATHS.length; i++) {
            File target = new File(context.getFilesDir(), PATHS[i]);
            boolean same = false;
            try {
                RuntimeInputsProbeActivity.requireSample(target, LIMITS[i], HASHES[i]);
                same = true;
            } catch (Exception ignored) { }
            if (same) continue;
            Files.createDirectories(target.getParentFile().toPath());
            // cache and files are on the same private filesystem.
            Files.move(new File(staging, NAMES[i]).toPath(), target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        validate(context);
    }

    private static void clear(File staging) {
        File[] files = staging.listFiles();
        if (files != null) for (File file : files) {
            file.setWritable(true, true);
            try { Files.deleteIfExists(file.toPath()); } catch (IOException ignored) { }
        }
        try { Files.deleteIfExists(staging.toPath()); } catch (IOException ignored) { }
    }

    private static void extract(ZipFile zip, String name, File destination) throws IOException {
        var entry = zip.getEntry(name);
        if (entry == null || entry.isDirectory()) throw new IOException("RUNTIME_LIBRARY_MISSING");
        try (InputStream input = zip.getInputStream(entry)) { copy(input, destination, 12L << 20); }
    }

    static void copy(InputStream input, File destination, long limit) throws IOException {
        if (input == null) throw new IOException("RUNTIME_INPUT_MISSING");
        try (var output = new FileOutputStream(destination)) {
            // Android 14 requires dynamic code to be read-only before its first write.
            if (!destination.setReadOnly()) throw new IOException("RUNTIME_FILE_MODE");
            byte[] buffer = new byte[8192];
            long length = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                length += count;
                if (length > limit) throw new IOException("RUNTIME_SIZE_LIMIT");
                output.write(buffer, 0, count);
            }
            if (length == 0) throw new IOException("RUNTIME_EMPTY");
        }
    }

    static byte[] publicParameters(byte[] library) throws Exception {
        ByteBuffer elf = ByteBuffer.wrap(library).order(ByteOrder.LITTLE_ENDIAN);
        if (library.length < 64 || elf.getInt(0) != 0x464c457f || elf.get(4) != 2 || elf.get(5) != 1)
            throw new IOException("RUNTIME_ELF");
        long table = elf.getLong(32);
        int entrySize = Short.toUnsignedInt(elf.getShort(54));
        int count = Short.toUnsignedInt(elf.getShort(56));
        if (table < 0 || table > library.length || entrySize < 56 || count > 128
                || table + (long) entrySize * count > library.length)
            throw new IOException("RUNTIME_ELF_TABLE");
        final long address = 0x2724;
        for (int i = 0; i < count; i++) {
            int header = (int) (table + (long) i * entrySize);
            if (elf.getInt(header) != 1) continue;
            long fileOffset = elf.getLong(header + 8), virtualAddress = elf.getLong(header + 16);
            long size = elf.getLong(header + 32);
            if (virtualAddress < 0 || virtualAddress > address || size < 864
                    || address - virtualAddress > size - 864) continue;
            long at = fileOffset + address - virtualAddress;
            if (fileOffset < 0 || at < 0 || at > library.length - 864) throw new IOException("RUNTIME_KEY_RANGE");
            byte[] encoded = new byte[216];
            try {
                for (int j = 0; j < encoded.length; j++) encoded[j] = (byte) (elf.getInt((int) at + 4 * j) + 0x38);
                byte[] key = Base64.getDecoder().decode(encoded);
                if (!PUBLIC_SHA.equals(McsSessionMaterial.hex(MessageDigest.getInstance("SHA-256").digest(key), false))) {
                    Arrays.fill(key, (byte) 0);
                    throw new IOException("RUNTIME_PUBLIC_KEY");
                }
                return key;
            } finally { Arrays.fill(encoded, (byte) 0); }
        }
        throw new IOException("RUNTIME_PUBLIC_KEY_MISSING");
    }
}
