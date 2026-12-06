package kyu.campusgrade.server;

import kyu.campusgrade.common.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class GradeServiceImplTest {
    private GradeServiceImpl svc;
    private Notifier notifier;

    @BeforeEach
    public void setUp() throws Exception {
        notifier = new Notifier(60_000, 4);
        svc = new GradeServiceImpl(new MarksStore(), notifier, new RequestTracker());
    }

    @AfterEach
    public void tearDown() throws Exception {
        UnicastRemoteObject.unexportObject(svc, true);
    }

    @Test
    public void submitThenGet() throws Exception {
        svc.submitMark("KYU001", "SPC2401", 78);
        assertEquals(78, svc.getMark("KYU001", "SPC2401"));
    }

    @Test
    public void retriedRequestIdIsAppliedOnce() throws Exception {
        svc.submitMark("req-1", "KYU001", "SPC2401", 50);
        svc.submitMark("req-1", "KYU001", "SPC2401", 99);   // retry with same ID but different value: ignored
        assertEquals(50, svc.getMark("KYU001", "SPC2401"));
    }

    @Test
    public void differentRequestIdsAreBothApplied() throws Exception {
        svc.submitMark("req-1", "KYU001", "SPC2401", 50);
        svc.submitMark("req-2", "KYU001", "SPC2401", 60);
        assertEquals(60, svc.getMark("KYU001", "SPC2401"));
    }

    @Test
    public void invalidMarkIsRejected() {
        assertThrows(InvalidMarkException.class, () -> svc.submitMark("KYU001", "SPC2401", 150));
    }

    @Test
    public void unknownStudentIsReported() {
        assertThrows(MarkNotFoundException.class, () -> svc.getMark("GHOST", "SPC2401"));
    }

    @Test
    public void publishNotifiesSubscriber() throws Exception {
        CountDownLatch got = new CountDownLatch(1);
        svc.subscribe("KYU001", unit -> got.countDown());
        svc.publishMarks("SPC2401");
        assertTrue(got.await(5, TimeUnit.SECONDS), "listener was not called");
    }

    @Test
    public void unsubscribedStudentIsNotNotified() throws Exception {
        CountDownLatch got = new CountDownLatch(1);
        svc.subscribe("KYU001", unit -> got.countDown());
        svc.unsubscribe("KYU001");
        svc.publishMarks("SPC2401");
        assertFalse(got.await(500, TimeUnit.MILLISECONDS));
    }
}
