package com.tsuyoku.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * A tiny persistent store: one JSON file in app-private storage holding one value.
 *
 * Reads happen once at construction; [data] then always reflects the latest value. Writes are
 * serialised by a mutex and are atomic (temp file + move), so a crash mid-write can't corrupt
 * the file. An unreadable file is moved aside to `<name>.corrupt` and the default is used.
 */
class JsonStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    default: T,
) {
    private val mutex = Mutex()
    private val _data = MutableStateFlow(load(default))
    val data: StateFlow<T> = _data.asStateFlow()

    val value: T get() = _data.value

    suspend fun update(transform: (T) -> T): T = mutex.withLock {
        val next = transform(_data.value)
        withContext(Dispatchers.IO) { write(next) }
        _data.value = next
        next
    }

    /** For callers without a coroutine, e.g. an app widget's broadcast receiver. */
    fun updateBlocking(transform: (T) -> T): T = runBlocking { update(transform) }

    private fun load(default: T): T {
        if (!file.exists()) return default
        return try {
            AppJson.decodeFromString(serializer, file.readText())
        } catch (e: Exception) {
            file.renameTo(File(file.parentFile, file.name + ".corrupt"))
            default
        }
    }

    private fun write(value: T) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(AppJson.encodeToString(serializer, value))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
