package kyu.campusgrade.common;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Remote interface of KYUCampusGrade. */
public interface GradeService extends Remote {

    /** Convenience form: the server generates a request ID (no retry protection). */
    void submitMark(String studentId, String unitCode, int mark)
            throws RemoteException, InvalidMarkException;

    /** Retry-safe form: the same requestId is applied at most once (6.4). */
    void submitMark(String requestId, String studentId, String unitCode, int mark)
            throws RemoteException, InvalidMarkException;

    int getMark(String studentId, String unitCode)
            throws RemoteException, MarkNotFoundException;

    /** Returns quickly; callbacks are sent from a separate thread pool. */
    void publishMarks(String unitCode) throws RemoteException;

    /** Subscribes with a lease. Calling again renews the lease. */
    void subscribe(String studentId, StudentListener listener) throws RemoteException;

    void unsubscribe(String studentId) throws RemoteException;
}
