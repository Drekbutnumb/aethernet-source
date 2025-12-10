package com.aethernet.data.db.converters

import androidx.room.TypeConverter
import com.aethernet.data.entities.ChunkStatus

class ChunkStatusConverter {
    @TypeConverter
    fun fromChunkStatus(status: ChunkStatus): String = status.name

    @TypeConverter
    fun toChunkStatus(value: String): ChunkStatus = ChunkStatus.valueOf(value)
}