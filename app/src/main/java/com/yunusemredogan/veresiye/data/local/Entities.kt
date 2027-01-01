package com.yunusemredogan.veresiye.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod

@Entity(
    tableName = "customer_groups",
    indices = [
        Index(value = ["name"]),
    ],
)
data class CustomerGroupEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long,
)

@Entity(
    tableName = "customers",
    indices = [
        Index(value = ["name"]),
        Index(value = ["is_archived"]),
        Index(value = ["group_id"]),
    ],
)
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "phone")
    val phone: String? = null,
    @ColumnInfo(name = "is_archived")
    val isArchived: Boolean = false,
    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long,
    @ColumnInfo(name = "updated_at_millis")
    val updatedAtMillis: Long,
    @ColumnInfo(name = "account_type", defaultValue = "'INDIVIDUAL'")
    val accountType: AccountType = AccountType.INDIVIDUAL,
    @ColumnInfo(name = "company_title")
    val companyTitle: String? = null,
    @ColumnInfo(name = "tax_office")
    val taxOffice: String? = null,
    @ColumnInfo(name = "tax_number")
    val taxNumber: String? = null,
    @ColumnInfo(name = "group_id")
    val groupId: Long? = null,
)

@Entity(
    tableName = "ledger_entries",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customer_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = LedgerEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["reverses_entry_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["customer_id"]),
        Index(value = ["entry_date_millis"]),
        Index(value = ["due_date_millis"]),
        Index(value = ["reverses_entry_id"], unique = true),
    ],
)
data class LedgerEntryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "customer_id")
    val customerId: Long,
    @ColumnInfo(name = "entry_type")
    val entryType: LedgerEntryType,
    @ColumnInfo(name = "signed_amount_kurus")
    val signedAmountKurus: Long,
    @ColumnInfo(name = "entry_date_millis")
    val entryDateMillis: Long,
    @ColumnInfo(name = "due_date_millis")
    val dueDateMillis: Long? = null,
    @ColumnInfo(name = "note")
    val note: String? = null,
    @ColumnInfo(name = "reverses_entry_id")
    val reversesEntryId: Long? = null,
    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long,
    @ColumnInfo(name = "payment_method")
    val paymentMethod: PaymentMethod? = null,
)

data class CustomerWithBalanceRow(
    @Embedded
    val customer: CustomerEntity,
    @ColumnInfo(name = "balance_kurus")
    val balanceKurus: Long,
)

fun CustomerGroupEntity.toDomain(): CustomerGroup = CustomerGroup(
    id = id,
    name = name,
    createdAtMillis = createdAtMillis,
)

fun CustomerEntity.toDomain(): Customer = Customer(
    id = id,
    name = name,
    phone = phone,
    isArchived = isArchived,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
    accountType = accountType,
    companyTitle = companyTitle,
    taxOffice = taxOffice,
    taxNumber = taxNumber,
    groupId = groupId,
)

fun LedgerEntryEntity.toDomain(): LedgerEntry = LedgerEntry(
    id = id,
    customerId = customerId,
    entryType = entryType,
    signedAmountKurus = signedAmountKurus,
    entryDateMillis = entryDateMillis,
    dueDateMillis = dueDateMillis,
    note = note,
    reversesEntryId = reversesEntryId,
    createdAtMillis = createdAtMillis,
    paymentMethod = paymentMethod,
)

fun CustomerWithBalanceRow.toDomain(): CustomerWithBalance = CustomerWithBalance(
    customer = customer.toDomain(),
    balanceKurus = balanceKurus,
)
