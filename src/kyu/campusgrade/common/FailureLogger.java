package kyu.campusgrade.common;

import java.io.FileWriter;
import java.io.IOException;
import java.time.Instant;

/** Timestamped failure log: printed to stderr and appended to a file (-Dkyu.logfile, default failures.log). */
public final class FailureLogger {
    private FailureLogger() {}

    public static synchronized void log(String message) {
        String line = Instant.now() + " [" + Thread.currentThread().getName() + "] " + message;
        System.err.println(line);
        String file = System.getProperty("kyu.logfile", "failures.log");
        try (FileWriter w = new FileWriter(file, true)) {
            w.write(line + System.lineSeparator());
        } catch (IOException ignored) {
            // logging must never break the service
        }
    }
}
