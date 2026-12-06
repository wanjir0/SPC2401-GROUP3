# Section 4: Threads, synchronisation and invocation cost

## 4.1 Race condition in `submitMark`

`submitMark` is not synchronized, so two lecturer threads can run it at the same time. Two things go wrong:

| Problem | Why |
|---|---|
| Lost update on `submitted` | Steps (1) read and (3) write are separate, so two threads can both read the same old value |
| Unsafe `HashMap` | Concurrent `put` calls on a plain `HashMap` can lose or corrupt entries |

**Interleaving that loses an update** (`submitted` starts at 0):

| Step | Thread A | Thread B | `submitted` |
|---|---|---|---|
| 1 | (1) old = 0 | | 0 |
| 2 | | (1) old = 0 | 0 |
| 3 | (2) put mark | | 0 |
| 4 | | (2) put mark | 0 |
| 5 | (3) submitted = 0 + 1 | | 1 |
| 6 | | (3) submitted = 0 + 1 | 1 |

Two marks were submitted but the counter says 1, so one update is lost.

**Fix:** use thread-safe classes, so no two threads can interleave inside the update.
```java
private final ConcurrentHashMap<String,Integer> marks = new ConcurrentHashMap<>();
private final AtomicInteger submitted = new AtomicInteger();

marks.put(sid + unit, mark);
submitted.incrementAndGet();
```
(Making `submitMark` `synchronized` also works, but it blocks all other synchronized methods while it runs.)

## 4.2 Find the deadlock

`publishMarks` is `synchronized`, so it holds the lock on the `GradeServiceImpl` object while it makes the remote callback. `getMark` is also `synchronized`, so it needs the same lock.

| Step | What happens |
|---|---|
| 1 | Publisher thread calls `publishMarks`; it takes the lock |
| 2 | Inside the loop it calls `l.markPublished(unit)` on a student client and waits for the reply |
| 3 | The student's `markPublished()` calls `getMark()` on the server before returning |
| 4 | An RMI worker thread on the server runs `getMark`, which needs the lock |
| 5 | The lock is held by the publisher thread, so `getMark` blocks |

**Circular wait:** publisher waits for the callback reply, the callback waits for the `getMark` reply, and `getMark` waits for the lock the publisher holds. None of them can continue.

**Fix:** hold no lock during a callback, and send callbacks from a separate thread pool.
```java
public void publishMarks(String unit) {
    List<StudentListener> copy;
    synchronized (this) { copy = new ArrayList<>(listeners.get(unit)); }   // lock released here
    for (StudentListener l : copy)
        pool.submit(() -> l.markPublished(unit));                          // no lock held
}
```
In the implementation, `Notifier` does this and `getMark` is no longer `synchronized`.

## 4.3 Calculate throughput

Each request needs 4 ms CPU and 6 ms disk wait, on a single core.

| Case | Working | Throughput |
|---|---|---|
| (i) One thread | 4 + 6 = 10 ms per request; 1000 / 10 | **100 requests/s** |
| (ii) Enough kernel threads to keep the CPU busy | CPU limit: 1000 / 4 = 250 requests/s. Threads needed = (4 + 6) / 4 = 2.5, so **3 threads** | **250 requests/s** |
| (iii) User-level threads, a disk read blocks the whole process | The wait cannot overlap with other work, so each request still takes 10 ms; 1000 / 10 | **100 requests/s** |

**Check for (ii):** with 2 threads, 2 requests per 10 ms gives 200 requests/s, which is below the limit. With 3 threads the CPU is busy all the time.

**Why more threads than (ii) do not help:** the CPU is already 100% busy and the single core cannot do more than 250 requests/s. Extra threads only wait in the queue and add context-switch cost.

## 4.4 Calculate call cost

**One call:** 0.2 + 0.3 + 0.4 + 1.0 + 0.1 = **2.0 ms**

| Way of calling | Working | Total |
|---|---|---|
| One after another | 3 x 2.0 ms | **6.0 ms** |
| Concurrently (server handles in parallel) | The calls overlap, so the total is the time of one call | **2.0 ms** |

Assumption for the concurrent case: all costs overlap perfectly. If the client marshalled all three calls on one thread, it would be 3 x 0.2 + (2.0 - 0.2) = 2.4 ms.

**What LRPC removes (two processes on the same machine):**

| Cost | Time | Removed by LRPC? |
|---|---|---|
| Network | 1.0 ms | Yes, no network is used |
| Waiting for acknowledgement | 0.1 ms | Yes, no network acknowledgement is needed |
| Marshalling | 0.2 ms | Mostly, arguments go straight into a shared argument stack |
| Copying | 0.3 ms | Mostly, one copy into the shared stack instead of several |
| Context switches | 0.4 ms | No, a domain switch is still needed (but it is cheaper) |

Saving: at least 1.0 + 0.1 = 1.1 ms of the 2.0 ms (55%).
