package com.corpus.constructs;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Control flow that gets restructured: switch on strings and enums, labeled loops, try-with-resources, finally. */
public class Flow {
    public enum Level { LOW, MID, HIGH }

    public static int score(String s) {
        switch (s) {
            case "a": return 1;
            case "b":
            case "c": return 2;
            default: return s.length();
        }
    }

    public static String label(Level l) {
        switch (l) {
            case LOW: return "low";
            case MID: return "mid";
            default: return "high";
        }
    }

    public static int firstPair(int[][] grid, int target) {
        int found = -1;
        outer:
        for (int i = 0; i < grid.length; i++) {
            for (int j = 0; j < grid[i].length; j++) {
                if (grid[i][j] == target) { found = i * 100 + j; break outer; }
            }
        }
        return found;
    }

    public static String readFirstLine(byte[] data) throws IOException {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(data), StandardCharsets.UTF_8))) {
            return r.readLine();
        }
    }

    public static int withFinally(int x) {
        int r = 0;
        try {
            if (x < 0) throw new IllegalArgumentException("negative");
            r = x * 2;
        } catch (IllegalArgumentException e) {
            r = -1;
        } finally {
            r += 1;
        }
        return r;
    }

    public static String ternaryChain(int n) {
        return n < 0 ? "neg" : n == 0 ? "zero" : n < 10 ? "small" : "big";
    }
}
