package com.nuvio.tv.ui.screens.player.sift;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Thread-safe set of media-time ranges (microseconds) to mute. Overlapping ranges are merged.
 * Written by the analysis threads, read by the audio output thread for every buffer.
 *
 * Ranges belong to a source key (a subtitle line, a heard word), so a rough guess for a line can
 * be replaced by the exact placement once the audio has been heard, and dropped after a seek.
 */
public final class MuteSchedule {
    private final Map<String, List<long[]>> sources = new HashMap<>();
    /** Ranges kept audible even inside a mute (a word the double-check found was cut off). */
    private final Map<String, long[]> allowed = new HashMap<>();
    private TreeMap<Long, Long> merged = new TreeMap<>();
    private long anonymous = 0;
    private volatile long version = 0;

    /** Adds ranges that are never replaced. */
    public synchronized void add(long startUs, long endUs) {
        if (endUs <= startUs) return;
        List<long[]> one = new ArrayList<>();
        one.add(new long[]{startUs, endUs});
        sources.put("anon:" + (anonymous++), one);
        rebuild();
    }

    /** Sets (replacing) the ranges of one source. */
    public synchronized void set(String key, List<long[]> ranges) {
        List<long[]> copy = new ArrayList<>();
        for (long[] r : ranges) if (r[1] > r[0]) copy.add(new long[]{r[0], r[1]});
        if (copy.isEmpty()) sources.remove(key); else sources.put(key, copy);
        rebuild();
    }

    public synchronized void remove(String key) {
        if (sources.remove(key) != null) rebuild();
    }

    /** Keeps [startUs, endUs) audible even if a mute covers it. */
    public synchronized void allow(String key, long startUs, long endUs) {
        if (endUs <= startUs) return;
        allowed.put(key, new long[]{startUs, endUs});
        rebuild();
    }

    public synchronized boolean has(String key) {
        return sources.containsKey(key);
    }

    private void rebuild() {
        List<long[]> all = new ArrayList<>();
        for (List<long[]> l : sources.values()) all.addAll(l);
        all.sort((a, b) -> Long.compare(a[0], b[0]));
        TreeMap<Long, Long> m = new TreeMap<>();
        long s = 0, e = Long.MIN_VALUE;
        for (long[] r : all) {
            if (e == Long.MIN_VALUE) { s = r[0]; e = r[1]; continue; }
            if (r[0] <= e) e = Math.max(e, r[1]);
            else { m.put(s, e); s = r[0]; e = r[1]; }
        }
        if (e != Long.MIN_VALUE) m.put(s, e);
        for (long[] a : allowed.values()) m = subtract(m, a[0], a[1]);
        merged = m;
        version++;
    }

    private static TreeMap<Long, Long> subtract(TreeMap<Long, Long> in, long from, long to) {
        TreeMap<Long, Long> out = new TreeMap<>();
        for (Map.Entry<Long, Long> r : in.entrySet()) {
            long s = r.getKey(), e = r.getValue();
            if (e <= from || s >= to) { out.put(s, e); continue; }
            if (s < from) out.put(s, from);
            if (e > to) out.put(to, e);
        }
        return out;
    }

    public synchronized boolean isMuted(long timeUs) {
        Map.Entry<Long, Long> e = merged.floorEntry(timeUs);
        return e != null && timeUs < e.getValue();
    }

    /** Muted ranges that overlap [fromUs, toUs), clipped to it. */
    public synchronized List<long[]> overlapping(long fromUs, long toUs) {
        List<long[]> out = new ArrayList<>();
        Map.Entry<Long, Long> first = merged.floorEntry(fromUs);
        Long key = first != null && first.getValue() > fromUs ? first.getKey() : merged.ceilingKey(fromUs);
        while (key != null && key < toUs) {
            long end = merged.get(key);
            if (end > fromUs) out.add(new long[]{Math.max(fromUs, key), Math.min(toUs, end)});
            key = merged.higherKey(key);
        }
        return out;
    }

    public synchronized void clear() {
        sources.clear();
        allowed.clear();
        merged = new TreeMap<>();
        version++;
    }

    public synchronized int size() {
        return merged.size();
    }

    public long version() {
        return version;
    }
}
