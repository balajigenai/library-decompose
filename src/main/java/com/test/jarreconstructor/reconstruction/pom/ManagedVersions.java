package com.test.jarreconstructor.reconstruction.pom;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * The dependency versions a parent pom manages, read from poms in the approved local repository: the parent chain,
 * properties, {@code dependencyManagement} and imported BOMs. Nothing is downloaded. When a pom is missing the reader
 * records that and answers only for what it found, so "not known" always means "do not assume".
 * Plain code, no Spring, so it can be tested with small fixture poms.
 */
public final class ManagedVersions {
    private static final int MAX_DEPTH = 8;
    private static final long MAX_POM_BYTES = 2_000_000;
    private static final Pattern PROP = Pattern.compile("\\$\\{([^}]+)}");

    private final Map<String, String> versions;
    private final List<String> notes;
    private final boolean available;

    private ManagedVersions(Map<String, String> versions, List<String> notes, boolean available) {
        this.versions = versions; this.notes = List.copyOf(notes); this.available = available;
    }

    /** Nothing is managed or known; {@code why} becomes the only note. */
    public static ManagedVersions none(String why) { return new ManagedVersions(Map.of(), List.of(why), false); }

    /** Loads the managed versions of the given pom (normally the Boot parent) from the repository. */
    public static ManagedVersions load(Path repo, String groupId, String artifactId, String version) {
        List<String> notes = new ArrayList<>();
        if (repo == null) return none("No approved repository is configured");
        Model m = read(repo, groupId, artifactId, version, 0, new HashSet<>(), notes);
        if (m == null) return new ManagedVersions(Map.of(), notes, false);
        return new ManagedVersions(m.managed, notes, true);
    }

    /** True when the requested pom was found and read. */
    public boolean available() { return available; }

    /** Why parts were not read (missing poms, depth or cycle limits). */
    public List<String> notes() { return notes; }

    /** The managed version of group:artifact, empty when it is not managed or not known. */
    public Optional<String> versionOf(String groupId, String artifactId) {
        return Optional.ofNullable(versions.get(groupId + ":" + artifactId));
    }

    public int size() { return versions.size(); }

    private static final class Model {
        final Map<String, String> props = new HashMap<>();
        final Map<String, String> managed = new LinkedHashMap<>();
    }

    private static Model read(Path repo, String g, String a, String v, int depth, Set<String> visiting, List<String> notes) {
        String key = g + ":" + a + ":" + v;
        if (depth > MAX_DEPTH) { notes.add("Stopped reading at " + key + ": too many levels of parents or imports"); return null; }
        if (!visiting.add(key)) { notes.add("Circular parent or import at " + key); return null; }
        try {
            Path f = repo.resolve(g.replace('.', '/')).resolve(a).resolve(v).resolve(a + "-" + v + ".pom");
            if (!Files.isRegularFile(f) || Files.size(f) > MAX_POM_BYTES) { notes.add("Not in the approved repository: " + key); return null; }
            Element root = parse(f);
            Element parent = child(root, "parent");
            Model parentModel = null;
            String pg = null, pv = null;
            if (parent != null) {
                pg = text(parent, "groupId"); String pa = text(parent, "artifactId"); pv = text(parent, "version");
                if (pg != null && pa != null && pv != null) parentModel = read(repo, pg, pa, pv, depth + 1, visiting, notes);
            }
            Model m = new Model();
            if (parentModel != null) m.props.putAll(parentModel.props);
            String ownG = text(root, "groupId") != null ? text(root, "groupId") : pg;
            String ownV = text(root, "version") != null ? text(root, "version") : pv;
            if (ownG != null) { m.props.put("project.groupId", ownG); m.props.put("pom.groupId", ownG); }
            if (ownV != null) { m.props.put("project.version", ownV); m.props.put("pom.version", ownV); }
            if (pv != null) m.props.put("project.parent.version", pv);
            Element ps = child(root, "properties");
            if (ps != null)
                for (Node n = ps.getFirstChild(); n != null; n = n.getNextSibling())
                    if (n instanceof Element pe) m.props.put(pe.getTagName(), pe.getTextContent().trim());

            Map<String, String> own = new LinkedHashMap<>();
            Map<String, String> imported = new LinkedHashMap<>();
            Element dm = child(root, "dependencyManagement");
            Element ds = dm == null ? null : child(dm, "dependencies");
            if (ds != null)
                for (Element dep : children(ds, "dependency")) {
                    String dg = resolve(text(dep, "groupId"), m.props), da = resolve(text(dep, "artifactId"), m.props), dv = resolve(text(dep, "version"), m.props);
                    if (dg == null || da == null || dv == null) continue;
                    String type = text(dep, "type"), scope = text(dep, "scope");
                    if ("import".equals(scope) && "pom".equals(type)) {
                        Model im = read(repo, dg, da, dv, depth + 1, visiting, notes);
                        if (im != null) im.managed.forEach(imported::putIfAbsent);     // the first import wins
                        continue;
                    }
                    if (text(dep, "classifier") != null || (type != null && !type.equals("jar"))) continue;
                    own.putIfAbsent(dg + ":" + da, dv);
                }
            // Maven's precedence: this pom's own entries, then the parent's, then imports
            m.managed.putAll(imported);
            if (parentModel != null) m.managed.putAll(parentModel.managed);
            m.managed.putAll(own);
            return m;
        } catch (Exception e) {
            notes.add("Could not read " + key + ": " + e.getClass().getSimpleName());
            return null;
        } finally {
            visiting.remove(key);
        }
    }

    private static Element parse(Path f) throws Exception {
        DocumentBuilderFactory fac = DocumentBuilderFactory.newInstance();
        fac.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        fac.setFeature("http://xml.org/sax/features/external-general-entities", false);
        fac.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        fac.setXIncludeAware(false);
        fac.setExpandEntityReferences(false);
        try (var in = Files.newInputStream(f)) {
            Document d = fac.newDocumentBuilder().parse(in);
            return d.getDocumentElement();
        }
    }

    private static List<Element> children(Element e, String tag) {
        List<Element> out = new ArrayList<>();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element c && c.getTagName().equals(tag)) out.add(c);
        return out;
    }

    private static Element child(Element e, String tag) {
        List<Element> l = children(e, tag);
        return l.isEmpty() ? null : l.get(0);
    }

    private static String text(Element e, String tag) {
        Element c = child(e, tag);
        if (c == null) return null;
        String t = c.getTextContent().trim();
        return t.isEmpty() ? null : t;
    }

    /** Replaces ${property} references; null when any stays unresolved. */
    static String resolve(String value, Map<String, String> props) {
        if (value == null) return null;
        String cur = value.trim();
        for (int i = 0; i < 10 && cur.contains("${"); i++) {
            Matcher m = PROP.matcher(cur);
            StringBuilder sb = new StringBuilder();
            while (m.find()) {
                String r = props.get(m.group(1));
                if (r == null) return null;
                m.appendReplacement(sb, Matcher.quoteReplacement(r));
            }
            m.appendTail(sb);
            cur = sb.toString();
        }
        return cur.contains("${") ? null : cur;
    }
}
