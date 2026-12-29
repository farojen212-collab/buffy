package com.buffy.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Compresses images and grabs video frames for attachments. */
public final class MediaUtil {

    public static final int IMAGE_MAX_SIDE = 1280;
    public static final int FRAME_MAX_SIDE = 768;
    public static final int MAX_FRAMES = 6;

    private MediaUtil() { }

    public interface Progress {
        void onProgress(int done, int all);
    }

    public static String imageToDataUrl(Context ctx, Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new Exception("not an image");
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > IMAGE_MAX_SIDE * 2) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bmp;
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            bmp = BitmapFactory.decodeStream(in, null, opts);
        }
        if (bmp == null) throw new Exception("not an image");
        bmp = rotateByExif(ctx, uri, bmp);
        bmp = scaleDown(bmp, IMAGE_MAX_SIDE);
        return bitmapToDataUrl(bmp, true);
    }

    private static Bitmap rotateByExif(Context ctx, Uri uri, Bitmap bmp) {
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            ExifInterface exif = new ExifInterface(in);
            int o = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int deg = 0;
            if (o == ExifInterface.ORIENTATION_ROTATE_90) deg = 90;
            else if (o == ExifInterface.ORIENTATION_ROTATE_180) deg = 180;
            else if (o == ExifInterface.ORIENTATION_ROTATE_270) deg = 270;
            if (deg == 0) return bmp;
            Matrix m = new Matrix();
            m.postRotate(deg);
            Bitmap r = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if (r != bmp) bmp.recycle();
            return r;
        } catch (Exception e) {
            return bmp;
        }
    }

    private static Bitmap scaleDown(Bitmap bmp, int maxSide) {
        int sw = bmp.getWidth();
        int sh = bmp.getHeight();
        float scale = Math.min(1f, maxSide / (float) Math.max(sw, sh));
        int w = Math.max(1, Math.round(sw * scale));
        int h = Math.max(1, Math.round(sh * scale));
        if (w == sw && h == sh) return bmp;
        Bitmap out = Bitmap.createScaledBitmap(bmp, w, h, true);
        if (out != bmp) bmp.recycle();
        return out;
    }

    private static String bitmapToDataUrl(Bitmap bmp, boolean limitSize) {
        int q = 86;
        byte[] bytes;
        while (true) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, q, bos);
            bytes = bos.toByteArray();
            if (!limitSize || bytes.length <= 900 * 1024 || q <= 45) break;
            q -= 12;
        }
        String b64 = Base64.encodeToString(bytes, Base64.NO_WRAP);
        return "data:image/jpeg;base64," + b64;
    }

    public static List<String> videoFrames(Context ctx, Uri uri, Progress progress) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(ctx, uri);
            long durationMs = 0;
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null) {
                try { durationMs = Long.parseLong(d); } catch (Exception ignored) { }
            }
            int count = 4;
            if (durationMs > 0) {
                count = Math.min(MAX_FRAMES, Math.max(1, Math.round(durationMs / 4000f)));
                if (count < 2) count = 2;
            }
            List<String> frames = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                long timeMs = durationMs > 0 ? (long) (durationMs * (i + 0.5) / count)
                        : i * 2000L;
                if (durationMs > 50) timeMs = Math.min(timeMs, durationMs - 50);
                Bitmap frame = r.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame == null) frame = r.getFrameAtTime(timeMs * 1000L);
                if (frame == null) continue;
                frame = scaleDown(frame, FRAME_MAX_SIDE);
                frames.add(bitmapToDataUrl(frame, false));
                if (progress != null) progress.onProgress(frames.size(), count);
                if (frames.size() >= MAX_FRAMES) break;
            }
            if (frames.isEmpty()) throw new Exception("no frames");
            return frames;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    public static Bitmap decodeDataUrl(String url) {
        try {
            if (url == null) return null;
            if (url.startsWith("data:")) {
                int comma = url.indexOf(',');
                if (comma < 0) return null;
                byte[] bytes = Base64.decode(url.substring(comma + 1), Base64.DEFAULT);
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            }
            byte[] bytes = Api.downloadBytes(url, null, 60000);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception e) {
            return null;
        }
    }
}
