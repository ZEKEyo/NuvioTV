package com.nuvio.tv.ui.screens.player.cleanstream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Clean Stream decision logic, free of Android so it can be tested on its own.
 *
 * Inputs: the selected subtitle's lines when they are known ahead (addon subtitles), words heard
 * by the speech recogniser ahead of playback, the playhead, and the line currently on screen.
 * Output: {@link #schedule}, the media-time ranges to mute, plus a "mute this line now" answer for
 * lines that are only known once they appear (built-in subtitles).
 *
 * Modes:
 *  - listening off: lines with swears are muted whole (or just the addon's marked span).
 *  - listening, guided: only speech around lines with swears is transcribed; each swear is placed
 *    by aligning the line's words with the heard words ({@link WordLocator}).
 *  - listening, everything: all speech is transcribed and every heard swear is muted, even ones
 *    the subtitles leave out; lines are still used to place swears the recogniser mishears.
 */
public final class CleanStreamEngine {
    public final MuteSchedule schedule = new MuteSchedule();

    private final Object lock = new Object();
    private volatile ProfanityMatcher matcher = ProfanityMatcher.standard();
    private volatile boolean listening = true;
    private volatile boolean listenAll = false;
    private volatile long padUs = 120_000L;

    private List<CleanCue> flagged = Collections.emptyList();
    private boolean[] resolved = new boolean[0];
    private boolean cuesKnown = false;
    private final TreeMap<Long, HeardWord> heard = new TreeMap<>();

    private int located, fallbacks, heardSwears;

    /** Decide this long before a line starts, at the latest. */
    static final long DECISION_LEAD_US = 450_000L;
    static final long LINE_PAD_US = 100_000L;
    static final long KEEP_HEARD_US = 60_000_000L;

    public void setOptions(ProfanityMatcher matcher, boolean listening, boolean listenAll, long padMs) {
        this.matcher = matcher;
        this.listening = listening;
        this.listenAll = listenAll;
        this.padUs = Math.max(0, padMs) * 1000L;
    }

    public ProfanityMatcher matcher() {
        return matcher;
    }

    /** The selected subtitle's lines are known in advance (null: not known, e.g. built-in subtitles). */
    public void setCues(List<CleanCue> cues) {
        synchronized (lock) {
            if (cues == null) {
                cuesKnown = false;
                flagged = Collections.emptyList();
                resolved = new boolean[0];
                return;
            }
            List<CleanCue> f = new ArrayList<>();
            for (CleanCue c : cues) if (matcher.contains(c.text) || !c.markerSpans.isEmpty()) f.add(c);
            flagged = f;
            resolved = new boolean[f.size()];
            cuesKnown = true;
        }
    }

    public boolean cuesKnown() {
        synchronized (lock) {
            return cuesKnown;
        }
    }

    /** Whether speech in [startUs, endUs] should be transcribed. */
    public boolean wantsSpeech(long startUs, long endUs) {
        if (!listening) return false;
        synchronized (lock) {
            if (listenAll || !cuesKnown) return true;
            for (int i = 0; i < flagged.size(); i++) {
                CleanCue c = flagged.get(i);
                if (!resolved[i] && c.startUs - 1_500_000L < endUs && c.endUs + 1_500_000L > startUs) return true;
            }
            return false;
        }
    }

    /** Words heard in one speech segment. Heard swears are muted directly; lines nearby are retried. */
    public void onHeard(List<HeardWord> words) {
        if (words.isEmpty()) return;
        long last = Long.MIN_VALUE;
        synchronized (lock) {
            for (HeardWord w : words) {
                heard.put(w.startUs, w);
                last = Math.max(last, w.endUs);
                if (matcher.isSwearWord(w.text)) {
                    schedule.add(w.startUs - padUs, w.endUs + padUs);
                    heardSwears++;
                }
            }
            // A flagged line is ready once speech after it has been heard.
            for (int i = 0; i < flagged.size(); i++) {
                CleanCue c = flagged.get(i);
                if (!resolved[i] && c.endUs < last) resolve(i, false);
            }
        }
    }

    /** Called often with the playhead: lines about to start get decided, using a fallback if needed. */
    public void tick(long playheadUs) {
        synchronized (lock) {
            for (int i = 0; i < flagged.size(); i++) {
                if (resolved[i]) continue;
                CleanCue c = flagged.get(i);
                if (c.endUs < playheadUs) { resolved[i] = true; continue; }
                if (c.startUs - playheadUs <= DECISION_LEAD_US) resolve(i, true);
            }
            Long cut = heard.lowerKey(playheadUs - KEEP_HEARD_US);
            if (cut != null) heard.headMap(cut, true).clear();
        }
    }

    /** After a seek, lines ahead are decided again from fresh audio. */
    public void onSeek(long playheadUs) {
        synchronized (lock) {
            for (int i = 0; i < flagged.size(); i++) {
                if (flagged.get(i).endUs >= playheadUs) resolved[i] = false;
            }
        }
    }

    private void resolve(int i, boolean force) {
        CleanCue c = flagged.get(i);
        if (listening) {
            List<long[]> spans = WordLocator.locate(c.text, c.startUs, c.endUs, heardList(), matcher);
            if (spans != null && !spans.isEmpty()) {
                for (long[] s : spans) schedule.add(s[0] - padUs, s[1] + padUs);
                resolved[i] = true;
                located++;
                return;
            }
        }
        if (!force) return;
        if (!c.markerSpans.isEmpty()) {
            for (long[] s : c.markerSpans) schedule.add(s[0], s[1]);
        } else {
            schedule.add(c.startUs - LINE_PAD_US, c.endUs + LINE_PAD_US);
        }
        resolved[i] = true;
        fallbacks++;
    }

    private List<HeardWord> heardList() {
        return new ArrayList<>(heard.values());
    }

    /**
     * A line just appeared on screen and its lines were not known ahead (built-in subtitles).
     * @return true when the whole line should be muted until it changes (the swear could not be placed)
     */
    public boolean onVisibleLine(String text, long playheadUs) {
        if (text == null || text.isEmpty()) return false;
        boolean marked = text.indexOf(ProfanityMatcher.MUTE_MARK) >= 0;
        String plain = text.replace(String.valueOf(ProfanityMatcher.MUTE_MARK), "");
        synchronized (lock) {
            if (cuesKnown) return marked && !listening; // handled ahead; only the old marker behaviour remains
            if (!matcher.contains(plain)) return marked;
            if (listening) {
                List<long[]> spans = WordLocator.locate(plain, playheadUs - 300_000L, Long.MIN_VALUE, heardList(), matcher);
                if (spans != null && !spans.isEmpty()) {
                    boolean anyAhead = false;
                    for (long[] s : spans) {
                        schedule.add(s[0] - padUs, s[1] + padUs);
                        anyAhead |= s[1] + padUs > playheadUs;
                    }
                    located++;
                    if (anyAhead) return false;
                }
            }
            fallbacks++;
            return true;
        }
    }

    /** Short status for the player's diagnostics. */
    public String stats() {
        synchronized (lock) {
            return "located=" + located + " fallback=" + fallbacks + " heardSwears=" + heardSwears
                + " flagged=" + flagged.size() + " heard=" + heard.size() + " mutes=" + schedule.size();
        }
    }

    public void reset() {
        synchronized (lock) {
            heard.clear();
            schedule.clear();
            flagged = Collections.emptyList();
            resolved = new boolean[0];
            cuesKnown = false;
            located = fallbacks = heardSwears = 0;
        }
    }

    /** Words heard between two times (for tests and diagnostics). */
    public List<HeardWord> heardBetween(long fromUs, long toUs) {
        synchronized (lock) {
            List<HeardWord> out = new ArrayList<>();
            for (Map.Entry<Long, HeardWord> e : heard.subMap(fromUs, true, toUs, true).entrySet()) out.add(e.getValue());
            return out;
        }
    }
}
