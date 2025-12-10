package com.aethernet.data.db.converters

import androidx.room.TypeConverter
import com.aethernet.data.entities.MediaMessageType



class MessageTypeConverter {
    @TypeConverter
    fun fromMessageType(type: MediaMessageType): String = type.name
    
    @TypeConverter
    fun toMessageType(value: String): MediaMessageType = MediaMessageType.valueOf(value)
}
