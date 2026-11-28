package io.github.mario2712.dropcrate.data.dropbox

import android.app.Application
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class DropboxUrisTest {

    @Test
    fun `uri roundtrip and cache key`() {
        val uri = DropboxUris.create("id:AbC123", "5f0a")
        assertEquals(DropboxUris.SCHEME, uri.scheme)
        assertEquals("id:AbC123", DropboxUris.idOf(uri))
        assertEquals("dbx:id:AbC123:5f0a", DropboxUris.cacheKey(uri))
    }

    @Test
    fun `new revision gives new cache key`() {
        assertNotEquals(
            DropboxUris.cacheKey(DropboxUris.create("id:x", "1")),
            DropboxUris.cacheKey(DropboxUris.create("id:x", "2")),
        )
    }

    @Test
    fun `local uris are not dropbox uris`() {
        val file = Uri.parse("file:///storage/emulated/0/Musik/a.mp3")
        assertNull(DropboxUris.idOf(file))
        assertNull(DropboxUris.cacheKey(file))
    }
}
