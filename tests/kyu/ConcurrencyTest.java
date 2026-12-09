package kyu.campusgrade;

import kyu.campusgrade.common.StudentListener;
import kyu.campusgrade.server.*;
import org.junit.jupiter.api.Test;

import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

public class ConcurrencyTest {

    @Test
    public void twentyFiveClientsSubmitAtOnceWithNoLostUpdate() throws Exception {
        MarksStore store = new MarksStore();
        GradeServiceImpl svc = new GradeServiceImpl(store, new Notifier(60_000, 4), new RequestTracker());
        int clients = 25;
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < clients; i++) {
            final int n = i;
            futures.add(pool.submit(() -> {
                go.await();
                svc.submitMark("req-" + n, "KYU" + n, "SPC2401", 40 + n);
                return null;
            }));
        }
        go.countDown();
        for (Future<?> f : futures) f.get(10, TimeUnit.SECONDS);     // a hang here would mean deadlock
        pool.shutdown();

        assertEquals(clients, store.submittedCount(), "lost update in the counter");
        for (int i = 0; i < clients; i++) assertEquals(40 + i, svc.getMark("KYU" + i, "SPC2401"));
        UnicastRemoteObject.unexportObject(svc, true);
    }

    @Test
    public void manyThreadsUpdatingTheSameStudentKeepsCounterExact() throws Exception {
        MarksStore store = new MarksStore();
        int threads = 20, perThread = 200;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> fs = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            fs.add(pool.submit(() -> {
                for (int i = 0; i < perThread; i++) store.put("KYU001", "SPC2401", i % 100);
                return null;
            }));
        }
        for (Future<?> f : fs) f.get(20, TimeUnit.SECONDS);
        pool.shutdown();
        assertEquals(threads * perThread, store.submittedCount());
    }

    @Test
    public void callbackThatCallsGetMarkDoesNotDeadlock() throws Exception {
        GradeServiceImpl svc = new GradeServiceImpl(new MarksStore(), new Notifier(60_000, 4), new RequestTracker());
        svc.submitMark("r1", "KYU001", "SPC2401", 78);
        CountDownLatch done = new CountDownLatch(1);
        StudentListener listener = unit -> {
            try {
                svc.getMark("KYU001", unit);        // the call that deadlocked in 4.2
                done.countDown();
            } catch (Exception e) {
                throw new java.rmi.RemoteException(e.toString());
            }
        };
        svc.subscribe("KYU001", listener);
        svc.publishMarks("SPC2401");
        assertTrue(done.await(5, TimeUnit.SECONDS), "callback + getMark deadlocked");
        UnicastRemoteObject.unexportObject(svc, true);
    }
}

