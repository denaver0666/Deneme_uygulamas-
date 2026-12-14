package com.yunusemredogan.veresiye.data.local

import androidx.room.TypeConverter
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod

class LedgerConverters {

    @TypeConverter
    fun fromEntryType(value: LedgerEntryType): String = value.name

    @TypeConverter
    fun toEntryType(raw: String): LedgerEntryType = LedgerEntryType.valueOf(raw)

    @TypeConverter
    fun fromAccountType(value: AccountType): String = value.name

    @TypeConverter
    fun toAccountType(raw: String?): AccountType = AccountType.fromStorageOrDefault(raw)

    @TypeConverter
    fun fromPaymentMethod(value: PaymentMethod?): String? = value?.name

    @TypeConverter
    fun toPaymentMethod(raw: String?): PaymentMethod? = PaymentMethod.fromStorageOrNull(raw)
}
