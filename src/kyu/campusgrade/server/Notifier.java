package kyu.campusgrade.server;

import kyu.campusgrade.common.Config;
import kyu.campusgrade.common.FailureLogger;
import kyu.campusgrade.common.StudentListener;

import java.rmi.RemoteException;
import java.util.Map;
import java.util.concurrent.*;

/**
 * Lease-based subscriptions and callbacks from a separate thread pool.
 * No lock is held while a callback runs (fix for the 4.2 deadlock).
 */
public class Notifier {

    private static final class Subscription {
        final StudentListener listener;
        final long expiresAt;
        Subscription(StudentListener listener, long expiresAt) {
            this.listener = listener;
            this.expiresAt = expiresAt;
        }
    }

    private final ConcurrentHashMap<String, Subscription> subscriptions = new ConcurrentHashMap<>();
    private final ExecutorService pool;
    private final long leaseMillis;

    public Notifier() { this(Config.leaseMillis(), Config.callbackThreads()); }

    public Notifier(long leaseMillis, int threads) {
        this.leaseMillis = leaseMillis;
        this.pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "notify-pool");
            t.setDaemon(true);
            return t;
        });
    }

    public void subscribe(String studentId, StudentListener listener) {
        subscriptions.put(studentId, new Subscription(listener, System.currentTimeMillis() + leaseMillis));
    }

    public void unsubscribe(String studentId) { subscriptions.remove(studentId); }

    public int subscriberCount() { return subscriptions.size(); }

    /** Queues one callback per live subscriber and returns immediately. */
    public void notifySubscribers(String unitCode) {
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Subscription> e : subscriptions.entrySet()) {
            String studentId = e.getKey();
            Subscription sub = e.getValue();
            if (sub.expiresAt < now) {
                subscriptions.remove(studentId, sub);
                FailureLogger.log("lease expired, removed subscriber " + studentId);
                continue;
            }
            pool.submit(() -> deliver(studentId, sub, unitCode));
        }
    }

    private void deliver(String studentId, Subscription sub, String unitCode) {
        try {
            sub.listener.markPublished(unitCode);
        } catch (RemoteException ex) {
            subscriptions.remove(studentId, sub);
            FailureLogger.log("listener " + studentId + " unreachable, removed: " + ex);
        } catch (RuntimeException ex) {
            FailureLogger.log("listener " + studentId + " failed: " + ex);
        }
    }

    /** Stops accepting work and waits for queued callbacks (used by tests and shutdown). */
    public boolean shutdownAndWait(long timeoutMillis) throws InterruptedException {
        pool.shutdown();
        return pool.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS);
    }
}
