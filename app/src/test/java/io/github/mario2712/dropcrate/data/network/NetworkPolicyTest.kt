package io.github.mario2712.dropcrate.data.network

import io.github.mario2712.dropcrate.ui.screens.nextDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPolicyTest {

    private val d = NetworkPolicy.DEFAULT

    @Test
    fun `defaults follow the agreed matrix`() {
        NetAction.entries.forEach { a ->
            assertEquals(Decision.ALLOW, d.decide(NetworkClass.WIFI, a))
            assertEquals(Decision.ALLOW, d.decide(NetworkClass.MOBILE, a))
            assertEquals(Decision.DENY, d.decide(NetworkClass.ROAMING, a))
            assertEquals(Decision.DENY, d.decide(NetworkClass.OFFLINE, a))
            assertEquals(if (a == NetAction.STREAM) Decision.ASK else Decision.ALLOW, d.decide(NetworkClass.METERED_WIFI, a))
        }
    }

    @Test
    fun `offline is always denied even if configured`() {
        val p = d.with(NetworkClass.OFFLINE, NetAction.STREAM, Decision.ALLOW)
        assertEquals(Decision.DENY, p.decide(NetworkClass.OFFLINE, NetAction.STREAM))
    }

    @Test
    fun `encode and decode round trip`() {
        val p = d.with(NetworkClass.MOBILE, NetAction.STREAM, Decision.DENY).with(NetworkClass.ROAMING, NetAction.LOOKUP, Decision.ALLOW)
        assertEquals(p, NetworkPolicy.decode(p.encode()))
    }

    @Test
    fun `decode ignores garbage and keeps defaults`() {
        val p = NetworkPolicy.decode("FOO.BAR=ALLOW;WIFI.STREAM=MAYBE;;MOBILE.SYNC=DENY;x")
        assertEquals(Decision.DENY, p.decide(NetworkClass.MOBILE, NetAction.SYNC))
        assertEquals(Decision.ALLOW, p.decide(NetworkClass.WIFI, NetAction.STREAM))
        assertEquals(d, NetworkPolicy.decode(null))
        assertEquals(d, NetworkPolicy.decode(""))
    }

    @Test
    fun `wifi with dropbox mode allows everything`() {
        val p = NetPermissions.evaluate(NetworkClass.WIFI, d, SourceMode.LOCAL_AND_DROPBOX, false)
        assertTrue(p.canStream && p.canPrefetch && p.canDownload && p.canSync && p.canUpload && p.canLookup)
        assertFalse(p.streamNeedsConfirmation)
    }

    @Test
    fun `hotspot asks before streaming`() {
        val before = NetPermissions.evaluate(NetworkClass.METERED_WIFI, d, SourceMode.LOCAL_AND_DROPBOX, false)
        assertFalse(before.canStream)
        assertFalse(before.canPrefetch)
        assertTrue(before.streamNeedsConfirmation)
        assertTrue(before.canSync)
        val after = NetPermissions.evaluate(NetworkClass.METERED_WIFI, d, SourceMode.LOCAL_AND_DROPBOX, true)
        assertTrue(after.canStream)
        assertTrue(after.canPrefetch)
        assertFalse(after.streamNeedsConfirmation)
    }

    @Test
    fun `roaming allows nothing`() {
        val p = NetPermissions.evaluate(NetworkClass.ROAMING, d, SourceMode.LOCAL_AND_DROPBOX, true)
        assertFalse(p.canStream || p.canPrefetch || p.canDownload || p.canSync || p.canUpload || p.canLookup)
    }

    @Test
    fun `local only mode disables all dropbox actions but not lookup`() {
        val p = NetPermissions.evaluate(NetworkClass.WIFI, d, SourceMode.LOCAL_ONLY, false)
        assertFalse(p.canStream || p.canPrefetch || p.canDownload || p.canSync || p.canUpload || p.streamNeedsConfirmation)
        assertTrue(p.canLookup)
    }

    @Test
    fun `cache mode syncs but never streams`() {
        val p = NetPermissions.evaluate(NetworkClass.WIFI, d, SourceMode.LOCAL_AND_CACHE, false)
        assertFalse(p.canStream)
        assertFalse(p.canPrefetch)
        assertTrue(p.canSync && p.canDownload && p.canUpload)
    }

    @Test
    fun `playability`() {
        val wifi = NetPermissions.evaluate(NetworkClass.WIFI, d, SourceMode.LOCAL_AND_DROPBOX, false)
        val roaming = NetPermissions.evaluate(NetworkClass.ROAMING, d, SourceMode.LOCAL_AND_DROPBOX, false)
        val cacheMode = NetPermissions.evaluate(NetworkClass.WIFI, d, SourceMode.LOCAL_AND_CACHE, false)
        val localOnly = NetPermissions.evaluate(NetworkClass.WIFI, d, SourceMode.LOCAL_ONLY, false)
        // lokal: immer
        listOf(wifi, roaming, cacheMode, localOnly).forEach { assertTrue(it.canPlay(hasLocal = true, hasDropbox = false, cached = false)) }
        // nur Dropbox, nicht im Cache
        assertTrue(wifi.canPlay(false, true, false))
        assertFalse(roaming.canPlay(false, true, false))
        assertFalse(cacheMode.canPlay(false, true, false))
        // nur Dropbox, im Cache
        assertTrue(roaming.canPlay(false, true, true))
        assertTrue(cacheMode.canPlay(false, true, true))
        assertFalse(localOnly.canPlay(false, true, true))
        // gar keine Datei
        assertFalse(wifi.canPlay(false, false, true))
    }

    @Test
    fun `classifier`() {
        assertEquals(NetworkClass.OFFLINE, NetworkClassifier.classify(false, true, false, true, true))
        assertEquals(NetworkClass.WIFI, NetworkClassifier.classify(true, true, false, true, true))
        assertEquals(NetworkClass.METERED_WIFI, NetworkClassifier.classify(true, true, false, false, true))
        assertEquals(NetworkClass.MOBILE, NetworkClassifier.classify(true, false, true, false, true))
        assertEquals(NetworkClass.ROAMING, NetworkClassifier.classify(true, false, true, false, false))
        // WLAN meldet „roaming“ nie relevant
        assertEquals(NetworkClass.WIFI, NetworkClassifier.classify(true, true, false, true, false))
    }

    @Test
    fun `tapping cycles decisions, ask only for streaming`() {
        assertEquals(Decision.ASK, nextDecision(NetAction.STREAM, Decision.ALLOW))
        assertEquals(Decision.DENY, nextDecision(NetAction.STREAM, Decision.ASK))
        assertEquals(Decision.ALLOW, nextDecision(NetAction.STREAM, Decision.DENY))
        assertEquals(Decision.DENY, nextDecision(NetAction.SYNC, Decision.ALLOW))
        assertEquals(Decision.ALLOW, nextDecision(NetAction.SYNC, Decision.DENY))
    }
}
