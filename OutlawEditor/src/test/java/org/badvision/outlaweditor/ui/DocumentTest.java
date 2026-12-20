package org.badvision.outlaweditor.ui;

import java.io.IOException;
import java.nio.file.Files;
import org.badvision.outlaweditor.data.xml.GameData;
import org.badvision.outlaweditor.data.xml.Tile;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class DocumentTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void roundTripAndRejectInvalidXml() throws IOException {
        var file = folder.newFile();
        var game = new GameData();
        var tile = new Tile();
        tile.setId("original");
        game.getTile().add(tile);
        UIAction.saveGame(file.toPath(), game);
        assertEquals("original", UIAction.readGame(file).getTile().get(0).getId());
        byte[] original = Files.readAllBytes(file.toPath());
        tile.setId("invalid\u0001XML");
        assertThrows(IOException.class, () -> UIAction.saveGame(file.toPath(), game));
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        var broken = folder.newFile();
        Files.writeString(broken.toPath(), "<gameData>");
        assertThrows(IOException.class, () -> UIAction.readGame(broken));
    }
}
