package com.errorocc8.smartsttudentbudgettracker.budgetplanner.store;

import com.errorocc8.smartsttudentbudgettracker.budgetplanner.exception.BudgetPlannerException;
import com.errorocc8.smartsttudentbudgettracker.budgetplanner.exception.IdCounterUnavailableException;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared, app-wide monotonic ID counter over data/id_counters.txt
 * (INTEGRATION_ARCHITECTURE §10–11). IDs are stable and never reused.
 *
 * Cross-instance correctness (PR #23 review): `synchronized` alone only
 * guards one JVM instance. Two instances sharing the same file would each
 * cache their own state and could allocate the same next ID. Therefore every
 * allocation takes an exclusive OS-level file lock on a dedicated lock file
 * and RELOADS the counters from disk before incrementing (reload-before-
 * increment), so two instances can never allocate the same value.
 *
 * Duplicate entity keys in the counter file are rejected (fail closed): a
 * later duplicate with a lower value would otherwise allow ID reuse after
 * restart. IdCounterUnavailableException fails fast in every unsafe case —
 * Feature 2 cannot safely allocate identifiers without a valid counter.
 */
public class IdCounterRepository {

    private static final Pattern LINE = Pattern.compile("^(\\S+)\\|(\\d+)\\|(.+)$");
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Path file;
    private final Path lockFile;
    // Parallel plain arrays for counter keys/values (no Collections storage).
    private String[] counterKeys = new String[8];
    private long[] counterValues = new long[8];
    private int counterCount = 0;

    public IdCounterRepository(Path file) {
        this.file = file;
        this.lockFile = file.resolveSibling(file.getFileName() + ".lock");
    }

    /**
     * Allocates the next id for the entity key.
     *
     * Two synchronization layers (PR review point 3): the class-level monitor
     * serialises threads within this JVM (preventing OverlappingFileLockException
     * from concurrent threads holding overlapping locks), while the exclusive
     * OS file lock serialises separate JVM instances. Inside the lock the
     * counters are re-read from disk (reload-before-increment), so no two
     * threads or instances can observe the same next value.
     */
    private static final Object JVM_LOCK = new Object();

    public String nextId(String entityKey, String prefix) {
        synchronized (JVM_LOCK) {
            return allocate(entityKey, prefix);
        }
    }

    private String allocate(String entityKey, String prefix) {
        try {
            // First-run fix (F1 integration follow-up review): the lock file may
            // live in a data directory that does not exist yet. Create the parent
            // directories BEFORE opening the lock channel, or FileChannel.open
            // fails with NoSuchFileException on a fresh installation.
            Path lockParent = lockFile.getParent();
            if (lockParent != null && !Files.exists(lockParent)) {
                Files.createDirectories(lockParent);
            }
        } catch (IOException e) {
            throw new IdCounterUnavailableException("Cannot create lock directory " + lockFile.getParent(), e);
        }
        try (var channel = java.nio.channels.FileChannel.open(lockFile,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            reload();
            int idx = indexOf(counterKeys, counterCount, entityKey);
            long next = (idx == -1 ? 0L : counterValues[idx]) + 1L;
            if (idx == -1) {
                if (counterCount == counterKeys.length) {
                    String[] k2 = new String[counterKeys.length * 2];
                    long[] v2 = new long[counterValues.length * 2];
                    System.arraycopy(counterKeys, 0, k2, 0, counterCount);
                    System.arraycopy(counterValues, 0, v2, 0, counterCount);
                    counterKeys = k2;
                    counterValues = v2;
                }
                counterKeys[counterCount] = entityKey;
                counterValues[counterCount] = next;
                counterCount++;
            } else {
                counterValues[idx] = next;
            }
            persist();
            return prefix + "-" + String.format("%06d", next);
        } catch (IOException e) {
            throw new IdCounterUnavailableException("Cannot acquire counter lock on " + lockFile, e);
        }
    }

    /** Reads the counter file fresh from disk on every allocation. */
    private void reload() {
        String[] keys = new String[8];
        long[] values = new long[8];
        int n = 0;
        if (Files.exists(file)) {
            try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.startsWith("#") || line.isBlank()) {
                        continue;
                    }
                    Matcher m = LINE.matcher(line);
                    if (!m.matches()) {
                        throw new IdCounterUnavailableException(
                                "Corrupted record in id_counters.txt: " + line);
                    }
                    String key = m.group(1);
                    long value = Long.parseLong(m.group(2));
                    int found = indexOf(keys, n, key);
                    if (found != -1) {
                        // Fail closed: a duplicate key is ambiguous - if the later
                        // row held a lower value, honouring it could reuse IDs.
                        throw new IdCounterUnavailableException(
                                "Duplicate counter key '" + key + "' in id_counters.txt"
                                        + " (values " + values[found] + " and " + value + ")");
                    }
                    if (n == keys.length) {
                        String[] k2 = new String[keys.length * 2];
                        long[] v2 = new long[values.length * 2];
                        System.arraycopy(keys, 0, k2, 0, n);
                        System.arraycopy(values, 0, v2, 0, n);
                        keys = k2;
                        values = v2;
                    }
                    keys[n] = key;
                    values[n] = value;
                    n++;
                }
            } catch (IOException | NumberFormatException e) {
                throw new IdCounterUnavailableException("Cannot read " + file, e);
            }
        }
        this.counterKeys = keys;
        this.counterValues = values;
        this.counterCount = n;
    }

    private static int indexOf(String[] keys, int count, String key) {
        for (int i = 0; i < count; i++) {
            if (keys[i].equals(key)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Persists the counters atomically. The tmp file carries a unique suffix
     * so concurrent processes never share one tmp target, and a failed write
     * or move leaves the existing counter file untouched (the in-memory
     * increment is discarded by the caller's exception path, so no duplicate
     * or skipped id can survive a failed allocation).
     */
    private void persist() {
        Path tmp = null;
        try {
            Path parent = file.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            tmp = file.resolveSibling(file.getFileName() + "."
                    + java.util.UUID.randomUUID() + ".tmp");
            try (BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                w.write("#FORMAT=budgetplanner-txt");
                w.newLine();
                w.write("#SCHEMA_VERSION=1");
                w.newLine();
                w.write("#ENTITY=id_counter");
                w.newLine();
                for (int i = 0; i < counterCount; i++) {
                    w.write(counterKeys[i] + "|" + counterValues[i] + "|"
                            + LocalDateTime.now().format(STAMP));
                    w.newLine();
                }
            }
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // best-effort cleanup of the failed tmp artifact; the existing
            // counter file is preserved unchanged.
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // tmp cleanup failure must not mask the primary failure
                }
            }
            throw new IdCounterUnavailableException(
                    "Cannot persist id_counters.txt; existing counter file preserved", e);
        }
    }
}
