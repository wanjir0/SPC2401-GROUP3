package kyu.campusgrade.client;

import kyu.campusgrade.common.Config;
import kyu.campusgrade.common.FailureLogger;

import java.rmi.RemoteException;
import java.util.concurrent.*;

/** Client-side timeout and retry. Application exceptions are rethrown at once, never retried. */
public final class RetryHelper {

    @FunctionalInterface
    public interface Call<T> { T call() throws Exception; }

    private static final ExecutorService EXEC = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "retry-call");
        t.setDaemon(true);
        return t;
    });

    private final int maxAttempts;
    private final long timeoutMillis;
    private final long backoffMillis;

    public RetryHelper() { this(Config.maxAttempts(), Config.timeoutMillis(), 200); }

    public RetryHelper(int maxAttempts, long timeoutMillis, long backoffMillis) {
        this.maxAttempts = maxAttempts;
        this.timeoutMillis = timeoutMillis;
        this.backoffMillis = backoffMillis;
    }

    public <T> T execute(String name, Call<T> call) throws Exception {
        Exception last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            Future<T> f = EXEC.submit(call::call);
            try {
                return f.get(timeoutMillis, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                f.cancel(true);
                last = e;
                FailureLogger.log(name + " timed out after " + timeoutMillis + " ms (attempt " + attempt + "/" + maxAttempts + ")");
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof RemoteException) {
                    last = (RemoteException) cause;
                    FailureLogger.log(name + " RemoteException: " + cause + " (attempt " + attempt + "/" + maxAttempts + ")");
                } else if (cause instanceof Exception) {
                    throw (Exception) cause;   // e.g. InvalidMarkException: do not retry
                } else {
                    throw e;
                }
            }
            if (attempt < maxAttempts) Thread.sleep(backoffMillis * attempt);
        }
        throw new RemoteException(name + " failed after " + maxAttempts + " attempts", last);
    }
}
