package com.nuvio.tv.ui.screens.player.cleanstream;

/** A word the speech recogniser heard, on the media timeline (microseconds). */
public final class HeardWord {
    public final long startUs;
    public final long endUs;
    public final String text;

    public HeardWord(long startUs, long endUs, String text) {
        this.startUs = startUs;
        this.endUs = endUs;
        this.text = text;
    }

    @Override
    public String toString() {
        return text + "@" + startUs / 1000 + "-" + endUs / 1000;
    }
}
