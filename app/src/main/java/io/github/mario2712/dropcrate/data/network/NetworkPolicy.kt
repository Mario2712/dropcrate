package io.github.mario2712.dropcrate.data.network

/** Verbindungsarten der Netzwerk-Matrix (Spezifikation 2.13). */
enum class NetworkClass(val label: String) {
    WIFI("WLAN"),
    METERED_WIFI("WLAN getaktet (Hotspot)"),
    MOBILE("Mobil (Heimnetz)"),
    ROAMING("Mobil (Roaming)"),
    OFFLINE("Offline"),
}

/** Aktionen, die Netzwerk benötigen. */
enum class NetAction(val label: String) {
    STREAM("Streamen"),
    PREFETCH("Vorausladen"),
    DOWNLOAD("Aufs Handy laden"),
    SYNC("Dropbox-Sync"),
    UPLOAD("Hochladen (Tags, lokale Titel)"),
    LOOKUP("Online-Suche Cover/Songtext"),
}

enum class Decision { ALLOW, DENY, ASK }

/** Quellenmodus (SRC-01). */
enum class SourceMode(val label: String) {
    LOCAL_ONLY("Nur lokal"),
    LOCAL_AND_CACHE("Lokal + Offline-Cache"),
    LOCAL_AND_DROPBOX("Lokal + Dropbox"),
}

/**
 * Netzwerk-Matrix: welche Aktion bei welcher Verbindung erlaubt ist. Standardwerte laut Antwort 36:
 * WLAN alles · Hotspot alles, Streamen nach Rückfrage · Mobil (Heimnetz) alles · Roaming nichts.
 */
data class NetworkPolicy(val rules: Map<NetworkClass, Map<NetAction, Decision>>) {

    fun decide(network: NetworkClass, action: NetAction): Decision =
        if (network == NetworkClass.OFFLINE) Decision.DENY else rules[network]?.get(action) ?: Decision.DENY

    fun with(network: NetworkClass, action: NetAction, decision: Decision): NetworkPolicy =
        copy(rules = rules + (network to (rules[network].orEmpty() + (action to decision))))

    /** Kompakte Textform für die Einstellungen, z. B. "WIFI.STREAM=ALLOW;…". */
    fun encode(): String = rules.flatMap { (n, m) -> m.map { (a, d) -> "${n.name}.${a.name}=${d.name}" } }.sorted().joinToString(";")

    companion object {
        val DEFAULT = NetworkPolicy(
            mapOf(
                NetworkClass.WIFI to NetAction.entries.associateWith { Decision.ALLOW },
                NetworkClass.METERED_WIFI to NetAction.entries.associateWith { if (it == NetAction.STREAM) Decision.ASK else Decision.ALLOW },
                NetworkClass.MOBILE to NetAction.entries.associateWith { Decision.ALLOW },
                NetworkClass.ROAMING to NetAction.entries.associateWith { Decision.DENY },
            ),
        )

        /** Liest die Textform; unbekannte oder fehlende Einträge behalten den Standardwert. */
        fun decode(text: String?): NetworkPolicy {
            var policy = DEFAULT
            text?.split(';')?.forEach { entry ->
                val (key, value) = entry.split('=').takeIf { it.size == 2 } ?: return@forEach
                val (n, a) = key.split('.').takeIf { it.size == 2 } ?: return@forEach
                val network = NetworkClass.entries.firstOrNull { it.name == n } ?: return@forEach
                val action = NetAction.entries.firstOrNull { it.name == a } ?: return@forEach
                val decision = Decision.entries.firstOrNull { it.name == value } ?: return@forEach
                policy = policy.with(network, action, decision)
            }
            return policy
        }
    }
}

/** Ergebnis der Auswertung für den aktuellen Moment. */
data class NetPermissions(
    val network: NetworkClass,
    val sourceMode: SourceMode,
    val canStream: Boolean,
    val canPrefetch: Boolean,
    val canDownload: Boolean,
    val canSync: Boolean,
    val canUpload: Boolean,
    val canLookup: Boolean,
    /** Streamen wäre erlaubt, wenn der Benutzer zustimmt (Hotspot). */
    val streamNeedsConfirmation: Boolean,
) {
    /**
     * Ist ein Titel jetzt abspielbar (SRC-04)? Lokal immer; Dropbox-Titel aus dem Cache, solange der Modus nicht
     * „Nur lokal“ ist; sonst nur, wenn gestreamt werden darf.
     */
    fun canPlay(hasLocal: Boolean, hasDropbox: Boolean, cached: Boolean): Boolean =
        hasLocal || (hasDropbox && (canStream || (cached && sourceMode != SourceMode.LOCAL_ONLY)))

    companion object {
        /**
         * Reine Logik (testbar): Netzwerk + Matrix + Quellenmodus + ggf. bereits erteilte Zustimmung (Hotspot).
         * Im Modus „Nur lokal“ ist jede Dropbox-Aktion aus; im Modus „Lokal + Offline-Cache“ nur Sync/Upload/Suche.
         */
        fun evaluate(network: NetworkClass, policy: NetworkPolicy, mode: SourceMode, streamConfirmed: Boolean): NetPermissions {
            fun allowed(a: NetAction) = policy.decide(network, a) == Decision.ALLOW
            val dropboxOn = mode != SourceMode.LOCAL_ONLY
            val streamingOn = mode == SourceMode.LOCAL_AND_DROPBOX
            val streamDecision = policy.decide(network, NetAction.STREAM)
            val canStream = streamingOn && (streamDecision == Decision.ALLOW || (streamDecision == Decision.ASK && streamConfirmed))
            return NetPermissions(
                network = network,
                sourceMode = mode,
                canStream = canStream,
                canPrefetch = canStream && allowed(NetAction.PREFETCH),
                canDownload = dropboxOn && allowed(NetAction.DOWNLOAD),
                canSync = dropboxOn && allowed(NetAction.SYNC),
                canUpload = dropboxOn && allowed(NetAction.UPLOAD),
                canLookup = allowed(NetAction.LOOKUP),
                streamNeedsConfirmation = streamingOn && streamDecision == Decision.ASK && !streamConfirmed,
            )
        }
    }
}
