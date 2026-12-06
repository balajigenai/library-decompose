package com.zolkric.jarreconstructor.analysis.bytecode;

import com.zolkric.jarreconstructor.analysis.metadata.ClassMetadata;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InnerClassNode;
import org.springframework.stereotype.Component;

/** Parses extracted class files with ASM. A class that cannot be parsed is reported, never fatal. */
@Component
public class BytecodeAnalyzer {

    public List<ClassMetadata> analyze(Path classesDir) throws IOException {
        List<Path> files;
        try (Stream<Path> s = Files.walk(classesDir)) {
            files = s.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".class")).sorted().toList();
        }
        List<ClassMetadata> out = new ArrayList<>(files.size());
        for (Path f : files) {
            String rel = classesDir.relativize(f).toString().replace('\\', '/');
            out.add(parse(f, rel));
        }
        return out;
    }

    ClassMetadata parse(Path file, String rel) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        String fallbackName = rel.substring(0, rel.length() - ".class".length());
        int major = bytes.length >= 8 ? ((bytes[6] & 0xff) << 8) | (bytes[7] & 0xff) : 0;
        try {
            ClassReader cr = new ClassReader(bytes);
            ClassNode cn = new ClassNode();
            Set<String> refs = new TreeSet<>();
            Remapper collector = new Remapper() {
                @Override public String map(String internalName) {
                    if (internalName != null && !internalName.isEmpty() && internalName.indexOf('[') < 0
                            && internalName.indexOf(';') < 0) refs.add(internalName);
                    return internalName;
                }
            };
            cr.accept(new ClassRemapper(cn, collector), ClassReader.SKIP_FRAMES);
            refs.remove(cn.name);
            boolean inner = cn.outerClass != null;
            if (cn.innerClasses != null) {
                for (InnerClassNode ic : cn.innerClasses) if (ic.name.equals(cn.name)) inner = true;
            }
            String host = cn.name;
            int dollar = cn.name.indexOf('$', cn.name.lastIndexOf('/') + 1);
            if (inner && dollar > 0) host = cn.name.substring(0, dollar);
            List<String> annotations = new ArrayList<>();
            addAnnotations(annotations, cn.visibleAnnotations);
            addAnnotations(annotations, cn.invisibleAnnotations);
            return new ClassMetadata(cn.name, rel, major, cn.superName,
                    cn.interfaces == null ? List.of() : List.copyOf(cn.interfaces),
                    cn.methods == null ? 0 : cn.methods.size(), cn.fields == null ? 0 : cn.fields.size(),
                    annotations, refs, inner, false, host);
        } catch (RuntimeException e) {
            return new ClassMetadata(fallbackName, rel, major, null, List.of(), 0, 0, List.of(), Set.of(), false, true, fallbackName);
        }
    }

    private static void addAnnotations(List<String> out, List<AnnotationNode> nodes) {
        if (nodes == null) return;
        for (AnnotationNode a : nodes) {
            String d = a.desc;
            if (d != null && d.startsWith("L") && d.endsWith(";")) out.add(d.substring(1, d.length() - 1).replace('/', '.'));
        }
    }

    @SuppressWarnings("unused")
    private static final ClassVisitor NOOP = new ClassVisitor(Opcodes.ASM9) {};
}
