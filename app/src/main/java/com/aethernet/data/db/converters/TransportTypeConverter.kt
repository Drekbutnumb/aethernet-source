package com.aethernet.data.db.converters

import androidx.room.TypeConverter
import com.aethernet.core.TransportType



class TransportTypeConverter {
    @TypeConverter
    fun fromTransportType(type: TransportType): String = type.name
    
    @TypeConverter
    fun toTransportType(value: String): TransportType = TransportType.valueOf(value)
}
