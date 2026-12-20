package jace.hardware.massStorage.image;

import jace.hardware.massStorage.MassStorageDrive;
import jace.library.MediaEntry;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class VolumeIntegrityTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private File fixture(String name, boolean raw) throws IOException {
        Path source = Path.of("../../virtual/data/disks", name + ".2mg.gz");
        File disk = temp.newFile();
        try (var in = new GZIPInputStream(Files.newInputStream(source))) {
            if (raw) in.skipNBytes(64);
            Files.copy(in, disk.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        return disk;
    }

    @Test public void realVolumesAndRawBlockOrder() throws IOException {
        try (var disk = new ProDOSDiskWriter(fixture("util", false))) {
            assertEquals(1600, disk.getTotalBlocks());
        }
        for (boolean raw : new boolean[]{false, true}) {
            File file = fixture("base_5m", raw);
            byte[] prodos;
            try (var disk = new ProDOSDiskWriter(file)) {
                assertEquals(10197, disk.getFreeBlockCount());
                assertEquals(1, disk.getFileCount());
                prodos = disk.readFile("PRODOS");
                assertEquals(43, disk.allocateBlock());
                disk.allocateBlocks(4096 - 43);
            }
            try (var disk = new ProDOSDiskWriter(file)) {
                assertArrayEquals(prodos, disk.readFile("PRODOS"));
                assertEquals(0, disk.readBlock(6)[511]);
                assertEquals(0x7f, disk.readBlock(7)[0]);
                assertEquals(4097, disk.allocateBlock());
            }
        }
    }

    @Test public void failedInsertKeepsMountedRawDisk() throws IOException {
        MassStorageDrive drive = new MassStorageDrive();
        int[] inserts = {0};
        drive.onInsert(() -> inserts[0]++);
        MediaEntry.MediaFile mounted = new MediaEntry.MediaFile();
        mounted.path = fixture("base_5m", true);
        drive.insertMedia(new MediaEntry(), mounted);
        try {
            MediaEntry.MediaFile invalid = new MediaEntry.MediaFile();
            invalid.path = temp.newFile();
            drive.insertMedia(new MediaEntry(), invalid);
            fail("empty image");
        } catch (IOException expected) {
            assertSame(mounted, drive.getMediaFile());
            assertNotNull(drive.getCurrentDisk());
            assertEquals(1, inserts[0]);
        } finally {
            drive.eject();
        }
    }

    @Test public void failedWritesLeaveOriginalBytesAndAllocation() throws IOException {
        File file = fixture("base_5m", false);
        try (var disk = new ProDOSDiskWriter(file)) {
            disk.writeFile("OLD", new byte[]{11}, 6);
        }
        byte[] before = Files.readAllBytes(file.toPath());
        try (var disk = new ProDOSDiskWriter(file) {
            boolean fail = true;
            @Override public void writeBlock(int block, byte[] bytes) throws IOException {
                super.writeBlock(block, bytes);
                if (block == 6 && fail) {
                    fail = false;
                    throw new IOException("injected");
                }
            }
        }) {
            try {
                disk.writeFile("OLD", new byte[10240 * 512], 6);
                fail("capacity");
            } catch (IOException ex) {
                assertTrue(ex.getMessage().contains("Disk full"));
            }
            try {
                disk.writeFile("OLD", new byte[1024], 6);
                fail("injection");
            } catch (IOException ex) {
                assertEquals("injected", ex.getMessage());
            }
        }
        assertArrayEquals(before, Files.readAllBytes(file.toPath()));
        try (var disk = new ProDOSDiskWriter(file)) {
            disk.writeFile("OTHER", new byte[]{22}, 6);
            assertArrayEquals(new byte[]{11}, disk.readFile("OLD"));
            while (disk.getFileCount() < 51)
                disk.writeFile("F" + disk.getFileCount(), new byte[]{1}, 6);
            int free = disk.getFreeBlockCount();
            try {
                disk.writeFile("EXTRA", new byte[]{1}, 6);
                fail("directory");
            } catch (IOException ex) {
                assertEquals("Directory full", ex.getMessage());
                assertEquals(free, disk.getFreeBlockCount());
            }
        }
    }

    @Test public void sparsePointersLeaveLogicalOffsetsIntact() throws IOException {
        try (var disk = new ProDOSDiskWriter(fixture("base_5m", false))) {
            for (int length : new int[]{1025, 258 * 512 + 1}) {
                byte[] data = new byte[length];
                Arrays.fill(data, (byte) 23);
                disk.writeFile("SPARSE", data, 6);
                int key = jace.hardware.massStorage.core.ProDOSConstants.readLittleEndianWord(
                        disk.readBlock(2), 43 + 39 + 17);
                byte[] index = disk.readBlock(key);
                index[0] = index[256] = 0;
                disk.writeBlock(key, index);
                int hole = 512;
                if (length > 131072) {
                    hole *= 256;
                    key = (index[1] & 255) | ((index[257] & 255) << 8);
                    index = disk.readBlock(key);
                }
                index[2] = index[258] = 0;
                disk.writeBlock(key, index);
                Arrays.fill(data, 0, hole, (byte) 0);
                data[length - 1] = 0;
                assertArrayEquals(data, disk.readFile("SPARSE"));
            }
        }
    }
}
