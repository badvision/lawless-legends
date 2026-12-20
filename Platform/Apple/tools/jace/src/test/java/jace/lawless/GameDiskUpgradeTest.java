package jace.lawless;

import jace.hardware.massStorage.image.ProDOSDiskWriter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class GameDiskUpgradeTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void compareCalendarAndNumericSuffix() {
        String months = "123456789ond";
        String previous = "5d31x.9999";
        for (char month : months.toCharArray()) {
            String current = "6" + month + "01a.1000";
            assertTrue(GameVersionReader.compareVersions(current, previous) > 0);
            assertTrue(GameVersionReader.compareVersions(previous, current) < 0);
            previous = current;
        }
        assertTrue(GameVersionReader.compareVersions("6o01a.9999", "6o01a.10000") < 0);
    }

    private byte[] save(int progress) {
        byte[] data = new byte[0x120a];
        data[0] = (byte) progress;
        data[0x1200] = 8;
        data[0x1202] = 1;
        data[0x1203] = 3;
        data[0x1205] = 2;
        data[0x1206] = 4;
        return data;
    }

    private Path image(int progress, boolean compressed) throws IOException {
        Path file = temp.newFile().toPath();
        try (var in = new GZIPInputStream(Files.newInputStream(
                Path.of("../../virtual/data/disks/base_5m.2mg.gz")))) {
            Files.copy(in, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        byte[] header = compressed
                ? new byte[]{9,0,1,1,12,-128,11,0,0,(byte)0x8b}
                : new byte[]{7,0,1,1,11,0,0};
        byte[] partition = java.util.Arrays.copyOf(header, header.length + 11);
        partition[header.length] = 10;
        System.arraycopy("6o01m.1000".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                0, partition, header.length + 1, 10);
        try (var disk = new ProDOSDiskWriter(file.toFile())) {
            disk.writeFile("GAME.PART.1", partition, 6);
            disk.writeFile("GAME.1.SAVE", save(progress), 6);
        }
        assertEquals("6o01m.1000", GameVersionReader.extractVersion(file.toFile()));
        assertEquals("6o01m.1000", GameVersionReader.extractVersionFromPartition(partition));
        return file;
    }

    @Test public void latestProgressWinsAndBinSurvives() throws IOException {
        Path current = image(42, true);
        Path replacement = image(0, false);
        Files.copy(image(7, false), Path.of(current + ".lkg"));
        byte[] original = Files.readAllBytes(current);
        try (var input = Files.newInputStream(replacement)) {
            GameDiskUpgrade.install(current, input, true);
        }
        assertArrayEquals(original, Files.readAllBytes(Path.of(current + ".backup")));
        try (var disk = new ProDOSDiskWriter(current.toFile())) {
            assertArrayEquals(save(42), disk.readFile("GAME.1.SAVE"));
            assertEquals(6, disk.readBlock(2)[43 + 39 * 2 + 16]);
        }
    }

    @Test public void incompatibleRecordsAndFailedBackupLeaveCurrentUntouched() throws IOException {
        Path current = image(42, false);
        byte[] original = Files.readAllBytes(current);
        Path replacement = image(0, false);
        byte[] incompatible = save(0);
        incompatible[0x1203] = 4;
        incompatible[0x1206] = 2;
        incompatible[0x1207] = 3;
        try (var disk = new ProDOSDiskWriter(replacement.toFile())) {
            disk.writeFile("GAME.1.SAVE", incompatible, 6);
        }
        reject(current, Files.readAllBytes(replacement), original);
        reject(current, new byte[1024], original);
        Files.createDirectory(Path.of(current + ".backup"));
        reject(current, Files.readAllBytes(image(0, true)), original);
    }

    private void reject(Path current, byte[] candidate, byte[] original) throws IOException {
        try {
            GameDiskUpgrade.install(current, new ByteArrayInputStream(candidate), true);
            fail("installation should have failed");
        } catch (IOException expected) {
            assertArrayEquals(original, Files.readAllBytes(current));
        }
    }
}
