package com.errorocc8.smartsttudentbudgettracker.budgetplanner;

import com.errorocc8.smartsttudentbudgettracker.budgetplanner.exception.IdCounterUnavailableException;
import com.errorocc8.smartsttudentbudgettracker.budgetplanner.integration.F1ReadAdapter;
import com.errorocc8.smartsttudentbudgettracker.budgetplanner.model.BudgetCategory;
import com.errorocc8.smartsttudentbudgettracker.budgetplanner.model.BudgetPeriod;
import com.errorocc8.smartsttudentbudgettracker.budgetplanner.model.IncomeAllocation;
import com.errorocc8.smartsttudentbudgettracker.budgetplanner.service.BudgetPlannerService;
import com.errorocc8.smartsttudentbudgettracker.budgetplanner.store.IdCounterRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression coverage for the PR review points:
 * 1. Same-JVM concurrent ID allocation (no OverlappingFileLockException, no duplicates)
 * 2. Counter file preserved when an allocation fails
 * 3. Genuine revision restoration (entity state actually reverts)
 */
class ReviewRegressionTest {

    @TempDir
    Path tempDir;

    private static final class EmptyF1 implements F1ReadAdapter {
        @Override
        public SpendRecord[] getTransactions(TransactionType type, java.time.LocalDate from, java.time.LocalDate to) {
            return new SpendRecord[0];
        }

        @Override
        public SpendRecord[] getEligibleIncome(java.time.LocalDate from, java.time.LocalDate to) {
            return new SpendRecord[0];
        }

        @Override
        public SpendRecord getTransactionById(String transactionId) {
            return null;
        }

        @Override
        public void addChangeListener(Runnable listener) {
            // no-op
        }
    }

    // ==================== concurrent ID allocation ====================

    @Test
    void concurrentSameJvmThreads_neverDuplicateIds() throws Exception {
        Path counterFile = tempDir.resolve("id_counters.txt");
        IdCounterRepository repo = new IdCounterRepository(counterFile);

        int threads = 8;
        int perThread = 25;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        String[] ids = new String[threads * perThread];
        int[] idCount = new int[1];
        Throwable[] failures = new Throwable[threads];
        int[] failureCount = new int[1];
        CountDownLatch start = new CountDownLatch(1);

        for (int t = 0; t < threads; t++) {
            pool.submit(() -> {
                try {
                    start.await();
                    for (int i = 0; i < perThread; i++) {
                        String id = repo.nextId("category_counter", "F2CAT");
                        // uniqueness check under the same JVM lock the repo uses
                        synchronized (ids) {
                            for (int j = 0; j < idCount[0]; j++) {
                                assert !ids[j].equals(id) : "duplicate id " + id;
                            }
                            ids[idCount[0]++] = id;
                        }
                    }
                } catch (Throwable e) {
                    failures[0] = e;
                    failureCount[0] = 1;
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS), "threads finished in time");

        assertEquals(0, failureCount[0], "no thread threw");
        assertEquals(threads * perThread, idCount[0], "every allocated id is unique");
        // persisted file reflects the full count
        IdCounterRepository fresh = new IdCounterRepository(counterFile);
        assertEquals("F2CAT-000201", fresh.nextId("category_counter", "F2CAT"));
    }

    @Test
    void concurrentInstances_noDuplicateIds() throws Exception {
        Path counterFile = tempDir.resolve("id_counters.txt");
        IdCounterRepository a = new IdCounterRepository(counterFile);
        IdCounterRepository b = new IdCounterRepository(counterFile);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        String[] ids = new String[100];
        int[] idCount = new int[1];
        CountDownLatch start = new CountDownLatch(1);
        pool.submit(() -> { await(start); for (int i = 0; i < 50; i++) record(ids, idCount, a.nextId("c", "X")); });
        pool.submit(() -> { await(start); for (int i = 0; i < 50; i++) record(ids, idCount, b.nextId("c", "X")); });
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS));
        assertEquals(100, idCount[0], "cross-instance ids never collide");
    }

    private static void record(String[] ids, int[] count, String id) {
        synchronized (ids) {
            for (int j = 0; j < count[0]; j++) {
                assert !ids[j].equals(id) : "duplicate id " + id;
            }
            ids[count[0]++] = id;
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ==================== counter preserved on failure ====================

    @Test
    void failedAllocation_preservesExistingCounterFile() throws Exception {
        Path counterFile = tempDir.resolve("id_counters.txt");
        IdCounterRepository repo = new IdCounterRepository(counterFile);
        assertEquals("F2CAT-000001", repo.nextId("category_counter", "F2CAT"));
        String before = Files.readString(counterFile, StandardCharsets.UTF_8);

        // Force a persist failure WITHOUT touching the counter file itself:
        // create a DIRECTORY where the lock file is expected. FileChannel.open
        // on a directory throws, so allocation fails before any write.
        Path lockPath = counterFile.resolveSibling("id_counters.txt.lock");
        // repo creates the lock lazily on first allocation; since one was made,
        // delete it and replace with a directory.
        Files.delete(lockPath);
        Files.createDirectory(lockPath);

        IdCounterRepository failing = new IdCounterRepository(counterFile);
        assertThrows(Exception.class, () -> failing.nextId("category_counter", "F2CAT"));

        // counter file preserved untouched; no tmp artifacts left behind
        assertEquals(before, Files.readString(counterFile, StandardCharsets.UTF_8),
                "existing counter file preserved when allocation fails");
        try (var stream = Files.list(counterFile.getParent())) {
            assertTrue(stream.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")),
                    "no leftover tmp artifacts after failure");
        }
        // restore the lock file for JUnit cleanup
        Files.delete(lockPath);
    }

    @Test
    void corruptedRecordFailsClosed_existingFileUntouched() throws Exception {
        Path counterFile = tempDir.resolve("id_counters.txt");
        String corrupted = "#FORMAT=budgetplanner-txt\n#SCHEMA_VERSION=1\n#ENTITY=id_counter\n"
                + "category_counter|7|2026-12-01 08:00:00\nBROKEN ROW\n";
        Files.write(counterFile, corrupted.getBytes(StandardCharsets.UTF_8));
        IdCounterRepository repo = new IdCounterRepository(counterFile);
        assertThrows(IdCounterUnavailableException.class,
                () -> repo.nextId("category_counter", "F2CAT"));
        assertEquals(corrupted, Files.readString(counterFile, StandardCharsets.UTF_8),
                "existing counter file preserved on failed load");
    }

    // ==================== genuine revision restoration ====================

    @Test
    void revertBudgetRevision_genuinelyRestoresAmount() {
        BudgetPlannerService s = new BudgetPlannerService(
                new IdCounterRepository(tempDir.resolve("id_counters.txt")), new EmptyF1());
        BudgetCategory parent = s.createParentCategory("L");
        BudgetCategory child = s.createChildCategory(parent.getId(), "Food", 1);
        BudgetPeriod p = s.createPeriod("2026-03");
        s.activatePeriod(p.getId());

        s.setCategoryBudget(p.getId(), child.getId(), new BigDecimal("300.00"));
        assertEquals(0, s.getBudgets().find(p.getId(), child.getId())
                .getPlannedAmount().compareTo(new BigDecimal("300.00")));

        // change to 500 -> the UPDATE revision records AMOUNT=300.00 as previous
        s.setCategoryBudget(p.getId(), child.getId(), new BigDecimal("500.00"));
        assertEquals(0, s.getBudgets().find(p.getId(), child.getId())
                .getPlannedAmount().compareTo(new BigDecimal("500.00")));

        // find the UPDATE revision and revert it
        var revisions = s.getRevisions().all();
        BudgetCategory revertTarget = null;
        String updateRevId = null;
        for (var r : revisions) {
            if ("UPDATE".equals(r.getChangeType().name())
                    && "CategoryBudget".equals(r.getEntityType())
                    && r.getPreviousValue() != null && r.getPreviousValue().startsWith("AMOUNT=")) {
                updateRevId = r.getId();
            }
        }
        assertNotNull(updateRevId, "an UPDATE revision with a previous amount exists");
        s.revertRevision(updateRevId);

        // the entity value is GENUINELY restored to 300
        assertEquals(0, s.getBudgets().find(p.getId(), child.getId())
                .getPlannedAmount().compareTo(new BigDecimal("300.00")),
                "revert restores the actual entity value, not just the record");
        // and the trail grew by the RESTORE entry (append-only, BR-30)
        assertEquals(revisions.length + 1, s.getRevisions().size());
    }

    @Test
    void revertAllocationRevision_genuinelyRestoresRate() {
        BudgetPlannerService s = new BudgetPlannerService(
                new IdCounterRepository(tempDir.resolve("id_counters.txt")), new EmptyF1());
        BudgetCategory parent = s.createParentCategory("L");
        BudgetCategory child = s.createChildCategory(parent.getId(), "Food", 1);
        BudgetPeriod p = s.createPeriod("2026-03");
        s.activatePeriod(p.getId());

        s.setAllocationTarget(p.getId(), child.getId(),
                IncomeAllocation.AllocationType.PERCENTAGE, new BigDecimal("10"), new BigDecimal("500"));
        s.setAllocationTarget(p.getId(), child.getId(),
                IncomeAllocation.AllocationType.PERCENTAGE, new BigDecimal("20"), new BigDecimal("500"));

        String updateRevId = null;
        for (var r : s.getRevisions().all()) {
            if ("UPDATE".equals(r.getChangeType().name())
                    && "IncomeAllocation".equals(r.getEntityType())
                    && r.getPreviousValue() != null && r.getPreviousValue().startsWith("RATE=")) {
                updateRevId = r.getId();
            }
        }
        assertNotNull(updateRevId);
        s.revertRevision(updateRevId);

        assertEquals(0, s.getAllocations().find(p.getId(), child.getId())
                .getRateOrAmount().compareTo(new BigDecimal("10.00")),
                "rate genuinely restored to previous value");
    }

    @Test
    void revertCreateRevision_deactivatesCategory() {
        BudgetPlannerService s = new BudgetPlannerService(
                new IdCounterRepository(tempDir.resolve("id_counters.txt")), new EmptyF1());
        BudgetCategory parent = s.createParentCategory("L");
        BudgetCategory child = s.createChildCategory(parent.getId(), "Food", 1);
        assertTrue(child.isActive());

        // find the CREATE revision for the child and revert it
        String createRevId = null;
        for (var r : s.getRevisions().all()) {
            if ("CREATE".equals(r.getChangeType().name())
                    && "BudgetCategory".equals(r.getEntityType())
                    && r.getEntityId().equals(child.getId())) {
                createRevId = r.getId();
            }
        }
        assertNotNull(createRevId);
        s.revertRevision(createRevId);
        assertFalse(s.getCategories().findById(child.getId()).isActive(),
                "CREATE revert soft-deactivates the created category");
    }

    @Test
    void revertUnsupportedEntityTypeExplicitlyRejected() {
        BudgetPlannerService s = new BudgetPlannerService(
                new IdCounterRepository(tempDir.resolve("id_counters.txt")), new EmptyF1());
        BudgetPeriod p = s.createPeriod("2026-03");
        // find a BudgetPeriod revision (entityless UPDATE) and try reverting it
        String revId = null;
        for (var r : s.getRevisions().all()) {
            if ("BudgetPeriod".equals(r.getEntityType())) {
                revId = r.getId();
            }
        }
        assertNotNull(revId);
        final String revIdFinal = revId;
        assertThrows(Exception.class, () -> s.revertRevision(revIdFinal),
                "unsupported restoration is explicitly rejected, not silently faked");
    }

    // ==================== array-storage compliance scan ====================

    @Test
    void noCollectionsStorageInFeature2Sources() throws Exception {
        // Reflection scan over live objects is complemented here by a source
        // scan: Feature 2 classes must not declare List/Map/Set/Collection
        // storage fields.
        Path srcRoot = Path.of("src/main/java/com/errorocc8/smartsttudentbudgettracker/budgetplanner");
        assertTrue(Files.exists(srcRoot), "feature 2 source root present");
        try (var walk = Files.walk(srcRoot)) {
            for (Path f : (Iterable<Path>) walk.filter(p -> p.toString().endsWith(".java"))::iterator) {
                String src = Files.readString(f, StandardCharsets.UTF_8);
                for (String line : src.split("\n")) {
                    String t = line.trim();
                    if (t.startsWith("import ") || t.contains("*")) {
                        continue;
                    }
                    assertFalse(t.matches(".*(private|protected).*\\b(ArrayList|LinkedList|HashMap|TreeMap|LinkedHashMap|HashSet|TreeSet)\\b.*")
                                    && !t.startsWith("//"),
                            "Collections storage field in " + f.getFileName() + ": " + t);
                }
            }
        }
    }
}
