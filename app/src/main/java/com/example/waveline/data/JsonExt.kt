package com.example.waveline.data

import org.json.JSONArray
import org.json.JSONObject

/** Tolerant readers: a missing or malformed array becomes an empty list instead of an exception. */
internal fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { i -> optString(i, "").takeIf { it.isNotBlank() } }
}

internal fun JSONArray?.toObjectList(): List<JSONObject> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { i -> optJSONObject(i) }
}

internal fun Iterable<String>.toJsonArray(): JSONArray {
    val array = JSONArray()
    forEach { array.put(it) }
    return array
}
