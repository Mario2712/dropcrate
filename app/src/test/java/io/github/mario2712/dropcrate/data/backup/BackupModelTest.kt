package io.github.mario2712.dropcrate.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupModelTest {

    private val full = BackupData(
        manifest = BackupManifest(1, "0.6", "release", 1_700_000_000_000, BackupArea.entries.toSet()),
        settings = mapOf("lib.maxQueues" to "5", "net.policy" to "WIFI.STREAM=ALLOW", "folderSort.Rock/AC\u001FDC" to "NAME"),
        songs = listOf(
            SongRef("s1", "s1", "fp1", "mk1", listOf("Rock/Björk – \"Jóga\".mp3"), "Jóga", "Björk"),
            SongRef("s2", null, null, null, emptyList(), null, null),
        ),
        states = listOf(StateB("s1", true, 10, 5, 1, 99), StateB("s2", false, null, 0, 3, null)),
        playlists = listOf(PlaylistB("Mix", 1, 2, listOf("s1", "s2", "s1"))),
        queues = listOf(QueueB("Album", "ALBUM", "7", 1, 1234, true, "QUEUE", 55, 0, listOf(QueueEntryB("s2", 1), QueueEntryB("s1", 0)))),
        history = listOf(EventB("s1", 100, 200, true, false)),
    )

    @Test
    fun `round trip keeps everything`() {
        assertEquals(full, BackupCodec.decode(BackupCodec.encode(full)))
    }

    @Test
    fun `unselected areas are not written`() {
        val partial = full.copy(manifest = full.manifest.copy(areas = setOf(BackupArea.PLAYLISTS)))
        val files = BackupCodec.encode(partial)
        assertTrue(BackupCodec.PLAYLISTS in files)
        assertFalse(BackupCodec.SETTINGS in files)
        assertFalse(BackupCodec.QUEUES in files)
        assertFalse(BackupCodec.HISTORY in files)
        val back = BackupCodec.decode(files)
        assertEquals(emptyMap<String, String>(), back.settings)
        assertEquals(full.playlists, back.playlists)
    }

    @Test
    fun `missing manifest or newer schema is rejected`() {
        try { BackupCodec.decode(mapOf("songs.json" to "{}")); fail() } catch (_: BackupCodec.InvalidBackupException) {}
        try {
            BackupCodec.decode(mapOf("manifest.json" to "{\"schemaVersion\":99,\"areas\":[]}")); fail()
        } catch (_: BackupCodec.InvalidBackupException) {}
        try { BackupCodec.decode(mapOf("manifest.json" to "kaputt")); fail() } catch (_: BackupCodec.InvalidBackupException) {}
    }

    @Test
    fun `unknown areas and fields are ignored`() {
        val d = BackupCodec.decode(mapOf("manifest.json" to "{\"schemaVersion\":1,\"areas\":[\"PLAYLISTS\",\"FUTURE\"],\"extra\":1}"))
        assertEquals(setOf(BackupArea.PLAYLISTS), d.manifest.areas)
    }

    // ---------- Zuordnung ----------

    private val local = listOf(
        LocalSong("L1", "s1", "fpA", "mkA", listOf("A/a.mp3")),
        LocalSong("L2", null, "fp2", "mk2", listOf("B/b.mp3")),
        LocalSong("L3", null, null, "dup", listOf("C/c.mp3")),
        LocalSong("L4", null, null, "dup", listOf("D/d.mp3")),
    )
    private val matcher = SongMatcher(local)

    private fun ref(id: String, dc: String? = null, fp: String? = null, mk: String? = null, paths: List<String> = emptyList()) =
        SongRef(id, dc, fp, mk, paths, null, null)

    @Test
    fun `same id wins`() = assertEquals("L2", matcher.match(ref("L2", fp = "fpA")))

    @Test
    fun `dropcrate id from tag matches across installations`() {
        assertEquals("L1", matcher.match(ref("s1")))
        assertEquals("L1", matcher.match(ref("other", dc = "s1")))
    }

    @Test
    fun `fingerprint then unique metadata key then path`() {
        assertEquals("L2", matcher.match(ref("x", fp = "fp2")))
        assertEquals("L2", matcher.match(ref("x", mk = "mk2")))
        assertNull(matcher.match(ref("x", mk = "dup")))
        assertEquals("L4", matcher.match(ref("x", mk = "dup", paths = listOf("d/D.MP3"))))
        assertNull(matcher.match(ref("x", paths = listOf("nope.mp3"))))
    }

    // ---------- Zusammenführen ----------

    @Test
    fun `merge state unions favorites and keeps maxima`() {
        val m = BackupMerge.state(StateB("L", false, null, 3, 5, 100), StateB("L", true, 50, 7, 1, 80), ImportMode.MERGE)
        assertEquals(StateB("L", true, 50, 7, 5, 100), m)
        val both = BackupMerge.state(StateB("L", true, 20, 0, 0, null), StateB("L", true, 50, 0, 0, null), ImportMode.MERGE)
        assertEquals(20L, both.favoritedAt)
    }

    @Test
    fun `replace state takes backup values`() {
        val m = BackupMerge.state(StateB("L", true, 20, 9, 9, 9), StateB("L", false, null, 1, 0, null), ImportMode.REPLACE)
        assertEquals(StateB("L", false, null, 1, 0, null), m)
    }

    @Test
    fun `playlist merge appends new entries at the end`() {
        assertEquals(listOf("a", "b", "c", "d"), BackupMerge.playlist(listOf("a", "b", "c"), listOf("d", "b", "a", "d"), ImportMode.MERGE))
        assertEquals(listOf("d", "b"), BackupMerge.playlist(listOf("a"), listOf("d", "b"), ImportMode.REPLACE))
    }

    @Test
    fun `album infos survive encode and decode`() {
        val data = BackupData(
            manifest = BackupManifest(BackupCodec.SCHEMA_VERSION, "1.9", "debug", 1L, setOf(BackupArea.SETTINGS)),
            albumInfos = listOf(AlbumInfoB("Hits", "Billy Talent", 2014, "AAEC", 2), AlbumInfoB("X", "", null, null)),
        )
        assertEquals(data.albumInfos, BackupCodec.decode(BackupCodec.encode(data)).albumInfos)
    }
}
