package io.github.mario2712.dropcrate.data.tagedit

import io.github.mario2712.dropcrate.data.db.OutboxState
import io.github.mario2712.dropcrate.data.db.TagOutboxEntity
import io.github.mario2712.dropcrate.data.tags.TagField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutboxModelTest {

    private fun entry(
        fields: Map<TagField, String> = emptyMap(),
        rev: String? = "r1",
        fromLocal: Boolean = false,
        cover: String? = null,
        state: OutboxState = OutboxState.PENDING,
        overwrite: Boolean = false,
    ) = TagOutboxEntity(
        songId = "s", dropboxId = "id:1", relativePath = "A/b.mp3", baseRev = rev, fromLocal = fromLocal,
        fieldsJson = OutboxModel.encodeFields(fields), cover = cover, overwrite = overwrite, state = state, error = null, updatedAt = 1,
    )

    @Test
    fun `fields round trip including special characters`() {
        val f = mapOf(TagField.TITLE to "Björk \"Jóga\"\n2", TagField.ARTIST to "AC/DC; Queen", TagField.LYRICS to "")
        assertEquals(f, OutboxModel.decodeFields(OutboxModel.encodeFields(f)))
    }

    @Test
    fun `decode tolerates garbage and unknown fields`() {
        assertEquals(emptyMap<TagField, String>(), OutboxModel.decodeFields("not json"))
        assertEquals(mapOf(TagField.ALBUM to "X"), OutboxModel.decodeFields("{\"ALBUM\":\"X\",\"NOPE\":\"y\"}"))
    }

    @Test
    fun `merge without existing returns new`() {
        val n = entry(mapOf(TagField.TITLE to "A"))
        assertEquals(n, OutboxModel.merge(null, n))
    }

    @Test
    fun `merge keeps original base revision and newer values win`() {
        val old = entry(mapOf(TagField.TITLE to "Alt", TagField.ALBUM to "Album"), rev = "r1", cover = "SET")
        val new = entry(mapOf(TagField.TITLE to "Neu"), rev = "r2")
        val m = OutboxModel.merge(old, new)
        assertEquals("r1", m.baseRev)
        assertEquals(mapOf(TagField.TITLE to "Neu", TagField.ALBUM to "Album"), OutboxModel.decodeFields(m.fieldsJson))
        assertEquals("SET", m.cover)
        assertEquals(OutboxState.PENDING, m.state)
    }

    @Test
    fun `newer cover change replaces older`() {
        val m = OutboxModel.merge(entry(cover = "SET"), entry(cover = "REMOVE"))
        assertEquals("REMOVE", m.cover)
    }

    @Test
    fun `local upload wins once any edit had a local copy`() {
        assertTrue(OutboxModel.merge(entry(fromLocal = true), entry(fromLocal = false)).fromLocal)
        assertTrue(OutboxModel.merge(entry(fromLocal = false), entry(fromLocal = true)).fromLocal)
    }

    @Test
    fun `a new edit after a conflict needs a fresh decision`() {
        val m = OutboxModel.merge(entry(state = OutboxState.CONFLICT, overwrite = true), entry())
        assertFalse(m.overwrite)
        assertNull(m.error)
        assertEquals(OutboxState.PENDING, m.state)
    }
}
