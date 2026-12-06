package com.zolkric.jarreconstructor.rename;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RenameServiceTest {
    @TempDir Path tmp;

    @Test void zipRoundTripThroughPlanner() throws Exception {
        Map<String, byte[]> in = new LinkedHashMap<>();
        in.put("p/src/main/java/com/old/A.java", "package com.old;\nclass A {}\n".getBytes(StandardCharsets.UTF_8));
        in.put("p/pom.xml", "<project><x>com.old.A</x></project>".getBytes(StandardCharsets.UTF_8));
        in.put("p/lib/x.bin", new byte[]{9, 8, 7});
        Path zip = tmp.resolve("in.zip");
        RenameService.write(in, zip);
        Map<String, byte[]> read = RenameService.read(zip);
        assertEquals(3, read.size());
        RenamePlanner.Plan plan = RenamePlanner.plan(read, new RenamePlanner.Mapping(List.of(new RenamePlanner.PackageRename("com.old", "com.neu")), List.of()));
        assertTrue(plan.ok());
        Path out = tmp.resolve("out.zip");
        RenameService.write(plan.files(), out);
        Map<String, byte[]> back = RenameService.read(out);
        assertTrue(new String(back.get("p/src/main/java/com/neu/A.java"), StandardCharsets.UTF_8).contains("package com.neu;"));
        assertTrue(new String(back.get("p/pom.xml"), StandardCharsets.UTF_8).contains("com.neu.A"));
        assertEquals(3, back.get("p/lib/x.bin").length);
    }
}
