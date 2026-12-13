package de.volab.app.data.db

import androidx.room.TypeConverter
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class Converters {
    private val listSerializer = ListSerializer(String.serializer())

    @TypeConverter
    fun fromStringList(value: List<String>): String = Json.encodeToString(listSerializer, value)

    @TypeConverter
    fun toStringList(value: String): List<String> =
        if (value.isBlank()) emptyList() else runCatching { Json.decodeFromString(listSerializer, value) }.getOrDefault(emptyList())

    @TypeConverter
    fun fromPermission(value: ImportPermission): String = value.name

    @TypeConverter
    fun toPermission(value: String): ImportPermission = runCatching { ImportPermission.valueOf(value) }.getOrDefault(ImportPermission.OFF)

    @TypeConverter
    fun fromDirection(value: Direction): String = value.name

    @TypeConverter
    fun toDirection(value: String): Direction = Direction.valueOf(value)
}
