package com.uestcit.jimu.dimcast.bridge;

import static org.junit.Assert.assertTrue;

import android.media.session.PlaybackState;
import org.junit.Test;

public class DimMediaSessionPriorityTest {

    @Test
    public void playingOutranksTransitioningOutranksPausedOutranksStoppedOutranksNone() {
        int playing = DimMediaListenerService.sessionStateRank(PlaybackState.STATE_PLAYING);
        int buffering = DimMediaListenerService.sessionStateRank(PlaybackState.STATE_BUFFERING);
        int paused = DimMediaListenerService.sessionStateRank(PlaybackState.STATE_PAUSED);
        int stopped = DimMediaListenerService.sessionStateRank(PlaybackState.STATE_STOPPED);
        int none = DimMediaListenerService.sessionStateRank(PlaybackState.STATE_NONE);
        int error = DimMediaListenerService.sessionStateRank(PlaybackState.STATE_ERROR);

        assertTrue(playing > buffering);
        assertTrue(buffering > paused);
        assertTrue(paused > stopped);
        assertTrue(stopped > none);
        assertTrue(none == error);
    }
}
