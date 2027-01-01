package com.yunusemredogan.veresiye.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Müşteri grupları tablosu erişimi.
 * Bir grup silinmeden önce müşterilerdeki group_id alanları aynı transaction içinde NULL yapılır;
 * hiçbir müşteri veya hareket silinmez.
 */
@Dao
interface CustomerGroupDao {

    @Query("SELECT * FROM customer_groups ORDER BY name COLLATE NOCASE ASC, id ASC")
    fun observeAllGroups(): Flow<List<CustomerGroupEntity>>

    @Query("SELECT * FROM customer_groups ORDER BY id ASC")
    suspend fun getAllGroupsOnce(): List<CustomerGroupEntity>

    @Query("SELECT * FROM customer_groups WHERE id = :groupId LIMIT 1")
    suspend fun getGroupById(groupId: Long): CustomerGroupEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGroup(group: CustomerGroupEntity): Long

    @Query("UPDATE customer_groups SET name = :name WHERE id = :groupId")
    suspend fun updateGroupName(groupId: Long, name: String): Int

    @Query("DELETE FROM customer_groups WHERE id = :groupId")
    suspend fun deleteGroupById(groupId: Long): Int

    // --- Şifreli yedekleme ve atomik geri yükleme içindir ---

    @Query("SELECT * FROM customer_groups ORDER BY id ASC")
    suspend fun getAllGroupsForBackup(): List<CustomerGroupEntity>

    @Query("DELETE FROM customer_groups")
    suspend fun deleteAllGroupsForRestore()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGroupsForRestore(groups: List<CustomerGroupEntity>)
}
