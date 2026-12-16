package com.bibiagent.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/*
 * Perpetual 18-row queue for the Bilibili grid feed.
 * The queue is logically three groups of six rows (36 videos). Rows that have
 * scrolled far above the current screen are unloaded from the head and the same
 * number of rows are appended from the smart pending buffer.
 */
final class GridFeedBuffer {
    static final int GROUP_COUNT = 3;
    static final int GROUP_ROWS = 6;
    static final int QUEUE_ROWS = GROUP_COUNT * GROUP_ROWS; // 18 rows
    static final int ROWS_AFTER_FOCUS = 9;
    static final int PENDING_TARGET_ROWS = 10; // one API page is 20 videos = 10 rows

    private final ArrayList<VideoItem> active = new ArrayList<>();
    private final ArrayList<VideoItem> pending = new ArrayList<>();

    void clear() {
        this.active.clear();
        this.pending.clear();
    }

    int activeRowCount() {
        return this.active.size() / 2;
    }

    int activeItemCount() {
        return this.active.size();
    }

    int pendingRowCount() {
        return this.pending.size() / 2;
    }

    boolean hasPendingItems() {
        return !this.pending.isEmpty();
    }

    void enqueueItems(List<VideoItem> items) {
        if (items != null && !items.isEmpty()) {
            this.pending.addAll(items);
        }
    }

    List<VideoItem> snapshot() {
        return new ArrayList<>(this.active);
    }

    List<VideoItem> appendPendingRows(int rows) {
        if (rows <= 0) {
            return Collections.emptyList();
        }
        int availableRows = this.pending.size() / 2;
        int takeRows = Math.min(rows, availableRows);
        if (takeRows <= 0) {
            return Collections.emptyList();
        }
        int count = takeRows * 2;
        List<VideoItem> appended = new ArrayList<>(this.pending.subList(0, count));
        this.pending.subList(0, count).clear();
        this.active.addAll(appended);
        return appended;
    }

    boolean removeFirstRows(int rows) {
        if (rows <= 0) {
            return false;
        }
        int count = Math.min(this.active.size(), rows * 2);
        if (count <= 0) {
            return false;
        }
        this.active.subList(0, count).clear();
        return true;
    }
}
