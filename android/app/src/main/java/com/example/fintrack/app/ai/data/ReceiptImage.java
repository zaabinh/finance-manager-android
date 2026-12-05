package com.example.fintrack.app.ai.data;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Prepares a receipt photo for upload (AI_CONTRACT §3.2): long edge at most 2048 px, JPEG quality 85,
 * upright. Re-encoding from a Bitmap writes no EXIF, so GPS and camera metadata are dropped.
 * Call off the main thread.
 */
public final class ReceiptImage {
    static final int MAX_EDGE = 2048, QUALITY = 85;
    /** Server limit for the image part (6 MB). */
    public static final int MAX_BYTES = 6 * 1024 * 1024;

    private ReceiptImage() { }

    /** @throws IOException when the image cannot be read or is still too large after compression. */
    public static byte[] compress(ContentResolver resolver, Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = open(resolver, uri)) { BitmapFactory.decodeStream(in, null, bounds); }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("not an image");

        BitmapFactory.Options decode = new BitmapFactory.Options();
        decode.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight);
        Bitmap bitmap;
        try (InputStream in = open(resolver, uri)) { bitmap = BitmapFactory.decodeStream(in, null, decode); }
        if (bitmap == null) throw new IOException("not an image");

        float scale = Math.min(1f, (float) MAX_EDGE / Math.max(bitmap.getWidth(), bitmap.getHeight()));
        Matrix matrix = new Matrix();
        matrix.postScale(scale, scale);
        matrix.postRotate(rotation(resolver, uri));
        Bitmap upright = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        if (upright != bitmap) bitmap.recycle();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        upright.compress(Bitmap.CompressFormat.JPEG, QUALITY, out);
        upright.recycle();
        if (out.size() > MAX_BYTES) throw new IOException("image too large");
        return out.toByteArray();
    }

    /** Largest power of two that keeps the long edge at or above MAX_EDGE, so the final resize only shrinks. */
    static int sampleSize(int width, int height) {
        int sample = 1;
        while (Math.max(width, height) / (sample * 2) >= MAX_EDGE) sample *= 2;
        return sample;
    }

    private static float rotation(ContentResolver resolver, Uri uri) {
        try (InputStream in = open(resolver, uri)) {
            switch (new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                case ExifInterface.ORIENTATION_ROTATE_90: return 90;
                case ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (IOException | RuntimeException ignored) {
            return 0;
        }
    }

    private static InputStream open(ContentResolver resolver, Uri uri) throws IOException {
        InputStream in = resolver.openInputStream(uri);
        if (in == null) throw new IOException("cannot open " + uri.getScheme());
        return in;
    }
}
