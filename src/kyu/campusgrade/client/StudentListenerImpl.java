package kyu.campusgrade.client;

import kyu.campusgrade.common.StudentListener;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.time.Instant;

/** Callback object exported by a student client. */
public class StudentListenerImpl extends UnicastRemoteObject implements StudentListener {
    private static final long serialVersionUID = 1L;
    private final String studentId;

    public StudentListenerImpl(String studentId) throws RemoteException {
        super();
        this.studentId = studentId;
    }

    @Override
    public void markPublished(String unitCode) throws RemoteException {
        System.out.println(Instant.now() + " " + studentId + ": marks published for " + unitCode);
    }
}
