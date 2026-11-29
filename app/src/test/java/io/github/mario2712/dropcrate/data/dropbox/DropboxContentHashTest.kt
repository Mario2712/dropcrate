package io.github.mario2712.dropcrate.data.dropbox

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

class DropboxContentHashTest {

    private fun data(n: Int) = ByteArray(n) { (it % 251).toByte() }

    /** Liefert pro read() höchstens [chunk] Bytes – prüft, dass Blöcke korrekt aufgefüllt werden. */
    private class Trickle(private val inner: InputStream, private val chunk: Int) : InputStream() {
        override fun read(): Int = inner.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = inner.read(b, off, minOf(len, chunk))
    }

    @Test
    fun `known vectors including block boundaries`() {
        val expected = mapOf(
            0 to "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            10 to "31db1cf62c6a2f0791fa3b4f7e3134f63d22e80836a8e18d0358670b5b9ed487",
            4 * 1024 * 1024 to "b9654428408015906b44a00935b70af33830aa344b780b0eabd535a133150d04",
            4 * 1024 * 1024 + 1 to "4a6cc0a344febaa07772e7c974834b2fb1d24594d4ba15f27c97a54699709f44",
            9 * 1024 * 1024 to "a9aa14f788a027eba2f37a2a5344ce86e1371071f6959953374165125d07b19a",
        )
        expected.forEach { (n, hash) -> assertEquals("n=$n", hash, DropboxContentHash.of(ByteArrayInputStream(data(n)))) }
    }

    @Test
    fun `short reads give the same hash`() {
        val bytes = data(9 * 1024 * 1024)
        assertEquals(
            DropboxContentHash.of(ByteArrayInputStream(bytes)),
            DropboxContentHash.of(Trickle(ByteArrayInputStream(bytes), 100_000)),
        )
    }

    @Test
    fun `api arg escapes non ascii and quotes`() {
        assertEquals(
            "{\"path\":\"/Musik/Bj\\u00f6rk \\\"x\\\".mp3\",\"mode\":\"add\",\"autorename\":false}",
            DropboxApiArg.of("path" to "/Musik/Björk \"x\".mp3", "mode" to "add", "autorename" to false),
        )
        assertEquals("a\\\\b\\u000a", DropboxApiArg.escape("a\\b\n"))
        assertEquals(
            "{\"mode\":{\".tag\":\"update\",\"update\":\"015f\"},\"strict_conflict\":true}",
            DropboxApiArg.of("mode" to DropboxApiArg.Raw("{\".tag\":\"update\",\"update\":\"015f\"}"), "strict_conflict" to true),
        )
    }
}
