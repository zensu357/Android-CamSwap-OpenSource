package io.github.zensu357.camswap;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.nio.ByteBuffer;
import org.junit.Test;

public class YuvPlaneScalerTest {
    // 1 2 3
    // 4 5 6
    private static final byte[] SRC = {1, 2, 3, 4, 5, 6};

    private static byte[] draw(int rotation, int w, int h, int rowStride, int pixelStride) {
        ByteBuffer out = ByteBuffer.allocate(rowStride * h);
        YuvPlaneScaler.draw(SRC, 3, 2, rotation, out, w, h, rowStride, pixelStride,
                rotation % 180 == 0 ? 3 : 2, rotation % 180 == 0 ? 2 : 3);
        return out.array();
    }

    @Test public void rotatesClockwise() {
        assertArrayEquals(SRC, draw(0, 3, 2, 3, 1));
        assertArrayEquals(new byte[] {4, 1, 5, 2, 6, 3}, draw(90, 2, 3, 2, 1));
        assertArrayEquals(new byte[] {6, 5, 4, 3, 2, 1}, draw(180, 3, 2, 3, 1));
        assertArrayEquals(new byte[] {3, 6, 2, 5, 1, 4}, draw(270, 2, 3, 2, 1));
    }

    @Test public void honoursStrides() {
        assertArrayEquals(new byte[] {1, 0, 2, 0, 3, 0, 0, 4, 0, 5, 0, 6, 0, 0}, draw(0, 3, 2, 7, 2));
    }

    @Test public void sourceShapedSizesShowTheWholePicture() {
        int[][] sources = {{1920, 1208}, {1208, 1920}, {1080, 1920}, {640, 480}, {500, 500}, {3840, 2160}};
        for (int[] s : sources) {
            for (int r = 0; r < 360; r += 90) {
                for (int[] size : SourceShapedSizes.compute(s[0], s[1], r)) {
                    assertEquals(0, size[0] % 2);
                    assertEquals(0, size[1] % 2);
                    int[] vis = YuvPlaneScaler.visible(s[0], s[1], r, size[0], size[1]);
                    int w = r % 180 == 0 ? s[0] : s[1], h = r % 180 == 0 ? s[1] : s[0];
                    assertEquals(1f, (float) vis[0] / w, 0.01f);
                    assertEquals(1f, (float) vis[1] / h, 0.01f);
                }
            }
        }
    }

    @Test public void otherShapesAreFilledFromTheCentre() {
        // Tall source on a 3:4 frame, seen sideways as the sensor delivers it.
        assertArrayEquals(new int[] {1612, 1208}, YuvPlaneScaler.visible(1208, 1920, 90, 640, 480));
        byte[] src = {1, 2, 3, 4, 5, 6, 7, 8};
        ByteBuffer out = ByteBuffer.allocateDirect(4);
        YuvPlaneScaler.draw(src, 8, 1, 0, out, 4, 1, 4, 1, 4, 1);
        assertEquals(3, out.get(0));
        assertEquals(6, out.get(3));
    }

    @Test public void cancelsSensorRotation() {
        assertEquals(90, YuvPlaneScaler.compensation(270, 0, false));
        assertEquals(270, YuvPlaneScaler.compensation(90, 0, true));
        assertEquals(0, YuvPlaneScaler.compensation(270, 90, false));
        assertEquals(0, YuvPlaneScaler.compensation(90, 90, true));
        assertEquals(0, YuvPlaneScaler.compensation(0, 0, true));
    }
}
