package com.errorocc8.smartsttudentbudgettracker.advisor.storage.id;

import com.errorocc8.smartsttudentbudgettracker.advisor.storage.codec.PersistenceFormatException;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * The shared ID counter manager (D-1, APPROVED): the sole component
 * permitted to allocate IDs and write {@code id_counters.txt}.
 *
 * <p>Contract: canonical API {@link #nextId(String)} / {@link #latestValue(String)};
 * complete formatted IDs (prefix + padding); dual locking (JVM class-level
 * monitor + OS exclusive lock on {@code id_counters.txt.lock}); reload from
 * disk inside the lock before each increment; atomic persist before an ID
 * is returned; persistence failure returns no ID; a durably reserved ID is
 * never reused; gaps permitted; duplicate keys, unknown counters, corrupt
 * and unsupported schemas fail closed; no silent reset or overwrite;
 * {@code latestValue} is read-only.</p>
 *
 * <p>File schema (WP04-03D.4, neutral shared header):
 * {@code #ID_COUNTERS|schemaVersion=1} then one record per counter
 * {@code counterName|lastUsedValue} where the value is the last issued
 * number (the next allocation is value+1).</p>
 *
 * <p>Registry: counter names, prefixes and minimum widths are registered
 * per owning feature and validated at construction and at load; duplicates
 * fail closed. Formatting is {@code PREFIX-value} zero-padded to the
 * minimum width (padding is never a maximum — values beyond the width grow
 * naturally). Names carry a {@code minwidth} registry entry for their
 * feature; the file itself stores only name and value.</p>
 */
public final class IdCounterManager {

    /** Approved entity name and schema version for the shared counter file. */
    public static final String ENTITY_NAME = "ID_COUNTERS";
    public static final int SCHEMA_VERSION = 1;

    private static final Object JVM_MONITOR = new Object();

    private final Path counterFile;
    private final Path lockFile;
    private final String[] registryCounterNames = new String[64];
    private final String[] registryPrefixes = new String[64];
    private final int[] registryMinimumWidths = new int[64];
    private int registryCount = 0;

    /**
     * Creates the manager. Counter registrations must be supplied via
     * {@link #register(String, String, int)} before use; each registration
     * names a counter, its prefix and its minimum width, uniquely.
     *
     * @throws IllegalArgumentException on null paths or invalid registration
     */
    public IdCounterManager(Path counterFile, Path lockFile) {
        if (counterFile == null || lockFile == null) {
            throw new IllegalArgumentException("counterFile and lockFile are required.");
        }
        this.counterFile = counterFile;
        this.lockFile = lockFile;
    }

    /**
     * Registers one counter (name, prefix, minimum width). Names and
     * prefixes must be unique across all features; registration failures
     * fail closed at construction time.
     */
    public void register(String counterName, String prefix, int minimumWidth) {
        if (counterName == null || counterName.isBlank()
                || prefix == null || prefix.isBlank() || minimumWidth < 1) {
            throw new IllegalArgumentException(
                    "Invalid counter registration: " + counterName + ".");
        }
        synchronized (JVM_MONITOR) {
            for (int i = 0; i < registryCount; i++) {
                if (registryCounterNames[i].equals(counterName)) {
                    throw new IllegalArgumentException(
                            "Duplicate counter registration: " + counterName + ".");
                }
                if (registryPrefixes[i].equals(prefix)) {
                    throw new IllegalArgumentException("Prefix " + prefix
                            + " is already registered to " + registryCounterNames[i] + ".");
                }
            }
            registryCounterNames[registryCount] = counterName;
            registryPrefixes[registryCount] = prefix;
            registryMinimumWidths[registryCount] = minimumWidth;
            registryCount++;
        }
    }

    /**
     * Allocates the next ID for the counter: reload → increment → atomic
     * persist → format, all inside the dual lock. No ID is returned if
     * persistence fails.
     *
     * @throws IllegalStateException on unknown counter, corrupt file,
     *         unsupported schema, duplicate keys, or persistence failure
     */
    public String nextId(String counterName) {
        synchronized (JVM_MONITOR) {
            int registration = registrationIndexFor(counterName);
            try (FileChannel lockChannel = FileChannel.open(lockFile,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                    FileLock osLock = lockChannel.lock()) {
                long lastUsed = loadLastUsed(counterName);
                long next = lastUsed + 1;
                persistAtomically(counterName, next);
                return format(registryPrefixes[registration],
                        registryMinimumWidths[registration], next);
            } catch (IOException exception) {
                // Fail closed: no ID is returned when persistence cannot be
                // guaranteed (baseline point 8).
                throw new IllegalStateException("ID allocation failed for " + counterName
                        + "; no ID was reserved.", exception);
            }
        }
    }

    /**
     * Read-only lookup of the counter's last issued value (0 when the
     * counter is not yet in the file). Makes no stability promise.
     *
     * @throws IllegalStateException on unknown counter or corrupt file
     */
    public long latestValue(String counterName) {
        synchronized (JVM_MONITOR) {
            registrationIndexFor(counterName);
            try (FileChannel lockChannel = FileChannel.open(lockFile,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                    FileLock osLock = lockChannel.lock()) {
                return loadLastUsed(counterName);
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Counter read failed for " + counterName + ".", exception);
            }
        }
    }

    private int registrationIndexFor(String counterName) {
        if (counterName != null) {
            for (int i = 0; i < registryCount; i++) {
                if (registryCounterNames[i].equals(counterName)) {
                    return i;
                }
            }
        }
        throw new IllegalStateException(
                "Unknown counter name: " + counterName + " (fail closed).");
    }

    /**
     * Reloads the counter file from disk inside the lock and returns the
     * counter's last issued value (0 when absent). Corrupt files, duplicate
     * keys and unsupported schemas fail closed without reset.
     */
    private long loadLastUsed(String counterName) throws IOException {
        if (!Files.isRegularFile(counterFile)) {
            return 0L;
        }
        String[] lines = com.errorocc8.smartsttudentbudgettracker.advisor.storage.codec.TxtRecordCodec
                .readLines(counterFile);
        if (lines.length == 0) {
            throw new IllegalStateException("Counter file has no schema header: fail closed.");
        }
        validateHeaderFailClosed(lines[0]);
        long found = -1L;
        String[] seenNames = new String[lines.length];
        int seenCount = 0;
        for (int i = 1; i < lines.length; i++) {
            String[] fields = decodeFailClosed(lines[i]);
            if (fields.length != 2) {
                throw new IllegalStateException("Counter record has " + fields.length
                        + " fields; expected 2 (fail closed).");
            }
            String name = fields[0];
            if (containsName(seenNames, seenCount, name)) {
                throw new IllegalStateException("Duplicate counter key: " + name
                        + " (fail closed).");
            }
            seenNames[seenCount++] = name;
            long value;
            try {
                value = Long.parseLong(fields[1]);
            } catch (NumberFormatException exception) {
                throw new IllegalStateException("Counter value for " + name
                        + " is not a valid integer (fail closed).", exception);
            }
            if (value < 0) {
                throw new IllegalStateException("Counter value for " + name
                        + " is negative (fail closed).");
            }
            if (name.equals(counterName)) {
                found = value;
            }
        }
        if (found < 0) {
            return 0L;
        }
        return found;
    }

    /**
     * Atomically persists the counter file with the named counter updated
     * to {@code newLastUsed}: write-unique-temp → validate → force →
     * atomic rename. The original file is preserved on any failure.
     */
    private void persistAtomically(String counterName, long newLastUsed) throws IOException {
        // Re-read the current state inside the lock (reload-before-increment).
        // Counter state as parallel plain arrays (no Collections).
        String[] counterNames = new String[64];
        String[] counterValues = new String[64];
        int counterCount = 0;
        if (Files.isRegularFile(counterFile)) {
            String[] lines = com.errorocc8.smartsttudentbudgettracker.advisor.storage.codec.TxtRecordCodec
                    .readLines(counterFile);
            if (lines.length == 0) {
                throw new IllegalStateException("Counter file has no schema header (fail closed).");
            }
            validateHeaderFailClosed(lines[0]);
            for (int i = 1; i < lines.length; i++) {
                String[] fields = decodeFailClosed(lines[i]);
                if (fields.length != 2) {
                    throw new IllegalStateException(
                            "Counter record field mismatch (fail closed).");
                }
                boolean duplicate = false;
                for (int j = 0; j < counterCount; j++) {
                    if (counterNames[j].equals(fields[0])) {
                        duplicate = true;
                        break;
                    }
                }
                if (duplicate) {
                    throw new IllegalStateException("Duplicate counter key (fail closed).");
                }
                counterNames[counterCount] = fields[0];
                counterValues[counterCount] = fields[1];
                counterCount++;
            }
        }
        boolean knownCounter = false;
        for (int j = 0; j < counterCount; j++) {
            if (counterNames[j].equals(counterName)) {
                knownCounter = true;
                counterValues[j] = Long.toString(newLastUsed);
                break;
            }
        }
        if (!knownCounter) {
            if (counterCount == counterNames.length) {
                String[] grownNames = new String[counterNames.length
                        + (counterNames.length >> 1) + 1];
                String[] grownValues = new String[counterValues.length
                        + (counterValues.length >> 1) + 1];
                System.arraycopy(counterNames, 0, grownNames, 0, counterCount);
                System.arraycopy(counterValues, 0, grownValues, 0, counterCount);
                counterNames = grownNames;
                counterValues = grownValues;
            }
            if (registrationIndexFor(counterName) < 0) {
                throw new IllegalStateException("Unknown counter (fail closed).");
            }
            counterNames[counterCount] = counterName;
            counterValues[counterCount] = Long.toString(newLastUsed);
            counterCount++;
        }

        Path temp = Files.createTempFile(counterFile.toAbsolutePath().getParent(),
                "id_counters", ".tmp");
        try {
            String[] lines = new String[counterCount + 1];
            lines[0] = com.errorocc8.smartsttudentbudgettracker.advisor.storage.codec.TxtRecordCodec
                    .encodeHeader(ENTITY_NAME, SCHEMA_VERSION);
            for (int i = 0; i < counterCount; i++) {
                lines[i + 1] = com.errorocc8.smartsttudentbudgettracker.advisor.storage.codec.TxtRecordCodec
                        .encodeRecord(new String[] {counterNames[i], counterValues[i]});
            }
            // Validate the candidate before activation: parse it back.
            validateCandidate(lines);
            Files.write(temp, joinWithLf(lines).getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            try {
                Files.move(temp, counterFile,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailure) {
                Files.move(temp, counterFile, StandardCopyOption.REPLACE_EXISTING);
                try (FileChannel channel = FileChannel.open(counterFile,
                        StandardOpenOption.WRITE)) {
                    channel.force(true);
                }
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void validateCandidate(String[] lines) throws IOException {
        // A candidate that cannot round-trip through the strict loader is
        // never activated: parse the header and every record exactly as
        // loadLastUsed would.
        if (lines.length == 0) {
            throw new IllegalStateException("Candidate counter file has no header.");
        }
        validateHeaderFailClosed(lines[0]);
        String[] seenNames = new String[lines.length];
        int seenCount = 0;
        for (int i = 1; i < lines.length; i++) {
            String[] fields = decodeFailClosed(lines[i]);
            if (fields.length != 2) {
                throw new IllegalStateException("Candidate counter record has "
                        + fields.length + " fields; expected 2.");
            }
            if (containsName(seenNames, seenCount, fields[0])) {
                throw new IllegalStateException("Candidate file has duplicate counter key "
                        + fields[0] + ".");
            }
            seenNames[seenCount++] = fields[0];
            try {
                if (Long.parseLong(fields[1]) < 0) {
                    throw new IllegalStateException(
                            "Candidate counter value for " + fields[0] + " is negative.");
                }
            } catch (NumberFormatException exception) {
                throw new IllegalStateException("Candidate counter value for " + fields[0]
                        + " is not a valid integer.", exception);
            }
        }
    }

    private String joinWithLf(String[] lines) {
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                content.append('\n');
            }
            content.append(lines[i]);
        }
        return content.toString();
    }

    /** Linear-search duplicate check over a plain String array. */
    private static boolean containsName(String[] names, int count, String name) {
        for (int i = 0; i < count; i++) {
            if (names[i] != null && names[i].equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Validates the counter file header, converting problems to fail-closed. */
    private void validateHeaderFailClosed(String header) {
        try {
            com.errorocc8.smartsttudentbudgettracker.advisor.storage.codec.TxtRecordCodec
                    .validateHeader(header, ENTITY_NAME, SCHEMA_VERSION);
        } catch (PersistenceFormatException exception) {
            throw new IllegalStateException(
                    "Counter file header is missing or unsupported (fail closed).", exception);
        }
    }

    /** Decodes a counter record, converting malformed input to fail-closed. */
    private String[] decodeFailClosed(String line) {
        try {
            return com.errorocc8.smartsttudentbudgettracker.advisor.storage.codec.TxtRecordCodec
                    .decodeRecord(line);
        } catch (PersistenceFormatException exception) {
            throw new IllegalStateException(
                    "Counter file record is malformed (fail closed).", exception);
        }
    }

    private String format(String prefix, int minimumWidth, long value) {
        String digits = Long.toString(value);
        StringBuilder padded = new StringBuilder();
        for (int i = digits.length(); i < minimumWidth; i++) {
            padded.append('0');
        }
        padded.append(digits);
        return prefix + "-" + padded;
    }
}
