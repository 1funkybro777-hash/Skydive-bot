package dev.skydive.agent.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

object JsonArgs {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseObject(raw: String): JsonObject {
        val trimmed = raw.trim().ifEmpty { "{}" }
        val element = json.parseToJsonElement(trimmed)
        return element.jsonObject
    }

    fun string(obj: JsonObject, key: String, default: String = ""): String {
        val value = obj[key] ?: return default
        return when (value) {
            is JsonPrimitive -> value.contentOrNull ?: default
            else -> value.toString()
        }
    }

    fun double(obj: JsonObject, key: String, default: Double = 0.0): Double {
        val value = obj[key] as? JsonPrimitive ?: return default
        return value.doubleOrNull ?: value.contentOrNull?.toDoubleOrNull() ?: default
    }

    fun long(obj: JsonObject, key: String, default: Long = 0L): Long {
        val value = obj[key] as? JsonPrimitive ?: return default
        return value.longOrNull ?: value.contentOrNull?.toLongOrNull() ?: default
    }
}
