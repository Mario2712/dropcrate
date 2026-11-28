package io.github.mario2712.dropcrate.data.db

/** Herkunft einer physischen Datei. */
enum class FileSource { LOCAL, DROPBOX }

/** Ob die Datei beim letzten Scan noch gefunden wurde. Fehlende Dateien werden nie gelöscht (LIB-06). */
enum class FileStatus { OK, MISSING }

/** Zustand im Dropbox-Streaming-Cache (nur für DROPBOX-Dateien relevant). */
enum class CacheState { NONE, PARTIAL, COMPLETE }

/** Rolle einer Person an einem Song. */
enum class PersonRole { ARTIST, ALBUM_ARTIST, COMPOSER, LYRICIST }

/** Woraus eine Warteschlange entstanden ist (für Wiederverwendung und Benennung, QUE-04/QUE-09). */
enum class QueueSourceType { ALBUM, FOLDER, ARTIST, ALBUM_ARTIST, COMPOSER, GENRE, COLLECTION, PLAYLIST, SMART_LIST, SEARCH, CUSTOM }

/** Wiederholmodus (PLY-03). */
enum class RepeatMode { OFF, QUEUE, SONG }
