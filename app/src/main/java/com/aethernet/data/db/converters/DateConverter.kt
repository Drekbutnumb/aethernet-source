package com.aethernet.data.db.converters

import androidx.room.TypeConverter
import com.aethernet.data.entities.ChunkStatus
import java.util.Date



class DateConverter {
    @TypeConverter
    fun fromTimestamp(value: Long?): Date? = value?.let { Date(it) }
    
    @TypeConverter
    fun dateToTimestamp(date: Date?): Long? = date?.time
    @TypeConverter
    fun fromChunkStatus(status: ChunkStatus?): String? = status?.name

    @TypeConverter
    fun toChunkStatus(value: String?): ChunkStatus? = value?.let { ChunkStatus.valueOf(it) }
}
