# SPC2401-Group 3: KYUCampusGrade (Java RMI)

KYUCampusGrade is a distributed grading service for the campus. A `GradeService` remote object on a server host
stores marks per student and unit. Lecturer clients call `submitMark` and `publishMarks`. Student clients call
`getMark` and subscribe to be told when marks are published. A registry lets clients find `GradeService` by name,
and many clients can connect at once.

Course: SPC 2401 Distributed Systems, Kirinyaga University.
Team members, registration numbers and roles are in [TEAM.md](TEAM.md).

Requires a JDK 17 or newer (tested on JDK 21): both `java` and `javac` must work in your terminal.

## Repository layout

| Folder or file | Contents |
|---|---|
| `src/` | Application code in packages `kyu.campusgrade.common`, `.server` and `.client` |
| `tests/` | JUnit 5 tests, the benchmark, `run-evidence.ps1` and `make-graphs.py` |
| `docs/` | Report sections, test plan, class diagram, final report PDF |
| `evidence/` | Logs, screenshots, test output and graphs, one subfolder per area |
| `README.md` | This file |
| `TEAM.md` | Group name, members, registration numbers and roles |

## Build

Run every command from the repository root (the folder that contains `src` and `tests`).

**Windows (PowerShell)**
```powershell
mkdir out
javac -d out (Get-ChildItem -Recurse -Filter *.java src).FullName
```

**Linux or macOS**
```bash
mkdir -p out
javac -d out $(find src -name '*.java')
```

Nothing is printed when the build works. Compiled files go in `out/`, which is not committed.

## Configuration

Nothing is hard-coded. Every setting comes from a `-D` option or an environment variable. If neither is set, the
default is used.

| Setting | Property | Environment variable | Default |
|---|---|---|---|
| Registry host | `kyu.host` | `KYU_HOST` | `localhost` |
| Registry port | `kyu.port` | `KYU_PORT` | `1099` |
| Lease length (ms) | `kyu.lease.ms` | `KYU_LEASE_MS` | `600000` (10 minutes) |
| Callback threads | `kyu.callback.threads` | `KYU_CALLBACK_THREADS` | `20` |
| Retry attempts | `kyu.retries` | `KYU_RETRIES` | `3` |
| Call timeout (ms) | `kyu.timeout.ms` | `KYU_TIMEOUT_MS` | `3000` |
| Failure log file | `kyu.logfile` | (none) | `failures.log` |

Example with another port (use the same value for the server and every client):

```powershell
java "-Dkyu.port=2000" -cp out kyu.campusgrade.server.ServerMain
```

In PowerShell, put quotes around `-D` options and around classpaths that contain `;`.

If the clients run on a different computer from the server, also set `kyu.host` to the server's address on every
client. For callbacks to reach the students, start the server with `-Djava.rmi.server.hostname=<server-ip>` and each
student client with `-Djava.rmi.server.hostname=<that-computer's-ip>`.

## Run

Open one terminal per step and run each command from the repository root. Windows may ask about the firewall the
first time: choose **Allow access** for Java.

**1. Registry (optional).** The server starts its own registry if none is running. To run one separately:
```
rmiregistry -J-Djava.class.path=out 1099
```

**2. Server**
```
java -cp out kyu.campusgrade.server.ServerMain
```
It prints `READY GradeService bound on port 1099`.

**3. Student client 1** (stays running and prints notifications)
```
java -cp out kyu.campusgrade.client.StudentClient subscribe KYU001
```

**4. Student client 2**
```
java -cp out kyu.campusgrade.client.StudentClient subscribe KYU002
```

**5. Lecturer client**
```
java -cp out kyu.campusgrade.client.LecturerClient submit KYU001 SPC2401 78
java -cp out kyu.campusgrade.client.LecturerClient submit KYU002 SPC2401 64
java -cp out kyu.campusgrade.client.LecturerClient publish SPC2401
```
Both student terminals print `marks published for SPC2401`.

**6. Read a mark, and unsubscribe**
```
java -cp out kyu.campusgrade.client.StudentClient get KYU001 SPC2401
java -cp out kyu.campusgrade.client.StudentClient unsubscribe KYU001
```

Stop the server and the student clients with Ctrl+C.

### What each command prints

| Command | Output |
|---|---|
| `submit` with a valid mark | `SUBMITTED KYU001 SPC2401 78` |
| `submit` with a mark outside 0 to 100 | `REJECTED mark 150 is outside 0..100` |
| `publish` | `PUBLISHED SPC2401` |
| `get` | `MARK KYU001 SPC2401 = 78` |
| `get` for an unknown student | `NOT FOUND no mark for GHOST in SPC2401` |
| Any call when the server is down | Timestamped retry lines in the terminal and in `failures.log`, then a failure message |

## Tests

The tests use JUnit 5. Download the console launcher once into the repository root:

```powershell
curl.exe -L -o junit-platform-console-standalone.jar https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/1.10.2/junit-platform-console-standalone-1.10.2.jar
```

Compile and run (Windows PowerShell; on Linux or macOS use `:` instead of `;` and `find` as in the build step):

```powershell
mkdir out-tests
javac -cp "out;junit-platform-console-standalone.jar" -d out-tests (Get-ChildItem -Recurse -Filter *.java tests).FullName
java "-Dkyu.logfile=$env:TEMP\kyu-tests.log" -jar junit-platform-console-standalone.jar --class-path "out;out-tests" --scan-class-path out-tests
```

The summary at the end shows how many tests passed and failed. Close any running server first: the integration test
starts its own server and clients as separate processes.

| Test class | Covers |
|---|---|
| `MarksStoreTest`, `GradeServiceImplTest` | Marks store and service logic, invalid mark, unknown student, request IDs |
| `NotifierTest` | Leases, lease expiry, unreachable listeners |
| `ConcurrencyTest` | 25 clients at once, no lost update, no deadlock |
| `FailureTest` | Timeout, retry, lost reply applied once |
| `IntegrationTest` | Server and two student clients in separate processes, notification arrives |

## Benchmark (section 7.4)

Close any running server first (the benchmark uses port 1099). Arguments: number of calls, CPU milliseconds per
request, wait milliseconds per request.

```powershell
java -cp "out;out-tests" kyu.campusgrade.PerformanceBenchmark 2000 4 6 | Out-File -Encoding ascii evidence\performance-and-integration\benchmark.csv
```

The output is CSV in two parts: local against remote latency, then throughput and latency for 1, 2, 4, 8 and 16
worker threads.

## Evidence and graphs

To produce all the logs in one go (Windows PowerShell):

```powershell
powershell -ExecutionPolicy Bypass -File tests\run-evidence.ps1
```

It builds the project, runs each scenario and writes the files into `evidence/`. Add `-SkipTests` if you have no
internet for the JUnit download. To draw the graphs from the results:

```powershell
py -m pip install matplotlib
py tests\make-graphs.py
```

| Folder in `evidence/` | Contents |
|---|---|
| `rmi-core/` | Session transcript and screenshots of the server, subscribe, submit and publish, get mark, unsubscribe |
| `notification/` | Student logs, unreachable listener removed |
| `fault-handling/` | Timestamped failure log, retried request applied once |
| `performance-and-integration/` | Test output, integration log, `benchmark.csv`, graphs |
| `failure-tests/` | Concurrency test, server stopped, client offline, network delay |

## Screenshots

![Server start](evidence/rmi-core/server-start.png)
![Students subscribed](evidence/rmi-core/subscribe.png)
![Lecturer submit and publish](evidence/rmi-core/submit-publish.png)
![Get mark](evidence/rmi-core/get-mark.png)
![Unsubscribe](evidence/rmi-core/unsubscribe.png)

## Class diagram

![Class diagram](docs/class-diagram.png)

## How we work

- Nobody pushes straight to `main`. Work happens on a branch such as `feature/notification` and is merged through a
  pull request that another member reviews.
- Small commits with meaningful messages. Compiled files and passwords are never committed.
- Tasks are tracked as GitHub issues, one per member.
