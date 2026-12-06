package com.corpus.constructs;

/** String building, concatenation in loops, char arithmetic, bit operations, compound assignment. */
public final class Strings {
    private Strings() {}

    public static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(s).append(i < n - 1 ? "," : "");
        return sb.toString();
    }

    public static String describe(String name, int age, boolean admin) {
        return "user=" + name + ", age=" + age + (admin ? ", admin" : "");
    }

    public static String caesar(String in, int shift) {
        char[] c = in.toCharArray();
        for (int i = 0; i < c.length; i++) {
            if (c[i] >= 'a' && c[i] <= 'z') c[i] = (char) ('a' + (c[i] - 'a' + shift) % 26);
        }
        return new String(c);
    }

    public static int bits(int x) {
        int count = 0;
        while (x != 0) { count += x & 1; x >>>= 1; }
        return count;
    }

    public static long mix(long a, int b) {
        a ^= b;
        a <<= 3;
        a += b % 7;
        return a;
    }
}
