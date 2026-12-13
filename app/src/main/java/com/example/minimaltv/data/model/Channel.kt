package com.example.minimaltv.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "channels")
data class Channel(
    @PrimaryKey
    val id: String,
    val playlistId: String,
    val name: String,
    val thumbnail: String? = null,
    val category: String,
    val currentProgram: String? = null,
    val isFavorite: Boolean = false,
    val streamUrl: String,
    val resolution: String = "HD",
    val lastWatched: Long = 0,
    @ColumnInfo(defaultValue = "''") val streamType: String = "",
    @ColumnInfo(defaultValue = "''") val tvgId: String = "",
    @ColumnInfo(defaultValue = "''") val tvgName: String = "",
    @ColumnInfo(defaultValue = "''") val number: String = "",
    @ColumnInfo(defaultValue = "''") val country: String = "",
    @ColumnInfo(defaultValue = "''") val description: String = "",
    @ColumnInfo(defaultValue = "''") val sourceFormat: String = "",
    @ColumnInfo(defaultValue = "''") val aliasesJson: String = "",
    @ColumnInfo(defaultValue = "''") val alternativesJson: String = "",
    val live: Boolean? = null,
    val featured: Boolean? = null,
    @ColumnInfo(defaultValue = "''") val httpReferer: String = "",
    @ColumnInfo(defaultValue = "''") val httpUserAgent: String = ""
)
