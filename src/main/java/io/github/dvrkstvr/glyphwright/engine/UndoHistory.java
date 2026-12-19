// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import java.util.ArrayDeque;
import java.util.Deque;
import org.jetbrains.annotations.Nullable;

/** Bounded per-player undo stack. Kept in memory only for now (cleared on logout). */
final class UndoHistory {
    private final Deque<UndoJob.Record> records = new ArrayDeque<>();

    void push(UndoJob.Record record) {
        records.push(record);
        int max = GlyphwrightConfig.UNDO_HISTORY.get();
        while (records.size() > max) records.removeLast();
    }

    @Nullable UndoJob.Record pop() {
        return records.poll();
    }
}
