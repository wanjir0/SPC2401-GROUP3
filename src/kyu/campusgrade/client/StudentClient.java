package kyu.campusgrade.client;

import kyu.campusgrade.common.*;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Usage: StudentClient get <studentId> <unitCode> | subscribe <studentId> | unsubscribe <studentId> */
public class StudentClient {
    public static void main(String[] args) {
        if (args.length < 2) { usage(); return; }
        RetryHelper retry = new RetryHelper();
        try {
            GradeService svc = retry.execute("lookup", Config::lookup);
            switch (args[0]) {
                case "get": {
                    if (args.length != 3) { usage(); return; }
                    int mark = retry.execute("getMark", () -> svc.getMark(args[1], args[2]));
                    System.out.println("MARK " + args[1] + " " + args[2] + " = " + mark);
                    break;
                }
                case "subscribe": {
                    String id = args[1];
                    StudentListenerImpl listener = new StudentListenerImpl(id);
                    retry.execute("subscribe", () -> { svc.subscribe(id, listener); return null; });
                    System.out.println("SUBSCRIBED " + id);
                    long renewEvery = Math.max(1000, Config.leaseMillis() / 2);
                    ScheduledExecutorService renewer = Executors.newSingleThreadScheduledExecutor();
                    renewer.scheduleAtFixedRate(() -> {
                        try { svc.subscribe(id, listener); }
                        catch (Exception e) { FailureLogger.log("lease renewal failed: " + e); }
                    }, renewEvery, renewEvery, TimeUnit.MILLISECONDS);
                    break;   // JVM stays alive: the exported listener waits for callbacks
                }
                case "unsubscribe":
                    retry.execute("unsubscribe", () -> { svc.unsubscribe(args[1]); return null; });
                    System.out.println("UNSUBSCRIBED " + args[1]);
                    break;
                default:
                    usage();
            }
        } catch (MarkNotFoundException e) {
            System.out.println("NOT FOUND " + e.getMessage());
            System.exit(2);
        } catch (Exception e) {
            FailureLogger.log("student client failed: " + e);
            System.exit(1);
        }
    }

    private static void usage() {
        System.err.println("usage: StudentClient get <studentId> <unitCode> | subscribe <studentId> | unsubscribe <studentId>");
    }
}
