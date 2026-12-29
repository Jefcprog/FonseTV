package com.minimaltv.launcher.data.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import com.minimaltv.launcher.data.apps.StreamingAppCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class NowPlayingState(
    val isVisible: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val albumArt: Bitmap? = null,
    val albumArtUri: String? = null,
    val packageName: String = "com.spotify.tv.android",
    val appLabel: String = "Spotify"
)

/**
 * Monitor único compartido de sesiones de música en segundo plano con caché persistente de la
 * última canción reproducida:
 *  - Al abrir el panel con el botón T muestra INMEDIATAMENTE la última canción en caché (0 ms de
 *    parpadeo por defecto); si sigue reproduciéndose se mantiene y si cambió se actualiza al instante.
 *  - Conecta directamente con `SpotifyMediaBrowseService` vía `MediaBrowser` (funciona en todos los
 *    Android TV incluso con `low_ram=true`).
 */
class NowPlayingMonitor(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val trackPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var lastValidTrack: NowPlayingState = loadCachedTrack()

    private val _state = MutableStateFlow(lastValidTrack)
    val state: StateFlow<NowPlayingState> = _state.asStateFlow()

    private val mediaSessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val listenerComponent =
        ComponentName(context, FonseMediaListenerService::class.java)

    private var spotifyBrowser: MediaBrowser? = null
    private var spotifyController: MediaController? = null
    private var activeController: MediaController? = null

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val artworkCache = ConcurrentHashMap<String, String>()

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publishFromController(activeController)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publishFromController(activeController)
        }

        override fun onSessionDestroyed() {
            mainHandler.post { refresh() }
        }
    }

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            bindBestSessionController(controllers.orEmpty())
        }

    private val spotifyConnectionCallback = object : MediaBrowser.ConnectionCallback() {
        override fun onConnected() {
            val browser = spotifyBrowser ?: return
            runCatching {
                val token = browser.sessionToken
                val ctrl = MediaController(context, token)
                spotifyController = ctrl
                bindController(ctrl)
            }
        }

        override fun onConnectionSuspended() {
            if (activeController === spotifyController) {
                detachController()
            }
            spotifyController = null
        }

        override fun onConnectionFailed() {
            spotifyController = null
            publishFallbackPreservingCache()
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (spotifyController == null && audioManager?.isMusicActive == true) {
                connectSpotifyBrowser()
            } else if (activeController != null) {
                publishFromController(activeController)
            } else {
                publishFallbackPreservingCache()
            }
            mainHandler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    fun start() {
        mainHandler.post {
            runCatching {
                mediaSessionManager?.addOnActiveSessionsChangedListener(
                    sessionsChangedListener,
                    listenerComponent
                )
            }
            connectSpotifyBrowser()
            refresh()
            mainHandler.removeCallbacks(pollRunnable)
            mainHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
        }
    }

    fun stop() {
        mainHandler.removeCallbacks(pollRunnable)
        mainHandler.post {
            runCatching {
                mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
            }
            detachController()
            disconnectSpotifyBrowser()
        }
        scope.cancel()
    }

    fun refresh() {
        mainHandler.post {
            val sessions = runCatching {
                mediaSessionManager?.getActiveSessions(listenerComponent)
            }.getOrNull()

            if (!sessions.isNullOrEmpty()) {
                bindBestSessionController(sessions)
                return@post
            }

            val spCtrl = spotifyController
            if (spCtrl != null) {
                bindController(spCtrl)
                return@post
            }

            connectSpotifyBrowser()
            publishFallbackPreservingCache()
        }
    }

    /**
     * Si Spotify tiene un `sessionActivity` vivo en su MediaController, lo trae directo al frente
     * sin reiniciar su pila ni volver a cargar desde cero.
     */
    fun tryResumeSessionActivity(packageName: String): Boolean {
        val controller = activeController ?: spotifyController ?: return false
        if (controller.packageName != packageName) return false
        val pending = controller.sessionActivity ?: return false
        SpotifyBackgroundGuard.markUserLaunched(packageName)
        return runCatching {
            pending.send()
            true
        }.getOrDefault(false)
    }

    fun togglePlayPause() {
        val controller = activeController ?: spotifyController
        if (controller != null) {
            val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            if (playing) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
            mainHandler.postDelayed({ publishFromController(controller) }, 250L)
            return
        }
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    }

    fun skipNext() {
        val controller = activeController ?: spotifyController
        if (controller != null) {
            controller.transportControls.skipToNext()
            mainHandler.postDelayed({ publishFromController(controller) }, 350L)
            return
        }
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    }

    fun skipPrevious() {
        val controller = activeController ?: spotifyController
        if (controller != null) {
            controller.transportControls.skipToPrevious()
            mainHandler.postDelayed({ publishFromController(controller) }, 350L)
            return
        }
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    private fun connectSpotifyBrowser() {
        val current = spotifyBrowser
        if (current != null && current.isConnected) return
        disconnectSpotifyBrowser()

        val spotifyComponent = ComponentName(
            SpotifyBackgroundGuard.SPOTIFY_PACKAGE,
            SPOTIFY_BROWSE_SERVICE
        )
        runCatching {
            val browser = MediaBrowser(
                context,
                spotifyComponent,
                spotifyConnectionCallback,
                null
            )
            spotifyBrowser = browser
            browser.connect()
        }
    }

    private fun disconnectSpotifyBrowser() {
        runCatching { spotifyBrowser?.disconnect() }
        spotifyBrowser = null
        spotifyController = null
    }

    private fun bindBestSessionController(controllers: List<MediaController>) {
        val candidate = controllers.firstOrNull { ctrl ->
            val st = ctrl.playbackState?.state
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
        } ?: controllers.firstOrNull { ctrl ->
            ctrl.packageName in MUSIC_PACKAGES &&
                ctrl.playbackState?.state == PlaybackState.STATE_PAUSED
        } ?: spotifyController

        if (candidate != null) {
            bindController(candidate)
        } else {
            detachController()
            publishFallbackPreservingCache()
        }
    }

    private fun bindController(controller: MediaController) {
        if (controller.sessionToken != activeController?.sessionToken) {
            detachController()
            activeController = controller
            runCatching { controller.registerCallback(controllerCallback, mainHandler) }
        }
        publishFromController(activeController)
    }

    private fun detachController() {
        runCatching { activeController?.unregisterCallback(controllerCallback) }
        activeController = null
    }

    private fun publishFallbackPreservingCache() {
        val playing = audioManager?.isMusicActive == true
        SpotifyBackgroundGuard.isSpotifyPlayingInBackground = playing
        if (lastValidTrack.title.isNotBlank()) {
            _state.value = lastValidTrack.copy(
                isVisible = true,
                isPlaying = playing
            )
        } else if (playing) {
            _state.value = NowPlayingState(
                isVisible = true,
                isPlaying = true,
                title = "Spotify",
                artist = "Reproduciendo en segundo plano",
                packageName = SpotifyBackgroundGuard.SPOTIFY_PACKAGE,
                appLabel = "Spotify"
            )
        } else {
            _state.value = NowPlayingState(isVisible = false)
        }
    }

    private fun publishFromController(controller: MediaController?) {
        if (controller == null) {
            publishFallbackPreservingCache()
            return
        }

        val pbState = controller.playbackState?.state
        val isPlaying = pbState == PlaybackState.STATE_PLAYING || pbState == PlaybackState.STATE_BUFFERING
        val isPaused = pbState == PlaybackState.STATE_PAUSED
        val pkg = controller.packageName.orEmpty().ifBlank { SpotifyBackgroundGuard.SPOTIFY_PACKAGE }

        if (pkg == SpotifyBackgroundGuard.SPOTIFY_PACKAGE) {
            SpotifyBackgroundGuard.isSpotifyPlayingInBackground = isPlaying
        }

        val meta = controller.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?.takeIf { it.isNotBlank() }

        if (meta == null || title == null) {
            // Si el controlador aún no entrega metadata nueva, mantener la última canción en caché sin parpadear
            if (lastValidTrack.title.isNotBlank()) {
                _state.value = lastValidTrack.copy(
                    isVisible = true,
                    isPlaying = isPlaying
                )
            } else if (!isPlaying && !isPaused) {
                _state.value = NowPlayingState(isVisible = false)
            }
            return
        }

        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: ""
        val artBitmap = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val rawArtUri = meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)

        val cacheKey = "${title.lowercase()}|${artist.lowercase()}"
        val sameTrackAsCached = lastValidTrack.title.equals(title, ignoreCase = true) &&
            lastValidTrack.artist.equals(artist, ignoreCase = true)

        val resolvedArtUri = rawArtUri?.takeIf { it.isNotBlank() }
            ?: artworkCache[cacheKey]
            ?: if (sameTrackAsCached) lastValidTrack.albumArtUri else null

        val resolvedBitmap = artBitmap ?: if (sameTrackAsCached) lastValidTrack.albumArt else null

        val appLabel = StreamingAppCatalog.findByPackage(pkg)?.displayName
            ?: runCatching {
                val info = context.packageManager.getApplicationInfo(pkg, 0)
                context.packageManager.getApplicationLabel(info).toString()
            }.getOrDefault("Spotify")

        val updated = NowPlayingState(
            isVisible = true,
            isPlaying = isPlaying,
            title = title,
            artist = artist,
            albumArt = resolvedBitmap,
            albumArtUri = resolvedArtUri,
            packageName = pkg,
            appLabel = appLabel
        )
        lastValidTrack = updated
        saveCachedTrack(updated)
        _state.value = updated

        if (resolvedBitmap == null && resolvedArtUri.isNullOrBlank()) {
            fetchArtworkFallback(title, artist, cacheKey)
        }
    }

    private fun fetchArtworkFallback(title: String, artist: String, cacheKey: String) {
        scope.launch {
            val url = "https://itunes.apple.com/search"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("term", "$title $artist".trim())
                .addQueryParameter("entity", "song")
                .addQueryParameter("limit", "1")
                .build()

            val artwork = runCatching {
                val req = Request.Builder().url(url).build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val parsed = json.decodeFromString<ItunesSearchResponse>(body)
                    parsed.results.firstOrNull()?.artworkUrl100?.replace("100x100", "300x300")
                }
            }.getOrNull()

            if (!artwork.isNullOrBlank()) {
                artworkCache[cacheKey] = artwork
                val current = _state.value
                if (current.isVisible &&
                    current.title.equals(title, ignoreCase = true) &&
                    current.artist.equals(artist, ignoreCase = true) &&
                    current.albumArt == null
                ) {
                    val withArt = current.copy(albumArtUri = artwork)
                    lastValidTrack = withArt
                    saveCachedTrack(withArt)
                    _state.value = withArt
                }
            }
        }
    }

    private fun loadCachedTrack(): NowPlayingState {
        val title = trackPrefs.getString(KEY_TITLE, "").orEmpty()
        if (title.isBlank()) return NowPlayingState()
        return NowPlayingState(
            isVisible = true,
            isPlaying = false,
            title = title,
            artist = trackPrefs.getString(KEY_ARTIST, "").orEmpty(),
            albumArtUri = trackPrefs.getString(KEY_ART_URI, null),
            packageName = trackPrefs.getString(KEY_PKG, SpotifyBackgroundGuard.SPOTIFY_PACKAGE)
                ?: SpotifyBackgroundGuard.SPOTIFY_PACKAGE,
            appLabel = trackPrefs.getString(KEY_APP_LABEL, "Spotify") ?: "Spotify"
        )
    }

    private fun saveCachedTrack(track: NowPlayingState) {
        if (track.title.isBlank()) return
        trackPrefs.edit()
            .putString(KEY_TITLE, track.title)
            .putString(KEY_ARTIST, track.artist)
            .putString(KEY_ART_URI, track.albumArtUri)
            .putString(KEY_PKG, track.packageName)
            .putString(KEY_APP_LABEL, track.appLabel)
            .apply()
    }

    private fun dispatchMediaKey(keyCode: Int) {
        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    companion object {
        private const val PREFS_NAME = "fonse_last_track_cache"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_ART_URI = "art_uri"
        private const val KEY_PKG = "pkg"
        private const val KEY_APP_LABEL = "app_label"

        private const val SPOTIFY_BROWSE_SERVICE = "com.spotify.tv.android.service.SpotifyMediaBrowseService"
        private const val POLL_INTERVAL_MS = 2000L
        private val MUSIC_PACKAGES = setOf(
            SpotifyBackgroundGuard.SPOTIFY_PACKAGE,
            "com.google.android.youtube.tvmusic"
        )
    }
}

@Serializable
private data class ItunesSearchResponse(
    val results: List<ItunesTrackDto> = emptyList()
)

@Serializable
private data class ItunesTrackDto(
    val artworkUrl100: String? = null
)
