package kyu.campusgrade.common;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

/** All settings come from -D properties or environment variables; nothing is hard-coded. */
public final class Config {
    public static final String SERVICE_NAME = "GradeService";

    private Config() {}

    private static String get(String prop, String env, String def) {
        String v = System.getProperty(prop);
        if (v == null) v = System.getenv(env);
        return v != null ? v : def;
    }

    public static String host()          { return get("kyu.host", "KYU_HOST", "localhost"); }
    public static int port()             { return Integer.parseInt(get("kyu.port", "KYU_PORT", "1099")); }
    public static long leaseMillis()     { return Long.parseLong(get("kyu.lease.ms", "KYU_LEASE_MS", "600000")); }
    public static int callbackThreads()  { return Integer.parseInt(get("kyu.callback.threads", "KYU_CALLBACK_THREADS", "20")); }
    public static int maxAttempts()      { return Integer.parseInt(get("kyu.retries", "KYU_RETRIES", "3")); }
    public static long timeoutMillis()   { return Long.parseLong(get("kyu.timeout.ms", "KYU_TIMEOUT_MS", "3000")); }

    /** Looks up GradeService in the registry named by host() and port(). */
    public static GradeService lookup() throws Exception {
        Registry registry = LocateRegistry.getRegistry(host(), port());
        return (GradeService) registry.lookup(SERVICE_NAME);
    }
}
