package com.zolkric.jarreconstructor.dependency.analyzer;

import com.zolkric.jarreconstructor.dependency.model.DependencyReport.EmbeddedCoordinates;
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

/** Reads META-INF/maven pom.properties and pom.xml embedded by Maven builds. XML is parsed without DTDs/entities. */
public final class EmbeddedMetadataReader {
    public record PomDependency(String groupId, String artifactId, String version, String scope, boolean optional) {}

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

    public static List<PomDependency> readDependencies(ZipFile zf, String pomEntry) {
        ZipEntry e = zf.getEntry(pomEntry);
        if (e == null || e.getSize() > 2_000_000) return List.of();
        try (InputStream in = zf.getInputStream(e)) {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            Document d = f.newDocumentBuilder().parse(in);
            Element root = d.getDocumentElement();

            Map<String, String> props = new HashMap<>();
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

            List<PomDependency> out = new ArrayList<>();
            for (Element ds : children(root, "dependencies"))
                for (Element dep : children(ds, "dependency")) {
                    String scope = text(dep, "scope");
                    out.add(new PomDependency(resolve(text(dep, "groupId"), props), resolve(text(dep, "artifactId"), props),
                            resolve(text(dep, "version"), props), scope == null ? "compile" : scope, "true".equals(text(dep, "optional"))));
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
