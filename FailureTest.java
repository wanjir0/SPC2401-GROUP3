package kyu.campusgrade;

import kyu.campusgrade.client.RetryHelper;
import kyu.campusgrade.common.InvalidMarkException;
import kyu.campusgrade.server.*;
import org.junit.jupiter.api.Test;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

public class FailureTest {

    @Test
    public void retrySucceedsAfterTransientRemoteExceptions() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        RetryHelper retry = new RetryHelper(4, 500, 10);
        String result = retry.execute("flaky", () -> {
            if (calls.incrementAndGet() < 3) throw new RemoteException("connection refused");
            return "ok";
        });
        assertEquals("ok", result);
        assertEquals(3, calls.get());
    }

    @Test
    public void retryGivesUpAfterMaxAttempts() {
        AtomicInteger calls = new AtomicInteger();
        RetryHelper retry = new RetryHelper(3, 500, 5);
        assertThrows(RemoteException.class, () -> retry.execute("down", () -> {
            calls.incrementAndGet();
            throw new RemoteException("server stopped");
        }));
        assertEquals(3, calls.get());
    }

    @Test
    public void slowCallTimesOut() {
        RetryHelper retry = new RetryHelper(2, 100, 5);
        assertThrows(RemoteException.class, () -> retry.execute("slow", () -> {
            Thread.sleep(2000);
            return "late";
        }));
    }

    @Test
    public void applicationExceptionIsNotRetried() {
        AtomicInteger calls = new AtomicInteger();
        RetryHelper retry = new RetryHelper(3, 500, 5);
        assertThrows(InvalidMarkException.class, () -> retry.execute("invalid", () -> {
            calls.incrementAndGet();
            throw new InvalidMarkException("mark 150 is outside 0..100");
        }));
        assertEquals(1, calls.get());
    }

    @Test
    public void lostReplyRetryAppliesMarkOnce() throws Exception {
        // Simulates "request reached the server, reply was lost": the client retries with the SAME requestId.
        MarksStore store = new MarksStore();
        GradeServiceImpl svc = new GradeServiceImpl(store, new Notifier(60_000, 2), new RequestTracker());
        AtomicInteger attempts = new AtomicInteger();
        RetryHelper retry = new RetryHelper(3, 500, 5);
        retry.execute("submitMark", () -> {
            svc.submitMark("req-lost-reply", "KYU001", "SPC2401", 78);
            if (attempts.incrementAndGet() == 1) throw new RemoteException("reply lost");
            return null;
        });
        assertEquals(2, attempts.get());
        assertEquals(1, store.submittedCount(), "retry applied the mark twice");
        UnicastRemoteObject.unexportObject(svc, true);
    }
}
