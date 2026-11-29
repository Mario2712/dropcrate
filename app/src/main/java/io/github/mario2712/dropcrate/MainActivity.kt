package io.github.mario2712.dropcrate

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dagger.hilt.android.AndroidEntryPoint
import androidx.lifecycle.lifecycleScope
import io.github.mario2712.dropcrate.data.dropbox.DropboxAuth
import kotlinx.coroutines.launch
import javax.inject.Inject
import io.github.mario2712.dropcrate.ui.DropcrateRoot
import io.github.mario2712.dropcrate.ui.library.LibraryViewModel
import io.github.mario2712.dropcrate.ui.player.PlayerViewModel
import io.github.mario2712.dropcrate.ui.tagedit.TagEditorViewModel
import io.github.mario2712.dropcrate.ui.theme.DropcrateTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val libraryViewModel: LibraryViewModel by viewModels()
    private val playerViewModel: PlayerViewModel by viewModels()
    private val tagEditorViewModel: TagEditorViewModel by viewModels()

    @Inject lateinit var dropboxAuth: DropboxAuth

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Einmalig nach der Benachrichtigungs-Berechtigung fragen (Fortschritt des Dropbox-Syncs im Hintergrund). */
    private fun askNotificationPermissionOnce() {
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        if (prefs.getBoolean("asked_notifications", false)) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        prefs.edit().putBoolean("asked_notifications", true).apply()
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onResume() {
        super.onResume()
        // Rückkehr aus dem Dropbox-Login: Zugang speichern und gleich synchronisieren
        lifecycleScope.launch { if (dropboxAuth.finishLoginIfPending()) libraryViewModel.syncDropbox() }
        if (dropboxAuth.account.value.connected) askNotificationPermissionOnce()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Die App ist immer dunkel → helle Systemleisten-Icons erzwingen.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            DropcrateTheme {
                DropcrateRoot(libraryViewModel, playerViewModel, tagEditorViewModel)
            }
        }
    }
}
