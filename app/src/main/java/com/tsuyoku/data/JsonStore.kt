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
 * Save failures, for a short "Couldn't save" note on screen. The change itself has already
 * been rolled back by the store.
 */
object SaveErrors {
    private val _events = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: kotlinx.coroutines.flow.SharedFlow<String> = _events
    fun report(what: String) { _events.tryEmit(what) }
}

/**
 * A tiny persistent store: one JSON file in app-private storage holding one value.
 *
 * Reads happen once at construction; [data] then always reflects the latest value. Changes are
 * optimistic (FIXES.md item 8): [data] shows a change the moment [update] is called, and the
 * write follows in order. Writes are serialised by a mutex and are atomic (temp file + move), so
 * a crash mid-write can't corrupt the file. If a write fails, only that change is taken back out:
 * [data] becomes what's on disk with the changes still waiting re-applied, and [SaveErrors]
 * hears about it. Transforms run twice (shown, then saved), so they must be pure.
 * An unreadable file is moved aside to `<name>.corrupt` and the default is used.
 */
class JsonStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    default: T,
    private val writer: (File, String) -> Unit = ::atomicWrite,
) {
    private val defaultValue = default
    /** The file's name, used as its key in the cloud backup (item 27). */
    val name: String get() = file.name
    fun exportJson(): String = AppJson.encodeToString(serializer, value)
    /** Replaces the data with [text] (a backup or a merge); throws if it doesn't parse. */
    suspend fun importJson(text: String) { val v = AppJson.decodeFromString(serializer, text); update { v } }
    suspend fun reset() { update { defaultValue } }

    private val mutex = Mutex()
    private val lock = Any()
    private var persisted: T = load(default)
    private val pending = ArrayList<(T) -> T>()
    private val _data = MutableStateFlow(persisted)
    val data: StateFlow<T> = _data.asStateFlow()

    val value: T get() = _data.value

    /** Shows the change at once, then saves it. Returns the saved value (or, if saving failed, what's on disk). */
    suspend fun update(transform: (T) -> T): T {
        synchronized(lock) {
            pending += transform
            _data.value = transform(_data.value)
        }
        return mutex.withLock {
            val target = synchronized(lock) { transform(persisted) }
            val ok = try {
                withContext(Dispatchers.IO) { writer(file, AppJson.encodeToString(serializer, target)) }
                true
            } catch (e: Exception) {
                false
            }
            synchronized(lock) {
                pending.remove(transform)
                if (ok) persisted = target
                // Re-derive what's shown: disk plus the changes still waiting, in order.
                _data.value = pending.fold(persisted) { acc, t -> t(acc) }
            }
            if (!ok) SaveErrors.report(file.nameWithoutExtension)
            if (ok) target else persisted
        }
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
}

/** Temp file then an atomic move, so a crash mid-write leaves the old file. */
fun atomicWrite(file: File, text: String) {
    file.parentFile?.mkdirs()
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeText(text)
    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}
