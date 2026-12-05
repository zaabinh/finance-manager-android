package com.example.fintrack.app.ai.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ReceiptImageTest {
    @Test
    public void sampleSizeNeverDecodesBelowTheTargetEdge() {
        assertEquals(1, ReceiptImage.sampleSize(1000, 800));
        assertEquals(1, ReceiptImage.sampleSize(4000, 3000));   // 2000 px would be under 2048
        assertEquals(2, ReceiptImage.sampleSize(3000, 4096));   // portrait, exactly 2048 after halving
        assertEquals(4, ReceiptImage.sampleSize(8192, 6000));
    }
}
