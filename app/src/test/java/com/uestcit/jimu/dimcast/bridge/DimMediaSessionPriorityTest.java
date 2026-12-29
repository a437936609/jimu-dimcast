package com.uestcit.jimu.dimcast.bridge;

import static org.junit.Assert.assertEquals;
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

    @Test
    public void sameTrackAsyncCoverLoadPreservesLastLoadedArt() {
        // Same track, onMetadataChanged with unchanged URI & existing cached art -> no clear, no blank flash
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.NONE,
                DimMediaListenerService.decideCoverUpdateAction(
                        true, true, false, true, true, false, true, true));

        // Same track, URI transitions https:// -> content:// with existing art -> load async keeping last art
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.LOAD_URI_KEEP_LAST,
                DimMediaListenerService.decideCoverUpdateAction(
                        true, true, false, true, true, true, true, true));

        // Same track, no loaded art yet -> retry async load keeping state intact
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.LOAD_URI_KEEP_LAST,
                DimMediaListenerService.decideCoverUpdateAction(
                        true, true, false, true, true, false, false, false));

        // Same track, jimu fallback without URI -> keep last art if already loaded, retry if missing
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.NONE,
                DimMediaListenerService.decideCoverUpdateAction(
                        true, true, false, false, true, false, true, true));
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.LOAD_JIMU_FALLBACK_KEEP_LAST,
                DimMediaListenerService.decideCoverUpdateAction(
                        true, true, false, false, true, true, true, true));
    }

    @Test
    public void trackSwitchClearsStaleCoverUnlessInlineBitmapPresent() {
        // Track switch with inline Bitmap -> apply directly without blank frame
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.APPLY_BITMAP,
                DimMediaListenerService.decideCoverUpdateAction(
                        true, false, true, true, true, true, true, true));

        // Track switch with URI only -> clear previous track cover first, then decode async
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.LOAD_URI_CLEAR_OLD,
                DimMediaListenerService.decideCoverUpdateAction(
                        true, false, false, true, true, true, true, true));

        // Track switch for jimu without URI -> clear old cover before /cover fallback
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.LOAD_JIMU_FALLBACK_CLEAR_OLD,
                DimMediaListenerService.decideCoverUpdateAction(
                        true, false, false, false, true, true, true, true));

        // Track switch for non-jimu without URI or Bitmap -> clear old cover
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.CLEAR_OLD,
                DimMediaListenerService.decideCoverUpdateAction(
                        true, false, false, false, false, true, true, true));

        // Metadata cleared -> clear only on signature change
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.CLEAR_OLD,
                DimMediaListenerService.decideCoverUpdateAction(
                        false, false, false, false, true, true, true, true));
        assertEquals(
                DimMediaListenerService.CoverUpdateAction.NONE,
                DimMediaListenerService.decideCoverUpdateAction(
                        false, false, false, false, true, false, false, false));
    }
}
