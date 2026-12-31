package io.github.zensu357.camswap;

import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.ParcelFileDescriptor;
import android.util.Size;

import java.lang.reflect.Method;
import java.util.Arrays;

import io.github.zensu357.camswap.api101.Api101Runtime;
import io.github.zensu357.camswap.utils.LogUtil;
import io.github.zensu357.camswap.utils.VideoManager;

/**
 * Makes the camera report YUV sizes with the selected media's proportions, so the media fills
 * the frame exactly. Only for Chromium browsers: they read frames solely from a YUV ImageReader,
 * so the real camera, which cannot produce these sizes, is never asked for them.
 */
final class SourceShapedSizes {
    private static final int[] LONG_SIDES = {1920, 1280, 960, 640, 320};
    private static final long MIN_FRAME_DURATION_NS = 33_333_333L;

    private static volatile Size[] lastSizes = new Size[0];

    private SourceShapedSizes() {
    }

    static void install(String packageName) {
        try {
            Method getSizes = StreamConfigurationMap.class.getDeclaredMethod("getOutputSizes", int.class);
            Api101Runtime.requireModule().hook(getSizes).intercept(chain -> {
                Object original = chain.proceed();
                if ((int) chain.getArgs().get(0) != ImageFormat.YUV_420_888 || original == null
                        || !isChromiumBrowser()) {
                    return original;
                }
                try {
                    Size[] sizes = query(packageName);
                    if (sizes != null) return sizes;
                } catch (Throwable t) {
                    LogUtil.log("【CS】Source-shaped sizes failed: " + t);
                }
                return original;
            });

            // The framework throws for sizes the real camera does not have.
            Method getDuration = StreamConfigurationMap.class.getDeclaredMethod(
                    "getOutputMinFrameDuration", int.class, Size.class);
            Api101Runtime.requireModule().hook(getDuration).intercept(chain -> {
                if ((int) chain.getArgs().get(0) == ImageFormat.YUV_420_888
                        && Arrays.asList(lastSizes).contains(chain.getArgs().get(1))) {
                    return MIN_FRAME_DURATION_NS;
                }
                return chain.proceed();
            });
        } catch (Throwable t) {
            LogUtil.log("【CS】Hook StreamConfigurationMap failed: " + t);
        }
    }

    private static boolean isChromiumBrowser() {
        Context context = HookMain.toast_content;
        String application = context == null ? null : context.getApplicationInfo().className;
        return application != null && application.startsWith("org.chromium.chrome.browser.");
    }

    private static Size[] query(String packageName) throws Exception {
        if (HookGuards.shouldBypass(packageName, HookGuards.getCurrentVideoFile())) return null;
        MediaExtractor extractor = new MediaExtractor();
        try (ParcelFileDescriptor pfd = VideoManager.getVideoPFD()) {
            if (pfd == null) return null;
            extractor.setDataSource(pfd.getFileDescriptor());
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("video/")) continue;
                int videoRotation = format.containsKey(MediaFormat.KEY_ROTATION)
                        ? format.getInteger(MediaFormat.KEY_ROTATION) : 0;
                int[][] raw = compute(format.getInteger(MediaFormat.KEY_WIDTH),
                        format.getInteger(MediaFormat.KEY_HEIGHT),
                        HookMain.camera2Hook.yuvOnlySourceRotation(videoRotation));
                Size[] sizes = new Size[raw.length];
                for (int j = 0; j < raw.length; j++) sizes[j] = new Size(raw[j][0], raw[j][1]);
                lastSizes = sizes;
                LogUtil.log("【CS】Source-shaped YUV sizes: " + Arrays.toString(sizes));
                return sizes.clone();
            }
        } finally {
            extractor.release();
        }
        return null;
    }

    /** Even {width, height} pairs with the rotated source's proportions, largest first. */
    static int[][] compute(int srcW, int srcH, int rotation) {
        boolean swap = rotation % 180 != 0;
        int w = swap ? srcH : srcW;
        int h = swap ? srcW : srcH;
        int[][] sizes = new int[LONG_SIDES.length][];
        for (int i = 0; i < sizes.length; i++) {
            float scale = (float) LONG_SIDES[i] / Math.max(w, h);
            sizes[i] = new int[] {even(w * scale), even(h * scale)};
        }
        return sizes;
    }

    private static int even(float value) {
        return Math.max(2, 2 * Math.round(value / 2f));
    }
}
