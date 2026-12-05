package com.tsuyoku.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Where models live: the app's private folder, so no storage permission is ever needed. */
class ModelFiles(context: Context) {
    val dir = File(context.filesDir, "models").apply { mkdirs() }
    fun file(m: LocalModel) = File(dir, m.fileName)
    fun part(m: LocalModel) = File(dir, m.fileName + ".part")
    /** Written once the checksum passed, so it isn't recomputed on every start. */
    private fun okMark(m: LocalModel) = File(dir, m.fileName + ".ok")
    fun ready(m: LocalModel) = file(m).let { it.exists() && it.length() == m.sizeBytes } && okMark(m).exists()
    fun markReady(m: LocalModel) { okMark(m).writeText(m.sha256) }
    fun remove(m: LocalModel) { file(m).delete(); part(m).delete(); okMark(m).delete() }
    fun partBytes(m: LocalModel) = part(m).takeIf { it.exists() }?.length() ?: 0L
    fun installed() = LocalModel.entries.filter { ready(it) }
}

/** What the settings screen shows for one download. */
sealed interface DownloadState {
    data object Idle : DownloadState
    data class Waiting(val forWifi: Boolean) : DownloadState
    data class Running(val bytes: Long, val total: Long) : DownloadState
    data class Checking(val bytes: Long, val total: Long) : DownloadState
    data object Done : DownloadState
    data class Failed(val reason: String) : DownloadState
}

/**
 * Downloads a model in the background with WorkManager: Wi-Fi only unless mobile data was
 * allowed, resumes from the saved part after any stop, then checks the SHA-256 before the file
 * is used. Only ever started by a tap after the size was shown.
 */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        const val KEY_MODEL = "model"
        const val KEY_BYTES = "bytes"
        const val KEY_TOTAL = "total"
        const val KEY_CHECKING = "checking"
        const val KEY_ERROR = "error"
        private const val CHANNEL = "model_download"
        private const val NOTE_ID = 7301

        fun workName(m: LocalModel) = "model-download-${m.name}"

        fun start(context: Context, m: LocalModel, allowMobileData: Boolean) {
            val req = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(KEY_MODEL to m.name))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (allowMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED)
                        .setRequiresStorageNotLow(true)
                        .build(),
                )
                .addTag("model-download")
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(workName(m), ExistingWorkPolicy.REPLACE, req)
        }

        /** Stops the download. [keepPart]: pause (resume later) or cancel (delete what's there). */
        fun stop(context: Context, m: LocalModel, keepPart: Boolean) {
            WorkManager.getInstance(context).cancelUniqueWork(workName(m))
            if (!keepPart) ModelFiles(context).part(m).delete()
        }

        fun state(context: Context, m: LocalModel, allowMobileData: () -> Boolean): Flow<DownloadState> =
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(workName(m)).map { list ->
                val files = ModelFiles(context)
                val w = list.firstOrNull()
                when {
                    files.ready(m) -> DownloadState.Done
                    w == null -> DownloadState.Idle
                    w.state == WorkInfo.State.ENQUEUED || w.state == WorkInfo.State.BLOCKED -> DownloadState.Waiting(forWifi = !allowMobileData())
                    w.state == WorkInfo.State.RUNNING -> {
                        val p = w.progress
                        val total = p.getLong(KEY_TOTAL, m.sizeBytes)
                        val bytes = p.getLong(KEY_BYTES, files.partBytes(m))
                        if (p.getBoolean(KEY_CHECKING, false)) DownloadState.Checking(bytes, total) else DownloadState.Running(bytes, total)
                    }
                    w.state == WorkInfo.State.FAILED -> DownloadState.Failed(w.outputData.getString(KEY_ERROR) ?: "The download didn't finish.")
                    w.state == WorkInfo.State.SUCCEEDED -> if (files.ready(m)) DownloadState.Done else DownloadState.Failed("The file didn't pass its check.")
                    else -> DownloadState.Idle // cancelled: paused or stopped
                }
            }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val m = LocalModel.byId(inputData.getString(KEY_MODEL)) ?: return@withContext Result.failure()
        val files = ModelFiles(applicationContext)
        if (files.ready(m)) return@withContext Result.success()
        runCatching { setForeground(foreground(m, 0)) } // long downloads keep going with the screen off
        val part = files.part(m)
        try {
            download(m, part)
        } catch (e: IOException) {
            // Network dropped or the worker was stopped: the part stays and the next run resumes.
            return@withContext if (runAttemptCount < 8) Result.retry() else Result.failure(workDataOf(KEY_ERROR to "The connection kept dropping. Try again on steady Wi-Fi."))
        } catch (e: FailedDownload) {
            return@withContext Result.failure(workDataOf(KEY_ERROR to e.message))
        }
        // Checksum before use: a bad or tampered file is deleted, never loaded.
        setProgress(workDataOf(KEY_BYTES to 0L, KEY_TOTAL to m.sizeBytes, KEY_CHECKING to true))
        var last = 0L
        val sum = Checksum.sha256(part) { b -> if (b - last > 50_000_000L) { last = b; setProgressAsync(workDataOf(KEY_BYTES to b, KEY_TOTAL to m.sizeBytes, KEY_CHECKING to true)) } }
        if (sum != m.sha256) {
            part.delete()
            return@withContext Result.failure(workDataOf(KEY_ERROR to "The downloaded file didn't match its checksum, so it was deleted. Try again."))
        }
        val dest = files.file(m)
        dest.delete()
        if (!part.renameTo(dest)) return@withContext Result.failure(workDataOf(KEY_ERROR to "Couldn't save the model file."))
        files.markReady(m)
        Result.success()
    }

    private class FailedDownload(msg: String) : Exception(msg)

    private suspend fun download(m: LocalModel, part: File) {
        var have = part.takeIf { it.exists() }?.length() ?: 0L
        if (have > m.sizeBytes) { part.delete(); have = 0 }
        if (have == m.sizeBytes) return
        val free = part.parentFile?.usableSpace ?: 0L
        if (free < m.sizeBytes - have + 200_000_000L) throw FailedDownload("Not enough space: ${LocalModel.sizeText(m.sizeBytes - have + 200_000_000L)} needed, ${LocalModel.sizeText(free)} free.")
        val conn = (URL(m.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000; readTimeout = 30_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Tsuyoku-Android")
            Resume.rangeHeader(have)?.let { setRequestProperty("Range", it) }
        }
        try {
            val code = conn.responseCode
            when (Resume.decide(code, conn.getHeaderField("Content-Range"), have)) {
                Resume.Decision.APPEND -> Unit
                Resume.Decision.RESTART -> { have = 0; part.delete(); if (code == 416) throw IOException("range") }
                Resume.Decision.FAIL -> if (code in 500..599) throw IOException("server $code") else throw FailedDownload("The download server answered $code. Try again later.")
            }
            conn.inputStream.use { input ->
                FileOutputStream(part, have > 0).use { out ->
                    val buf = ByteArray(1 shl 16)
                    var lastReport = 0L
                    var lastNote = 0L
                    while (true) {
                        if (isStopped) throw IOException("stopped")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); have += n
                        if (have > m.sizeBytes) throw FailedDownload("The server sent more than expected, so the download stopped.")
                        if (have - lastReport >= 4_000_000L) {
                            lastReport = have
                            setProgress(workDataOf(KEY_BYTES to have, KEY_TOTAL to m.sizeBytes))
                            if (have - lastNote >= 40_000_000L) { lastNote = have; runCatching { setForeground(foreground(m, (have * 100 / m.sizeBytes).toInt())) } }
                        }
                    }
                }
            }
            if (have != m.sizeBytes) throw IOException("short")
        } finally {
            conn.disconnect()
        }
    }

    private fun foreground(m: LocalModel, pct: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "AI model download", NotificationManager.IMPORTANCE_LOW))
        val note = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading ${m.label}")
            .setContentText("$pct% of ${m.sizeText}. Stop it any time in Settings.")
            .setProgress(100, pct, false)
            .setOngoing(true).setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTE_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(NOTE_ID, note)
    }
}

