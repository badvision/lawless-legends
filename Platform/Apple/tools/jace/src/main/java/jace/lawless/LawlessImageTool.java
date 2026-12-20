package jace.lawless;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import jace.Emulator;
import jace.LawlessLegends;
import jace.apple2e.RAM128k;
import jace.core.Computer;
import jace.core.Keyboard;
import jace.core.Utility;
import jace.hardware.massStorage.CardMassStorage;
import jace.library.DiskType;
import jace.library.MediaConsumer;
import jace.library.MediaEntry;
import jace.library.MediaEntry.MediaFile;
import javafx.scene.control.Label;
import javafx.stage.FileChooser;

/**
 *
 * @author brobert
 */
public class LawlessImageTool implements MediaConsumer {

    private static final Logger LOGGER = Logger.getLogger(LawlessImageTool.class.getName());

    Optional<Label> icon = Optional.empty();
    MediaEntry gameMediaEntry;
    MediaFile gameMediaFile;

    public LawlessImageTool() {
        icon = Utility.loadIconLabel("game_icon.png");
        icon.ifPresent(i -> {
            i.setText("Upgrade Game");
        });
    }

    @Override
    public Optional<Label> getIcon() {
        return icon;
    }

    @Override
    public void setIcon(Optional<Label> i) {
        icon = i;
    }

    @Override
    public void insertMedia(MediaEntry e, MediaEntry.MediaFile f) throws IOException {
        // Validate the disk image before offering upgrade
        if (!validateLawlessLegendsDisk(f.path)) {
            // Not a Lawless Legends disk - show error and stop
            if (Utility.isHeadlessMode()) {
                System.err.println("Not a Lawless Legends disk - upgrade aborted");
            } else {
                javafx.application.Platform.runLater(() -> {
                    javafx.scene.control.Alert alert = new javafx.scene.control.Alert(
                        javafx.scene.control.Alert.AlertType.WARNING);
                    alert.setTitle("Wrong Disk");
                    alert.setHeaderText("Woah partner!");
                    alert.setContentText(
                        "We don't serve that kind of disk here.\n" +
                        "(Please use a Lawless Legends disk to upgrade the game.)");
                    alert.showAndWait();
                });
            }
            return;
        }

        Utility.decision("Upgrade Game", "Do you want to attempt to preserve your save game?", "Yes", "No", () -> performGameUpgrade(e, f), () -> replaceGameImageConfirmation(e, f));
    }

    /**
     * Validates that the given disk image is a Lawless Legends game.
     * Checks that:
     * 1. The file is a full game disk (800KB or more)
     * 2. The file contains a detectable game version string
     *
     * @param file The disk image file to validate
     * @return true if it is a valid Lawless Legends game disk
     */
    private boolean validateLawlessLegendsDisk(File file) {
        if (file == null || !file.exists()) {
            LOGGER.warning("Disk validation failed: file does not exist");
            return false;
        }

        // Check minimum file size - must be a full game disk (800KB+)
        // This filters out small disks, partial copies, and other non-game files
        long fileSize = file.length();
        long minGameDiskSize = 819200L; // 800KB in bytes
        if (fileSize < minGameDiskSize) {
            LOGGER.warning("Disk validation failed: file too small (" + fileSize + " bytes, need " + minGameDiskSize + "+)");
            return false;
        }

        // Extract version to verify this is a Lawless Legends game
        String version = GameVersionReader.extractVersion(file);
        if (version == null || version.trim().isEmpty()) {
            LOGGER.warning("Disk validation failed: no game version detected (file: " + file.getName() + ")");
            return false;
        }

        LOGGER.info("Disk validated: Lawless Legends version " + version + " (" + fileSize + " bytes)");
        return true;
    }


    public void performGameUpgradeConfirmation(MediaEntry e, MediaEntry.MediaFile f) {
        Utility.confirm("Upgrade Game",
                "Upgrade the game and copy compatible progress? Incompatible saves will stop the upgrade.",
                () -> performGameUpgrade(e, f));
    }

    public void replaceGameImageConfirmation(MediaEntry e, MediaEntry.MediaFile f) {
        Utility.confirm("Upgrade Game",
                "You are about to replace your game and lose any saved progress.  Proceed?",
                () -> performGameReplace(e, f));
    }

    @Override
    public MediaEntry getMediaEntry() {
        return gameMediaEntry;
    }

    @Override
    public MediaFile getMediaFile() {
        return gameMediaFile;
    }

    @Override
    public boolean isAccepted(MediaEntry e, MediaEntry.MediaFile f) {
        return e.type == DiskType.FLOPPY800 || e.type == DiskType.LARGE;
    }

    @Override
    public void eject() {
        // Do nothing
    }

    private void insertHardDisk(int drive, MediaEntry entry, MediaFile file) {
        Emulator.withMemory(m->m.getCard(7).ifPresent(card -> {
            try {
                ((CardMassStorage) card).getConsumers()[drive].insertMedia(entry, file);
            } catch (IOException ex) {
                Logger.getLogger(LawlessLegends.class.getName()).log(Level.SEVERE, null, ex);
            }
        }));

        if (drive == 0) {
            gameMediaEntry = entry;
            gameMediaFile = file;
        }

    }

    private void readCurrentDisk(int drive) {
        Emulator.withMemory(m->m.getCard(7).ifPresent(card -> {
            gameMediaEntry = ((CardMassStorage) card).getConsumers()[drive].getMediaEntry();
            gameMediaFile = ((CardMassStorage) card).getConsumers()[drive].getMediaFile();
        }));
    }

    private void ejectHardDisk(int drive) {
        Emulator.withMemory(m->m.getCard(7).ifPresent(card -> {
            ((CardMassStorage) card).getConsumers()[drive].eject();
        }));

        if (drive == 0) {
            gameMediaEntry = null;
            gameMediaFile = null;
        }
    }

    public void loadGame() {
        loadGame(null);
    }

    public void loadGame(UpgradeHandler upgradeHandler) {
        // Insert game disk image
        MediaEntry e = new MediaEntry();
        e.author = "8 Bit Bunch";
        e.name = "Lawless Legends";
        e.type = DiskType.LARGE;
        MediaFile f = new MediaEntry.MediaFile();
        f.path = getGamePath("game.2mg");

        if (f.path != null && f.path.exists()) {
            // Check for upgrades before loading if handler is provided
            if (upgradeHandler != null) {
                // The candidate already includes the verified save. Never transfer it twice.
                boolean shouldContinue = upgradeHandler.finishInstallation(f.path, storageFileWasJustReplaced, installationFailed);
                if (!shouldContinue) {
                    // User cancelled - exit the application
                    System.exit(0);
                    return;
                }
            }

            insertHardDisk(0, e, f);
        }
    }

    // Flag to track if we just replaced the storage file with a newer packaged version
    private boolean storageFileWasJustReplaced = false;
    private boolean installationFailed;

    private File getGamePath(String filename) {
        storageFileWasJustReplaced = false;
        installationFailed = false;
        File base = getApplicationStoragePath();
        File target = new File(base, filename);

        // Extract version from packaged game in resources
        String packagedVersion = null;
        try {
            InputStream packagedGame = getClass().getResourceAsStream("/jace/data/" + filename);
            if (packagedGame != null) {
                packagedVersion = GameVersionReader.extractVersion(packagedGame);
                try {
                    packagedGame.close();
                } catch (IOException e) {
                    // Ignore close error
                }
            }
        } catch (Exception e) {
            System.err.println("Warning: Failed to extract packaged game version: " + e.getMessage());
        }

        // Extract version from storage file (if it exists)
        String storageVersion = null;
        try {
            if (target.exists()) {
                storageVersion = GameVersionReader.extractVersion(target);
            }
        } catch (Exception e) {
            System.err.println("Warning: Failed to extract storage game version: " + e.getMessage());
        }

        // Log both versions
        System.out.println("Game versions - Packaged: " +
                          (packagedVersion != null ? packagedVersion : "unknown") +
                          ", Storage: " +
                          (storageVersion != null ? storageVersion : "unknown"));

        // Determine if we need to copy packaged game to storage
        boolean shouldCopy = false;
        if (!target.exists()) {
            shouldCopy = true;
            System.out.println("Storage file does not exist - copying packaged game");
        } else if (packagedVersion != null && storageVersion != null) {
            int comparison = GameVersionReader.compareVersions(packagedVersion, storageVersion);
            if (comparison > 0) {
                shouldCopy = true;
                System.out.println("Packaged game is newer - replacing storage file");
            } else if (comparison < 0) {
                System.out.println("Storage game is newer (manual upgrade) - keeping storage file");
            } else {
                System.out.println("Packaged and storage versions match - no copy needed");
            }
        }

        if (shouldCopy) {
            try (InputStream source = getClass().getResourceAsStream("/jace/data/" + filename)) {
                if (source == null) throw new IOException("Missing packaged game");
                GameDiskUpgrade.install(target.toPath(), source, true);
                storageFileWasJustReplaced = true;
            } catch (IOException ex) {
                installationFailed = true;
                LOGGER.log(Level.WARNING, "Game installation aborted", ex);
            }
        }

        return target;
    }

    /**
     * Returns whether the storage file was just replaced by a newer packaged version.
     */
    public boolean wasStorageFileJustReplaced() {
        return storageFileWasJustReplaced;
    }

    public File getApplicationStoragePath() {
        String path = System.getenv("APPDATA");
        if (path == null) {
            path = System.getProperty("user.home");
        }
        if (path == null) {
            path = System.getProperty("user.dir");
        }
        File base = new File(path);
        File appPath = new File(base, "lawless-legends");
        appPath.mkdirs();
        return appPath;
    }
    
    private File getUserGameFile() {
        return new File(getApplicationStoragePath(), "game.2mg");
    }

    private void copyResource(String filename, File target) {
        File localResource = getUserGameFile();
        InputStream in = null;
        if (localResource.exists()) {
            try {
                in = new FileInputStream(localResource);
            } catch (FileNotFoundException ex) {
                Logger.getLogger(LawlessLegends.class.getName()).log(Level.SEVERE, null, ex);
            }
        } else {
            in = getClass().getResourceAsStream("/jace/data/" + filename);
        }
        if (in != null) {
            try {
                java.nio.file.Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                Logger.getLogger(LawlessLegends.class.getName()).log(Level.SEVERE, null, ex);
            }
        } else {
            Logger.getLogger(LawlessLegends.class.getName()).log(Level.SEVERE, "Unable to find resource {0}", filename);
            Utility.decision("Unable to find game", "Sorry partner, we can't find yer game disk.  What're ya' gonna do about it?", "I have it", "Tuck tail and leave", this::selectGameFile, ()->System.exit(1));
        }
    }
    
    private void selectGameFile() {
        try {
            FileChooser fileChooser = new FileChooser();
            fileChooser.setInitialFileName("game.2mg");
            fileChooser.setTitle("Please locate your Lawless Legends game.2mg file to continue");
            File gameFile = fileChooser.showOpenDialog(null);
            if (gameFile == null || !gameFile.exists()) {
                Utility.gripe("Sorry pardner, can't help ya' this time.", true, ()->{System.exit(1);});
            } else {
                java.nio.file.Files.copy(gameFile.toPath(), getUserGameFile().toPath(), StandardCopyOption.REPLACE_EXISTING);
                loadGame();
                LawlessLegends.getApplication().bootWatchdog();
            }
        } catch (IOException ex) {
            Logger.getLogger(LawlessImageTool.class.getName()).log(Level.SEVERE, null, ex);
            Utility.gripe("Couldn't load yer game, friend.  Heard some fellow mumbling something about " + ex.getMessage(), true, ()->{System.exit(1);});
        }        
    }

    private void performGameReplace(MediaEntry e, MediaFile f) {
        installSelected(e, f, false);
    }

    void performGameUpgrade(MediaEntry e, MediaFile f) {
        installSelected(e, f, true);
    }

    private void installSelected(MediaEntry entry, MediaFile selected, boolean preserve) {
        Emulator.withComputer(computer -> computer.getCpu().whilePaused(
                () -> replaceMountedDisk(entry, selected, preserve)));
    }

    private void replaceMountedDisk(MediaEntry entry, MediaFile selected, boolean preserve) {
        MediaFile current = getMediaFile();
        MediaEntry previous = getMediaEntry();
        if (current == null || current.path == null || !current.path.isFile()) {
            Utility.gripe("No mounted game disk");
            return;
        }
        File target = current.path;
        ejectHardDisk(0);
        try (InputStream source = new FileInputStream(selected.path)) {
            GameDiskUpgrade.install(target.toPath(), source, preserve);
        } catch (IOException ex) {
            insertHardDisk(0, previous, current);
            LOGGER.log(Level.SEVERE, "Upgrade failed", ex);
            Utility.gripe(ex.getMessage());
            return;
        }
        selected.path = target;
        insertHardDisk(0, entry, selected);
        LawlessLegends.getApplication().bootWatchdog();
    }

    private boolean waitForText(String message, int timeout) throws InterruptedException {
        while (timeout-- > 0) {
            StringBuilder allText = new StringBuilder();
            Emulator.withMemory(mem -> {
                for (int i = 0x0400; i < 0x07ff; i++) {
                    allText.append((char) ((RAM128k) mem).getMainMemory().readByte(i) & 0x07f);
                }
            });
            if (allText.toString().contains(message)) {
                return true;
            } else {
                Emulator.withComputer(c->{
                    try {
                        ((LawlessComputer)c).waitForVBL();
                    } catch (InterruptedException ex) {
                        // Ignore
                    }
                });
            }
        }
        return false;
    }
}
