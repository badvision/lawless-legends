package org.badvision.outlaweditor;

import javafx.event.EventType;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Rectangle;
import org.badvision.outlaweditor.data.xml.Tile;
import org.junit.Test;

import static org.junit.Assert.*;

public class MapGestureTest {
    private static final class GestureEditor extends MapEditor {
        int snapshots;
        int plots;
        final Tile tile = new Tile();

        GestureEditor() {
            drawMode = DrawMode.FilledRect;
            anchorPane = new Pane();
            cursorAssistant = new Rectangle();
        }

        @Override public Tile getCurrentTile() { return tile; }
        @Override protected void trackState() { snapshots++; }
        @Override public void plot(int x, int y, Tile t) { plots++; }

        void send(EventType<MouseEvent> type, int column) {
            boolean down = type == MouseEvent.MOUSE_PRESSED || type == MouseEvent.MOUSE_DRAGGED;
            handle(new MouseEvent(type, column * tileWidth, 0, 0, 0, MouseButton.PRIMARY, 1,
                    false, false, false, false, down, false, false, false, false, false, null));
        }
    }

    @Test public void rectangleOnlyPlotsOnRelease() {
        var previous = Application.applicationStateSingleton;
        Application.applicationStateSingleton = new Application();
        try {
            var editor = new GestureEditor();
            editor.setSelectionArea(0, 0, 0, 0);
            assertEquals("x1/0/y1/0/x2/0/y2/0", editor.getSelectionInfo());
            editor.send(MouseEvent.MOUSE_MOVED, 2);
            editor.send(MouseEvent.MOUSE_PRESSED, 0);
            editor.send(MouseEvent.MOUSE_DRAGGED, 1);
            assertEquals(0, editor.snapshots);
            assertEquals(0, editor.plots);
            editor.send(MouseEvent.MOUSE_RELEASED, 2);
            assertEquals(1, editor.snapshots);
            assertEquals(3, editor.plots);
        } finally {
            Application.applicationStateSingleton = previous;
        }
    }
}
