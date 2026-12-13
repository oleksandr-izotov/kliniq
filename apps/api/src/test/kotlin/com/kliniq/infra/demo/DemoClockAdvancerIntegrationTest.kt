package com.kliniq.infra.demo

import com.kliniq.db.tables.references.BOOKINGS
import com.kliniq.db.tables.references.OPERATING_ROOMS
import com.kliniq.db.tables.references.USERS
import com.kliniq.domain.booking.BookingStatus
import com.kliniq.infra.security.PasswordHasher
import com.kliniq.persistence.booking.BookingFilter
import com.kliniq.persistence.booking.BookingRepository
import com.kliniq.persistence.clinic.ClinicSettingsRepository
import com.kliniq.persistence.or.OperatingRoomRepository
import com.kliniq.persistence.user.UserRepository
import com.kliniq.support.TestcontainersConfig
import com.kliniq.usecase.booking.TransitionBookingUseCase
import org.assertj.core.api.Assertions.assertThat
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.DefaultApplicationArguments
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import java.time.Clock
import java.time.OffsetDateTime
import java.time.ZoneOffset

@SpringBootTest
@Import(TestcontainersConfig::class)
@ActiveProfiles("test")
@Suppress("LongParameterList")
class DemoClockAdvancerIntegrationTest
    @Autowired
    constructor(
        private val users: UserRepository,
        private val rooms: OperatingRoomRepository,
        private val bookings: BookingRepository,
        private val clinic: ClinicSettingsRepository,
        private val hasher: PasswordHasher,
        private val transitions: TransitionBookingUseCase,
        private val dsl: DSLContext,
    ) {
        @BeforeEach
        @AfterEach
        fun clean() {
            dsl.deleteFrom(BOOKINGS).execute()
            dsl.deleteFrom(OPERATING_ROOMS).execute()
            dsl.deleteFrom(USERS).where(USERS.EMAIL.like("%@kliniq-demo.local")).execute()
        }

        @Test
        fun `advance moves bookings through the lifecycle and leaves cancelled alone`() {
            DemoDataSeeder(users, rooms, bookings, clinic, hasher).run(DefaultApplicationArguments())
            val advancer = DemoClockAdvancer(bookings, transitions, Clock.systemUTC())
            val cancelled = bookings.findFiltered(BookingFilter(status = BookingStatus.CANCELLED)).map { it.id }.toSet()
            assertThat(cancelled).isNotEmpty()

            // Midpoint in the future: some in progress, some done, rest scheduled.
            val all = bookings.findFiltered(BookingFilter()).filter { it.id !in cancelled }
            val mid = all.map { it.startsAt }.sorted()[all.size * 3 / 4].plusMinutes(1)
            advancer.advance(mid)
            val afterMid = bookings.findFiltered(BookingFilter()).associateBy { it.id }
            afterMid.values.filter { it.id !in cancelled }.forEach {
                val expected =
                    when {
                        !it.endsAt.isAfter(mid) -> BookingStatus.COMPLETED
                        !it.startsAt.isAfter(mid) -> BookingStatus.IN_PROGRESS
                        else -> BookingStatus.SCHEDULED
                    }
                assertThat(it.status).`as`(it.opType).isEqualTo(expected)
            }

            // Far future: everything non-cancelled completes; idempotent afterwards.
            val far = OffsetDateTime.now(ZoneOffset.UTC).plusYears(1)
            advancer.advance(far)
            val end = bookings.findFiltered(BookingFilter())
            assertThat(end.filter { it.id !in cancelled }.map { it.status }).containsOnly(BookingStatus.COMPLETED)
            assertThat(end.filter { it.id in cancelled }.map { it.status }).containsOnly(BookingStatus.CANCELLED)
            assertThat(advancer.advance(far)).isZero()
        }
    }
