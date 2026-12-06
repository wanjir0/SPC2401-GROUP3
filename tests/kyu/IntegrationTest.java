package kyu.campusgrade;

import org.junit.jupiter.api.Test;

import java.io.*;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/** Server and two student clients run as separate OS processes; a lecturer client publishes. */
public class IntegrationTest {

    private static final class Proc {
        final Process process;
        final BlockingQueue<String> lines = new LinkedBlockingQueue<>();

        Proc(List<String> cmd) throws IOException {
            process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            Thread t = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    String s;
                    while ((s = r.readLine()) != null) lines.add(s);
                } catch (IOException ignored) { }
            });
            t.setDaemon(true);
            t.start();
        }

        boolean waitForLine(String text, long millis) throws InterruptedException {
            long deadline = System.currentTimeMillis() + millis;
            while (System.currentTimeMillis() < deadline) {
                String s = lines.poll(100, TimeUnit.MILLISECONDS);
                if (s != null && s.contains(text)) return true;
            }
            return false;
        }
    }

    private static List<String> java(int port, File log, String mainClass, String... args) {
        List<String> cmd = new ArrayList<>();
        cmd.add(System.getProperty("java.home") + "/bin/java");
        cmd.add("-Dkyu.port=" + port);
        cmd.add("-Dkyu.logfile=" + log.getAbsolutePath());
        cmd.add("-cp");
        cmd.add(System.getProperty("java.class.path"));
        cmd.add(mainClass);
        for (String a : args) cmd.add(a);
        return cmd;
    }

    private static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) { return s.getLocalPort(); }
    }

    @Test
    public void notificationReachesTwoSeparateStudentProcesses() throws Exception {
        int port = freePort();
        File log = Files.createTempFile("kyu-it", ".log").toFile();
        List<Proc> started = new ArrayList<>();
        try {
            Proc server = new Proc(java(port, log, "kyu.campusgrade.server.ServerMain"));
            started.add(server);
            assertTrue(server.waitForLine("READY", 15000), "server did not start");

            Proc s1 = new Proc(java(port, log, "kyu.campusgrade.client.StudentClient", "subscribe", "KYU001"));
            Proc s2 = new Proc(java(port, log, "kyu.campusgrade.client.StudentClient", "subscribe", "KYU002"));
            started.add(s1);
            started.add(s2);
            assertTrue(s1.waitForLine("SUBSCRIBED", 15000));
            assertTrue(s2.waitForLine("SUBSCRIBED", 15000));

            Proc submit = new Proc(java(port, log, "kyu.campusgrade.client.LecturerClient", "submit", "KYU001", "SPC2401", "78"));
            assertTrue(submit.waitForLine("SUBMITTED", 15000));
            Proc publish = new Proc(java(port, log, "kyu.campusgrade.client.LecturerClient", "publish", "SPC2401"));
            assertTrue(publish.waitForLine("PUBLISHED", 15000));

            assertTrue(s1.waitForLine("marks published for SPC2401", 10000), "student 1 got no notification");
            assertTrue(s2.waitForLine("marks published for SPC2401", 10000), "student 2 got no notification");

            Proc get = new Proc(java(port, log, "kyu.campusgrade.client.StudentClient", "get", "KYU001", "SPC2401"));
            assertTrue(get.waitForLine("= 78", 15000));
        } finally {
            for (Proc p : started) p.process.destroyForcibly();
        }
    }
}
