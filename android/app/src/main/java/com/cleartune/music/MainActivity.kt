package com.cleartune.music

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.cleartune.music.apple.AppleArtLoader
import com.cleartune.music.apple.AppleViewModel
import com.cleartune.music.apple.ClearTuneAppleRoot
import com.cleartune.music.apple.PlaybackSession

/**
 * Single-activity entry point for the 无酷 2.8 Apple-Music-inspired client.
 * The legacy 2.0 glass/paper UI and gateway client were removed from the working
 * tree; this activity exclusively hosts the current interface.
 */
class MainActivity : ComponentActivity() {
    private val appleViewModel: AppleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppleArtLoader.install(applicationContext)
        if (savedInstanceState == null) {
            appleViewModel.handleOpenPlayerIntent(intent)
        }
        // Brand splash only on a genuinely fresh task launch: never on
        // Activity recreation, never when a notification opens the player
        // directly (the system splash still paints the matching warm colour).
        val brandSplash = savedInstanceState == null &&
            intent?.action != PlaybackSession.ACTION_OPEN_PLAYER
        setContent { ClearTuneAppleRoot(appleViewModel, brandSplash = brandSplash) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        appleViewModel.handleOpenPlayerIntent(intent)
    }
}
