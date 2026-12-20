package com.coloros.mcs;

import static org.junit.Assert.*;
import java.io.*;
import java.util.concurrent.*;
import org.junit.Test;

public class NotificationDelegationResultTest {
    @Test public void protocolIsBoundedAndDoesNotImportRawOutputOrExceptionMessages() {
        var expected = new NotificationDelegationResult("SYSTEM_DENIED", "SET_DELEGATE", "SecurityException", 1);
        assertEquals(expected, NotificationDelegationResult.parse(expected.encode()));
        assertEquals("CONFIGURED", NotificationDelegationResult.parse("CONFIGURED").status());
        assertEquals("HELPER_NO_RESULT", NotificationDelegationResult.parse(
                "OPUSH_DELEGATE_V1=ERROR|SET_DELEGATE|private-token|").status());
        assertEquals("HELPER_NO_RESULT", NotificationDelegationResult.parse("private-token").status());
        var failure = NotificationDelegationResult.failure("INIT_CONTEXT",
                new java.lang.reflect.InvocationTargetException(new NoSuchMethodException("private-token")));
        assertEquals("API_INCOMPATIBLE", failure.status());
        assertEquals("NoSuchMethodException", failure.errorType());
        assertFalse(failure.encode().contains("private-token"));
        assertEquals("SYSTEM_DENIED", NotificationDelegationResult.failure("SET_DELEGATE",
                new SecurityException("private-token")).status());
    }

    @Test public void drainsLargeOutputBeforeWaitingAndParsesTheFinalResult() throws Exception {
        var process = new OutputProcess(0, "private-token\n".repeat(20_000)
                + new NotificationDelegationResult("SYSTEM_DENIED", "SET_DELEGATE", "SecurityException", null).encode() + "\n");
        var result = RootNotificationDelegation.readProcess(process, 5, TimeUnit.SECONDS);
        assertEquals("SYSTEM_DENIED", result.status());
        assertEquals("SET_DELEGATE", result.stage());
        assertEquals(Integer.valueOf(0), result.exitCode());
        assertFalse(result.encode().contains("private-token"));
        assertTrue(process.destroyed);
    }

    @Test public void exitFailureIsNotMisreportedAsRootDenialAndMissingOutputIsDistinct() throws Exception {
        var failed = RootNotificationDelegation.readProcess(new OutputProcess(7, "private-token\n"), 5, TimeUnit.SECONDS);
        assertEquals("COMMAND_FAILED", failed.status());
        assertEquals(Integer.valueOf(7), failed.exitCode());
        assertEquals("HELPER_NO_RESULT", RootNotificationDelegation.readProcess(
                new OutputProcess(0, "private-token\n"), 5, TimeUnit.SECONDS).status());
        assertEquals("CONFIGURED", RootNotificationDelegation.readProcess(
                new OutputProcess(0, "OPUSH_DELEGATE=CONFIGURED\n"), 5, TimeUnit.SECONDS).status());
    }

    @Test public void timeoutTerminatesTheProcess() throws Exception {
        var process = new OutputProcess(0, "") {
            @Override public boolean waitFor(long timeout, TimeUnit unit) { return false; }
        };
        assertEquals("TIMEOUT", RootNotificationDelegation.readProcess(process, 1, TimeUnit.MILLISECONDS).status());
        assertTrue(process.destroyed);
    }

    @Test public void rootScriptIsSentOnStdinAndHelperResultWinsOverAnEarlyPipeClose() throws Exception {
        var sent = new CountDownLatch(1);
        var scriptInput = new ByteArrayOutputStream() {
            @Override public void close() { sent.countDown(); }
        };
        var process = new OutputProcess(0, NotificationDelegationResult.of("CONFIGURED", "CHECK_UID").encode()) {
            @Override public OutputStream getOutputStream() { return scriptInput; }
        };
        assertEquals("CONFIGURED", RootNotificationDelegation.readProcess(process, 5, TimeUnit.SECONDS,
                "printf safe").status());
        // The writer runs concurrently with draining and waiting, including while Root approval is pending.
        assertTrue(sent.await(5, TimeUnit.SECONDS));
        assertEquals("printf safe\nexit\n", scriptInput.toString(java.nio.charset.StandardCharsets.UTF_8));
        var closedPipe = new OutputProcess(0, NotificationDelegationResult.of("SYSTEM_DENIED", "START_SU").encode()) {
            @Override public OutputStream getOutputStream() {
                return new OutputStream() { @Override public void write(int value) throws IOException {
                    throw new IOException("private-text");
                }};
            }
        };
        assertEquals("SYSTEM_DENIED", RootNotificationDelegation.readProcess(
                closedPipe, 5, TimeUnit.SECONDS, "printf safe").status());
    }

    private static class OutputProcess extends Process {
        final PipedInputStream input = new PipedInputStream(1024);
        final CountDownLatch finished = new CountDownLatch(1);
        final int exit;
        volatile boolean destroyed;
        OutputProcess(int exit, String text) throws IOException {
            this.exit = exit;
            var output = new PipedOutputStream(input);
            Thread writer = new Thread(() -> {
                try (output) { output.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
                catch (IOException ignored) { }
                finally { finished.countDown(); }
            });
            writer.setDaemon(true);
            writer.start();
        }
        @Override public InputStream getInputStream() { return input; }
        @Override public InputStream getErrorStream() { return InputStream.nullInputStream(); }
        @Override public OutputStream getOutputStream() { return OutputStream.nullOutputStream(); }
        @Override public int waitFor() throws InterruptedException { finished.await(); return exit; }
        @Override public boolean waitFor(long timeout, TimeUnit unit) throws InterruptedException {
            return finished.await(timeout, unit);
        }
        @Override public int exitValue() {
            if (finished.getCount() != 0) throw new IllegalThreadStateException();
            return exit;
        }
        @Override public void destroy() { destroyed = true; try { input.close(); } catch (IOException ignored) { } }
    }
}
