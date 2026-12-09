# Section 1: Java RMI Core Architecture & Design

## 1. Overview
**KYUCampusGrade** uses Java Remote Method Invocation (RMI) to decouple client applications (`LecturerClient` and `StudentClient`) from the centralized grade repository (`ServerMain`). All network boundaries are strictly defined by `java.rmi.Remote` interfaces and serializable exceptions inside `kyu.campusgrade.common`.

---

## 2. Remote Interfaces & Callback Design

### `GradeService` (`kyu.campusgrade.common.GradeService`)
Exposes the core server operations over RMI:
* **`submitMark(String studentId, String unitCode, int mark)`**: Convenience method that generates a server-side UUID and delegates to the idempotent overload.
* **`submitMark(String requestId, String studentId, String unitCode, int mark)`**: Idempotent mark submission. Validates inputs first (`0 <= mark <= 100`, non-blank IDs) before checking `RequestTracker` so invalid inputs are never recorded as processed requests.
* **`getMark(String studentId, String unitCode)`**: Retrieves a stored mark or throws `MarkNotFoundException`.
* **`publishMarks(String unitCode)`**: Triggers asynchronous notifications to subscribed students via `Notifier` without blocking the calling lecturer client.
* **`subscribe(String studentId, StudentListener listener)` & `unsubscribe(String studentId)`**: Registers or renews a lease-based callback stub for a student.

### `StudentListener` (`kyu.campusgrade.common.StudentListener`)
Implements the **RMI Callback Pattern**:
* `StudentClient` instantiates `StudentListenerImpl` (which extends `UnicastRemoteObject`), exporting a remote stub on the client JVM.
* The client passes this stub to `GradeService.subscribe(...)`.
* When a lecturer invokes `publishMarks(unitCode)`, the server invokes `listener.markPublished(unitCode)` remotely on each active subscriber's stub from a dedicated thread pool.
* To prevent stale stubs from leaking memory if a client crashes, subscriptions use a configurable lease (`kyu.lease.ms`), and `StudentClient` runs a `ScheduledExecutorService` to renew its lease every `leaseMillis / 2`.

---

## 3. Thread Safety & Fault Tolerance
* **Thread-Safe Storage (`MarksStore`)**: Uses a `ConcurrentHashMap<String, Integer>` keyed by `studentId|unitCode` alongside an `AtomicInteger` submission counter, eliminating race conditions under concurrent lecturer submissions and student reads.
* **Custom Exceptions**: `InvalidMarkException` and `MarkNotFoundException` extend `Exception` with explicit `serialVersionUID = 1L` values so they serialize cleanly across JVMs.
* **Dynamic Configuration (`Config`)**: Reads registry host, port, lease duration, callback thread count, retry attempts, and timeouts from `-D` system properties or environment variables (`KYU_*`), ensuring zero hard-coded deployment values.
* **Registry Resilience (`ServerMain`)**: Attempts `LocateRegistry.getRegistry(port).rebind(...)` first and automatically falls back to `LocateRegistry.createRegistry(port)` if no external `rmiregistry` process is active.
