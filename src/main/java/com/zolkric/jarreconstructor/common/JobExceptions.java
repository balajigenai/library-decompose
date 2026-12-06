package com.zolkric.jarreconstructor.common;

public final class JobExceptions {
    private JobExceptions() {}
    /** Errors that retrying cannot fix. */
    public static class Permanent extends RuntimeException { public Permanent(String m) { super(m); } }
    public static class InvalidArchive extends Permanent { public InvalidArchive(String m) { super(m); } }
    public static class Cancelled extends RuntimeException { public Cancelled() { super("Job cancelled"); } }
}
