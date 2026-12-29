package com.minimaltv.launcher.data.media

import android.service.notification.NotificationListenerService

/**
 * Servicio mínimo requerido por Android para leer la sesión activa de MediaSessionManager
 * (canción, artista, carátula y controles de Spotify / YouTube Music en segundo plano).
 */
class FonseMediaListenerService : NotificationListenerService()
