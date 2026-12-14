package de.volab.app.domain.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

sealed class BackupError(message: String) : Exception(message) {
    class NotABackup : BackupError("no data.json / not a VoLab backup")

    class TooNew(val version: Int) : BackupError("backup schema $version is newer than supported $CURRENT_SCHEMA")

    class Corrupt : BackupError("data.json is not readable")
}

/** Reads data.json of any supported schema version and upgrades it step by step. */
object BackupMigrator {
    private val json = Json { ignoreUnknownKeys = true }

    /** Upgrade steps: key = from-version, value = transformation to from-version + 1. */
    private val steps: Map<Int, (JsonObject) -> JsonObject> = mapOf(
        // Addendum 01: importPermission (OFF | TEXT_ONLY | IMAGE) → importEnabled + onlineImportAllowed (same rule as the DB).
        1 to { obj ->
            val learners = obj["learners"]?.jsonArray?.map { el ->
                val l = el.jsonObject
                val old = l["importPermission"]?.jsonPrimitive?.contentOrNull ?: "OFF"
                JsonObject(
                    l - "importPermission" + mapOf(
                        "importEnabled" to JsonPrimitive(true),
                        "onlineImportAllowed" to JsonPrimitive(old != "OFF"),
                    ),
                )
            }
            JsonObject(
                obj + mapOf("schemaVersion" to JsonPrimitive(2)) + (learners?.let { mapOf("learners" to JsonArray(it)) } ?: emptyMap()),
            )
        },
    )

    fun read(text: String): BackupFile {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrElse { throw BackupError.Corrupt() }
        val version = runCatching { root["schemaVersion"]!!.jsonPrimitive.int }.getOrElse { throw BackupError.NotABackup() }
        if (version > CURRENT_SCHEMA) throw BackupError.TooNew(version)
        var obj = root
        for (v in version until CURRENT_SCHEMA) {
            obj = steps[v]?.invoke(obj) ?: throw BackupError.Corrupt()
        }
        return runCatching { json.decodeFromJsonElement(BackupFile.serializer(), obj) }.getOrElse { throw BackupError.Corrupt() }
    }

    /** encodeDefaults: schemaVersion and all fields must always be written, even if they equal the default. */
    private val writer = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    fun write(file: BackupFile): String = writer.encodeToString(BackupFile.serializer(), file)
}
