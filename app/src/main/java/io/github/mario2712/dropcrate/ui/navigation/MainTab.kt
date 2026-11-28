package io.github.mario2712.dropcrate.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.ui.graphics.vector.ImageVector

/** Untere Tab-Leiste laut Spezifikation 2.0 / NAV-01. Reihenfolge später konfigurierbar. */
enum class MainTab(val label: String, val icon: ImageVector) {
    Queues("Warteschlangen", Icons.AutoMirrored.Filled.QueueMusic),
    NowPlaying("Wiedergabe", Icons.Filled.PlayCircle),
    Folders("Ordner", Icons.Filled.Folder),
    Albums("Alben", Icons.Filled.Album),
    Artists("Interpreten", Icons.Filled.Person),
    Genres("Genres", Icons.Filled.Sell),
    Playlists("Playlists", Icons.Filled.LibraryMusic),
    Search("Suche", Icons.Filled.Search),
    More("Mehr", Icons.Filled.MoreVert),
}
