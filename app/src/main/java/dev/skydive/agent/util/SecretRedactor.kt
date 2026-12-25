package dev.skydive.agent.util

object SecretRedactor {
    private val bearer = Regex("(?i)(bearer\\s+)[A-Za-z0-9._\\-]+")
    private val keyQuery = Regex("(?i)([?&](?:key|api_key|access_token)=)[^&\\s]+")
    private val longToken = Regex("\\b(?:sk-|xai-|AIza)[A-Za-z0-9_\\-]{8,}\\b")

    fun redact(message: String): String {
        return message
            .replace(bearer, "$1[redacted]")
            .replace(keyQuery, "$1[redacted]")
            .replace(longToken, "[redacted]")
    }

    fun maskKey(key: String): String {
        if (key.isBlank()) return "Not set"
        if (key.length <= 8) return "••••"
        return key.take(3) + "••••" + key.takeLast(2)
    }
}
