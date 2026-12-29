package com.minimaltv.launcher.data.tmdb

import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.TmdbConnectionMode
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed class ProxyValidationResult {
    data class Valid(val normalizedUrl: String) : ProxyValidationResult()
    data class Invalid(val errorMessage: String) : ProxyValidationResult()
}

sealed class TmdbFormSaveDecision {
    data class SaveDirect(val newApiKey: String) : TmdbFormSaveDecision()
    data class SaveProxy(val normalizedProxyUrl: String) : TmdbFormSaveDecision()
    data class ValidationError(val message: String) : TmdbFormSaveDecision()
}

/**
 * Validación estricta de URLs de proxy TMDB, evaluación desacoplada del formulario
 * (Directo vs. Proxy) y filtro local de aplicaciones (offline).
 * Reglas de seguridad:
 *  - Acepta HTTPS público o privado, o HTTP únicamente hacia hosts locales (localhost / RFC1918).
 *  - Rechaza credenciales embebidas en la URL (userinfo), query strings y fragmentos.
 *  - Nunca realiza fallback silencioso a api.themoviedb.org ante una URL inválida.
 *  - En modo Directo ignora por completo cualquier URL de proxy previa o inválida.
 */
object TmdbEndpointValidator {

    fun resolveInitialMode(savedModeRaw: String?, effectiveProxy: String): TmdbConnectionMode {
        if (!savedModeRaw.isNullOrBlank()) {
            return runCatching { TmdbConnectionMode.valueOf(savedModeRaw) }
                .getOrDefault(TmdbConnectionMode.DIRECT)
        }
        return if (validateProxyUrl(effectiveProxy) is ProxyValidationResult.Valid) {
            TmdbConnectionMode.PROXY
        } else {
            TmdbConnectionMode.DIRECT
        }
    }

    fun evaluateFormSubmission(
        selectedMode: TmdbConnectionMode,
        proxyInput: String,
        apiKeyInput: String,
        hasExistingDirectKey: Boolean
    ): TmdbFormSaveDecision {
        return when (selectedMode) {
            TmdbConnectionMode.DIRECT -> {
                val trimmedKey = apiKeyInput.trim()
                if (trimmedKey.isEmpty() && !hasExistingDirectKey) {
                    TmdbFormSaveDecision.ValidationError(
                        "Ingresa tu clave API de TMDB o cambia a modo Proxy propio."
                    )
                } else {
                    TmdbFormSaveDecision.SaveDirect(newApiKey = trimmedKey)
                }
            }
            TmdbConnectionMode.PROXY -> {
                when (val check = validateProxyUrl(proxyInput)) {
                    is ProxyValidationResult.Invalid ->
                        TmdbFormSaveDecision.ValidationError(check.errorMessage)
                    is ProxyValidationResult.Valid ->
                        TmdbFormSaveDecision.SaveProxy(normalizedProxyUrl = check.normalizedUrl)
                }
            }
        }
    }

    private val EXPLICIT_HTTP_URL_REGEX = Regex("^(?i)https?://[^/\\\\?#\\s]+(?:[/#?][^\\\\\\s]*)?$")

    fun validateProxyUrl(raw: String): ProxyValidationResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ProxyValidationResult.Invalid("Ingresa la URL de tu proxy TMDB (https://... o IP local).")
        }

        if (!EXPLICIT_HTTP_URL_REGEX.matches(trimmed)) {
            return ProxyValidationResult.Invalid(
                "URL de proxy inválida. Debe iniciar con https:// o http:// seguido del servidor (ej. https://servidor/3 o http://192.168.x.x:puerto/3)."
            )
        }

        val parsed = trimmed.toHttpUrlOrNull()
            ?: return ProxyValidationResult.Invalid("URL de proxy inválida. Usa formato https://servidor/3 o http://192.168.x.x:puerto/3.")

        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            return ProxyValidationResult.Invalid("La URL del proxy no debe incluir usuario ni contraseña embebidos.")
        }

        if (parsed.query != null || parsed.fragment != null) {
            return ProxyValidationResult.Invalid("La URL base del proxy no debe incluir parámetros (?...) ni fragmentos (#...).")
        }

        val host = parsed.host.lowercase()
        if (host.isBlank()) {
            return ProxyValidationResult.Invalid("La URL del proxy debe incluir un dominio o IP válida.")
        }

        val canonicalUrl = parsed.toString().trimEnd('/')
        val scheme = parsed.scheme.lowercase()
        if (scheme == "https") {
            return ProxyValidationResult.Valid(canonicalUrl)
        }

        if (scheme == "http" && isPrivateOrLocalHost(host)) {
            return ProxyValidationResult.Valid(canonicalUrl)
        }

        return ProxyValidationResult.Invalid(
            "El proxy debe usar https:// (o http:// únicamente para direcciones locales como 192.168.x.x, 10.x.x.x o localhost)."
        )
    }

    internal fun isPrivateOrLocalHost(host: String): Boolean {
        if (host == "localhost" || host == "127.0.0.1" || host == "::1") return true
        val parts = host.split(".")
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        return when (octets[0]) {
            10 -> true
            127 -> true
            192 -> octets[1] == 168
            172 -> octets[1] in 16..31
            else -> false
        }
    }

    /**
     * Filtra aplicaciones instaladas localmente sin depender de red ni credenciales TMDB.
     */
    fun filterLocalApps(visibleApps: List<AppItem>, query: String): List<AppItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return visibleApps.filter {
            it.label.contains(trimmed, ignoreCase = true) ||
                it.packageName.contains(trimmed, ignoreCase = true)
        }
    }
}
