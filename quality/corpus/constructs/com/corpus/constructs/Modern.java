package com.corpus.constructs;

import java.util.*;
import java.util.function.*;
import java.util.stream.*;

/** Records, sealed types, lambdas, method references and streams. */
public final class Modern {
    private Modern() {}

    public record Point(int x, int y) {
        public Point { if (x < 0 || y < 0) throw new IllegalArgumentException("negative"); }
        public double dist() { return Math.sqrt((double) x * x + (double) y * y); }
    }

    public sealed interface Shape permits Circle, Square {}
    public record Circle(double r) implements Shape {}
    public record Square(double s) implements Shape {}

    public static double area(Shape s) {
        if (s instanceof Circle c) return Math.PI * c.r() * c.r();
        if (s instanceof Square q) return q.s() * q.s();
        throw new IllegalStateException();
    }

    public static List<String> shout(List<String> in) {
        return in.stream().filter(s -> !s.isEmpty()).map(String::toUpperCase).sorted().collect(Collectors.toList());
    }

    public static Map<Integer, Long> countByLength(Collection<String> in) {
        return in.stream().collect(Collectors.groupingBy(String::length, TreeMap::new, Collectors.counting()));
    }

    public static Supplier<Integer> adder(int a, int b) { return () -> a + b; }

    public static BiFunction<Integer, Integer, Integer> multiplier() { return (x, y) -> x * y; }

    public static Optional<String> firstLong(List<String> in, int min) {
        return in.stream().filter(s -> s.length() >= min).findFirst();
    }
}
