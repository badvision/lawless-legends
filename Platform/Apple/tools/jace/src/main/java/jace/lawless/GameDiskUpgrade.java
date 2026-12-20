package jace.lawless;

import jace.hardware.massStorage.image.ProDOSDiskWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

final class GameDiskUpgrade {
    private static final String SAVE = "GAME.1.SAVE";
    private static final String LAYOUT = "GAME.LAYOUT";
    private static final int HEAP = 0x1200;

    private GameDiskUpgrade() {}

    // Caller must eject any mounted disk first. Never take progress from an old .lkg.
    static void install(Path target, InputStream source, boolean preserve) throws IOException {
        Path dir = target.toAbsolutePath().getParent();
        Path candidate = Files.createTempFile(dir, "upgrade-", ".2mg");
        Path snapshot = null;
        try {
            Files.copy(source, candidate, REPLACE_EXISTING);
            if (GameVersionReader.extractVersion(candidate.toFile()) == null)
                throw new IOException("Unreadable replacement game disk");
            if (Files.exists(target)) {
                snapshot = Files.createTempFile(dir, "progress-", ".2mg");
                Files.copy(target, snapshot, REPLACE_EXISTING);
                if (Files.mismatch(target, snapshot) != -1)
                    throw new IOException("Backup differs from current game");
                if (preserve) transfer(snapshot, candidate);
                if (Files.mismatch(target, snapshot) != -1)
                    throw new IOException("Current game changed during upgrade");
                // Retain a fresh backup separately from the last successful launch.
                Files.move(snapshot, target.resolveSibling(target.getFileName() + ".backup"),
                        ATOMIC_MOVE, REPLACE_EXISTING);
            }
            Files.move(candidate, target, ATOMIC_MOVE, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(candidate);
            if (snapshot != null) Files.deleteIfExists(snapshot);
        }
    }

    static void transfer(Path snapshot, Path candidate) throws IOException {
        byte[] progress;
        try (var old = new ProDOSDiskWriter(snapshot.toFile());
             var next = new ProDOSDiskWriter(candidate.toFile())) {
            progress = old.readFile(SAVE);
            if (progress == null) return;
            byte[] template = next.readFile(SAVE);
            if (!Arrays.equals(old.readFile(LAYOUT), next.readFile(LAYOUT))
                    || !compatible(progress, template))
                throw new IOException("Incompatible automap layout. Saved game left on the original disk.");
            next.writeFile(SAVE, progress, 0x06); // BIN, auxiliary address zero
        }
        try (var check = new ProDOSDiskWriter(candidate.toFile())) {
            if (!Arrays.equals(progress, check.readFile(SAVE)))
                throw new IOException("Saved game failed verification");
        }
    }

    static boolean compatible(byte[] old, byte[] next) {
        if (next == null || old.length < HEAP + 3 || next.length < HEAP + 3) return false;
        int size = word(old, HEAP);
        int limit = HEAP + 2 + size;
        if (size < 1 || size > 0x13fe || size != word(next, HEAP)
                || limit > old.length || limit > next.length) return false;
        boolean[] seen = new boolean[256];
        for (int i = HEAP + 2; i < limit;) {
            int id = old[i] & 255;
            if (old[i] != next[i] || seen[id]) return false;
            if (id == 0) return i == limit - 1;
            if (i + 1 >= limit || old[i+1] != next[i+1]) return false;
            seen[id] = true;
            int length = old[i+1] & 255;
            if (length < 3) return false;
            i += length;
        }
        return false;
    }

    private static int word(byte[] bytes, int offset) {
        return (bytes[offset] & 255) | ((bytes[offset+1] & 255) << 8);
    }
}
