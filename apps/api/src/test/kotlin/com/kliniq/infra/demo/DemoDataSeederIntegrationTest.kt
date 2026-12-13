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

@SpringBootTest
@Import(TestcontainersConfig::class)
@ActiveProfiles("test")
class DemoDataSeederIntegrationTest
    @Autowired
    constructor(
        private val users: UserRepository,
        private val rooms: OperatingRoomRepository,
        private val bookings: BookingRepository,
        private val clinic: ClinicSettingsRepository,
        private val hasher: PasswordHasher,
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
        fun `seed is dense, consistent and idempotent`() {
            val seeder = DemoDataSeeder(users, rooms, bookings, clinic, hasher)
            seeder.run(DefaultApplicationArguments())
            seeder.run(DefaultApplicationArguments())

            assertThat(rooms.listAll(includeRetired = true)).hasSize(4)
            val all = bookings.findFiltered(BookingFilter())
            assertThat(all.size).isGreaterThan(100)
            assertThat(all.map { it.patientRef }).doesNotHaveDuplicates()
            assertThat(all.map { it.status }).contains(
                BookingStatus.COMPLETED,
                BookingStatus.SCHEDULED,
                BookingStatus.CANCELLED,
            )

            val zone = java.time.ZoneId.of("Europe/Berlin")
            val byRoomDay = all.groupBy { it.operatingRoomId to it.startsAt.atZoneSameInstant(zone).toLocalDate() }
            byRoomDay.values.forEach { day ->
                val lastEnd = day.maxOf { it.endsAt.atZoneSameInstant(zone).toLocalTime() }
                assertThat(lastEnd).isBetween(java.time.LocalTime.of(17, 30), java.time.LocalTime.of(19, 0))
            }

            val live = all.filter { it.status != BookingStatus.CANCELLED }
            live.groupBy { it.surgeonId }.values.forEach { list ->
                val sorted = list.sortedBy { it.startsAt }
                sorted.zipWithNext().forEach { (a, b) ->
                    assertThat(a.endsAt).isBeforeOrEqualTo(b.startsAt)
                }
            }
        }
    }
