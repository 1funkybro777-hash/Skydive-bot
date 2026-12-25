package dev.skydive.agent.util

object UrlNormalizer {
    fun normalizeHttpBase(raw: String, fallback: String): String {
        val trimmed = raw.trim().ifEmpty { fallback }.trimEnd('/')
        require(trimmed.startsWith("https://")) {
            "Base URL must use https://"
        }
        return trimmed
    }

    fun toWebSocketBase(httpBase: String): String {
        val normalized = httpBase.trim().trimEnd('/')
        return when {
            normalized.startsWith("https://") -> "wss://" + normalized.removePrefix("https://")
            normalized.startsWith("wss://") -> normalized
            else -> error("Base URL must use https:// or wss://")
        }
    }

    fun join(base: String, path: String): String {
        val left = base.trimEnd('/')
        val right = path.trimStart('/')
        return "$left/$right"
    }
}
