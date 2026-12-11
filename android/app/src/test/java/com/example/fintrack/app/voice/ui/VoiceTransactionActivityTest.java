package com.example.fintrack.app.voice.ui;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class VoiceTransactionActivityTest {
    @Test
    public void cleanKeepsBestFirstThenThreeDistinctAlternatives() {
        assertEquals(Arrays.asList("ăn trưa 45k", "ăn trưa 45 k", "ăn chưa 45k", "an trua 45k"),
                VoiceTransactionActivity.clean(Arrays.asList(" ăn trưa 45k ", "", "ăn trưa 45 k", "ăn trưa 45k",
                        "ăn chưa 45k", "an trua 45k", "thừa")));
    }

    @Test
    public void cleanCutsToFiveHundredCharacters() {
        String longText = String.join("", Collections.nCopies(600, "a"));
        assertEquals(500, VoiceTransactionActivity.clean(Collections.singletonList(longText)).get(0).length());
    }

    @Test
    public void cleanHandlesNullAndBlankInput() {
        assertEquals(Collections.emptyList(), VoiceTransactionActivity.clean(null));
        assertEquals(Collections.emptyList(), VoiceTransactionActivity.clean(Arrays.asList(null, "", "   ")));
    }
}
