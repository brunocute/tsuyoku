package com.tsuyoku.data

import kotlinx.serialization.Serializable
import java.util.UUID

/*
 * Water tracking was removed on 5 Dec (design/UX.md A9). These types stay only so an older
 * water.json still loads, stays in backups and restores unchanged. Nothing reads or shows it.
 */

@Serializable
data class WaterEntry(
    val id: String = UUID.randomUUID().toString(),
    val atMs: Long,
    val ml: Int,
)

@Serializable
data class WaterLog(
    val goalMl: Int = 2_500,
    val entries: List<WaterEntry> = emptyList(),
)
