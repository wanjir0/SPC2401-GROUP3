package kyu.campusgrade.common;

/** Thrown when a mark is outside 0..100 or an id is missing. Serialisable (Exception is). */
public class InvalidMarkException extends Exception {
    private static final long serialVersionUID = 1L;
    public InvalidMarkException(String message) { super(message); }
}
