package org.badvision.outlaweditor.data;

import javax.xml.namespace.QName;
import org.badvision.outlaweditor.Application;
import org.badvision.outlaweditor.api.Platform;
import org.badvision.outlaweditor.data.xml.GameData;
import org.badvision.outlaweditor.data.xml.Map;
import org.badvision.outlaweditor.data.xml.Tile;
import org.junit.Test;
import static org.junit.Assert.*;

public class MapDataTest {
    private TileMap grid() {
        Map map = new Map();
        map.setWidth(8);
        map.setHeight(2);
        return new TileMap(map);
    }

    @Test public void snapshotIncludesEdgesAndSurvivesOverlap() {
        TileMap grid = grid();
        Tile a = new Tile(), b = new Tile();
        grid.put(0, 0, a);
        grid.put(1, 0, b);
        assertSame(a, grid.snapshot(0, 0, 0, 0)[0][0]);
        var copied = grid.snapshot(0, 0, 1, 1);
        grid.put(1, 0, copied[0][0]);
        assertSame(b, copied[0][1]);
        assertNull(copied[1][1]);
    }

    @Test public void worldSwapAndShiftUseLatestTiles() {
        var previous = Application.applicationStateSingleton;
        var app = new Application();
        Application.applicationStateSingleton = app;
        try {
            app.setGameData(new GameData());
            assertNull(TilesetUtils.getTileById("t"));
            Tile a = new Tile();
            a.setId("t");
            TilesetUtils.add(a);
            assertSame(a, TilesetUtils.getTileById("t"));
            var world = new GameData();
            Tile b = new Tile();
            b.setId("t");
            world.getTile().add(b);
            app.setGameData(world);
            assertSame(b, TilesetUtils.getTileById("t"));
            TileMap grid = grid();
            grid.put(0, 0, b);
            grid.shift(1, 0);
            assertSame(b, grid.get(1, 0));
            TilesetUtils.remove(b);
            assertNull(TilesetUtils.getTileById("t"));
        } finally {
            Application.applicationStateSingleton = previous;
            TilesetUtils.invalidate();
        }
    }

    @Test public void dhgrPreviewUsesEveryRow() {
        TileMap grid = grid();
        byte[] bytes = new byte[64];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) i;
        Tile tile = new Tile();
        TileUtils.setPlatformData(tile, Platform.AppleII_DHGR, bytes);
        grid.put(0, 0, tile);
        byte[] preview = Platform.AppleII_DHGR.imageRenderer.renderPreview(grid, 0, 0, 8, 16);
        for (int i = 0; i < bytes.length; i++) {
            int pos = i / 4 * 8 + i % 4;
            assertEquals(bytes[i], preview[pos]);
            assertEquals(0, preview[pos + 4]);
        }
    }

    @Test public void flagAllocationReusesGapsAndRejectsWholeBatch() {
        var game = new GameData();
        var auditor = new FlagAuditor(game);
        var report = new FlagAuditor.AuditReport();
        for (int i = 0; i < 256; i++) report.missingFromSheet.add("f" + i);
        auditor.appendMissingFlagsToSheet(report);
        var rows = game.getGlobal().getSheets().getSheet().get(0).getRows().getRow();
        rows.remove(1);
        report.missingFromSheet.clear();
        report.missingFromSheet.add("one");
        report.missingFromSheet.add("two");
        assertThrows(IllegalStateException.class, () -> auditor.appendMissingFlagsToSheet(report));
        assertEquals(255, rows.size());
        report.missingFromSheet.remove("two");
        auditor.appendMissingFlagsToSheet(report);
        assertEquals("1", rows.get(255).getOtherAttributes().get(new QName("number")));
        assertThrows(IllegalStateException.class, () -> auditor.appendMissingFlagsToSheet(report));
    }
}
