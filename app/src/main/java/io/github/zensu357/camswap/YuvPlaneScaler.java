package io.github.zensu357.camswap;

import java.nio.ByteBuffer;

/** Fills a single 8-bit plane, keeping proportions, with clockwise rotation. */
final class YuvPlaneScaler {
    private YuvPlaneScaler() {
    }

    /** Clockwise rotation that cancels the one an app applies to raw sensor frames. */
    static int compensation(int sensorOrientation, int displayDegrees, boolean backFacing) {
        int applied = sensorOrientation + (backFacing ? 360 - displayDegrees : displayDegrees);
        return (720 - applied % 360) % 360;
    }

    /**
     * Largest {width, height} of the rotated source that has the target's proportions.
     * It is the whole source when the shapes match. Margins are multiples of 4, so halving
     * the result lines up exactly on the chroma planes.
     */
    static int[] visible(int srcW, int srcH, int rotation, int dstW, int dstH) {
        boolean swap = rotation % 180 != 0;
        int rotW = swap ? srcH : srcW;
        int rotH = swap ? srcW : srcH;
        float scale = Math.min((float) rotW / dstW, (float) rotH / dstH);
        return new int[] {alignMargin(rotW, dstW * scale), alignMargin(rotH, dstH * scale)};
    }

    private static int alignMargin(int full, float size) {
        int aligned = full - 4 * Math.round((full - size) / 4f);
        return aligned > 0 ? aligned : full;
    }

    /** Scales the centred visW x visH part of the rotated source onto the whole target. */
    static void draw(byte[] src, int srcW, int srcH, int rotation, ByteBuffer dst, int dstW, int dstH,
            int rowStride, int pixelStride, int visW, int visH) {
        boolean swap = rotation % 180 != 0;
        int left = ((swap ? srcH : srcW) - visW) / 2;
        int top = ((swap ? srcW : srcH) - visH) / 2;

        // Source index = base[row] + step[col], so the inner loop is a lookup only.
        int[] step = new int[dstW];
        for (int x = 0; x < dstW; x++) {
            int rx = left + x * visW / dstW;
            switch (rotation) {
                case 90: step[x] = (srcH - 1 - rx) * srcW; break;
                case 180: step[x] = srcW - 1 - rx; break;
                case 270: step[x] = rx * srcW; break;
                default: step[x] = rx; break;
            }
        }
        byte[] row = new byte[dstW];
        for (int y = 0; y < dstH; y++) {
            int ry = top + y * visH / dstH;
            int base;
            switch (rotation) {
                case 90: base = ry; break;
                case 180: base = (srcH - 1 - ry) * srcW; break;
                case 270: base = srcW - 1 - ry; break;
                default: base = ry * srcW; break;
            }
            for (int x = 0; x < dstW; x++) row[x] = src[base + step[x]];
            int out = y * rowStride;
            if (pixelStride == 1) {
                dst.position(out);
                dst.put(row, 0, dstW);
            } else {
                for (int x = 0; x < dstW; x++) dst.put(out + x * pixelStride, row[x]);
            }
        }
    }
}
