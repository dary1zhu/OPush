package com.coloros.mcs;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SuCommandFormatTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void selectsEachDialectAndExecutesHelperOnlyOnceEvenWhenHelperFails() throws Exception {
        var fixture = fixture();
        for (String mode : new String[]{"shell", "before", "after", "shell-option", "uid-option"}) {
            for (int exit : new int[]{0, 7}) {
                String task = "printf '%s\\n' 'HELPER_HAS_'" + "\"'\"" + "'_QUOTE_$literal'; exit " + exit;
                var result = execute(fixture, mode, "0", task);
                assertEquals(mode + ": " + result.output, exit, result.exit);
                assertEquals("HELPER_HAS_'_QUOTE_$literal\n", result.output);
                assertEquals(mode, "helper\n", Files.readString(fixture.log));
            }
        }
    }

    @Test public void wrongUidNoisyProbeAndUnavailableFormatsCannotRunHelper() throws Exception {
        var fixture = fixture();
        for (String mode : new String[]{"wrong-uid", "noisy", "failed-status", "unsupported"}) {
            var result = execute(fixture, mode, "0", "echo UNSAFE_HELPER");
            assertEquals(result.output, 0, result.exit);
            assertEquals("SU_FORMAT_UNSUPPORTED", NotificationDelegationResult.parse(result.output.trim()).status());
            assertEquals("", Files.readString(fixture.log));
        }
        var denied = execute(fixture, "shell", "10056", "echo UNSAFE_HELPER");
        assertEquals("SYSTEM_DENIED", NotificationDelegationResult.parse(denied.output.trim()).status());
        assertEquals("", Files.readString(fixture.log));
        assertThrows(IllegalArgumentException.class, () -> RootNotificationDelegation.uidCommand(0, "id"));
    }

    @Test public void exportsReadOnlyDeviceProbeUsingTheSameProductionCommandBuilder() throws Exception {
        var output = Path.of("build/reports/su-format-device-probe.sh");
        Files.createDirectories(output.getParent());
        String task = "if [ \"$(/system/bin/id -u)\" = 10055 ]; then\nprintf '%s\\n' '"
                + NotificationDelegationResult.of("CONFIGURED", "CHECK_UID").encode()
                + "'\nelse\nprintf '%s\\n' '"
                + NotificationDelegationResult.of("UID_MISMATCH", "CHECK_UID").encode() + "'\nfi";
        Files.writeString(output, RootNotificationDelegation.uidCommand(10055, task) + "\nexit\n");
    }

    private record Fixture(Path directory, Path id, Path log) {}
    private record Result(int exit, String output) {}

    private Fixture fixture() throws Exception {
        Path directory = temporary.newFolder().toPath();
        Path id = directory.resolve("opush-test-id"), su = directory.resolve("su"), log = directory.resolve("helper.log");
        Files.writeString(id, "#!/bin/sh\nprintf '%s\\n' \"${OPUSH_TEST_ROOT_UID:-0}\"\n");
        Files.writeString(su, """
                #!/bin/sh
                if [ "$1" = 10055 ] && [ "$2" = /system/bin/sh ] && [ "$3" = -c ]; then
                    mode=shell; run=$4
                elif [ "$1" = -c ] && [ "$3" = 10055 ]; then
                    mode=before; run=$2
                elif [ "$1" = 10055 ] && [ "$2" = -c ]; then
                    mode=after; run=$3
                elif [ "$1" = -s ] && [ "$2" = /system/bin/sh ] && [ "$3" = -c ] && [ "$5" = 10055 ]; then
                    mode=shell-option; run=$4
                elif [ "$1" = -u ] && [ "$2" = 10055 ] && [ "$3" = /system/bin/sh ] && [ "$4" = -c ]; then
                    mode=uid-option; run=$5
                else
                    exit 1
                fi
                case "$OPUSH_TEST_MODE" in
                    wrong-uid) printf '0\\n'; exit 0;;
                    noisy) printf '10055\\nunexpected\\n'; exit 0;;
                    failed-status) printf '10055\\n'; exit 1;;
                    unsupported) exit 1;;
                esac
                [ "$mode" = "$OPUSH_TEST_MODE" ] || exit 1
                case "$run" in
                    *' -u') printf '10055\\n';;
                    *) printf 'helper\\n' >> "$OPUSH_TEST_LOG"; /bin/sh -c "$run";;
                esac
                """);
        id.toFile().setExecutable(true);
        su.toFile().setExecutable(true);
        return new Fixture(directory, id, log);
    }

    private Result execute(Fixture fixture, String mode, String rootUid, String task) throws Exception {
        Path shell = Path.of("/bin/sh");
        if (!Files.isExecutable(shell)) shell = Path.of("C:/Program Files/Git/bin/bash.exe");
        org.junit.Assume.assumeTrue("A POSIX shell is required for dialect fixtures", Files.isExecutable(shell));
        Files.writeString(fixture.log, "");
        String script = RootNotificationDelegation.uidCommand(10055, task)
                .replace("/system/bin/id", "opush-test-id");
        // Only the absolute id path is substituted; su argument ordering, quoting and exec are unchanged.
        script = "PATH=" + quote(posix(fixture.directory)) + ":$PATH\nexport PATH\n" + script;
        Path scriptFile = fixture.directory.resolve("run.sh");
        Files.writeString(scriptFile, script);
        var builder = new ProcessBuilder(shell.toString(),
                scriptFile.toAbsolutePath().toString().replace('\\', '/')).redirectErrorStream(true);
        builder.environment().put("OPUSH_TEST_MODE", mode);
        builder.environment().put("OPUSH_TEST_ROOT_UID", rootUid);
        builder.environment().put("OPUSH_TEST_LOG", posix(fixture.log));
        var process = builder.start();
        try {
            assertTrue("Dialect fixture timed out", process.waitFor(10, TimeUnit.SECONDS));
            return new Result(process.exitValue(), new String(process.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8));
        } finally { process.destroyForcibly(); }
    }

    private String posix(Path path) {
        String value = path.toAbsolutePath().toString().replace('\\', '/');
        return value.matches("^[A-Za-z]:/.*")
                ? "/" + Character.toLowerCase(value.charAt(0)) + value.substring(2) : value;
    }

    private String quote(String value) { return "'" + value.replace("'", "'\\''") + "'"; }
}
