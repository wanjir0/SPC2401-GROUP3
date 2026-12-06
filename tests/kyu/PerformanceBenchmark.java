package kyu.campusgrade;

import kyu.campusgrade.common.*;
import kyu.campusgrade.server.GradeServiceImpl;

import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 7.4 measurements. Run: java -cp out kyu.campusgrade.PerformanceBenchmark [calls] [cpuMs] [ioMs]
 * Part A: mean latency, local call vs remote call (RMI over loopback).
 * Part B: throughput for 1,2,4,8,16 threads when each request needs cpuMs of CPU and ioMs of wait (compare with 4.3).
 * Output is CSV so it can be pasted into a spreadsheet and plotted.
 */
public class PerformanceBenchmark {

    /** Service whose getMark costs cpuMs of CPU plus ioMs of blocking wait (models 4.3). */
    static class SlowService extends GradeServiceImpl {
        private static final long serialVersionUID = 1L;
        private final long cpuMs, ioMs;
        SlowService(long cpuMs, long ioMs) throws RemoteException { super(); this.cpuMs = cpuMs; this.ioMs = ioMs; }
        @Override
        public int getMark(String s, String u) throws RemoteException, MarkNotFoundException {
            long end = System.nanoTime() + cpuMs * 1_000_000L;
            while (System.nanoTime() < end) { /* burn CPU */ }
            try { Thread.sleep(ioMs); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return super.getMark(s, u);
        }
    }

    public static void main(String[] args) throws Exception {
        int calls = args.length > 0 ? Integer.parseInt(args[0]) : 2000;
        long cpuMs = args.length > 1 ? Long.parseLong(args[1]) : 4;
        long ioMs = args.length > 2 ? Long.parseLong(args[2]) : 6;
        int port = Config.port();
        Registry registry = LocateRegistry.createRegistry(port);

        // ---- Part A: local vs remote latency ----
        GradeServiceImpl fast = new GradeServiceImpl();
        fast.submitMark("r0", "KYU001", "SPC2401", 78);
        registry.rebind("fast", fast);
        GradeService remote = (GradeService) registry.lookup("fast");
        for (int i = 0; i < 500; i++) { fast.getMark("KYU001", "SPC2401"); remote.getMark("KYU001", "SPC2401"); }   // warm-up

        long t0 = System.nanoTime();
        for (int i = 0; i < calls; i++) fast.getMark("KYU001", "SPC2401");
        double localMs = (System.nanoTime() - t0) / 1e6 / calls;
        t0 = System.nanoTime();
        for (int i = 0; i < calls; i++) remote.getMark("KYU001", "SPC2401");
        double remoteMs = (System.nanoTime() - t0) / 1e6 / calls;
        System.out.println("call_type,mean_latency_ms,throughput_rps");
        System.out.printf("local,%.6f,%.0f%n", localMs, 1000 / localMs);
        System.out.printf("remote,%.4f,%.0f%n", remoteMs, 1000 / remoteMs);

        // ---- Part B: throughput vs worker threads ----
        SlowService slow = new SlowService(cpuMs, ioMs);
        slow.submitMark("r1", "KYU001", "SPC2401", 78);
        registry.rebind("slow", slow);
        GradeService slowRemote = (GradeService) registry.lookup("slow");
        System.out.println();
        System.out.println("threads,throughput_rps,mean_latency_ms");
        int requests = 400;
        for (int threads : new int[]{1, 2, 4, 8, 16}) {
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch done = new CountDownLatch(requests);
            AtomicLong latencySum = new AtomicLong();
            long start = System.nanoTime();
            for (int i = 0; i < requests; i++) {
                pool.submit(() -> {
                    long s = System.nanoTime();
                    try { slowRemote.getMark("KYU001", "SPC2401"); } catch (Exception e) { System.err.println(e); }
                    latencySum.addAndGet(System.nanoTime() - s);
                    done.countDown();
                });
            }
            done.await();
            double seconds = (System.nanoTime() - start) / 1e9;
            pool.shutdown();
            System.out.printf("%d,%.1f,%.2f%n", threads, requests / seconds, latencySum.get() / 1e6 / requests);
        }
        UnicastRemoteObject.unexportObject(fast, true);
        UnicastRemoteObject.unexportObject(slow, true);
        UnicastRemoteObject.unexportObject(registry, true);
        System.exit(0);
    }
}
