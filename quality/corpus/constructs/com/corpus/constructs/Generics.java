package com.corpus.constructs;

import java.util.*;
import java.util.function.Function;

/** Generic methods and collections: decompilers often lose type arguments here. */
public final class Generics {
    private Generics() {}

    public static <T extends Comparable<T>> T max(Collection<? extends T> items) {
        Iterator<? extends T> it = items.iterator();
        T best = it.next();
        while (it.hasNext()) { T next = it.next(); if (next.compareTo(best) > 0) best = next; }
        return best;
    }

    public static <K, V> Map<V, List<K>> invert(Map<K, V> in) {
        Map<V, List<K>> out = new TreeMap<>();
        for (Map.Entry<K, V> e : in.entrySet()) out.computeIfAbsent(e.getValue(), k -> new ArrayList<>()).add(e.getKey());
        return out;
    }

    public static List<String> namesOrEmpty(boolean present, List<String> names) {
        List<String> out = new ArrayList<>();
        for (String n : present ? names : List.<String>of()) out.add(n.trim());
        return out;
    }

    public static <A, B> List<B> mapAll(List<A> in, Function<? super A, ? extends B> f) {
        List<B> out = new ArrayList<>(in.size());
        for (A a : in) out.add(f.apply(a));
        return out;
    }

    @SafeVarargs
    public static <T> Set<T> setOf(T... xs) { return new LinkedHashSet<>(Arrays.asList(xs)); }
}
