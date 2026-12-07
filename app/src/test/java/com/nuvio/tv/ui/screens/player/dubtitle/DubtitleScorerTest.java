package com.nuvio.tv.ui.screens.player.dubtitle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class DubtitleScorerTest {
    static final String[] DUB = {
        "Listen up, everyone, the captain wants the ship ready by dawn",
        "We sail north past the frozen islands and nobody turns back",
        "If the storm catches us out there we lose everything we built",
        "Then we had better move faster than the storm does",
        "Grab the ropes, tie down the cargo, and check the lanterns twice",
        "Somebody find my brother, he was supposed to be on deck already",
    };
    static final String[] TRANSLATED = {
        "Attention, all of you, our commander needs the vessel prepared before sunrise",
        "We head toward the icy isles in the north and none of us retreats",
        "Should the tempest find us there, all our work would be gone",
        "So we must travel quicker than that tempest",
        "Take hold of the lines, secure the freight, inspect each lamp again",
        "Has anyone seen my sibling, he ought to be up top by now",
    };

    static List<DubtitleScorer.Word> cues(String[] lines, long shiftMs) {
        List<DubtitleScorer.Word> out = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            long start = 10_000L + i * 4_000L + shiftMs;
            DubtitleScorer.cueWords(start, start + 3_500L, lines[i], out);
        }
        return out;
    }

    @Test
    public void dubtitleScoresHighAndFindsItsOffset() {
        List<DubtitleScorer.Word> heard = cues(DUB, 0);
        DubtitleScorer.Score dub = DubtitleScorer.score(heard, cues(DUB, -2_000L));
        DubtitleScorer.Score tr = DubtitleScorer.score(heard, cues(TRANSLATED, 0));
        assertTrue("dub " + dub, dub.percent >= 85);
        assertEquals(2_000L, dub.offsetMs, 300L);
        assertTrue("translated " + tr, tr.percent <= 35);
    }
}
