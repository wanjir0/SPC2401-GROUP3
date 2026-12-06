package kyu.campusgrade.common;

/** Thrown by getMark for an unknown student or unit. */
public class MarkNotFoundException extends Exception {
    private static final long serialVersionUID = 1L;
    public MarkNotFoundException(String message) { super(message); }
}
