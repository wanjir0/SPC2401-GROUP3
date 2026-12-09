# Test plan (7.1)

> REFERENCE SAMPLE: the Actual and Pass or fail columns come from running the reference project. Run every case on your own team's code and replace them with what you observe. Each case is traced to a Section 6 requirement (in brackets after the function).

| ID | Function (Section 6) | Input | Expected | Actual | Pass or fail | Evidence |
|---|---|---|---|---|---|---|
| T01 | submitMark (6.1) | KYU001, SPC2401, 78 | stored, no error | stored, no error | Pass | GradeServiceImplTest.submitThenGet; rmi-core/session-transcript.txt |
| T02 | getMark (6.1) | KYU001, SPC2401 | 78 | 78 | Pass | GradeServiceImplTest.submitThenGet |
| T03 | submitMark, invalid mark (6.1) | KYU001, SPC2401, 150 | InvalidMarkException, nothing stored | InvalidMarkException ("mark 150 is outside 0..100"); counter unchanged | Pass | MarksStoreTest.rejectsMarkAbove100, invalidMarkIsNotCounted |
| T04 | submitMark, invalid mark (6.1) | KYU001, SPC2401, -1 | InvalidMarkException | InvalidMarkException | Pass | MarksStoreTest.rejectsNegativeMark |
| T05 | submitMark, boundaries (6.1) | marks 0 and 100 | both accepted | both accepted | Pass | MarksStoreTest.acceptsBoundaryMarks |
| T06 | getMark, unknown student (6.1) | GHOST, SPC2401 | MarkNotFoundException | MarkNotFoundException ("no mark for GHOST in SPC2401") | Pass | MarksStoreTest.unknownStudentThrowsNotFound |
| T07 | submitMark, retried request (6.4) | same request ID twice (mark 50, then 99) | applied once; mark stays 50 | mark is 50; "duplicate request ignored" logged | Pass | GradeServiceImplTest.retriedRequestIdIsAppliedOnce |
| T08 | subscribe + publishMarks (6.2) | KYU001 subscribed; publish SPC2401 | listener called once | called once | Pass | GradeServiceImplTest.publishNotifiesSubscriber |
| T09 | unsubscribe + publishMarks (6.2) | KYU001 unsubscribed; publish | listener not called | not called | Pass | GradeServiceImplTest.unsubscribedStudentIsNotNotified |
| T10 | publishMarks, unreachable listener (6.2) | three listeners, one throws RemoteException | broken one removed; the other two still notified | 2 notified; 2 subscribers left | Pass | NotifierTest.unreachableListenerIsRemovedAndOthersStillNotified; notification/unreachable-listener.log |
| T11 | subscribe, lease expiry (6.2) | 30 ms lease; wait 100 ms; publish | expired subscriber skipped and removed | no callback; 0 subscribers | Pass | NotifierTest.expiredLeaseIsDroppedWithoutCallback |
| T12 | submitMark, concurrency (6.3) | 25 clients at once | counter 25; no lost update | counter 25; all marks correct | Pass | ConcurrencyTest.twentyFiveClientsSubmitAtOnceWithNoLostUpdate |
| T13 | publishMarks, callback calls getMark (6.3) | callback invokes getMark | no deadlock | finished within 5 s | Pass | ConcurrencyTest.callbackThatCallsGetMarkDoesNotDeadlock |
| T14 | client retry, server down (6.4) | server stopped, 3 attempts | RemoteException after 3 attempts; failures logged with timestamps | 3 attempts logged, then "lecturer client failed" | Pass | fault-handling/failures.log; FailureTest.retryGivesUpAfterMaxAttempts |
| T15 | lecturer + 2 students (6.1, 6.2) | separate processes: submit, publish, get | both students notified; getMark returns 78 | both printed "marks published for SPC2401"; 78 | Pass | IntegrationTest; rmi-core/session-transcript.txt |

## Additional  checks (optional)

| ID | Function (Section 6) | Input | Expected | Actual | Pass or fail | Evidence |
|---|---|---|---|---|---|---|
| T16 | client timeout (6.4) | timeout 100 ms, call takes 2 s | timeout, retry, then RemoteException | timed out twice, then RemoteException | Pass | FailureTest.slowCallTimesOut |
| T17 | client retry, application error (6.4) | invalid mark | no retry; exception passed to the caller | called once | Pass | FailureTest.applicationExceptionIsNotRetried |
| T18 | lost reply (6.4) | reply lost after the server stored the mark; client retries | stored once | stored once | Pass | FailureTest.lostReplyRetryAppliesMarkOnce |
