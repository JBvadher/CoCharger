package com.evshare.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalFileStorageTest {

    @TempDir
    Path dir;

    @Test
    void savesReadsAndDeletesUnderTheRoot() throws Exception {
        LocalFileStorage storage = new LocalFileStorage(new StorageProperties(dir.toString()));
        storage.save("private/a/b-1.bin", new byte[] {1, 2});
        assertThat(Files.readAllBytes(dir.resolve("private").resolve("a").resolve("b-1.bin"))).containsExactly(1, 2);
        assertThat(storage.read("private/a/b-1.bin")).containsExactly(1, 2);
        storage.save("private/a/b-1.bin", new byte[] {3});
        assertThat(storage.read("private/a/b-1.bin")).containsExactly(3);
        try (var files = Files.list(dir.resolve("private").resolve("a"))) {
            assertThat(files.count()).as("no temporary files left").isEqualTo(1);
        }
        storage.delete("private/a/b-1.bin");
        storage.delete("private/a/b-1.bin");
        assertThatThrownBy(() -> storage.read("private/a/b-1.bin")).isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void rejectsKeysThatCouldEscapeTheRoot() {
        LocalFileStorage storage = new LocalFileStorage(new StorageProperties(dir.toString()));
        for (String key : new String[] {"../x", "a/../../x", "/etc/passwd", "a\\b", "A/B", "a//b", "", "a/.."}) {
            assertThatThrownBy(() -> storage.resolve(key)).as(key).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
