# Section 3: OS types, processes and threads

## 3.1 Name the transparency

| Problem report | Transparency | Fix (one line) |
|---|---|---|
| Admin moved GradeService; clients broke because the host name was hardcoded | Location (migration) | Clients look the service up by name in the registry, never by host name |
| Client code must catch the error and switch to a backup server by hand | Failure | Let the stub or middleware retry and fail over to the backup automatically |
| Two lecturers' updates to the same mark overwrote each other | Concurrency | Make updates atomic (thread-safe store or a lock) so one update cannot silently overwrite another |
| Clients call one method for cached marks and a different one for marks on the server | Access | Give clients one `getMark` that hides whether the mark comes from the cache or the server |
| Marks read from a replica sometimes show old values after an update | Replication | Update every replica before acknowledging a write, or invalidate stale replicas |

## 3.2 Choose the OS type

| Requirement | Network OS | Distributed OS | Multiprocessor OS |
|---|---|---|---|
| Hides where GradeService runs | Partial | Good | Poor |
| Each campus server stays autonomous | Good | Poor | Poor |
| Scales to 20,000 students | Good | Partial | Poor |
| Survives one node failing | Partial | Good | Poor |

Choice for the three-server deployment: a network OS with RMI as middleware. The three campus servers are separate Linux machines run on their own, which is the autonomy a network OS keeps. A true distributed OS would hide location and failure better, but none is used in practice, so RMI and the registry supply location transparency and we accept manual failover.

## 3.3 Choose the thread architecture

Choice: worker pool (a fixed pool of 20 threads, created once).

Justification using the load: 2,000 requests in 10 minutes is 2,000 / 600 s = 3.3 requests per second. At 10 ms each the server is busy 3.3 x 10 ms = 33 ms per second, about 3% of one thread, so 20 workers handle even a burst easily. The 5 occasional lecturer calls share the same pool. Thread-per-request would pay thread creation 2,000 times, and thread-per-object would make every student wait on one thread.

Drawback and mitigation: if every worker blocks (for example on a slow disk), new requests queue and students wait. Mitigation: size the pool for the burst, use a bounded queue, and time out requests that wait too long.

## 3.4 Thread or process?

| Aspect | Thread inside the server process | Separate process |
|---|---|---|
| Address space | Shares the server's, so it reads the marks store and subscriber list directly | Its own, so it needs RMI or sockets to reach them |
| Creation cost | Low (a stack and a thread record) | High (new address space, new JVM) |
| Context-switch cost | Low (same address space, no page-table switch) | Higher (page tables switch, caches go cold) |
| Effect of a crash | A crash can bring down the whole server | Isolated; the server keeps running |

Decision: a thread inside the server process, because it needs direct access to the subscriber list and is cheap to create. The crash risk is reduced by catching exceptions inside each callback task.
