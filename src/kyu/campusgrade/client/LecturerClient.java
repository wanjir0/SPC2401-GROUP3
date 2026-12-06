package kyu.campusgrade.client;

import kyu.campusgrade.common.*;

import java.util.UUID;

/** Usage: LecturerClient submit <studentId> <unitCode> <mark> | publish <unitCode> */
public class LecturerClient {
    public static void main(String[] args) {
        if (args.length < 2) { usage(); return; }
        RetryHelper retry = new RetryHelper();
        try {
            GradeService svc = retry.execute("lookup", Config::lookup);
            switch (args[0]) {
                case "submit": {
                    if (args.length != 4) { usage(); return; }
                    String requestId = UUID.randomUUID().toString();   // same ID on every retry
                    int mark = Integer.parseInt(args[3]);
                    retry.execute("submitMark", () -> { svc.submitMark(requestId, args[1], args[2], mark); return null; });
                    System.out.println("SUBMITTED " + args[1] + " " + args[2] + " " + mark);
                    break;
                }
                case "publish":
                    retry.execute("publishMarks", () -> { svc.publishMarks(args[1]); return null; });
                    System.out.println("PUBLISHED " + args[1]);
                    break;
                default:
                    usage();
            }
        } catch (InvalidMarkException e) {
            System.out.println("REJECTED " + e.getMessage());
            System.exit(2);
        } catch (Exception e) {
            FailureLogger.log("lecturer client failed: " + e);
            System.exit(1);
        }
    }

    private static void usage() {
        System.err.println("usage: LecturerClient submit <studentId> <unitCode> <mark> | publish <unitCode>");
    }
}
