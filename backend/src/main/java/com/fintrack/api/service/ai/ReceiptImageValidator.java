package com.fintrack.api.service.ai;

import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

/**
 * AI_CONTRACT §3.2: JPEG/PNG/WebP by magic bytes, at most 6291456 bytes and 25,000,000 pixels.
 * Dimensions come from the headers only, so a decompression bomb is rejected before anything decodes it.
 */
public final class ReceiptImageValidator {
    public static final long MAX_BYTES = 6_291_456L;
    public static final long MAX_PIXELS = 25_000_000L;

    public record Image(byte[] bytes, MediaType contentType, String filename) {}

    private ReceiptImageValidator() {}

    public static Image validate(byte[] bytes) {
        if (bytes == null || bytes.length == 0)
            throw new AppException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Thiếu ảnh hóa đơn");
        if (bytes.length > MAX_BYTES) throw tooLarge();
        Image image;
        long[] size;
        if (startsWith(bytes, 0, 0xFF, 0xD8, 0xFF)) {
            image = new Image(bytes, MediaType.IMAGE_JPEG, "receipt.jpg"); size = jpegSize(bytes);
        } else if (startsWith(bytes, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            image = new Image(bytes, MediaType.IMAGE_PNG, "receipt.png"); size = pngSize(bytes);
        } else if (startsWith(bytes, 0, 'R', 'I', 'F', 'F') && startsWith(bytes, 8, 'W', 'E', 'B', 'P')) {
            image = new Image(bytes, MediaType.parseMediaType("image/webp"), "receipt.webp"); size = webpSize(bytes);
        } else throw unsupported();
        if (size == null || size[0] < 1 || size[1] < 1) throw unsupported();
        if (size[0] * size[1] > MAX_PIXELS) throw tooLarge();
        return image;
    }

    private static long[] pngSize(byte[] b) {
        if (b.length < 24 || !startsWith(b, 12, 'I', 'H', 'D', 'R')) return null;
        return new long[]{u32be(b, 16), u32be(b, 20)};
    }

    /** Walks marker segments up to the first SOFn frame header. */
    private static long[] jpegSize(byte[] b) {
        int i = 2;
        while (i + 9 < b.length) {
            if ((b[i] & 0xFF) != 0xFF) return null;
            int marker = b[i + 1] & 0xFF;
            if (marker == 0xFF) { i++; continue; } // fill byte
            if (marker == 0xD9 || marker == 0xDA) return null; // end of image / scan before any frame header
            int length = (b[i + 2] & 0xFF) << 8 | (b[i + 3] & 0xFF);
            if (length < 2) return null;
            boolean sof = marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC;
            if (sof) return new long[]{u16be(b, i + 7), u16be(b, i + 5)};
            i += 2 + length;
        }
        return null;
    }

    private static long[] webpSize(byte[] b) {
        if (b.length < 30) return null;
        if (startsWith(b, 12, 'V', 'P', '8', ' ') && startsWith(b, 23, 0x9D, 0x01, 0x2A))
            return new long[]{u16le(b, 26) & 0x3FFF, u16le(b, 28) & 0x3FFF};
        if (startsWith(b, 12, 'V', 'P', '8', 'L') && (b[20] & 0xFF) == 0x2F) {
            long bits = u32le(b, 21);
            return new long[]{(bits & 0x3FFF) + 1, ((bits >> 14) & 0x3FFF) + 1};
        }
        if (startsWith(b, 12, 'V', 'P', '8', 'X'))
            return new long[]{u24le(b, 24) + 1, u24le(b, 27) + 1};
        return null;
    }

    private static boolean startsWith(byte[] b, int offset, int... expected) {
        if (b.length < offset + expected.length) return false;
        for (int i = 0; i < expected.length; i++) if ((b[offset + i] & 0xFF) != expected[i]) return false;
        return true;
    }
    private static long u16be(byte[] b, int i) { return (b[i] & 0xFF) << 8 | (b[i + 1] & 0xFF); }
    private static long u32be(byte[] b, int i) { return u16be(b, i) << 16 | u16be(b, i + 2); }
    private static long u16le(byte[] b, int i) { return (b[i] & 0xFF) | (b[i + 1] & 0xFF) << 8; }
    private static long u24le(byte[] b, int i) { return u16le(b, i) | (long) (b[i + 2] & 0xFF) << 16; }
    private static long u32le(byte[] b, int i) { return u16le(b, i) | u16le(b, i + 2) << 16; }

    private static AppException tooLarge() {
        return new AppException(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCode.AI_IMAGE_TOO_LARGE, "Ảnh vượt quá 6 MB hoặc 25 MP");
    }
    private static AppException unsupported() {
        return new AppException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ErrorCode.AI_IMAGE_UNSUPPORTED,
                "Chỉ hỗ trợ ảnh JPEG, PNG hoặc WebP hợp lệ");
    }
}
