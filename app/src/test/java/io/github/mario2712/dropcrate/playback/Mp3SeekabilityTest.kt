package io.github.mario2712.dropcrate.playback

import android.app.Application
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp3.Mp3Extractor
import io.github.mario2712.dropcrate.data.tags.TestAudio
import io.github.mario2712.dropcrate.data.tags.TestAudio.Frame
import io.github.mario2712.dropcrate.data.tags.TestAudio.textFrameData
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Nachbau einer gemeldeten Datei: CBR 128 kbit/s ohne Xing/Info/VBRI-Kopf, großes Cover (APIC) im ID3v2.3-Tag,
 * MP3Gain-APE-Tag am Ende. Prüft, ob Media3 sie mit der App-Konfiguration als spulbar erkennt – auch wenn die
 * Dateigröße unbekannt ist (Dropbox-Stream). Ohne „ConstantBitrateSeekingAlways“ war sie dort nicht spulbar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class Mp3SeekabilityTest {

    private fun file(): ByteArray {
        val apic = ByteArray(34_000) { (it % 251).toByte() }
        val tag = TestAudio.tag(3, listOf(Frame("TIT2", textFrameData(1, "A.D.D.")), Frame("APIC", byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + apic)))
        val frameHeader = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x64)
        val frame = frameHeader + ByteArray(417 - 4) { 0x55 }
        val audio = ByteArray(frame.size * 7555).also { a -> repeat(7555) { frame.copyInto(a, it * frame.size) } }
        val ape = "APETAGEX".toByteArray() + ByteArray(478)
        return tag + audio + ape
    }

    private fun seekMapOf(extractor: Extractor, bytes: ByteArray, knownLength: Boolean): SeekMap? {
        val source = ByteArrayDataSource(bytes)
        source.open(DataSpec(Uri.EMPTY))
        val input = DefaultExtractorInput(source, 0, if (knownLength) bytes.size.toLong() else C.LENGTH_UNSET.toLong())
        var map: SeekMap? = null
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = DiscardingTrackOutput()
            override fun endTracks() {}
            override fun seekMap(seekMap: SeekMap) { map = seekMap }
        })
        val holder = PositionHolder()
        var guard = 0
        while (map == null && guard++ < 10_000) {
            if (extractor.read(input, holder) == Extractor.RESULT_END_OF_INPUT) break
        }
        return map
    }

    private fun appExtractor(): Extractor =
        DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true).setConstantBitrateSeekingAlwaysEnabled(true).createExtractors().first { it is Mp3Extractor }

    @Test
    fun `cbr file without seek header is seekable with known length`() {
        val map = seekMapOf(appExtractor(), file(), knownLength = true)
        assertTrue("seekMap=$map seekable=${map?.isSeekable} duration=${map?.durationUs}", map?.isSeekable == true)
    }

    @Test
    fun `cbr file without seek header is seekable with unknown length`() {
        val map = seekMapOf(appExtractor(), file(), knownLength = false)
        assertTrue("seekMap=$map seekable=${map?.isSeekable} duration=${map?.durationUs}", map?.isSeekable == true)
    }

    @Test
    fun `default flags with known length`() {
        val map = seekMapOf(Mp3Extractor(), file(), knownLength = true)
        assertTrue("seekMap=$map seekable=${map?.isSeekable} duration=${map?.durationUs}", map?.isSeekable == true)
    }
}
