package com.minimaltv.launcher.data.media

import android.os.SystemClock

/**
 * Distingue cuándo el usuario abrió Spotify intencionalmente vs cuándo Spotify intenta
 * saltar solo al primer plano al terminar o cambiar una canción en segundo plano.
 */
object SpotifyBackgroundGuard {

    const val SPOTIFY_PACKAGE = "com.spotify.tv.android"

    @Volatile
    private var lastExplicitUserLaunchMs: Long = 0L

    @Volatile
    var isSpotifyPlayingInBackground: Boolean = false

    fun markUserLaunched(packageName: String) {
        if (packageName == SPOTIFY_PACKAGE) {
            lastExplicitUserLaunchMs = SystemClock.elapsedRealtime()
        }
    }

    fun wasExplicitlyLaunchedRecently(windowMs: Long = 6_000L): Boolean {
        return (SystemClock.elapsedRealtime() - lastExplicitUserLaunchMs) <= windowMs
    }
}
