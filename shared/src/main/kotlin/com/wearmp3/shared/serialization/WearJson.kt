package com.wearmp3.shared.serialization

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

object WearJson {
    @OptIn(ExperimentalSerializationApi::class)
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    inline fun <reified T> encodeToString(value: T): String =
        json.encodeToString(value)

    inline fun <reified T> decodeFromString(raw: String): T =
        json.decodeFromString(raw)

    inline fun <reified T> encodeToBytes(value: T): ByteArray =
        json.encodeToString(value).encodeToByteArray()

    inline fun <reified T> decodeFromBytes(bytes: ByteArray): T =
        json.decodeFromString(bytes.decodeToString())
}
