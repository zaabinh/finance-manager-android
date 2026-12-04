package com.fintrack.api.service.ai;

import static org.assertj.core.api.Assertions.*;

import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ReceiptImageValidatorTest {
    static byte[] encode(String format, int width, int height) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    static byte[] webp(String chunk, int width, int height) {
        byte[] b = new byte[30];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, b, 0, 4);
        System.arraycopy("WEBP".getBytes(StandardCharsets.US_ASCII), 0, b, 8, 4);
        System.arraycopy(chunk.getBytes(StandardCharsets.US_ASCII), 0, b, 12, 4);
        if (chunk.equals("VP8X")) {
            int w = width - 1, h = height - 1;
            b[24] = (byte) w; b[25] = (byte) (w >> 8); b[26] = (byte) (w >> 16);
            b[27] = (byte) h; b[28] = (byte) (h >> 8); b[29] = (byte) (h >> 16);
        } else { // VP8L
            b[20] = 0x2F;
            long bits = (width - 1) | (long) (height - 1) << 14;
            for (int i = 0; i < 4; i++) b[21 + i] = (byte) (bits >> (8 * i));
        }
        return b;
    }

    static void assertRejected(byte[] bytes, int status, ErrorCode code) {
        assertThatThrownBy(() -> ReceiptImageValidator.validate(bytes)).isInstanceOfSatisfying(AppException.class, error -> {
            assertThat(error.getStatus().value()).isEqualTo(status);
            assertThat(error.getErrorCode()).isEqualTo(code);
        });
    }

    @Test void acceptsRealJpegPngAndWebpHeaders() throws Exception {
        assertThat(ReceiptImageValidator.validate(encode("jpg", 40, 20)).contentType().toString()).isEqualTo("image/jpeg");
        assertThat(ReceiptImageValidator.validate(encode("png", 40, 20)).contentType().toString()).isEqualTo("image/png");
        assertThat(ReceiptImageValidator.validate(webp("VP8X", 2048, 1536)).filename()).isEqualTo("receipt.webp");
        assertThat(ReceiptImageValidator.validate(webp("VP8L", 100, 50)).contentType().toString()).isEqualTo("image/webp");
    }

    @Test void rejectsFakeMagicBytesAndCorruptHeaders() throws Exception {
        assertRejected("GIF89a not a receipt".getBytes(StandardCharsets.US_ASCII), 415, ErrorCode.AI_IMAGE_UNSUPPORTED);
        assertRejected("%PDF-1.7 renamed.jpg".getBytes(StandardCharsets.US_ASCII), 415, ErrorCode.AI_IMAGE_UNSUPPORTED);
        assertRejected(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00}, 415, ErrorCode.AI_IMAGE_UNSUPPORTED);
        byte[] png = encode("png", 40, 20);
        assertRejected(Arrays.copyOf(png, 20), 415, ErrorCode.AI_IMAGE_UNSUPPORTED);
        assertRejected(new byte[0], 400, ErrorCode.VALIDATION_ERROR);
        assertRejected(null, 400, ErrorCode.VALIDATION_ERROR);
    }

    @Test void rejectsOversizedBytesAndPixelBombHeaders() throws Exception {
        byte[] big = Arrays.copyOf(encode("jpg", 40, 20), (int) ReceiptImageValidator.MAX_BYTES + 1);
        assertRejected(big, 413, ErrorCode.AI_IMAGE_TOO_LARGE);
        byte[] bomb = encode("png", 1, 1); // a tiny file whose IHDR claims 10000 x 10000 = 100 MP
        bomb[16] = 0; bomb[17] = 0; bomb[18] = 0x27; bomb[19] = 0x10;
        bomb[20] = 0; bomb[21] = 0; bomb[22] = 0x27; bomb[23] = 0x10;
        assertRejected(bomb, 413, ErrorCode.AI_IMAGE_TOO_LARGE);
        assertRejected(webp("VP8X", 10_000, 2_501), 413, ErrorCode.AI_IMAGE_TOO_LARGE);
        assertThatCode(() -> ReceiptImageValidator.validate(webp("VP8X", 5_000, 5_000))).doesNotThrowAnyException();
    }
}
