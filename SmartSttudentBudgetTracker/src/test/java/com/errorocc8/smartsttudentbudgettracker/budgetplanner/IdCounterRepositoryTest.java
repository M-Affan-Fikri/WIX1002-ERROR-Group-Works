package com.errorocc8.smartsttudentbudgettracker.budgetplanner;

import com.errorocc8.smartsttudentbudgettracker.budgetplanner.exception.IdCounterUnavailableException;
import com.errorocc8.smartsttudentbudgettracker.budgetplanner.store.IdCounterRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression coverage for the shared ID counter (PR #23 review):
 * cross-instance allocation safety and duplicate-key fail-closed behaviour.
 */
class IdCounterRepositoryTest {

    @TempDir
    Path tempDir;

    @Test
    void twoInstancesSharingSameFileNeverAllocateSameId() throws Exception {
        Path counterFile = tempDir.resolve("id_counters.txt");
        IdCounterRepository a = new IdCounterRepository(counterFile);
        IdCounterRepository b = new IdCounterRepository(counterFile);

        // Interleaved allocations through the two instances sharing one file:
        // each must see the other's persisted increments (reload-before-increment
        // under an exclusive file lock), so values stay unique and monotonic.
        String a1 = a.nextId("category_counter", "F2CAT");
        String b1 = b.nextId("category_counter", "F2CAT");
        String a2 = a.nextId("category_counter", "F2CAT");
        String b2 = b.nextId("category_counter", "F2CAT");

        assertNotEquals(a1, b1);
        assertNotEquals(a1, a2);
        assertNotEquals(b1, b2);
        assertNotEquals(a2, b2);
        assertEquals("F2CAT-000001", a1);
        assertEquals("F2CAT-000002", b1);
        assertEquals("F2CAT-000003", a2);
        assertEquals("F2CAT-000004", b2);

        // A third instance reads the same file and continues monotonically.
        IdCounterRepository c = new IdCounterRepository(counterFile);
        assertEquals("F2CAT-000005", c.nextId("category_counter", "F2CAT"));
    }

    @Test
    void duplicateKeysRejectedRegardlessOfOrder_failClosed() throws Exception {
        // Duplicate rows in increasing order: second value higher
        Path file = tempDir.resolve("counters_increasing.txt");
        try (var w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            w.write("#FORMAT=budgetplanner-txt\n");
            w.write("#SCHEMA_VERSION=1\n");
            w.write("#ENTITY=id_counter\n");
            w.write("category_counter|5|2026-12-01 08:00:00\n");
            w.write("category_counter|9|2026-12-01 08:01:00\n");
        }
        IdCounterRepository increasing = new IdCounterRepository(file);
        assertThrows(IdCounterUnavailableException.class,
                () -> increasing.nextId("category_counter", "F2CAT"),
                "duplicate keys must fail closed even when increasing");

        // Duplicate rows in decreasing order: second value lower — the dangerous
        // case, because honouring it would reuse IDs after restart.
        Path file2 = tempDir.resolve("counters_decreasing.txt");
        try (var w = Files.newBufferedWriter(file2, StandardCharsets.UTF_8)) {
            w.write("#FORMAT=budgetplanner-txt\n");
            w.write("#SCHEMA_VERSION=1\n");
            w.write("#ENTITY=id_counter\n");
            w.write("category_counter|9|2026-12-01 08:00:00\n");
            w.write("category_counter|5|2026-12-01 08:01:00\n");
        }
        IdCounterRepository decreasing = new IdCounterRepository(file2);
        assertThrows(IdCounterUnavailableException.class,
                () -> decreasing.nextId("category_counter", "F2CAT"),
                "duplicate keys with a lower later value must never allow ID reuse");
    }

    @Test
    void monotonicAcrossRestart_neverReused() throws Exception {
        Path counterFile = tempDir.resolve("counters_restart.txt");
        IdCounterRepository first = new IdCounterRepository(counterFile);
        assertEquals("F2CAT-000001", first.nextId("category_counter", "F2CAT"));
        assertEquals("F2CAT-000002", first.nextId("category_counter", "F2CAT"));

        // restart: new instance over the same file continues after the last value
        IdCounterRepository restarted = new IdCounterRepository(counterFile);
        assertEquals("F2CAT-000003", restarted.nextId("category_counter", "F2CAT"));
    }

    @Test
    void corruptedLineFailsFast() throws Exception {
        Path counterFile = tempDir.resolve("counters_corrupt.txt");
        try (var w = Files.newBufferedWriter(counterFile, StandardCharsets.UTF_8)) {
            w.write("#FORMAT=budgetplanner-txt\n");
            w.write("#SCHEMA_VERSION=1\n");
            w.write("#ENTITY=id_counter\n");
            w.write("category_counter|not_a_number|2026-12-01 08:00:00\n");
        }
        IdCounterRepository repo = new IdCounterRepository(counterFile);
        assertThrows(IdCounterUnavailableException.class,
                () -> repo.nextId("category_counter", "F2CAT"));
    }

    @Test
    void nestedCounterPathWithoutParentDir_worksOnFirstRun() throws Exception {
        // F1 integration follow-up review: the lock file's parent data dir may
        // not exist on first run; allocation must create it, not fail.
        Path nested = tempDir.resolve("data/deep/id_counters.txt");
        assertFalse(Files.exists(nested.getParent()), "parent dir absent before first run");
        IdCounterRepository repo = new IdCounterRepository(nested);
        assertEquals("F2CAT-000001", repo.nextId("category_counter", "F2CAT"));
        assertTrue(Files.exists(nested.getParent()), "lock/data dirs created on first run");
    }
}
