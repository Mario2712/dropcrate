package io.github.mario2712.dropcrate.data.playlist

/**
 * Zählt Wiedergaben (FAV-03): Ein Song gilt als gespielt, sobald insgesamt die Hälfte seiner Dauer,
 * höchstens aber 4 Minuten, tatsächlich gehört wurde. Wird vorher zum nächsten Song gewechselt, zählt es als Skip.
 * Reine Logik ohne Android-Abhängigkeiten; der Wiedergabe-Dienst füttert sie mit Ereignissen.
 */
class PlayCountTracker(
    private val clock: () -> Long,
    private val onPlayed: (songId: String) -> Unit,
    private val onSkipped: (songId: String) -> Unit,
) {
    private var songId: String? = null
    private var durationMs: Long = 0
    private var listenedMs: Long = 0
    private var playingSince: Long? = null
    private var counted = false

    /** Neuer Song beginnt. [userSkip] = der bisherige wurde vom Benutzer weitergeschaltet. */
    fun onTrackChanged(newSongId: String?, newDurationMs: Long, userSkip: Boolean) {
        finishCurrent(userSkip)
        songId = newSongId
        durationMs = newDurationMs
        listenedMs = 0
        counted = false
        if (playingSince != null) playingSince = clock()
    }

    fun onDurationKnown(duration: Long) {
        if (duration > 0) durationMs = duration
        checkThreshold()
    }

    fun onPlayingChanged(playing: Boolean) {
        val now = clock()
        if (playing) {
            if (playingSince == null) playingSince = now
        } else {
            playingSince?.let { listenedMs += now - it }
            playingSince = null
            checkThreshold()
        }
    }

    /** Regelmäßig während der Wiedergabe aufrufen, damit die Schwelle auch ohne Pause erkannt wird. */
    fun tick() {
        val start = playingSince ?: return
        val now = clock()
        listenedMs += now - start
        playingSince = now
        checkThreshold()
    }

    private fun checkThreshold() {
        val id = songId ?: return
        if (counted || durationMs <= 0) return
        if (listenedMs >= threshold(durationMs)) {
            counted = true
            onPlayed(id)
        }
    }

    private fun finishCurrent(userSkip: Boolean) {
        tick()
        val id = songId ?: return
        if (!counted && userSkip && durationMs > 0) onSkipped(id)
    }

    companion object {
        const val MAX_THRESHOLD_MS = 4 * 60 * 1000L
        fun threshold(durationMs: Long): Long = minOf(durationMs / 2, MAX_THRESHOLD_MS)
    }
}
