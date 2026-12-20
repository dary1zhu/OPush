package com.coloros.mcs;

import android.os.Bundle;
import java.util.ArrayList;

/**
 * Mirrors the input gate of stock MCS 0x3003 (12291). The provider has no
 * initialized statistics pipeline, so accepted batches are acknowledged and
 * discarded. Item text is never inspected, logged or persisted.
 */
final class StatisticBatch {
    static final int MAX_ITEMS = 500;

    private StatisticBatch() {}

    static boolean accepted(Bundle extras) {
        if (extras == null) return false;
        int count;
        ArrayList<String> list;
        try {
            count = extras.getInt("count", 0);
            list = extras.getStringArrayList("list");
        } catch (RuntimeException malformed) {
            return false;
        }
        return count >= 1 && count <= MAX_ITEMS
                && list != null && !list.isEmpty() && list.size() <= MAX_ITEMS;
    }
}
