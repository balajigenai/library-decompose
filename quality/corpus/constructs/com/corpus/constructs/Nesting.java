package com.corpus.constructs;

import java.util.*;

/** Inner, static nested, local and anonymous classes. */
public class Nesting {
    private int counter;

    public class Inner {
        public int next() { return ++counter; }
    }

    public static class Builder {
        private final List<String> parts = new ArrayList<>();
        public Builder add(String p) { parts.add(p); return this; }
        public String build() { return String.join("-", parts); }
    }

    public Comparator<String> byLength() {
        return new Comparator<String>() {
            @Override public int compare(String a, String b) { return Integer.compare(a.length(), b.length()); }
        };
    }

    public Runnable counterTask(final int step) {
        class Local implements Runnable {
            @Override public void run() { counter += step; }
        }
        return new Local();
    }

    public int total() { return counter; }
}
