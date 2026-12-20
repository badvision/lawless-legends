package org.badvision.outlaweditor.apple;

import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class ImagePasteTest {
    @Test public void lastRowUsesItsOwnStride() {
        for (int sw : new int[]{40, 80}) {
            int tw = 120 - sw;
            byte[] source = new byte[sw * 192];
            byte[] target = new byte[tw * 192];
            source[191 * sw] = (byte) 129;
            var pixel = Map.of("x1", 0, "y1", 191, "x2", 0, "y2", 191);
            assertTrue(AppleImageEditor.pastePixels(source, sw, 192, target, tw, 192, pixel, 0, 0));
            assertEquals(129, target[0] & 255);
            assertTrue(AppleImageEditor.pastePixels(source, sw, 192, target, tw, 192, Map.of("all", -1), 0, 0));
            assertEquals(129, target[191 * tw] & 255);
            assertFalse(AppleImageEditor.pastePixels(source, tw, 192, target, tw, 192, pixel, 0, 0));
        }
    }
}
