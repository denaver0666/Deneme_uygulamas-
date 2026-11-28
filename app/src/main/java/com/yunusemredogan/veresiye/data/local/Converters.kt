package com.yunusemredogan.veresiye.data.local

import androidx.room.TypeConverter
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType

class LedgerConverters {

    @TypeConverter
    fun fromEntryType(value: LedgerEntryType): String = value.name

    @TypeConverter
    fun toEntryType(raw: String): LedgerEntryType = LedgerEntryType.valueOf(raw)
}
