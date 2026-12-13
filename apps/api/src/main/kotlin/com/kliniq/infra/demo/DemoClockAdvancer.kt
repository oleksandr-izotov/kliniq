package com.kliniq.infra.demo

import com.kliniq.domain.booking.BookingStatus
import com.kliniq.persistence.booking.BookingFilter
import com.kliniq.persistence.booking.BookingRepository
import com.kliniq.usecase.booking.TransitionBookingUseCase
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.OffsetDateTime

/**
 * Demo-only: keeps the seeded schedule "alive" by moving bookings through
 * their lifecycle as wall-clock time passes. Goes through the same use case
 * as the REST API, so audit rows and realtime events fire and open tabs
 * update live. Only exists when `app.demo.seed=true`.
 */
@Component
@ConditionalOnProperty(name = ["app.demo.seed"], havingValue = "true")
class DemoClockAdvancer(
    private val bookings: BookingRepository,
    private val transitions: TransitionBookingUseCase,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelay = TICK_MS, initialDelay = TICK_MS)
    fun tick() {
        runCatching { advance(OffsetDateTime.now(clock)) }
            .onFailure { log.warn("demo-clock: tick failed", it) }
    }

    /** Applies all due transitions as of [now]; returns how many were made. */
    fun advance(now: OffsetDateTime): Int {
        var changed = 0
        val due =
            bookings.findFiltered(
                BookingFilter(status = BookingStatus.SCHEDULED, toExclusive = now.plusSeconds(1)),
            )
        due.filter { !it.startsAt.isAfter(now) }.forEach { b ->
            if (step(b.id, b.surgeonId, BookingStatus.IN_PROGRESS)) changed++
        }
        bookings
            .findFiltered(BookingFilter(status = BookingStatus.IN_PROGRESS))
            .filter { !it.endsAt.isAfter(now) }
            .forEach { b ->
                if (step(b.id, b.surgeonId, BookingStatus.COMPLETED)) changed++
            }
        if (changed > 0) log.info("demo-clock: {} booking transition(s) applied", changed)
        return changed
    }

    private fun step(
        id: java.util.UUID,
        actor: java.util.UUID,
        target: BookingStatus,
    ): Boolean = transitions.transition(actor, id, target) is TransitionBookingUseCase.Result.Success

    private companion object {
        const val TICK_MS = 60_000L
    }
}
