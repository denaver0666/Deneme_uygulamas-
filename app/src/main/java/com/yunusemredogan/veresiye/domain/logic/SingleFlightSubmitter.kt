package com.yunusemredogan.veresiye.domain.logic

import java.util.concurrent.atomic.AtomicBoolean

sealed interface SubmitAttempt<out T> {
    data class Executed<T>(val value: T) : SubmitAttempt<T>
    data object IgnoredAlreadyInFlight : SubmitAttempt<Nothing>
}

/**
 * Kaydet butonuna arka arkaya hızlıca iki kez basıldığında çift kayıt oluşmasını
 * atomik olarak engelleyen tek-işlem koruyucusu.
 */
class SingleFlightSubmitter {

    private val inFlight = AtomicBoolean(false)

    val isSubmitting: Boolean
        get() = inFlight.get()

    suspend fun <T> runIfIdle(block: suspend () -> T): SubmitAttempt<T> {
        if (!inFlight.compareAndSet(false, true)) {
            return SubmitAttempt.IgnoredAlreadyInFlight
        }
        return try {
            SubmitAttempt.Executed(block())
        } finally {
            inFlight.set(false)
        }
    }
}
