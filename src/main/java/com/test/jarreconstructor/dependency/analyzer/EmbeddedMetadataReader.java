package com.test.jarreconstructor.dependency.analyzer;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import com.test.jarreconstructor.dependency.model.DependencyReport.EmbeddedCoordinates;

/** Reads META-INF/maven pom.properties and pom.xml embedded by Maven builds. XML is parsed without DTDs/entities. */
public final class EmbeddedMetadataReader {
    /** {@code versionFrom} says where a version came from when it was not written in the dependency itself (else null). */
    public record PomDependency(String groupId, String artifactId, String version, String scope, boolean optional, String versionFrom) {
        public PomDependency(String groupId, String artifactId, String version, String scope, boolean optional) {
            this(groupId, artifactId, version, scope, optional, null);
        }
    }

    /** The {@code <parent>} of an embedded pom. */
    public record ParentRef(String groupId, String artifactId, String version) {}

    private static final Pattern PROP = Pattern.compile("\\$\\{([^}]+)}");

    private EmbeddedMetadataReader() {}

    public static List<EmbeddedCoordinates> readCoordinates(ZipFile zf, List<String> entries) throws IOException {
        List<EmbeddedCoordinates> out = new ArrayList<>();
        for (String name : entries) {
            ZipEntry e = zf.getEntry(name);
            if (e == null || e.getSize() > 65_536) continue;
            Properties p = new Properties();
            try (InputStream in = zf.getInputStream(e)) { p.load(in); }
            String g = p.getProperty("groupId");
            String a = p.getProperty("artifactId");
            if (g != null && a != null) out.add(new EmbeddedCoordinates(g.trim(), a.trim(), trim(p.getProperty("version"))));
        }
        return out;
    }

    /** The parent coordinates of an embedded pom, or null when it has none or they are not plain values. */
    public static ParentRef readParent(ZipFile zf, String pomEntry) {
        ZipEntry e = zf.getEntry(pomEntry);
        if (e == null || e.getSize() > 2_000_000) return null;
        try (InputStream in = zf.getInputStream(e)) {
            Element root = secureParse(in).getDocumentElement();
            for (Element parent : children(root, "parent")) {
                String g = text(parent, "groupId"), a = text(parent, "artifactId"), v = text(parent, "version");
                if (g != null && a != null && v != null && !v.contains("${")) return new ParentRef(g, a, v);
            }
            return null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static Document secureParse(InputStream in) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature("http://xml.org/sax/features/external-general-entities", false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        f.setXIncludeAware(false);
        f.setExpandEntityReferences(false);
        return f.newDocumentBuilder().parse(in);
    }

    public static List<PomDependency> readDependencies(ZipFile zf, String pomEntry) {
        return readDependencies(zf, pomEntry, null);
    }

    /**
     * Declared dependencies of an embedded pom. Properties not defined in the pom itself come from {@code inherited} (its parent chain),
     * and a dependency written without a version takes it from the pom's own dependencyManagement, then from {@code inherited}.
     * Anything still unknown stays null: nothing is guessed.
     */
    public static List<PomDependency> readDependencies(ZipFile zf, String pomEntry, com.test.jarreconstructor.reconstruction.pom.ManagedVersions inherited) {
        ZipEntry e = zf.getEntry(pomEntry);
        if (e == null || e.getSize() > 2_000_000) return List.of();
        try (InputStream in = zf.getInputStream(e)) {
            Element root = secureParse(in).getDocumentElement();

            Map<String, String> props = new HashMap<>();
            if (inherited != null && inherited.available()) props.putAll(inherited.properties());
            for (Element ps : children(root, "properties"))
                for (Node n = ps.getFirstChild(); n != null; n = n.getNextSibling())
                    if (n instanceof Element pe) props.put(pe.getTagName(), pe.getTextContent().trim());
            String groupId = text(root, "groupId");
            String version = text(root, "version");
            for (Element parent : children(root, "parent")) {
                if (groupId == null) groupId = text(parent, "groupId");
                if (version == null) version = text(parent, "version");
            }
            if (groupId != null) props.put("project.groupId", groupId);
            if (version != null) props.put("project.version", version);

            Map<String, String> ownManaged = new HashMap<>();
            for (Element dm : children(root, "dependencyManagement"))
                for (Element ds : children(dm, "dependencies"))
                    for (Element dep : children(ds, "dependency")) {
                        String mg = resolve(text(dep, "groupId"), props), ma = resolve(text(dep, "artifactId"), props), mv = resolve(text(dep, "version"), props);
                        String type = text(dep, "type");
                        if (mg != null && ma != null && mv != null && (type == null || type.equals("jar")) && text(dep, "classifier") == null)
                            ownManaged.putIfAbsent(mg + ":" + ma, mv);
                    }

            List<PomDependency> out = new ArrayList<>();
            for (Element ds : children(root, "dependencies"))
                for (Element dep : children(ds, "dependency")) {
                    String scope = text(dep, "scope");
                    String g = resolve(text(dep, "groupId"), props), a = resolve(text(dep, "artifactId"), props);
                    String v = resolve(text(dep, "version"), props), from = null;
                    if (v == null && text(dep, "version") == null && g != null && a != null) {
                        if (ownManaged.containsKey(g + ":" + a)) { v = ownManaged.get(g + ":" + a); from = "this pom's dependencyManagement"; }
                        else if (inherited != null && inherited.versionOf(g, a).isPresent()) { v = inherited.versionOf(g, a).get(); from = "the parent pom"; }
                    }
                    out.add(new PomDependency(g, a, v, scope == null ? "compile" : scope, "true".equals(text(dep, "optional")), from));
                }
            return out;
        } catch (Exception ex) {
            return List.of();
        }
    }

    /** Resolves ${property} references from the same pom; returns null when anything stays unresolved. */
    static String resolve(String value, Map<String, String> props) {
        if (value == null) return null;
        String cur = value;
        for (int i = 0; i < 4 && cur.contains("${"); i++) {
            Matcher m = PROP.matcher(cur);
            StringBuilder sb = new StringBuilder();
            while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement(props.getOrDefault(m.group(1), m.group(0))));
            m.appendTail(sb);
            cur = sb.toString();
        }
        return cur.contains("${") ? null : cur;
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> out = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element e && e.getTagName().equals(name)) out.add(e);
        return out;
    }

    private static String text(Element parent, String name) {
        List<Element> c = children(parent, name);
        return c.isEmpty() ? null : trim(c.get(0).getTextContent());
    }

    private static String trim(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
