package com.zolkric.jarreconstructor.validation.equivalence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Compares the original classes with the classes compiled from the reconstructed sources.
 *
 * This is a similarity measure, not a proof of equivalence. For every class it builds a fingerprint:
 * the structure (modifiers, super type, interfaces, fields, methods) and the behaviour (a multiset of what the code does:
 * methods called, fields read and written, types instantiated or cast, constants, branches, throws, lambdas).
 * Line numbers, local variable slots, stack frames and instruction order are ignored, because a different compiler or a
 * decompiler rewrite changes them without changing behaviour. Anonymous and local classes are folded into their enclosing class,
 * and synthetic lambda bodies are folded into the class, because their numbering is not stable.
 */
public final class BytecodeEquivalence {
    private BytecodeEquivalence() {}

    public static final double STRUCTURE_WEIGHT = 0.4;
    public static final double BEHAVIOUR_WEIGHT = 0.6;
    /** Methods below this similarity are listed individually. */
    public static final double WEAK_METHOD = 0.95;
    private static final int METHOD_MASK = Opcodes.ACC_PUBLIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED | Opcodes.ACC_STATIC
            | Opcodes.ACC_FINAL | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE | Opcodes.ACC_SYNCHRONIZED;
    private static final int FIELD_MASK = Opcodes.ACC_PUBLIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED | Opcodes.ACC_STATIC
            | Opcodes.ACC_FINAL | Opcodes.ACC_VOLATILE | Opcodes.ACC_TRANSIENT;
    private static final int CLASS_MASK = Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT
            | Opcodes.ACC_ANNOTATION | Opcodes.ACC_ENUM;
    private static final Pattern ANON = Pattern.compile("^(.*?)\\$\\d+(?:\\$.*)?$");

    public record MethodScore(String method, double score) {}

    public record ClassScore(String className, double score, double structure, double behaviour, String status,
                             List<String> missingMembers, List<String> extraMembers, List<MethodScore> weakMethods) {}

    public record Summary(int originalClasses, int compared, int missing, int extra, double averageScore, int identical, int high, int medium, int low) {}

    public record Result(Summary summary, List<ClassScore> classes, List<String> notes) {}

    // ------------------------------------------------------------------ fingerprints

    static final class Fingerprint {
        final Set<String> structure = new TreeSet<>();
        final Map<String, Integer> behaviour = new HashMap<>();
        final Map<String, Map<String, Integer>> methods = new TreeMap<>();   // non-synthetic methods only
        int anonymous;
        void count(Map<String, Integer> m, String key) { m.merge(key, 1, Integer::sum); behaviour.merge(key, 1, Integer::sum); }
    }

    static String unitOf(String internalName) {
        Matcher m = ANON.matcher(internalName);
        return m.matches() ? m.group(1) : internalName;
    }

    static void read(byte[] bytes, Map<String, Fingerprint> into) {
        ClassReader cr = new ClassReader(bytes);
        String name = cr.getClassName();
        String unit = unitOf(name);
        boolean anon = !unit.equals(name);
        Fingerprint fp = into.computeIfAbsent(unit, k -> new Fingerprint());
        if (anon) fp.anonymous++;
        final String prefix = anon ? "anon:" : "";
        cr.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public void visit(int version, int access, String n, String sig, String superName, String[] ifaces) {
                if (anon) return;
                fp.structure.add("class:" + (access & CLASS_MASK));
                fp.structure.add("super:" + superName);
                if (ifaces != null) for (String i : ifaces) fp.structure.add("iface:" + i);
            }

            @Override public FieldVisitor visitField(int access, String n, String desc, String sig, Object value) {
                if (!anon && (access & Opcodes.ACC_SYNTHETIC) == 0) fp.structure.add("field:" + n + ":" + desc + ":" + (access & FIELD_MASK));
                return null;
            }

            @Override public MethodVisitor visitMethod(int access, String n, String desc, String sig, String[] exceptions) {
                boolean synthetic = (access & Opcodes.ACC_SYNTHETIC) != 0;
                String key = n + desc;
                Map<String, Integer> own = new HashMap<>();
                if (!anon && !synthetic) {
                    fp.structure.add("method:" + key + ":" + (access & METHOD_MASK));
                    if (exceptions != null) for (String e : exceptions) fp.structure.add("throws:" + key + ":" + e);
                    fp.methods.put(key, own);
                }
                final String pre = prefix;
                return new MethodVisitor(Opcodes.ASM9) {
                    private void add(String k) { fp.count(own, pre + k); }
                    @Override public void visitMethodInsn(int op, String owner, String mn, String md, boolean itf) { add("call:" + owner + "." + mn + md); }
                    @Override public void visitFieldInsn(int op, String owner, String fn, String fd) {
                        add((op == Opcodes.GETFIELD || op == Opcodes.GETSTATIC ? "get:" : "put:") + owner + "." + fn + ":" + fd);
                    }
                    @Override public void visitTypeInsn(int op, String type) {
                        String k = switch (op) { case Opcodes.NEW -> "new:"; case Opcodes.CHECKCAST -> "cast:"; case Opcodes.INSTANCEOF -> "instanceof:"; default -> "anew:"; };
                        add(k + type);
                    }
                    @Override public void visitLdcInsn(Object v) { add("ldc:" + (v instanceof Type t ? "class " + t.getInternalName() : String.valueOf(v))); }
                    @Override public void visitInvokeDynamicInsn(String dn, String dd, Handle bsm, Object... args) {
                        // lambdas and method references: the target is what matters; string concatenation: the recipe
                        StringBuilder sb = new StringBuilder("indy:" + dn + dd);
                        for (Object a : args) {
                            if (a instanceof Handle h && !h.getName().startsWith("lambda$")) sb.append('|').append(h.getOwner()).append('.').append(h.getName());
                            else if (a instanceof String s) sb.append('|').append(s);
                        }
                        add(sb.toString());
                    }
                    @Override public void visitJumpInsn(int op, Label l) { add("jump"); }
                    @Override public void visitTableSwitchInsn(int min, int max, Label d, Label... labels) { add("switch"); }
                    @Override public void visitLookupSwitchInsn(Label d, int[] keys, Label[] labels) { add("switch"); }
                    @Override public void visitInsn(int op) {
                        if (op == Opcodes.ATHROW) add("throw");
                        else if (op >= Opcodes.IADD && op <= Opcodes.LXOR) add("arith");
                        else if (op == Opcodes.MONITORENTER) add("sync");
                    }
                    @Override public void visitMultiANewArrayInsn(String d, int dims) { add("anew:" + d); }
                    @Override public void visitTryCatchBlock(Label s, Label e, Label h, String type) { add("catch:" + type); }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    // ------------------------------------------------------------------ similarity

    /** Dice coefficient over multisets; two empty bags are identical. */
    static double bagSimilarity(Map<String, Integer> a, Map<String, Integer> b) {
        long sa = 0, sb = 0, common = 0;
        for (int v : a.values()) sa += v;
        for (int v : b.values()) sb += v;
        if (sa + sb == 0) return 1.0;
        for (Map.Entry<String, Integer> e : a.entrySet()) common += Math.min(e.getValue(), b.getOrDefault(e.getKey(), 0));
        return 2.0 * common / (sa + sb);
    }

    static double setSimilarity(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) return 1.0;
        int common = 0;
        for (String s : a) if (b.contains(s)) common++;
        return 2.0 * common / (a.size() + b.size());
    }

    static String status(double score, boolean identicalStructure) {
        if (score >= 0.999 && identicalStructure) return "IDENTICAL";
        if (score >= 0.9) return "HIGH";
        if (score >= 0.7) return "MEDIUM";
        return "LOW";
    }

    // ------------------------------------------------------------------ comparison

    /**
     * @param original internal class name to the original class file
     * @param rebuiltDir directory holding the classes compiled from the reconstructed sources (for example target/classes)
     */
    public static Result compare(Map<String, Path> original, Path rebuiltDir) throws IOException {
        List<String> notes = new ArrayList<>();
        Map<String, Fingerprint> orig = new TreeMap<>(), rebuilt = new TreeMap<>();
        for (Map.Entry<String, Path> e : original.entrySet()) {
            try { read(Files.readAllBytes(e.getValue()), orig); }
            catch (RuntimeException | IOException ex) { notes.add("Could not read original " + e.getKey() + ": " + ex.getMessage()); }
        }
        try (Stream<Path> s = Files.walk(rebuiltDir)) {
            for (Path p : (Iterable<Path>) s.filter(x -> x.toString().endsWith(".class"))::iterator) {
                try { read(Files.readAllBytes(p), rebuilt); }
                catch (RuntimeException | IOException ex) { notes.add("Could not read rebuilt " + rebuiltDir.relativize(p) + ": " + ex.getMessage()); }
            }
        }
        orig.values().forEach(f -> { if (f.anonymous > 0) f.structure.add("anonymous:" + f.anonymous); });
        rebuilt.values().forEach(f -> { if (f.anonymous > 0) f.structure.add("anonymous:" + f.anonymous); });

        List<ClassScore> scores = new ArrayList<>();
        int missing = 0, identical = 0, high = 0, medium = 0, low = 0;
        double weighted = 0, weight = 0;
        for (Map.Entry<String, Fingerprint> e : orig.entrySet()) {
            Fingerprint a = e.getValue(), b = rebuilt.get(e.getKey());
            String cn = e.getKey().replace('/', '.');
            if (b == null) {
                missing++; low++;
                scores.add(new ClassScore(cn, 0, 0, 0, "MISSING", List.of("class not present after recompiling"), List.of(), List.of()));
                weighted += 0; weight += weightOf(a);
                continue;
            }
            double st = setSimilarity(a.structure, b.structure);
            double bh = bagSimilarity(a.behaviour, b.behaviour);
            double score = STRUCTURE_WEIGHT * st + BEHAVIOUR_WEIGHT * bh;
            String stat = status(score, a.structure.equals(b.structure));
            switch (stat) { case "IDENTICAL" -> identical++; case "HIGH" -> high++; case "MEDIUM" -> medium++; default -> low++; }
            List<String> miss = new ArrayList<>(), extra = new ArrayList<>();
            for (String s : a.structure) if (!b.structure.contains(s)) miss.add(s);
            for (String s : b.structure) if (!a.structure.contains(s)) extra.add(s);
            List<MethodScore> weak = new ArrayList<>();
            for (Map.Entry<String, Map<String, Integer>> m : a.methods.entrySet()) {
                Map<String, Integer> other = b.methods.get(m.getKey());
                double ms = other == null ? 0 : bagSimilarity(m.getValue(), other);
                if (ms < WEAK_METHOD) weak.add(new MethodScore(m.getKey(), round(ms)));
            }
            weak.sort(Comparator.comparingDouble(MethodScore::score));
            scores.add(new ClassScore(cn, round(score), round(st), round(bh), stat, cap(miss, 20), cap(extra, 20), cap(weak, 20)));
            weighted += score * weightOf(a); weight += weightOf(a);
        }
        int extraClasses = 0;
        for (String k : rebuilt.keySet()) if (!orig.containsKey(k)) extraClasses++;
        scores.sort(Comparator.comparingDouble(ClassScore::score).thenComparing(ClassScore::className));
        double avg = weight == 0 ? 0 : weighted / weight;
        Summary sum = new Summary(orig.size(), orig.size() - missing, missing, extraClasses, round(avg), identical, high, medium, low);
        return new Result(sum, scores, notes);
    }

    private static double weightOf(Fingerprint f) {
        long n = 1;
        for (int v : f.behaviour.values()) n += v;
        return n;
    }

    private static <T> List<T> cap(List<T> l, int n) { return l.size() <= n ? l : new ArrayList<>(l.subList(0, n)); }

    private static double round(double v) { return Math.round(v * 1000.0) / 1000.0; }
}
