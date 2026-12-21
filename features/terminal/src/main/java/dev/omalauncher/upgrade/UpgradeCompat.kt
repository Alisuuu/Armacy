package dev.omalauncher.upgrade

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

object Versioned {
    fun readFile(file: File, version: Int): JSONObject? =
        if (file.isFile) runCatching { JSONObject(file.readText()) }.getOrNull() else null

    fun write(version: Int, data: JSONObject): String = data.toString()
}

fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    return List(length()) { i -> optString(i) }.filter { it.isNotEmpty() }
}
