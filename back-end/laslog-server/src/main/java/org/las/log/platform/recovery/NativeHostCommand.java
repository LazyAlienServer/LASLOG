package org.las.log.platform.recovery;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Bounded native output without a shell, inherited search path or pipe-buffer deadlock. */
final class NativeHostCommand {
    private NativeHostCommand() { }

    static String run(List<String> arguments) {
        Process process = null;
        var readers = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();
        try {
            var builder = new ProcessBuilder(arguments);
            builder.environment().clear();
            builder.environment().put("LC_ALL", "C");
            builder.directory(java.nio.file.Path.of("/").toFile());
            process = builder.start();
            var child = process;
            var stdout = readers.submit(() -> child.getInputStream().readNBytes(4097));
            var stderr = readers.submit(() -> child.getErrorStream().readNBytes(4097));
            if (!child.waitFor(10, TimeUnit.SECONDS)) throw new IllegalStateException("Host operation timed out");
            byte[] output = stdout.get(1, TimeUnit.SECONDS);
            byte[] errors = stderr.get(1, TimeUnit.SECONDS);
            if (child.exitValue() != 0 || output.length > 4096 || errors.length > 4096) unavailable();
            return new String(output, StandardCharsets.UTF_8).strip();
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Host operation interrupted");
        } catch (java.io.IOException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) {
            throw new IllegalStateException("Host authorization or protected audit unavailable");
        } finally {
            if (process != null) {
                if (process.isAlive()) process.destroyForcibly();
                try {
                    process.getOutputStream().close();
                    process.getInputStream().close();
                    process.getErrorStream().close();
                } catch (java.io.IOException ignored) { /* Preserve the operation failure during cleanup. */ }
            }
            readers.shutdownNow();
        }
    }

    private static void unavailable() { throw new IllegalStateException("Host authorization or protected audit unavailable"); }
}
