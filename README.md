# Fonse TV — Launcher minimalista en español para TCL 55C6K / Android TV

Interfaz de televisor hecha desde cero en **Kotlin + Jetpack Compose for TV** para reemplazar la pantalla principal de Google TV / Android TV en tu **TCL 55C6K** (Android 12, 4K UHD QD-Mini LED, HDMI 2.1, 144 Hz) y TCL Android TV 9+ sin perder Widevine L1 (4K HDR/Dolby Vision), atenuación local Mini-LED, Chromecast Built-in ni el procesamiento AiPQ Pro.

## Qué incluye

- **100% en español y minimalista:** tema oscuro profundo (`#07090D`) pensado para paneles QD-Mini LED (negros puros sin *blooming*) y navegación rápida con el mando a distancia.
- **Cero PPV y cero anuncios:** elimina la tienda de alquiler/compra de Google TV y filtra cualquier contenido con precio adicional (`offer_price` / `starting_price` en Android TV, y solo `flatrate` en TMDB).
- **Recomendaciones basadas únicamente en tus apps instaladas:**
  1. **Canales nativos de Android TV (`TvProvider`):** lee *Seguir viendo* y canales publicados por apps instaladas (YouTube, Plex, Jellyfin, Disney+, Stremio, etc.).
  2. **Catálogo inteligente de TMDB (solo suscripción):** detecta automáticamente qué plataformas tienes instaladas (Netflix, Prime Video, Disney+, Max, Apple TV+, Crunchyroll, Paramount+, SkyShowtime, Movistar Plus+, Filmin, ViX, MUBI, etc.) y recomienda películas y series en español disponibles **sin pagos extra** en tu país.
- **Control total de tus apps:** mantén pulsado **OK** sobre cualquier app para fijarla en Inicio, moverla u ocultarla.
- **Accesos directos del televisor:** cambio directo a entradas **HDMI** (incluyendo puertos HDMI 2.1 144 Hz) y acceso rápido a los **Ajustes del TCL** (imagen, sonido, tasa de refresco, red).
- **Scripts ADB seguros y reversibles:** desactivan Google TV / PPV sin root y permiten volver al estado de fábrica en un segundo.

---

## Paso 1: Activar depuración en tu TCL 55C6K

1. En el televisor ve a **Ajustes → Sistema → Acerca de**.
2. Pulsa **OK** 7 veces sobre **Compilación de SO Android TV** hasta ver *"Ya eres desarrollador"*.
3. Entra en **Ajustes → Sistema → Opciones para desarrolladores** y activa **Depuración por USB** (o **Depuración de red**).
4. Anota la dirección IP de tu TV en **Ajustes → Red e Internet** (ejemplo: `192.168.1.50`).

---

## Paso 2: Compilar el APK

1. Abre la carpeta `minimal-tv-launcher` en **Android Studio** (usa automáticamente su JDK integrado y Gradle 8.13).
2. Ve al menú **Build → Build Bundle(s) / APK(s) → Build APK(s)** (o desde la terminal de Android Studio ejecuta `gradle assembleRelease` / `gradle assembleDebug`).

El APK generado quedará en:
`app\build\outputs\apk\debug\app-debug.apk` (o `release\app-release.apk` si compilas en modo Release).

---

## Paso 3: Obtener clave gratuita de TMDB (opcional, 2 minutos)

Para las filas de **Películas en tus apps** y **Series en tus apps** (100% solo suscripción, sin PPV):

1. Crea una cuenta gratuita en [themoviedb.org](https://www.themoviedb.org/).
2. Ve a **Ajustes → API** y copia tu **Clave de API (v3)** o tu **Token de acceso de lectura (v4)** (MinimalTV acepta ambos).

---

## Paso 4: Instalar en el TCL 55C6K

### Opción A — Probar primero sin desactivar Google TV

```powershell
cd scripts
.\instalar_y_limpiar_tcl55c6k.ps1 -TvIp 192.168.100.2 -Region EC -Language es-MX
```

### Opción B — Instalar y reemplazar Google TV (quitar PPV y anuncios)

```powershell
cd scripts
.\instalar_y_limpiar_tcl55c6k.ps1 -TvIp 192.168.100.2 -Region EC -Language es-MX -Debloat
```

> Cambia `-Region` a tu país (`EC`, `CO`, `MX`, `ES`, `AR`, `CL`, `PE`, `US`) y `-Language` a `es-MX` o `es-ES`. En builds `release`, configura el proxy o clave TMDB desde **Ajustes → Fuente TMDB** en el televisor.

### Actualizar proxy o clave TMDB en builds debug

```powershell
.\configurar_tmdb.ps1 -TvIp 192.168.100.2 -TmdbProxyUrl "https://tu-proxy-tmdb/3" -Region EC -Language es-MX
```

### Volver a Google TV de fábrica (100% reversible)

```powershell
.\restaurar_google_tv.ps1 -TvIp 192.168.100.2
```

---

## Seguridad del sistema TCL 55C6K

El script `-Debloat` **nunca** desactiva servicios críticos: conserva intactos los controladores de imagen **AiPQ Pro / Mini-LED**, **144 Hz VRR**, **Dolby Vision / HDR10+**, **HDMI 2.1 eARC**, **Widevine L1 DRM**, **Google Play Store** (para actualizar tus apps de streaming), Wi-Fi y Bluetooth.
