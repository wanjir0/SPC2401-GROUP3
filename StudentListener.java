package kyu.campusgrade.common;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Callback interface. Student clients export an object implementing this. */
public interface StudentListener extends Remote {
    void markPublished(String unitCode) throws RemoteException;
}
