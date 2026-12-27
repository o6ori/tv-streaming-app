package com.nuvio.tv.core.server

import com.google.gson.JsonObject
import com.google.gson.JsonParser

enum class RemoteKey { UP, DOWN, LEFT, RIGHT, OK, BACK }

/** Everything a paired phone can ask of the TV. Nothing here plays a title or changes a setting by itself. */
sealed interface RemoteCommand {
    /** Words to search for. They go into the search page and nowhere else. */
    data class Text(val value: String) : RemoteCommand
    data object PlayPause : RemoteCommand
    data class Seek(val seconds: Int) : RemoteCommand
    data class Key(val key: RemoteKey) : RemoteCommand
    data class OpenTitle(val type: String, val id: String) : RemoteCommand
}

internal const val REMOTE_MAX_COMMAND = 1_024
private const val MAX_TEXT = 120
private const val MAX_ID = 200
private const val MAX_SEEK_SECONDS = 600

/** Null for anything that is not exactly one known command within its limits. */
fun parseRemoteCommand(json: String): RemoteCommand? {
    if (json.length > REMOTE_MAX_COMMAND) return null
    val sent = runCatching { JsonParser.parseString(json) as? JsonObject }.getOrNull() ?: return null
    return when (sent.text("do")) {
        "text" -> sent.text("value")?.map { if (it.isISOControl()) ' ' else it }?.joinToString("")?.trim()
            ?.takeIf { it.length in 1..MAX_TEXT }?.let(RemoteCommand::Text)
        "playPause" -> RemoteCommand.PlayPause
        "seek" -> runCatching { sent.get("seconds").asInt }.getOrNull()
            ?.takeIf { it != 0 && it in -MAX_SEEK_SECONDS..MAX_SEEK_SECONDS }?.let(RemoteCommand::Seek)
        "key" -> RemoteKey.entries.firstOrNull { it.name == sent.text("key") }?.let(RemoteCommand::Key)
        "open" -> {
            val type = sent.text("type")?.takeIf { it.length in 1..MAX_ID } ?: return null
            val id = sent.text("id")?.takeIf { it.length in 1..MAX_ID } ?: return null
            RemoteCommand.OpenTitle(type, id)
        }
        else -> null
    }
}

private fun JsonObject.text(name: String): String? =
    get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
