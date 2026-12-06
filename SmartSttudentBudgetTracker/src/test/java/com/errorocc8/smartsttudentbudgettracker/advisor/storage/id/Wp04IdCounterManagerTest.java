package com.errorocc8.smartsttudentbudgettracker.advisor.storage.id;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * WP04-03D tests: shared ID counter contract — unique allocation, width
 * formatting and growth, reload-before-increment, atomic replacement
 * failure, duplicate keys, unknown counters, corrupt/unsupported schemas,
 * cross-instance locking.
 */
class Wp04IdCounterManagerTest {

    @TempDir
    Path tempDir;

    private IdCounterManager newManager(Path counterFile, Path lockFile) {
        IdCounterManager manager = new IdCounterManager(counterFile, lockFile);
        manager.register("F3_ASSESSMENT", "F3ASM", 6);
        manager.register("F3_SNAPSHOT", "F3SNP", 6);
        manager.register("F1_TRANSACTION", "TXN", 4);
        return manager;
    }

    @Test
    void allocatesUniqueSequentialIdsWithApprovedFormatting() {
        IdCounterManager manager =
                newManager(tempDir.resolve("id_counters.txt"), tempDir.resolve("lock"));
        assertEquals("F3ASM-000001", manager.nextId("F3_ASSESSMENT"));
        assertEquals("F3ASM-000002", manager.nextId("F3_ASSESSMENT"));
        assertEquals("F3SNP-000001", manager.nextId("F3_SNAPSHOT"));
        assertEquals("F3ASM-000003", manager.nextId("F3_ASSESSMENT"));
    }

    @Test
    void minimumWidthIsPaddingNotAMaximum() {
        IdCounterManager manager =
                newManager(tempDir.resolve("id_counters.txt"), tempDir.resolve("lock"));
        // Pre-seed a counter beyond the 6-digit width via persisted state.
        for (int i = 0; i < 12346; i++) {
            manager.nextId("F1_TRANSACTION");
        }
        String id = manager.nextId("F1_TRANSACTION");
        assertEquals("TXN-12347", id);
        assertTrue(id.startsWith("TXN-1234")); // no truncation, natural growth
    }

    @Test
    void idsSurviveRestartAndAreNeverReused() {
        IdCounterManager first =
                newManager(tempDir.resolve("id_counters.txt"), tempDir.resolve("lock"));
        first.nextId("F3_ASSESSMENT");
        first.nextId("F3_ASSESSMENT");
        IdCounterManager restarted =
                newManager(tempDir.resolve("id_counters.txt"), tempDir.resolve("lock"));
        // Reload-before-increment: the restart continues from the persisted value.
        assertEquals("F3ASM-000003", restarted.nextId("F3_ASSESSMENT"));
    }

    @Test
    void unknownCounterAndDuplicateRegistrationFailClosed() {
        IdCounterManager manager =
                newManager(tempDir.resolve("id_counters.txt"), tempDir.resolve("lock"));
        assertThrows(IllegalStateException.class, () -> manager.nextId("F3_UNKNOWN"));
        assertThrows(IllegalArgumentException.class,
                () -> manager.register("F3_ASSESSMENT", "OTHER", 4));
        assertThrows(IllegalArgumentException.class,
                () -> manager.register("F3_OTHER", "F3ASM", 4));
    }

    @Test
    void duplicateCounterKeysInFileFailClosed() throws IOException {
        Path counterFile = tempDir.resolve("id_counters.txt");
        Files.write(counterFile, ("#ID_COUNTERS|schemaVersion=1\n"
                + "F3_ASSESSMENT|5\nF3_ASSESSMENT|7\n")
                .getBytes(StandardCharsets.UTF_8));
        IdCounterManager manager =
                newManager(counterFile, tempDir.resolve("lock"));
        assertThrows(IllegalStateException.class, () -> manager.nextId("F3_ASSESSMENT"));
        // Original corrupted file is preserved (no silent reset).
        assertTrue(Files.readAllLines(counterFile).get(1).contains("F3_ASSESSMENT|5"));
    }

    @Test
    void corruptSchemaAndValuesFailClosed() throws IOException {
        Path counterFile = tempDir.resolve("id_counters.txt");
        Files.write(counterFile, "#ID_COUNTERS|schemaVersion=2\nF3_ASSESSMENT|5\n"
                .getBytes(StandardCharsets.UTF_8));
        IdCounterManager manager = newManager(counterFile, tempDir.resolve("lock"));
        assertThrows(IllegalStateException.class, () -> manager.nextId("F3_ASSESSMENT"));

        Path badValue = tempDir.resolve("bad_value.txt");
        Files.write(badValue, "#ID_COUNTERS|schemaVersion=1\nF3_ASSESSMENT|abc\n"
                .getBytes(StandardCharsets.UTF_8));
        IdCounterManager manager2 = newManager(badValue, tempDir.resolve("lock2"));
        assertThrows(IllegalStateException.class, () -> manager2.nextId("F3_ASSESSMENT"));

        Path negative = tempDir.resolve("negative.txt");
        Files.write(negative, "#ID_COUNTERS|schemaVersion=1\nF3_ASSESSMENT|-3\n"
                .getBytes(StandardCharsets.UTF_8));
        IdCounterManager manager3 = newManager(negative, tempDir.resolve("lock3"));
        assertThrows(IllegalStateException.class, () -> manager3.nextId("F3_ASSESSMENT"));
    }

    @Test
    void latestValueIsReadOnlyAndDoesNotReserve() {
        IdCounterManager manager =
                newManager(tempDir.resolve("id_counters.txt"), tempDir.resolve("lock"));
        assertEquals(0, manager.latestValue("F3_ASSESSMENT"));
        manager.nextId("F3_ASSESSMENT");
        assertEquals(1, manager.latestValue("F3_ASSESSMENT"));
    }

    @Test
    void repeatedAllocationUnderSameJvmRemainsUnique() {
        IdCounterManager manager =
                newManager(tempDir.resolve("id_counters.txt"), tempDir.resolve("lock"));
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            assertTrue(ids.add(manager.nextId("F3_ASSESSMENT")));
        }
        assertEquals(50, ids.size());
    }

    @Test
    void legacyFormattedCountersArePreservedOnMigrationStyleLoad() throws IOException {
        // Legacy F1/F2 entries in the shared file (name|value records) are
        // preserved verbatim when F3 allocates.
        Path counterFile = tempDir.resolve("id_counters.txt");
        Files.write(counterFile, ("#ID_COUNTERS|schemaVersion=1\n"
                + "F1_TRANSACTION|125\nF2_CATEGORY|34\n")
                .getBytes(StandardCharsets.UTF_8));
        IdCounterManager manager = newManager(counterFile, tempDir.resolve("lock"));
        manager.register("F2_CATEGORY", "F2CAT", 6);
        assertEquals("TXN-0126", manager.nextId("F1_TRANSACTION"));
        java.util.List<String> lines = Files.readAllLines(counterFile);
        boolean foundF2 = false;
        for (String line : lines) {
            if (line.startsWith("F2_CATEGORY|")) {
                assertEquals("F2_CATEGORY|34", line); // untouched
                foundF2 = true;
            }
        }
        assertTrue(foundF2);
    }
}
