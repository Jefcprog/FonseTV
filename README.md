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

1. Abre la carpeta `minimal-tv-launcher` en **Android Studio** (usa su JBR integrado y Gradle 9.6 / AGP 9.0.1).
2. Copia `keystore.properties.example` como `keystore.properties` (archivo ignorado por Git) apuntando a tu keystore de firma release.
3. Ejecuta `.\gradlew.bat assembleRelease` (o `assembleDebug`). Ningún build `release` incrusta claves TMDB desde `local.properties` ni variables de entorno.

El APK generado quedará en:
`app\build\outputs\apk\release\app-release.apk` (o `debug\app-debug.apk`).

---

## Paso 3: Configurar TMDB desde el televisor (Ajustes en release)

En builds **release**, `AdbConfigReceiver` tiene `android:exported="false"` por seguridad y ningún APK incluye claves embebidas. Configura el catálogo directamente desde el televisor en **Fonse TV → Ajustes → Configurar TMDB**:

* **Modo Directo (TMDB):** ingresa tu propia clave API v3 o token Bearer de [themoviedb.org](https://www.themoviedb.org/) (solo se envía a `api.themoviedb.org`, nunca se muestra en claro).
* **Modo Proxy propio:** ingresa la URL base de tu proxy (`https://...` o IP local `http://192.168.x.x:puerto/3`). En modo proxy **nunca se envía ninguna clave TMDB** ni en la URL ni en las cabeceras, y no hay fallback silencioso a TMDB directo si el proxy falla.

*(Sin TMDB configurado, las apps instaladas, la búsqueda local de apps, *Seguir viendo*, Entradas HDMI y los overlays siguen funcionando con normalidad).*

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

### Actualizar proxy o clave TMDB en builds debug (NO aplica a release)

```powershell
.\configurar_tmdb.ps1 -TvIp 192.168.100.2 -TmdbProxyUrl "https://tu-proxy-tmdb/3" -Region EC -Language es-MX
```
> En builds `release`, este script detectará que el paquete no es `DEBUGGABLE` y te indicará configurar TMDB desde **Ajustes → Configurar TMDB** en el televisor.

### Volver a Google TV de fábrica (100% reversible)

```powershell
.\restaurar_google_tv.ps1 -TvIp 192.168.100.2
```

---

## Seguridad del sistema TCL 55C6K

El script `-Debloat` **nunca** desactiva servicios críticos: conserva intactos los controladores de imagen **AiPQ Pro / Mini-LED**, **144 Hz VRR**, **Dolby Vision / HDR10+**, **HDMI 2.1 eARC**, **Widevine L1 DRM**, **Google Play Store** (para actualizar tus apps de streaming), Wi-Fi y Bluetooth.
