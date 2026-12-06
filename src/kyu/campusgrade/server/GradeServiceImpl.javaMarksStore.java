package kyu.campusgrade.server;

import kyu.campusgrade.common.InvalidMarkException;
import kyu.campusgrade.common.MarkNotFoundException;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Thread-safe store. ConcurrentHashMap and AtomicInteger remove the race in the 4.1 code. */
public class MarksStore {
    public static final int MIN_MARK = 0;
    public static final int MAX_MARK = 100;

    private final ConcurrentHashMap<String, Integer> marks = new ConcurrentHashMap<>();
    private final AtomicInteger submitted = new AtomicInteger();

    public static void validate(String studentId, String unitCode, int mark) throws InvalidMarkException {
        if (studentId == null || studentId.isBlank()) throw new InvalidMarkException("studentId is required");
        if (unitCode == null || unitCode.isBlank()) throw new InvalidMarkException("unitCode is required");
        if (mark < MIN_MARK || mark > MAX_MARK)
            throw new InvalidMarkException("mark " + mark + " is outside " + MIN_MARK + ".." + MAX_MARK);
    }

    public void put(String studentId, String unitCode, int mark) throws InvalidMarkException {
        validate(studentId, unitCode, mark);
        marks.put(key(studentId, unitCode), mark);
        submitted.incrementAndGet();
    }

    public int get(String studentId, String unitCode) throws MarkNotFoundException {
        Integer m = marks.get(key(studentId, unitCode));
        if (m == null) throw new MarkNotFoundException("no mark for " + studentId + " in " + unitCode);
        return m;
    }

    public int submittedCount() { return submitted.get(); }

    private static String key(String studentId, String unitCode) { return studentId + "|" + unitCode; }
}
