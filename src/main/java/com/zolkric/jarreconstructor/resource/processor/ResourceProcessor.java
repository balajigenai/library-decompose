package com.zolkric.jarreconstructor.resource.processor;

import java.util.Locale;
import org.springframework.stereotype.Component;

/** Classifies a resource path into a reporting category. */
@Component
public class ResourceProcessor {
    public String classify(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        if (p.startsWith("meta-inf/")) return "META-INF";
        if (p.endsWith(".properties")) return "PROPERTIES";
        if (p.endsWith(".xml") || p.endsWith(".xsd") || p.endsWith(".xsl") || p.endsWith(".wsdl")) return "XML";
        if (p.endsWith(".yml") || p.endsWith(".yaml")) return "YAML";
        if (p.endsWith(".json")) return "JSON";
        if (p.startsWith("static/") || p.startsWith("public/") || p.startsWith("templates/") || p.startsWith("resources/")
                || p.endsWith(".html") || p.endsWith(".css") || p.endsWith(".js") || p.endsWith(".png") || p.endsWith(".jpg")
                || p.endsWith(".svg") || p.endsWith(".ico")) return "STATIC";
        return "OTHER";
    }
}
