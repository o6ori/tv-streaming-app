package com.nuvio.tv.core.debrid

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.ResponseBody
import retrofit2.Response

/** The answer as JSON, whether the service sent it as a success or as an error; null when it is something else. */
internal fun Response<ResponseBody>.json(): JsonElement? =
    runCatching { (body() ?: errorBody())?.use { JsonParser.parseString(it.string()) } }.getOrNull()

internal fun JsonElement?.obj(): JsonObject? = this?.takeIf { it.isJsonObject }?.asJsonObject

internal fun JsonObject.text(name: String): String? =
    get(name)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }

internal fun JsonObject.number(name: String): Long? = text(name)?.toDoubleOrNull()?.toLong()
