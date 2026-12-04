package com.example.fintrack.app.ocr.ui;

import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Tiện ích quản lý ảnh hóa đơn tạm trong bộ nhớ đệm (cacheDir/receipts) và chuẩn hóa danh sách batch.
 */
public final class OcrTempFiles {
    private static final String RECEIPTS_DIR = "receipts";
    private static final long STALE_MAX_AGE_MS = 24L * 60L * 60L * 1000L;

    private OcrTempFiles() { }

    public static File receiptsDir(Context context) {
        File dir = new File(context.getCacheDir(), RECEIPTS_DIR);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /** Loại bỏ URI trùng lặp khi chọn nhiều ảnh hóa đơn từ thư viện. */
    public static ArrayList<String> deduplicateUris(List<Uri> uris) {
        Set<String> unique = new LinkedHashSet<>();
        if (uris != null) {
            for (Uri uri : uris) {
                if (uri != null) unique.add(uri.toString());
            }
        }
        return new ArrayList<>(unique);
    }

    /** Chỉ xóa file ảnh tạm do app chụp (nằm trong cacheDir/receipts), không xóa ảnh gốc từ thư viện. */
    public static void deleteIfTemp(Context context, String uriString) {
        if (context == null || uriString == null || uriString.isEmpty()) return;
        deleteIfTemp(context, Uri.parse(uriString));
    }

    public static void deleteIfTemp(Context context, Uri uri) {
        if (context == null || uri == null) return;
        File dir = new File(context.getCacheDir(), RECEIPTS_DIR);
        String authority = context.getPackageName() + "." + RECEIPTS_DIR;
        File target = null;
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            File candidate = new File(uri.getPath());
            if (isChildOf(dir, candidate)) target = candidate;
        } else if ("content".equals(uri.getScheme()) && authority.equals(uri.getAuthority())) {
            String name = uri.getLastPathSegment();
            if (name != null && !name.isEmpty() && !name.contains("/") && !name.contains("..")) {
                File candidate = new File(dir, name);
                if (isChildOf(dir, candidate)) target = candidate;
            }
        }
        if (target != null && target.isFile()) {
            //noinspection ResultOfMethodCallIgnored
            target.delete();
        }
    }

    /** Dọn các ảnh tạm quá hạn (trên 24 giờ) còn sót lại nếu ứng dụng bị đóng đột ngột. */
    public static void cleanupStale(Context context) {
        if (context == null) return;
        File dir = new File(context.getCacheDir(), RECEIPTS_DIR);
        File[] files = dir.listFiles();
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - STALE_MAX_AGE_MS;
        for (File file : files) {
            if (file.isFile() && file.lastModified() < cutoff) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    private static boolean isChildOf(File parent, File child) {
        try {
            String parentPath = parent.getCanonicalPath() + File.separator;
            return child.getCanonicalPath().startsWith(parentPath);
        } catch (Exception ignored) {
            return false;
        }
    }
}
