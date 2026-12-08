package io.github.polarfox0317.sikboonge

import org.junit.Assert.*
import org.junit.Test

class MediaControllerTrustPolicyTest {
    @Test fun ownUidAndPlatformTrustedControllersAreAllowed() {
        assertTrue(MediaControlPolicy.canControlPlayback(10_092, 10_092, trusted = false))
        assertTrue(MediaControlPolicy.canControlPlayback(1_000, 10_092, trusted = true))
        assertTrue(MediaControlPolicy.canControlPlayback(10_093, 10_092, trusted = true))
    }

    @Test fun unknownLegacyUidStillRequiresPlatformTrust() {
        assertTrue(MediaControlPolicy.canControlPlayback(-1, 10_092, trusted = true))
        assertFalse(MediaControlPolicy.canControlPlayback(-1, 10_092, trusted = false))
        assertFalse(MediaControlPolicy.canControlPlayback(10_093, 10_092, trusted = false))
    }
}
