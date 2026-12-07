package kyu.campusgrade.server;

import kyu.campusgrade.common.InvalidMarkException;
import kyu.campusgrade.common.MarkNotFoundException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class MarksStoreTest {

    @Test
    public void storesAndReturnsMark() throws Exception {
        MarksStore s = new MarksStore();
        s.put("KYU001", "SPC2401", 78);
        assertEquals(78, s.get("KYU001", "SPC2401"));
    }

    @Test
    public void overwriteKeepsLatestMark() throws Exception {
        MarksStore s = new MarksStore();
        s.put("KYU001", "SPC2401", 50);
        s.put("KYU001", "SPC2401", 65);
        assertEquals(65, s.get("KYU001", "SPC2401"));
    }

    @Test
    public void rejectsMarkAbove100() {
        MarksStore s = new MarksStore();
        assertThrows(InvalidMarkException.class, () -> s.put("KYU001", "SPC2401", 150));
    }

    @Test
    public void rejectsNegativeMark() {
        MarksStore s = new MarksStore();
        assertThrows(InvalidMarkException.class, () -> s.put("KYU001", "SPC2401", -1));
    }

    @Test
    public void acceptsBoundaryMarks() throws Exception {
        MarksStore s = new MarksStore();
        s.put("A", "U", 0);
        s.put("B", "U", 100);
        assertEquals(0, s.get("A", "U"));
        assertEquals(100, s.get("B", "U"));
    }

    @Test
    public void unknownStudentThrowsNotFound() {
        MarksStore s = new MarksStore();
        assertThrows(MarkNotFoundException.class, () -> s.get("NOBODY", "SPC2401"));
    }

    @Test
    public void invalidMarkIsNotCounted() throws Exception {
        MarksStore s = new MarksStore();
        try { s.put("KYU001", "SPC2401", 150); } catch (InvalidMarkException expected) { }
        assertEquals(0, s.submittedCount());
    }
}
