package com.nuvio.tv.ui.screens.player.cleanstream;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Thread-safe set of media-time ranges (microseconds) to mute. Overlapping ranges are merged.
 * Written by the analysis threads, read by the audio output thread for every buffer.
 */
public final class MuteSchedule {
    private final TreeMap<Long, Long> ranges = new TreeMap<>();
    private volatile long version = 0;

    public synchronized void add(long startUs, long endUs) {
        if (endUs <= startUs) return;
        Map.Entry<Long, Long> before = ranges.floorEntry(startUs);
        if (before != null && before.getValue() >= startUs) {
            startUs = before.getKey();
            endUs = Math.max(endUs, before.getValue());
        }
        Map.Entry<Long, Long> next = ranges.ceilingEntry(startUs);
        while (next != null && next.getKey() <= endUs) {
            endUs = Math.max(endUs, next.getValue());
            ranges.remove(next.getKey());
            next = ranges.ceilingEntry(startUs);
        }
        ranges.put(startUs, endUs);
        version++;
    }

    public synchronized boolean isMuted(long timeUs) {
        Map.Entry<Long, Long> e = ranges.floorEntry(timeUs);
        return e != null && timeUs < e.getValue();
    }

    /** Muted ranges that overlap [fromUs, toUs), clipped to it. */
    public synchronized List<long[]> overlapping(long fromUs, long toUs) {
        List<long[]> out = new ArrayList<>();
        Map.Entry<Long, Long> first = ranges.floorEntry(fromUs);
        Long key = first != null && first.getValue() > fromUs ? first.getKey() : ranges.ceilingKey(fromUs);
        while (key != null && key < toUs) {
            long end = ranges.get(key);
            if (end > fromUs) out.add(new long[]{Math.max(fromUs, key), Math.min(toUs, end)});
            key = ranges.higherKey(key);
        }
        return out;
    }

    public synchronized void clear() {
        ranges.clear();
        version++;
    }

    public synchronized int size() {
        return ranges.size();
    }

    public long version() {
        return version;
    }
}
