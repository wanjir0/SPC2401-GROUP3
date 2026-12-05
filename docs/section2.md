# Section 2: Notification, middleware and the OS

## 2.1 Design the notification

| Event | Publisher | Subscribers | Push or pull |
|---|---|---|---|
| Marks published for a unit | GradeService | Subscribed student clients | Push (`markPublished` callback) |
| Marks re-published after a correction | GradeService | Subscribed student clients | Push (same callback) |
| Student checks after being offline | Student client | GradeService | Pull (`getMark`) |

- **Lease time:** 10 minutes. The client renews every 5 minutes.
- **Laptop asleep for 2 days:** renewals stop, so the lease expires after 10 minutes. The next `publishMarks` removes the student without sending a callback. When the laptop wakes, the client subscribes again and uses `getMark` to fetch missed marks.

## 2.2 Size the notification

| Method | Working | Time |
|---|---|---|
| (i) One by one | 2,000 x 50 ms = 100,000 ms | 100 s |
| (ii) Pool of 20 threads | 2,000 / 20 = 100 each; 100 x 50 ms = 5,000 ms | 5 s |

**Choice: the pool.** It is 20 times faster (100 s / 5 s) and `publishMarks` returns straight away. One dead client delays only one thread, not all students.

## 2.3 Place each task in the stack

| Task | Layer | Where in KYUCampusGrade |
|---|---|---|
| Converting a mark object into bytes | Middleware | RMI marshalling in the stub and skeleton |
| Finding "GradeService" by name | Middleware | RMI registry lookup |
| Scheduling threads on the CPU | OS | Linux kernel |
| Sending packets over TCP | OS | Kernel TCP/IP stack |
| Checking a lecturer may submit marks | Application | Check inside `submitMark` |
| Retransmitting a lost request | Middleware | Client retry with timeout |

## 2.4 Limits of a network OS

| Question | Answer |
|---|---|
| Two transparencies RMI gives | **Access:** `getMark` is called like a local method. **Location:** clients find GradeService by name, not by server address. |
| One it cannot fully give | **Failure transparency.** The three Linux servers are separate machines. If one crashes, a lecturer's client gets a `RemoteException` and must switch to another server by hand. |
| Kernel feature that speeds up remote invocation | Zero-copy network I/O, which removes the copy between user and kernel memory. |
