package jace.lawless;

import jace.hardware.massStorage.image.ProDOSDiskImage;
import jace.lawless.compression.Lx47Algorithm;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Reads the game version string from the game disk image.
 * The version is stored in the resourceIndex chunk of GAME.PART.1.
 *
 * The resourceIndex is:
 * - In GAME.PART.1
 * - Type CODE (0x02)
 * - Compressed using Lx47 algorithm
 * - Version string is at the beginning after decompression (Pascal string: [length][chars...])
 */
public class GameVersionReader {

    private static final Logger LOGGER = Logger.getLogger(GameVersionReader.class.getName());
    private static final String PARTITION_FILE = "GAME.PART.1";

    // A2PackPartitions.timestampToVersionNum uses o, n, d after September.
    private static final java.util.regex.Pattern VERSION =
            java.util.regex.Pattern.compile("[0-9A-Z][1-9ond][0-3][0-9][a-x][.][0-9]+");

    static int compareVersions(String a, String b) {
        if (!VERSION.matcher(a).matches() || !VERSION.matcher(b).matches())
            return a.compareTo(b); // legacy non-packer tags
        int order = Character.compare(a.charAt(0), b.charAt(0));
        if (order != 0) return order;
        String months = "123456789ond";
        order = Integer.compare(months.indexOf(a.charAt(1)), months.indexOf(b.charAt(1)));
        if (order != 0) return order;
        order = a.substring(2, 5).compareTo(b.substring(2, 5));
        if (order != 0) return order;
        return new java.math.BigInteger(a.substring(6)).compareTo(new java.math.BigInteger(b.substring(6)));
    }

    /**
     * Extracts the game version string from a disk image InputStream.
     * This is useful for reading from packaged resources.
     *
     * @param inputStream The input stream containing the game disk image
     * @return The version string (e.g., "5123a.2"), or null if extraction fails
     */
    public static String extractVersion(InputStream inputStream) {
        if (inputStream == null) {
            LOGGER.warning("InputStream is null");
            return null;
        }

        File tempFile = null;
        try {
            // Create temporary file in system temp directory
            File tempDir = new File(System.getProperty("java.io.tmpdir"));
            if (!tempDir.exists()) {
                tempDir = new File("/tmp");  // Fallback for native mode
            }
            if (!tempDir.exists()) {
                LOGGER.warning("No temporary directory available for version extraction");
                return null;
            }

            tempFile = Files.createTempFile(tempDir.toPath(), "game-version-", ".2mg").toFile();
            tempFile.deleteOnExit();

            // Copy stream to temp file
            try (FileOutputStream out = new FileOutputStream(tempFile)) {
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    out.write(buffer, 0, bytesRead);
                }
            }

            // Extract version from temp file
            String version = extractVersion(tempFile);

            // Clean up immediately in native mode (deleteOnExit may not work)
            if (tempFile.exists()) {
                try {
                    tempFile.delete();
                } catch (Exception e) {
                    // Ignore cleanup errors
                }
            }

            return version;

        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed to extract version from InputStream", e);
            return null;
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Unexpected error extracting version from InputStream", e);
            return null;
        } finally {
            if (tempFile != null && tempFile.exists()) {
                try {
                    tempFile.delete();
                } catch (Exception e) {
                    // Ignore cleanup errors
                }
            }
        }
    }

    /**
     * Extracts the game version string from a disk image.
     *
     * @param gameFile The game disk image file (.2mg)
     * @return The version string (e.g., "5123a.2"), or null if extraction fails
     */
    public static String extractVersion(File gameFile) {
        if (gameFile == null || !gameFile.exists()) {
            LOGGER.warning("Game file does not exist: " + gameFile);
            return null;
        }

        try (ProDOSDiskImage disk = new ProDOSDiskImage(gameFile)) {
            // Read the partition file
            byte[] partitionData = disk.readFile(PARTITION_FILE);
            if (partitionData == null) {
                LOGGER.warning("Could not read " + PARTITION_FILE + " from disk image");
                return null;
            }

            return extractVersionFromPartition(partitionData);
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed to extract version from " + gameFile.getName(), e);
            return null;
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Unexpected error extracting version from " + gameFile.getName() + ": " + e.getClass().getName() + ": " + e.getMessage(), e);
            return null;
        }
    }

    /**
     * Extracts version from partition data directly (for testing).
     *
     * @param partitionData Raw partition file data
     * @return The version string, or null if extraction fails
     */
    static String extractVersionFromPartition(byte[] partitionData) {
        try {
            PartitionParser.ChunkInfo resourceIndex = PartitionParser.findResourceIndexChunk(partitionData);
            if (resourceIndex == null) {
                return null;
            }

            byte[] payload = PartitionParser.extractChunkData(partitionData, resourceIndex);
            byte[] decompressedData = payload;
            if (resourceIndex.compressed) {
                decompressedData = new byte[resourceIndex.uncompressedLength];
                Lx47Algorithm.decompress(payload, 0, decompressedData, 0, decompressedData.length);
            }
            if (decompressedData.length == 0) return null;
            int versionLength = decompressedData[0] & 0xFF;
            if (versionLength < 1 || versionLength + 1 > decompressedData.length) {
                return null;
            }

            byte[] versionBytes = new byte[versionLength];
            System.arraycopy(decompressedData, 1, versionBytes, 0, versionLength);
            return new String(versionBytes, "US-ASCII");

        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to extract version from partition data", e);
            return null;
        }
    }
}
