package kyu.campusgrade.server;

import kyu.campusgrade.common.StudentListener;
import org.junit.jupiter.api.Test;

import java.rmi.RemoteException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class NotifierTest {

    @Test
    public void unreachableListenerIsRemovedAndOthersStillNotified() throws Exception {
        Notifier n = new Notifier(60_000, 4);
        CountDownLatch good = new CountDownLatch(2);
        StudentListener broken = unit -> { throw new RemoteException("client crashed"); };
        n.subscribe("good1", unit -> good.countDown());
        n.subscribe("broken", broken);
        n.subscribe("good2", unit -> good.countDown());

        n.notifySubscribers("SPC2401");

        assertTrue(good.await(5, TimeUnit.SECONDS), "healthy listeners must still be notified");
        n.shutdownAndWait(5000);
        assertEquals(2, n.subscriberCount(), "broken listener should have been removed");
    }

    @Test
    public void expiredLeaseIsDroppedWithoutCallback() throws Exception {
        Notifier n = new Notifier(30, 2);                 // 30 ms lease
        CountDownLatch called = new CountDownLatch(1);
        n.subscribe("sleepy", unit -> called.countDown());
        Thread.sleep(100);                                // laptop "sleeps" past the lease
        n.notifySubscribers("SPC2401");
        assertFalse(called.await(300, TimeUnit.MILLISECONDS));
        assertEquals(0, n.subscriberCount());
    }

    @Test
    public void resubscribingRenewsTheLease() throws Exception {
        Notifier n = new Notifier(200, 2);
        CountDownLatch called = new CountDownLatch(1);
        StudentListener l = unit -> called.countDown();
        n.subscribe("s1", l);
        Thread.sleep(120);
        n.subscribe("s1", l);                             // renew
        Thread.sleep(120);                                // 240 ms after first subscribe, 120 after renewal
        n.notifySubscribers("SPC2401");
        assertTrue(called.await(5, TimeUnit.SECONDS));
    }
}
