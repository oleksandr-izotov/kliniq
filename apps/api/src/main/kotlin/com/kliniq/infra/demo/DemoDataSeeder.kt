package com.kliniq.infra.demo

import com.github.f4b6a3.uuid.UuidCreator
import com.kliniq.domain.booking.BookingStatus
import com.kliniq.domain.booking.NewBooking
import com.kliniq.domain.or.NewOperatingRoom
import com.kliniq.domain.or.OperatingRoom
import com.kliniq.domain.user.NewUser
import com.kliniq.domain.user.Role
import com.kliniq.domain.user.Specialty
import com.kliniq.domain.user.User
import com.kliniq.infra.security.PasswordHasher
import com.kliniq.persistence.booking.BookingRepository
import com.kliniq.persistence.clinic.ClinicSettingsPatch
import com.kliniq.persistence.clinic.ClinicSettingsRepository
import com.kliniq.persistence.or.OperatingRoomRepository
import com.kliniq.persistence.user.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Random
import java.util.UUID

/**
 * Demo-data bootstrapper. Activates only when `app.demo.seed=true`
 * (env var `APP_DEMO_SEED=true` on Coolify) so a real clinical deploy
 * never receives this data — the bean simply doesn't exist there.
 *
 * Idempotent by design: if any operating rooms are present, the seed
 * has already run (or a real admin started populating) and the runner
 * exits without touching the DB.
 *
 * Lives in `infra/demo` rather than under `usecase/` because it's an
 * infrastructure concern (one-shot DB initialisation), not a business
 * use case the SPA can invoke.
 */
@Component
@ConditionalOnProperty(name = ["app.demo.seed"], havingValue = "true")
class DemoDataSeeder(
    private val users: UserRepository,
    private val operatingRooms: OperatingRoomRepository,
    private val bookings: BookingRepository,
    private val clinic: ClinicSettingsRepository,
    private val passwordHasher: PasswordHasher,
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional
    override fun run(args: ApplicationArguments) {
        if (operatingRooms.listAll(includeRetired = true).isNotEmpty()) {
            log.info("demo-seed: operating rooms already exist; skipping (idempotent)")
            return
        }

        log.info("demo-seed: starting (app.demo.seed=true)")
        seedClinicSettings()
        val rooms = seedOperatingRooms()
        val surgeons = seedSurgeons()
        val bookingCount = seedBookings(rooms, surgeons)

        log.info(
            "demo-seed: COMPLETE — {} rooms, {} surgeons, {} bookings. " +
                "Login as drsmith / drpatel / drfischer / drkuznetsova @kliniq-demo.local " +
                "with password '{}'.",
            rooms.size,
            surgeons.size,
            bookingCount,
            DEMO_PASSWORD,
        )
    }

    private fun seedClinicSettings() {
        clinic.update(
            ClinicSettingsPatch(
                workingHoursStart = LocalTime.of(WORKING_HOURS_START, 0),
                workingHoursEnd = LocalTime.of(WORKING_HOURS_END, 0),
                timezone = CLINIC_ZONE,
            ),
        )
        // Demo clinic is already fully configured by the seed; the
        // onboarding wizard (Day 58) has nothing to ask. Stamp the column
        // so the first-admin login on demo doesn't trigger the modal.
        clinic.markOnboardedIfUnset(OffsetDateTime.now(ZoneOffset.UTC))
        log.info("demo-seed: clinic settings updated + onboarded (07:00-19:00 Europe/Berlin)")
    }

    private fun seedOperatingRooms(): List<OperatingRoom> {
        val spec =
            listOf(
                Triple("OR-1", "OR 1 — General", "General-purpose theatre."),
                Triple("OR-2", "OR 2 — Cardiology", "Equipped for cardiothoracic procedures."),
                Triple("OR-3", "OR 3 — Orthopedics", "Fluoroscopy + power tools."),
                Triple("OR-4", "OR 4 — Neurosurgery", "Neuronavigation + intra-op MRI suite."),
            )
        return spec
            .map { (code, name, notes) ->
                operatingRooms.create(
                    NewOperatingRoom(
                        id = UuidCreator.getTimeOrderedEpoch(),
                        code = code,
                        name = name,
                        notes = notes,
                    ),
                )
            }.also { log.info("demo-seed: ${it.size} operating rooms created") }
    }

    private fun seedSurgeons(): List<User> {
        val passwordHash = passwordHasher.hash(DEMO_PASSWORD)
        val verifiedAt = OffsetDateTime.now(ZoneOffset.UTC)
        val spec =
            listOf(
                SurgeonSpec("drsmith@kliniq-demo.local", "Dr. Anna Smith", Specialty.CARDIOLOGY),
                SurgeonSpec("drpatel@kliniq-demo.local", "Dr. Raj Patel", Specialty.ORTHOPEDICS),
                SurgeonSpec("drfischer@kliniq-demo.local", "Dr. Lukas Fischer", Specialty.NEUROSURGERY),
                SurgeonSpec("drkuznetsova@kliniq-demo.local", "Dr. Elena Kuznetsova", Specialty.GENERAL),
                SurgeonSpec("drkeller@kliniq-demo.local", "Dr. Maria Keller", Specialty.GENERAL),
                SurgeonSpec("drweber@kliniq-demo.local", "Dr. Jonas Weber", Specialty.ORTHOPEDICS),
                SurgeonSpec("drnovak@kliniq-demo.local", "Dr. Tomas Novak", Specialty.CARDIOLOGY),
            )
        return spec
            .map { s ->
                val created =
                    users.create(
                        NewUser(
                            id = UuidCreator.getTimeOrderedEpoch(),
                            email = s.email,
                            passwordHash = passwordHash,
                            displayName = s.displayName,
                            role = Role.MANAGER,
                            isSurgeon = true,
                            specialty = s.specialty,
                        ),
                    )
                // NewUser doesn't carry emailVerifiedAt; stamp it explicitly so
                // the surgeon can log in immediately without a verification round-trip.
                users.markEmailVerified(created.id, verifiedAt)
                created
            }.also { log.info("demo-seed: ${it.size} surgeons created + pre-verified") }
    }

    @Suppress("LongMethod", "MagicNumber")
    private fun seedBookings(
        rooms: List<OperatingRoom>,
        surgeons: List<User>,
    ): Int {
        val today = LocalDate.now(CLINIC_ZONE)
        val now = OffsetDateTime.now(ZoneOffset.UTC)
        val plan = planBookings(today, rooms, surgeons)

        plan.forEach { p ->
            val startsAt =
                p.date
                    .atTime(p.start)
                    .atZone(CLINIC_ZONE)
                    .toOffsetDateTime()
            val endsAt = startsAt.plusMinutes(p.minutes.toLong())
            val created =
                bookings.create(
                    NewBooking(
                        id = UuidCreator.getTimeOrderedEpoch(),
                        operatingRoomId = p.roomId,
                        surgeonId = p.surgeonId,
                        // Creator is the surgeon themselves — saves needing a separate
                        // manager user for the demo.
                        createdById = p.surgeonId,
                        startsAt = startsAt,
                        endsAt = endsAt,
                        opType = p.opType,
                        patientRef = p.patientRef,
                    ),
                )
            applyStatus(created.id, p, startsAt, endsAt, now)
        }
        log.info("demo-seed: ${plan.size} bookings created")
        return plan.size
    }

    // Walks the FSM (SCHEDULED -> IN_PROGRESS -> COMPLETED / CANCELLED) so
    // history looks like real usage: past cases done, the one running right
    // now in progress, the future untouched.
    private fun applyStatus(
        id: UUID,
        p: BookingPlan,
        startsAt: OffsetDateTime,
        endsAt: OffsetDateTime,
        now: OffsetDateTime,
    ) {
        when {
            p.cancelled -> {
                bookings.transitionStatus(id, BookingStatus.SCHEDULED, BookingStatus.CANCELLED)
            }

            !endsAt.isAfter(now) -> {
                bookings.transitionStatus(id, BookingStatus.SCHEDULED, BookingStatus.IN_PROGRESS)
                bookings.transitionStatus(id, BookingStatus.IN_PROGRESS, BookingStatus.COMPLETED)
            }

            !startsAt.isAfter(now) -> {
                bookings.transitionStatus(id, BookingStatus.SCHEDULED, BookingStatus.IN_PROGRESS)
            }
        }
    }

    /**
     * Deterministic (fixed-seed) plan: per day and room a back-to-back list
     * of procedures from the room's catalogue with 15-45 min turnover.
     * Surgeons come from the room's specialty pool; a surgeon is never
     * booked into two overlapping slots (the DB only guards rooms).
     */
    @Suppress("LongMethod", "MagicNumber", "NestedBlockDepth")
    private fun planBookings(
        today: LocalDate,
        rooms: List<OperatingRoom>,
        surgeons: List<User>,
    ): List<BookingPlan> {
        val rnd = Random(DEMO_RANDOM_SEED)
        val plan = mutableListOf<BookingPlan>()
        var patientSeq = 100
        for (offset in DAY_OFFSET_FROM..DAY_OFFSET_TO) {
            val date = today.plusDays(offset.toLong())
            val busy = mutableListOf<Triple<UUID, LocalTime, LocalTime>>()
            rooms.forEachIndexed { roomIdx, room ->
                val catalogue = PROCEDURES.getValue(roomIdx)
                // Every room's day spans the working window (last case ends
                // 17:30-19:00), weekends included.
                layoutDay(rnd, catalogue).forEach { (name, minutes, cursor) ->
                    val end = cursor.plusMinutes(minutes.toLong())
                    val surgeon = pickSurgeon(roomIdx, surgeons, busy, cursor, end, rnd)
                    busy += Triple(surgeon.id, cursor, end)
                    plan +=
                        BookingPlan(
                            date = date,
                            start = cursor,
                            minutes = minutes,
                            roomId = room.id,
                            surgeonId = surgeon.id,
                            opType = name,
                            patientRef = "P-2026-${patientSeq++}",
                            cancelled = false,
                        )
                }
            }
        }
        // A couple of cancellations for realism: tomorrow's 2nd cardiology
        // case and the first orthopaedic case three days ago.
        markCancelled(plan, today.plusDays(1), rooms[1].id, 1)
        markCancelled(plan, today.minusDays(3), rooms[2].id, 0)
        return plan
    }

    /**
     * One room-day: cases back-to-back with 20-45 min turnover and one
     * 60-90 min lunch/cleaning gap (when there are 3+ cases), stretched so
     * the last case ends between ~17:40 and 19:00.
     */
    @Suppress("MagicNumber", "LoopWithTooManyJumpStatements")
    private fun layoutDay(
        rnd: Random,
        catalogue: List<Pair<String, Int>>,
    ): List<Triple<String, Int, LocalTime>> {
        val start = LocalTime.of(7, 30).plusMinutes(30L * rnd.nextInt(2))
        val target = LocalTime.of(17, 40).plusMinutes(5L * rnd.nextInt(17))
        val available = (target.toSecondOfDay() - start.toSecondOfDay()) / 60

        fun minGaps(n: Int) =
            if (n <= 1) {
                0
            } else if (n == 2) {
                20
            } else {
                20 * (n - 2) + 60
            }
        val cases = mutableListOf<Pair<String, Int>>()
        var used = 0
        var idx = rnd.nextInt(catalogue.size)
        while (cases.size < 6) {
            val next =
                (0 until catalogue.size)
                    .map { catalogue[(idx + it) % catalogue.size] }
                    .firstOrNull { used + it.second + minGaps(cases.size + 1) <= available } ?: break
            idx++
            cases += next
            used += next.second
        }
        var leftover = available - used - minGaps(cases.size)
        val gaps = MutableList(maxOf(cases.size - 1, 0)) { 20 }
        val lunch = if (cases.size >= 3) cases.size / 2 - 1 else -1
        if (lunch >= 0) gaps[lunch] = 60
        var i = 0
        while (leftover >= 5 && gaps.isNotEmpty() && i < 200) {
            val g = i % gaps.size
            val cap = if (g == lunch) 90 else 60
            if (gaps[g] < cap) {
                gaps[g] += 5
                leftover -= 5
            }
            i++
        }
        var cursor = start
        return cases.mapIndexed { n, (name, minutes) ->
            val out = Triple(name, minutes, cursor)
            cursor = cursor.plusMinutes(minutes.toLong() + gaps.getOrElse(n) { 0 })
            out
        }
    }

    private fun markCancelled(
        plan: MutableList<BookingPlan>,
        date: LocalDate,
        roomId: UUID,
        nth: Int,
    ) {
        val target =
            plan
                .filter { it.date == date && it.roomId == roomId }
                .sortedBy { it.start }
                .getOrNull(nth) ?: return
        val i = plan.indexOf(target)
        plan[i] = target.copy(cancelled = true)
    }

    @Suppress("LongParameterList")
    private fun pickSurgeon(
        roomIdx: Int,
        surgeons: List<User>,
        busy: List<Triple<UUID, LocalTime, LocalTime>>,
        start: LocalTime,
        end: LocalTime,
        rnd: Random,
    ): User {
        fun free(u: User) = busy.none { (id, s, e) -> id == u.id && start.isBefore(e) && s.isBefore(end) }
        val pool = surgeons.filter { it.specialty == ROOM_SPECIALTY.getValue(roomIdx) }
        val ordered = pool.shuffled(rnd) + surgeons.filter { it !in pool }
        return ordered.first { free(it) }
    }

    private data class SurgeonSpec(
        val email: String,
        val displayName: String,
        val specialty: Specialty,
    )

    private data class BookingPlan(
        val date: LocalDate,
        val start: LocalTime,
        val minutes: Int,
        val roomId: UUID,
        val surgeonId: UUID,
        val opType: String,
        val patientRef: String,
        val cancelled: Boolean,
    )

    private companion object {
        // Public-knowledge demo password: documented in the README hero and
        // RUNBOOK, intended to be discoverable by anyone clicking through the
        // portfolio link. A real clinical deploy never enables APP_DEMO_SEED.
        const val DEMO_PASSWORD = "DemoSurgeon2026!"
        const val WORKING_HOURS_START = 7
        const val WORKING_HOURS_END = 19
        const val DAY_OFFSET_FROM = -7
        const val DAY_OFFSET_TO = 13
        const val DEMO_RANDOM_SEED = 2026L
        val CLINIC_ZONE: ZoneId = ZoneId.of("Europe/Berlin")

        // Room index -> specialty (matches the order in seedOperatingRooms).
        val ROOM_SPECIALTY =
            mapOf(
                0 to Specialty.GENERAL,
                1 to Specialty.CARDIOLOGY,
                2 to Specialty.ORTHOPEDICS,
                3 to Specialty.NEUROSURGERY,
            )

        // Room index -> (operation, duration in minutes).
        val PROCEDURES: Map<Int, List<Pair<String, Int>>> =
            mapOf(
                0 to
                    listOf(
                        "Laparoscopic cholecystectomy" to 75,
                        "Inguinal hernia repair" to 60,
                        "Appendectomy" to 50,
                        "Right hemicolectomy" to 180,
                        "Thyroidectomy" to 120,
                        "Sigmoid colectomy" to 210,
                        "Umbilical hernia repair" to 45,
                    ),
                1 to
                    listOf(
                        "Coronary artery bypass graft (CABG x3)" to 240,
                        "Aortic valve replacement" to 210,
                        "PCI with stent placement" to 60,
                        "Pacemaker insertion" to 75,
                        "Atrial fibrillation ablation" to 150,
                        "Mitral valve repair" to 225,
                    ),
                2 to
                    listOf(
                        "Total knee arthroplasty" to 120,
                        "Total hip replacement" to 135,
                        "ACL reconstruction" to 105,
                        "Shoulder arthroscopy" to 90,
                        "Ankle ORIF" to 100,
                        "Carpal tunnel release" to 45,
                    ),
                3 to
                    listOf(
                        "Craniotomy for tumour resection" to 240,
                        "Lumbar microdiscectomy" to 90,
                        "VP shunt placement" to 75,
                        "Spinal fusion (L4-L5)" to 210,
                        "Cervical discectomy and fusion" to 150,
                        "Burr hole drainage" to 60,
                    ),
            )
    }
}
