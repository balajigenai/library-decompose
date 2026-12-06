package com.zolkric.jarreconstructor.rename;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local, text-based package and class rename for a reconstructed project. Pure logic: files in, planned files out, nothing is written here.
 *
 * <ul>
 * <li>Package renames apply to every text file (package/import lines, fully qualified names, strings, XML, properties, spring.factories ...).</li>
 * <li>Class renames (top-level classes) change the declaration, the file name, fully qualified references everywhere, and the simple name in
 * code of files where that name certainly means this class (same package, explicit import, or wildcard import of its package).
 * Occurrences inside strings and comments are reported as warnings and left alone.</li>
 * </ul>
 * Nothing is trusted blindly: conflicts stop the apply step, and the caller can rebuild the renamed project to check that it still compiles.
 */
public final class RenamePlanner {
    private RenamePlanner() {}

    public record PackageRename(String from, String to) {}
    public record ClassRename(String from, String to) {}
    public record Mapping(List<PackageRename> packages, List<ClassRename> classes) {
        public Mapping { packages = packages == null ? List.of() : packages; classes = classes == null ? List.of() : classes; }
    }
    public record Move(String from, String to) {}
    public record Change(String path, int replacements) {}
    public record Plan(List<Move> moves, List<Change> changes, List<String> warnings, List<String> conflicts, Map<String, byte[]> files) {
        public boolean ok() { return conflicts.isEmpty(); }
    }

    private static final Pattern IDENT = Pattern.compile("[A-Za-z_$][\\w$]*");
    private static final Pattern PACKAGE_DECL = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");
    private static final Pattern IMPORT = Pattern.compile("(?m)^\\s*import\\s+(static\\s+)?([\\w.]+?)(\\.\\*)?\\s*;");
    private static final Pattern BEAN = Pattern.compile("@(Component|Service|Repository|Controller|RestController|Configuration)\\b(?!\\s*\\()");
    private static final String[] JAVA_ROOTS = {"src/main/java/", "src/test/java/"};
    private static final Set<String> TEXT_EXT = Set.of("java", "xml", "properties", "yml", "yaml", "json", "txt", "md", "factories", "imports",
            "gradle", "kts", "html", "csv", "sql");

    // ---------------------------------------------------------------- public entry

    public static Plan plan(Map<String, byte[]> input, Mapping mapping) {
        List<String> warnings = new ArrayList<>(), conflicts = new ArrayList<>();
        validate(mapping, conflicts);
        Map<String, byte[]> files = new LinkedHashMap<>(input);
        if (!conflicts.isEmpty()) return new Plan(List.of(), List.of(), warnings, conflicts, files);

        String prefix = projectPrefix(files.keySet());
        Map<String, String> text = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> e : files.entrySet()) if (isText(e.getKey())) text.put(e.getKey(), new String(e.getValue(), StandardCharsets.UTF_8));
        Map<String, Integer> counts = new LinkedHashMap<>();

        // ---- 1. packages
        List<PackageRename> pk = new ArrayList<>(mapping.packages());
        pk.sort((a, b) -> b.from().length() - a.from().length());
        if (!pk.isEmpty()) {
            StringBuilder alt = new StringBuilder();
            for (PackageRename p : pk) { if (alt.length() > 0) alt.append('|'); alt.append(Pattern.quote(p.from())); }
            Pattern pat = Pattern.compile("(?<![\\w$.])(?:" + alt + ")(?![\\w$])");
            for (Map.Entry<String, String> e : text.entrySet()) {
                Matcher m = pat.matcher(e.getValue());
                StringBuilder sb = new StringBuilder();
                int n = 0;
                while (m.find()) { m.appendReplacement(sb, Matcher.quoteReplacement(mapPackage(m.group(), pk))); n++; }
                if (n > 0) { m.appendTail(sb); e.setValue(sb.toString()); counts.merge(e.getKey(), n, Integer::sum); }
            }
            for (PackageRename p : pk) {
                String slash = p.from().replace('.', '/') + "/";
                if (!p.from().contains(".")) warnings.add("Package '" + p.from() + "' has a single segment; identifiers with the same spelling may have been renamed. Review the diff.");
                for (String path : text.keySet())
                    if (!path.endsWith(".java") && text.get(path).contains(slash))
                        warnings.add(path + ": contains the path form '" + slash + "' (resource or class-path string); check it by hand");
            }
        }

        // ---- 2. classes
        Map<String, String> pathMoves = new LinkedHashMap<>();       // old path -> new path
        Map<String, JavaClass> classes = new LinkedHashMap<>();       // current FQN -> class
        for (String path : text.keySet()) {
            JavaClass c = JavaClass.of(path, text.get(path), prefix);
            if (c != null) classes.put(c.fqn(), c);
        }
        Map<String, String> classMap = new LinkedHashMap<>();         // current FQN -> new simple
        for (ClassRename cr : mapping.classes()) {
            String cur = mapPackage(packageOf(cr.from()), pk) + "." + simpleOf(cr.from());
            if (!classes.containsKey(cur)) { conflicts.add("Class not found in this project: " + cr.from()); continue; }
            if (classMap.containsKey(cur)) { conflicts.add("Class is renamed twice: " + cr.from()); continue; }
            classMap.put(cur, cr.to());
        }
        Set<String> finalNames = new HashSet<>();
        for (JavaClass c : classes.values()) {
            String simple = classMap.getOrDefault(c.fqn(), c.simple());
            if (!finalNames.add(c.pkg() + "." + simple)) conflicts.add("Two classes would end up as " + c.pkg() + "." + simple);
        }
        for (Map.Entry<String, String> e : classMap.entrySet()) {
            JavaClass c = classes.get(e.getKey());
            for (JavaClass other : classes.values())
                if (other != c && other.pkg().equals(c.pkg()) && other.simple().equals(e.getValue()) && !classMap.containsKey(other.fqn()))
                    conflicts.add("Cannot rename " + c.fqn() + " to " + e.getValue() + ": the class already exists");
            if (classMap.containsKey(c.pkg() + "." + e.getValue()))
                conflicts.add("Rename chain or swap involving " + c.fqn() + " is not supported; do it in two steps");
        }
        if (!conflicts.isEmpty()) return new Plan(List.of(), List.of(), warnings, conflicts, files);

        for (Map.Entry<String, String> e : classMap.entrySet()) {
            JavaClass target = classes.get(e.getKey());
            String oldS = target.simple(), newS = e.getValue(), pkg = target.pkg();
            Pattern fqn = Pattern.compile("(?<![\\w$.])" + Pattern.quote(pkg + "." + oldS) + "(?![\\w$])");
            Pattern tok = Pattern.compile("(?<![\\w$.])" + Pattern.quote(oldS) + "(?![\\w$])");
            for (Map.Entry<String, String> f : text.entrySet()) {
                String path = f.getKey(), src = f.getValue();
                int n = 0;
                Matcher m = fqn.matcher(src);
                StringBuilder sb = new StringBuilder();
                while (m.find()) { m.appendReplacement(sb, Matcher.quoteReplacement(pkg + "." + newS)); n++; }
                m.appendTail(sb);
                src = sb.toString();
                if (path.endsWith(".java")) {
                    boolean own = path.equals(target.path());
                    if (own || resolves(src, pkg, pkg + "." + newS, newS, path, conflicts)) {
                        String masked = mask(src);
                        StringBuilder out = new StringBuilder();
                        int last = 0;
                        Matcher t = tok.matcher(masked);
                        while (t.find()) { out.append(src, last, t.start()).append(newS); last = t.end(); n++; }
                        out.append(src.substring(last));
                        int strings = 0;
                        Matcher w = tok.matcher(src);
                        while (w.find()) if (masked.charAt(w.start()) == ' ') strings++;
                        if (strings > 0) warnings.add(path + ": '" + oldS + "' appears " + strings + "x in a string or comment and was not changed");
                        src = out.toString();
                        if (own && BEAN.matcher(masked).find())
                            warnings.add(path + ": Spring bean name changes from '" + decap(oldS) + "' to '" + decap(newS)
                                    + "' (matters for @Qualifier, @DependsOn and by-name injection)");
                    }
                }
                if (n > 0) { f.setValue(src); counts.merge(path, n, Integer::sum); }
            }
        }
        if (!conflicts.isEmpty()) return new Plan(List.of(), List.of(), warnings, conflicts, files);

        // ---- 3. moves
        Map<String, String> renamedFqn = new LinkedHashMap<>();       // old FQN (after package step) -> new FQN, for META-INF/services names
        for (Map.Entry<String, String> e : classMap.entrySet()) renamedFqn.put(e.getKey(), packageOf(e.getKey()) + "." + e.getValue());
        Map<String, String> moved = new LinkedHashMap<>();
        for (String path : files.keySet()) {
            String np = path;
            JavaClass c = classes.values().stream().filter(x -> x.path().equals(path)).findFirst().orElse(null);
            if (c != null) {
                String root = c.root();
                np = prefix + root + c.pkg().replace('.', '/') + "/" + classMap.getOrDefault(c.fqn(), c.simple()) + ".java";
                if (c.pkg().isEmpty()) np = prefix + root + classMap.getOrDefault(c.fqn(), c.simple()) + ".java";
            } else {
                for (PackageRename p : pk) {
                    String from = prefix + "src/main/resources/" + p.from().replace('.', '/') + "/";
                    if (path.startsWith(from)) { np = prefix + "src/main/resources/" + p.to().replace('.', '/') + "/" + path.substring(from.length()); break; }
                }
                String svc = prefix + "src/main/resources/META-INF/services/";
                if (np.startsWith(svc)) {
                    String name = np.substring(svc.length());
                    String mapped = mapPackage(name, pk);
                    // a service named after a class: package part already renamed in text; fix the file name the same way
                    np = svc + renamedFqn.getOrDefault(mapped, mapped);
                }
            }
            if (!np.equals(path)) { moved.put(path, np); pathMoves.put(path, np); }
        }
        Set<String> targets = new HashSet<>(files.keySet());
        targets.removeAll(moved.keySet());
        for (String to : moved.values()) if (!targets.add(to)) conflicts.add("Two files would be written to " + to);
        if (!conflicts.isEmpty()) return new Plan(List.of(), List.of(), warnings, conflicts, files);

        // ---- 4. result
        Map<String, byte[]> result = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            String path = e.getKey();
            byte[] data = text.containsKey(path) ? text.get(path).getBytes(StandardCharsets.UTF_8) : e.getValue();
            result.put(moved.getOrDefault(path, path), data);
        }
        List<Move> mv = new ArrayList<>();
        for (Map.Entry<String, String> e : pathMoves.entrySet()) mv.add(new Move(strip(e.getKey(), prefix), strip(e.getValue(), prefix)));
        List<Change> ch = new ArrayList<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) ch.add(new Change(strip(moved.getOrDefault(e.getKey(), e.getKey()), prefix), e.getValue()));
        return new Plan(mv, ch, warnings, conflicts, result);
    }

    // ---------------------------------------------------------------- helpers

    private static void validate(Mapping m, List<String> conflicts) {
        Set<String> seen = new HashSet<>();
        for (PackageRename p : m.packages()) {
            if (!validPackage(p.from())) conflicts.add("Invalid package name: " + p.from());
            if (!validPackage(p.to())) conflicts.add("Invalid package name: " + p.to());
            if (p.from() != null && !seen.add(p.from())) conflicts.add("Package is mapped twice: " + p.from());
        }
        Set<String> seenC = new HashSet<>();
        for (ClassRename c : m.classes()) {
            if (c.from() == null || !c.from().contains(".") || !validPackage(c.from())) conflicts.add("Class must be a fully qualified name: " + c.from());
            if (c.to() == null || !IDENT.matcher(c.to()).matches()) conflicts.add("Invalid class name: " + c.to());
            if (c.from() != null && !seenC.add(c.from())) conflicts.add("Class is mapped twice: " + c.from());
        }
        if (m.packages().isEmpty() && m.classes().isEmpty()) conflicts.add("The mapping is empty");
    }

    static boolean validPackage(String p) {
        if (p == null || p.isEmpty()) return false;
        for (String s : p.split("\\.", -1)) if (!IDENT.matcher(s).matches()) return false;
        return true;
    }

    /** True when the simple name in this file means the renamed class: same package, explicit import or wildcard import. */
    private static boolean resolves(String src, String pkg, String newFqn, String newSimple, String path, List<String> conflicts) {
        String masked = mask(src);
        Matcher pm = PACKAGE_DECL.matcher(masked);
        String filePkg = pm.find() ? pm.group(1) : "";
        boolean explicit = false, wildcard = false;
        Matcher im = IMPORT.matcher(masked);
        while (im.find()) {
            boolean stat = im.group(1) != null;
            String name = im.group(2);
            if (im.group(3) != null) { if (!stat && name.equals(pkg)) wildcard = true; }
            else if (name.equals(pkg + "." + newSimple) || name.equals(newFqn)) explicit = true;
            else if (!stat && name.endsWith("." + newSimple)) conflicts.add(path + ": imports " + name + ", which clashes with the new name " + newSimple);
        }
        return filePkg.equals(pkg) || explicit || wildcard;
    }

    static String mapPackage(String name, List<PackageRename> sortedLongestFirst) {
        for (PackageRename p : sortedLongestFirst) {
            if (name.equals(p.from())) return p.to();
            if (name.startsWith(p.from() + ".")) return p.to() + name.substring(p.from().length());
        }
        return name;
    }

    private static String packageOf(String fqn) { int i = fqn.lastIndexOf('.'); return i < 0 ? "" : fqn.substring(0, i); }
    private static String simpleOf(String fqn) { return fqn.substring(fqn.lastIndexOf('.') + 1); }
    private static String decap(String s) { return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1); }
    private static String strip(String path, String prefix) { return path.startsWith(prefix) ? path.substring(prefix.length()) : path; }

    static boolean isText(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        if (path.contains("META-INF/services/") || name.equals("spring.factories") || name.equals("pom.xml")) return true;
        int dot = name.lastIndexOf('.');
        return dot > 0 && TEXT_EXT.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    /** A result zip may wrap everything in one folder; find it from the first java root. */
    static String projectPrefix(Collection<String> paths) {
        for (String p : paths) for (String r : JAVA_ROOTS) {
            int i = p.indexOf(r);
            if (i >= 0 && (i == 0 || p.charAt(i - 1) == '/')) return p.substring(0, i);
        }
        return "";
    }

    /** Source text with strings, char literals, text blocks and comments replaced by spaces (newlines and length kept). */
    static String mask(String s) {
        char[] c = s.toCharArray();
        int i = 0, n = c.length;
        while (i < n) {
            if (c[i] == '/' && i + 1 < n && c[i + 1] == '/') { while (i < n && c[i] != '\n') c[i++] = ' '; }
            else if (c[i] == '/' && i + 1 < n && c[i + 1] == '*') {
                int e = s.indexOf("*/", i + 2); e = e < 0 ? n : e + 2;
                for (; i < e; i++) if (c[i] != '\n') c[i] = ' ';
            } else if (c[i] == '"' && s.startsWith("\"\"\"", i)) {
                int e = s.indexOf("\"\"\"", i + 3); e = e < 0 ? n : e + 3;
                for (; i < e; i++) if (c[i] != '\n') c[i] = ' ';
            } else if (c[i] == '"' || c[i] == '\'') {
                char q = c[i]; c[i++] = ' ';
                while (i < n && c[i] != q && c[i] != '\n') { if (c[i] == '\\' && i + 1 < n) c[i++] = ' '; c[i++] = ' '; }
                if (i < n && c[i] == q) c[i++] = ' ';
            } else i++;
        }
        return new String(c);
    }

    private record JavaClass(String path, String root, String pkg, String simple) {
        String fqn() { return pkg.isEmpty() ? simple : pkg + "." + simple; }
        static JavaClass of(String path, String src, String prefix) {
            if (!path.endsWith(".java")) return null;
            String rel = strip(path, prefix), root = null;
            for (String r : JAVA_ROOTS) if (rel.startsWith(r)) root = r;
            if (root == null) return null;
            Matcher m = PACKAGE_DECL.matcher(mask(src));
            String pkg = m.find() ? m.group(1) : "";
            String file = rel.substring(rel.lastIndexOf('/') + 1);
            return new JavaClass(path, root, pkg, file.substring(0, file.length() - 5));
        }
    }
}
