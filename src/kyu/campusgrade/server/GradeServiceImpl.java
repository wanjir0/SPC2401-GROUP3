package kyu.campusgrade.server;

import kyu.campusgrade.common.*;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.UUID;

/** Remote object. Not synchronized: the store is thread-safe and callbacks run in Notifier's pool. */
public class GradeServiceImpl extends UnicastRemoteObject implements GradeService {
    private static final long serialVersionUID = 1L;

    private final transient MarksStore store;
    private final transient Notifier notifier;
    private final transient RequestTracker tracker;

    public GradeServiceImpl() throws RemoteException {
        this(new MarksStore(), new Notifier(), new RequestTracker());
    }

    public GradeServiceImpl(MarksStore store, Notifier notifier, RequestTracker tracker) throws RemoteException {
        super();
        this.store = store;
        this.notifier = notifier;
        this.tracker = tracker;
    }

    @Override
    public void submitMark(String studentId, String unitCode, int mark)
            throws RemoteException, InvalidMarkException {
        submitMark(UUID.randomUUID().toString(), studentId, unitCode, mark);
    }

    @Override
    public void submitMark(String requestId, String studentId, String unitCode, int mark)
            throws RemoteException, InvalidMarkException {
        MarksStore.validate(studentId, unitCode, mark);          // invalid requests are never recorded
        if (!tracker.firstTime(requestId)) {
            FailureLogger.log("duplicate request " + requestId + " ignored (already applied)");
            return;
        }
        store.put(studentId, unitCode, mark);
    }

    @Override
    public int getMark(String studentId, String unitCode) throws RemoteException, MarkNotFoundException {
        return store.get(studentId, unitCode);
    }

    @Override
    public void publishMarks(String unitCode) throws RemoteException {
        notifier.notifySubscribers(unitCode);
    }

    @Override
    public void subscribe(String studentId, StudentListener listener) throws RemoteException {
        notifier.subscribe(studentId, listener);
    }

    @Override
    public void unsubscribe(String studentId) throws RemoteException {
        notifier.unsubscribe(studentId);
    }
}
