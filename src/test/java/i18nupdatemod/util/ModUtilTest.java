package i18nupdatemod.util;

import i18nupdatemod.entity.ModTranslation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModUtilTest {
    @TempDir
    Path gameDir;

    @Test
    void directoryScanMatchesStreamIncludingNestedJarsAndDamagedDirectory() throws Exception {
        Path mods = Files.createDirectory(gameDir.resolve("mods"));
        ByteArrayOutputStream nested = new ByteArrayOutputStream();
        try (JarOutputStream jar = new JarOutputStream(nested)) {
            put(jar, "assets/inner/lang/en_us.json", new byte[0]);
        }

        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        ByteArrayOutputStream archive = new ByteArrayOutputStream();
        try (JarOutputStream jar = new JarOutputStream(archive, manifest)) {
            put(jar, "META-INF/fabric.mod.json", "{\"name\":\"Secondary\"}".getBytes(StandardCharsets.UTF_8));
            put(jar, "assets/outer/lang/en_us.json", new byte[0]);
            put(jar, "assets/unsafe/../ignored", new byte[0]);
            put(jar, "libs/inner.jar", nested.toByteArray());
            put(jar, "fabric.mod.json", "{\"name\":\"Root\",\"authors\":[\"Ada\"]}".getBytes(StandardCharsets.UTF_8));
        }
        byte[] bytes = archive.toByteArray();
        Files.write(mods.resolve("normal.jar"), bytes);
        // Lose the end-of-central-directory record, keeping the local entries readable.
        Files.write(mods.resolve("damaged.jar"), Arrays.copyOf(bytes, bytes.length - 22));

        List<ModTranslation> expected = new ArrayList<>();
        try (Stream<Path> files = Files.list(mods)) {
            for (Path file : files.toArray(Path[]::new)) {
                ModUtil.scanArchive(Files.newInputStream(file), file, Collections.emptyList(), expected);
            }
        }
        List<ModTranslation> actual = ModUtil.getModsFromModsFolder(gameDir);
        assertEquals(4, actual.size());
        assertEquals("outer", actual.get(0).namespace);
        assertEquals("Root", actual.get(0).displayName);
        assertEquals("Ada", actual.get(0).author);
        assertEquals("inner", actual.get(1).namespace);
        assertEquals(Collections.singletonList("libs/inner.jar"), actual.get(1).nestedJars);
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            ModTranslation before = expected.get(i);
            ModTranslation after = actual.get(i);
            assertEquals(before.namespace, after.namespace);
            assertEquals(before.author, after.author);
            assertEquals(before.displayName, after.displayName);
            assertEquals(before.source, after.source);
            assertEquals(before.nestedJars, after.nestedJars);
        }
    }

    private static void put(JarOutputStream jar, String name, byte[] bytes) throws IOException {
        jar.putNextEntry(new JarEntry(name));
        jar.write(bytes);
        jar.closeEntry();
    }
}
