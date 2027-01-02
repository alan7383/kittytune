package com.alananasss.kittytune

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import com.alananasss.kittytune.data.BurstLoadControl
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BurstLoadControlTest {
    private val control = BurstLoadControl().also { it.onPrepared(PlayerId.UNSET) }

    private val song = SinglePeriodTimeline(330_000_000L, true, false, false, null, MediaItem.EMPTY)

    private fun fetches(atSeconds: Int, aheadSeconds: Int) = control.shouldContinueLoading(
        LoadControl.Parameters(
            PlayerId.UNSET, song, MediaSource.MediaPeriodId(song.getUidOfPeriod(0)),
            atSeconds * 1_000_000L, aheadSeconds * 1_000_000L, 1f, true, false, 0L, 0L,
        )
    )

    @Test fun `a song just started gets a minute`() {
        assertTrue(fetches(0, 0)); assertTrue(fetches(1, 59)); assertFalse(fetches(1, 60))
    }

    @Test fun `once listened to it is fetched in one go and then left alone`() {
        assertTrue(fetches(0, 10)); assertFalse(fetches(5, 60))
        assertTrue(fetches(31, 40)); assertTrue(fetches(32, 290)); assertFalse(fetches(33, 300))
        assertFalse(fetches(200, 130)); assertFalse(fetches(270, 51))
        assertTrue(fetches(290, 49)); assertTrue(fetches(291, 200))
    }
}
