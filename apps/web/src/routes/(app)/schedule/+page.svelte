<script lang="ts">
	import { onMount, onDestroy } from 'svelte';
	import { toast } from 'svelte-sonner';
	import { Button } from '$lib/components/ui/button';
	import { Input } from '$lib/components/ui/input';
	import { ApiError_ } from '$lib/auth/api';
	import { scheduleApi, type ScheduleDto, type WeekScheduleDto } from '$lib/api/schedule';
	import { clinicApi, type ClinicSettingsDto } from '$lib/api/clinic';
	import { operatingRoomsApi, type OperatingRoomDto } from '$lib/api/operatingRooms';
	import { usersApi, type SurgeonSummaryDto } from '$lib/api/users';
	import { bookingsApi, type BookingDto } from '$lib/api/bookings';
	import {
		addDays,
		formatLocalTime,
		localMinutesOfDay,
		localToIso,
		timeStringToMinutes,
		todayInZone
	} from '$lib/util/datetime';
	import {
		subscribeToBookingEvents,
		type BookingEventPayload,
		type BookingEventStream
	} from '$lib/util/eventSource';
	import BookingFormDialog from '$lib/components/bookings/BookingFormDialog.svelte';
	import BookingSidePanel from '$lib/components/bookings/BookingSidePanel.svelte';
	import { roomArt, surgeonTone } from '$lib/util/visual';
	import SlotFinder from '$lib/components/bookings/SlotFinder.svelte';
	import ScanSearch from '@lucide/svelte/icons/scan-search';
	import Clock from '@lucide/svelte/icons/clock';
	import PlusIcon from '@lucide/svelte/icons/plus';
	import ChevronLeftIcon from '@lucide/svelte/icons/chevron-left';
	import ChevronRightIcon from '@lucide/svelte/icons/chevron-right';

	const PIXELS_PER_MINUTE = 1.4; // 60 min ≈ 84px row height
	const SLOT_MINUTES = 30;
	const HEADER_PX = 66; // sticky column-header row height (matches CSS)
	const COMPACT_PX = 76; // blocks shorter than this hide their footer

	let clinic = $state<ClinicSettingsDto | null>(null);
	let rooms = $state<readonly OperatingRoomDto[]>([]);
	let surgeons = $state<readonly SurgeonSummaryDto[]>([]);
	let schedule = $state<ScheduleDto | null>(null);
	let weekSchedule = $state<WeekScheduleDto | null>(null);

	let view = $state<'day' | 'week'>('day');
	let date = $state(''); // YYYY-MM-DD; populated once we know the clinic zone
	let weekFrom = $state(''); // YYYY-MM-DD; first day of the week
	let weekOrId = $state<string | null>(null); // OR currently picked for the week-view
	let loading = $state(true);
	let scheduleLoading = $state(false);
	let bootError = $state<string | null>(null);

	// ---- Dialog state ----------------------------------------------------
	let finding = $state(false);
	let dialogOpen = $state(false);
	let dialogMode = $state<'create' | 'edit'>('create');
	let dialogPrefill = $state<
		{ date: string; time: string; operatingRoomId?: string; duration?: number } | undefined
	>(undefined);
	let dialogExisting = $state<BookingDto | undefined>(undefined);

	// ---- Side panel state ------------------------------------------------
	let selectedBooking = $state<BookingDto | null>(null);

	// ---- Drag-drop reschedule state --------------------------------------
	// `draggingId` drives the source booking's opacity; `dragOverOrId` rings
	// the slot column currently under the cursor. Both clear on dragend.
	let draggingId = $state<string | null>(null);
	let dragOverOrId = $state<string | null>(null);

	// ---- Real-time stream ------------------------------------------------
	let stream: BookingEventStream | null = null;
	let disposed = false;
	function openDashboardSelection(day: ScheduleDto | null) {
		// The dashboard points into today's already authorised response. Never fetch a record by fragment.
		if (!day || !location.hash.startsWith('#booking-')) return;
		const target = day.operatingRooms
			.flatMap((room) => room.bookings)
			.find((b) => '#booking-' + encodeURIComponent(b.id) === location.hash);
		if (target) selectBooking(target);
	}

	onMount(async () => {
		try {
			[clinic, rooms, surgeons] = await Promise.all([
				clinicApi.get(),
				operatingRoomsApi.list(),
				usersApi.listSurgeons()
			]);
			date = todayInZone(clinic.timezone);
			weekFrom = date;
			weekOrId = rooms[0]?.id ?? null;
			await loadSchedule();
			if (disposed) return;
			openDashboardSelection(schedule);
			// Subscribe AFTER initial state is in place — onConnect fires on
			// open + every reconnect and triggers a fresh schedule fetch, so
			// any events we missed while disconnected get reconciled in the
			// next round-trip.
			stream = subscribeToBookingEvents({
				onEvent: handleBookingEvent,
				onConnect: () => void loadSchedule()
			});
		} catch (e) {
			bootError = describe(e);
		} finally {
			loading = false;
		}
	});

	onDestroy(() => {
		disposed = true;
		stream?.close();
	});

	async function handleBookingEvent(event: BookingEventPayload) {
		// Refresh the visible day (cheap; the day-view query is one round-trip).
		void loadSchedule();
		// If the event names the booking that's currently open in the side
		// panel, re-fetch it so its status pill / available-actions reflect
		// what the other tab just did. We do this in addition to the
		// schedule refresh because the panel reads from `selectedBooking`,
		// not from the schedule, and otherwise wouldn't pick up the change.
		if (selectedBooking && selectedBooking.id === event.bookingId) {
			try {
				const update = await bookingsApi.get(event.bookingId);
				if (selectedBooking?.id === update.id) selectedBooking = update;
			} catch {
				// Ignore — the next user action on the panel will surface
				// any persistent issue.
			}
		}
	}

	async function loadSchedule() {
		if (!clinic) return;
		scheduleLoading = true;
		try {
			if (view === 'week' && weekOrId) {
				weekSchedule = await scheduleApi.week(weekOrId, weekFrom);
			} else {
				schedule = await scheduleApi.day(date);
			}
		} catch (e) {
			toast.error(describe(e));
		} finally {
			scheduleLoading = false;
		}
	}

	function setView(next: 'day' | 'week') {
		if (next === view) return;
		view = next;
		void loadSchedule();
	}

	function shiftWeek(deltaDays: number) {
		weekFrom = addDays(weekFrom, deltaDays);
		void loadSchedule();
	}

	function describe(e: unknown): string {
		if (e instanceof ApiError_) return e.payload.message || 'Server error.';
		return 'Network error. Please try again.';
	}

	function shiftDate(deltaDays: number) {
		date = addDays(date, deltaDays);
		void loadSchedule();
	}

	function dateChanged() {
		void loadSchedule();
	}

	// ---- Grid math -------------------------------------------------------
	// Working hours come back as "HH:mm:ss"; we anchor the grid on those.
	const startMin = $derived(clinic ? timeStringToMinutes(clinic.workingHoursStart) : 8 * 60);
	const endMin = $derived(clinic ? timeStringToMinutes(clinic.workingHoursEnd) : 20 * 60);
	const totalMin = $derived(endMin - startMin);
	const totalPx = $derived(totalMin * PIXELS_PER_MINUTE);

	const hourTicks = $derived.by(() => {
		const ticks: { minute: number; label: string }[] = [];
		// Round the first hour mark to the next full hour past start.
		const first = Math.ceil(startMin / 60) * 60;
		for (let m = first; m <= endMin; m += 60) {
			const h = Math.floor(m / 60);
			ticks.push({ minute: m, label: `${h.toString().padStart(2, '0')}:00` });
		}
		return ticks;
	});

	const tz = $derived(view === 'week' ? weekSchedule?.timezone : schedule?.timezone);

	// Total bookings across all rooms for the visible day. Drives the empty-state
	// overlay: when zero, the grid still renders (slots stay clickable / drop
	// targets) but a small text hint floats over it.
	const dayBookingCount = $derived(
		schedule ? schedule.operatingRooms.reduce((n, or) => n + or.bookings.length, 0) : 0
	);

	function bookingTop(b: BookingDto): number {
		const zone = tz;
		if (!zone) return 0;
		const m = localMinutesOfDay(b.startsAt, zone);
		return Math.max(0, m - startMin) * PIXELS_PER_MINUTE;
	}

	function bookingHeight(b: BookingDto): number {
		const zone = tz;
		if (!zone) return 0;
		const s = localMinutesOfDay(b.startsAt, zone);
		const e = localMinutesOfDay(b.endsAt, zone);
		return Math.max(20, (e - s) * PIXELS_PER_MINUTE);
	}

	// ---- Drag-drop reschedule -------------------------------------------
	// HTML5 native drag-drop only — mobile/touch users keep the existing
	// edit-dialog flow as the fallback. The booking's id, source OR, and
	// original duration travel through dataTransfer so the drop handler
	// doesn't need to look the booking up by id in component state.
	type DragPayload = {
		id: string;
		sourceOperatingRoomId: string;
		durationMs: number;
	};

	function handleBookingDragStart(e: DragEvent, b: BookingDto) {
		// Terminal-state bookings (COMPLETED / CANCELLED) shouldn't move.
		if (b.status !== 'SCHEDULED' && b.status !== 'IN_PROGRESS') {
			e.preventDefault();
			return;
		}
		if (!e.dataTransfer) return;
		const payload: DragPayload = {
			id: b.id,
			sourceOperatingRoomId: b.operatingRoomId,
			durationMs: new Date(b.endsAt).getTime() - new Date(b.startsAt).getTime()
		};
		e.dataTransfer.setData('application/json', JSON.stringify(payload));
		e.dataTransfer.effectAllowed = 'move';
		draggingId = b.id;
	}

	function handleBookingDragEnd() {
		draggingId = null;
		dragOverOrId = null;
	}

	function handleSlotDragOver(e: DragEvent, orId: string) {
		if (!draggingId) return;
		e.preventDefault(); // mandatory so the matching drop event fires
		if (e.dataTransfer) e.dataTransfer.dropEffect = 'move';
		dragOverOrId = orId;
	}

	function handleSlotDragLeave(orId: string) {
		if (dragOverOrId === orId) dragOverOrId = null;
	}

	async function handleSlotDrop(e: DragEvent, targetOrId: string) {
		e.preventDefault();
		dragOverOrId = null;
		draggingId = null;
		if (!e.dataTransfer || !clinic || !schedule) return;

		const raw = e.dataTransfer.getData('application/json');
		if (!raw) return;
		let payload: DragPayload;
		try {
			payload = JSON.parse(raw) as DragPayload;
		} catch {
			return;
		}

		// Find the original booking (might live in any OR's bookings list)
		const booking = schedule.operatingRooms
			.flatMap((or) => or.bookings)
			.find((b) => b.id === payload.id);
		if (!booking) return;

		// Map drop Y → minutes-of-day, snap to SLOT_MINUTES
		const target = e.currentTarget as HTMLElement;
		const rect = target.getBoundingClientRect();
		const offsetY = e.clientY - rect.top;
		const minutesFromColStart = offsetY / PIXELS_PER_MINUTE;
		const absoluteMinutes =
			Math.round((startMin + minutesFromColStart) / SLOT_MINUTES) * SLOT_MINUTES;
		const newEndMinutes = absoluteMinutes + payload.durationMs / 60_000;

		if (absoluteMinutes < 0 || newEndMinutes > 24 * 60) {
			toast.error('Booking would fall outside the day.');
			return;
		}

		const newStartTime = `${Math.floor(absoluteMinutes / 60)
			.toString()
			.padStart(2, '0')}:${(absoluteMinutes % 60).toString().padStart(2, '0')}`;
		const newStartIso = localToIso(date, newStartTime, clinic.timezone);
		const newEndIso = new Date(new Date(newStartIso).getTime() + payload.durationMs).toISOString();

		// No-op if nothing changed
		if (newStartIso === booking.startsAt && targetOrId === booking.operatingRoomId) return;

		// Optimistic local mutation — SSE will reconcile on success, we
		// revert manually on failure.
		const oldStart = booking.startsAt;
		const oldEnd = booking.endsAt;
		const oldOrId = booking.operatingRoomId;
		applyLocalMove(payload.id, targetOrId, newStartIso, newEndIso);

		try {
			await bookingsApi.update(payload.id, {
				operatingRoomId: targetOrId,
				surgeonId: booking.surgeonId,
				startsAt: newStartIso,
				endsAt: newEndIso,
				opType: booking.opType,
				notes: booking.notes ?? ''
			});
		} catch (err) {
			applyLocalMove(payload.id, oldOrId, oldStart, oldEnd);
			if (err instanceof ApiError_) {
				if (err.payload.code === 'BOOKING_CONFLICT') {
					toast.error('That slot is already booked.');
				} else {
					toast.error(err.payload.message || 'Could not move the booking.');
				}
			} else {
				toast.error('Network error.');
			}
		}
	}

	function applyLocalMove(id: string, targetOrId: string, newStart: string, newEnd: string) {
		if (!schedule) return;
		// Re-bucket by operatingRoomId after updating the moved booking's
		// fields. Keeps the day-view in sync whether the drop was within
		// the same OR (re-time) or cross-OR (re-room + re-time).
		const flat = schedule.operatingRooms.flatMap((or) => or.bookings);
		const updated = flat.map((b) =>
			b.id === id ? { ...b, startsAt: newStart, endsAt: newEnd, operatingRoomId: targetOrId } : b
		);
		schedule = {
			...schedule,
			operatingRooms: schedule.operatingRooms.map((or) => ({
				...or,
				bookings: updated.filter((b) => b.operatingRoomId === or.id)
			}))
		};
	}

	// ---- Click handling --------------------------------------------------
	function openCreate(roomId: string, prefilledDate: string, event: MouseEvent) {
		const target = event.currentTarget as HTMLElement;
		const rect = target.getBoundingClientRect();
		const offsetMin = Math.round((event.clientY - rect.top) / PIXELS_PER_MINUTE);
		// Snap to the SLOT_MINUTES grid.
		const snapped = Math.max(0, Math.floor(offsetMin / SLOT_MINUTES) * SLOT_MINUTES);
		const m = startMin + snapped;
		const time = `${Math.floor(m / 60)
			.toString()
			.padStart(2, '0')}:${(m % 60).toString().padStart(2, '0')}`;
		dialogPrefill = { date: prefilledDate, time, operatingRoomId: roomId };
		dialogExisting = undefined;
		dialogMode = 'create';
		dialogOpen = true;
	}

	function selectBooking(b: BookingDto) {
		selectedBooking = b;
	}

	function closePanel() {
		selectedBooking = null;
	}

	function startEditFromPanel() {
		if (!selectedBooking) return;
		dialogExisting = selectedBooking;
		dialogPrefill = undefined;
		dialogMode = 'edit';
		dialogOpen = true;
	}

	function onDialogClose() {
		dialogOpen = false;
	}

	function onDialogSaved(saved: BookingDto) {
		dialogOpen = false;
		toast.success(dialogMode === 'edit' ? 'Booking updated.' : 'Booking created.');
		// Keep the side panel pointed at the same booking when this was an
		// edit — the saved row is fresher than what the panel had.
		if (dialogMode === 'edit') selectedBooking = saved;
		void loadSchedule();
	}

	function onPanelChanged(b: BookingDto) {
		selectedBooking = b;
		void loadSchedule();
	}

	// ---- Live "now" indicator -------------------------------------------
	// Ticks once a minute; drives the dashed now-line + its time tag. Only
	// shown when the visible day is *today* in the clinic zone.
	let nowMs = $state(Date.now());
	onMount(() => {
		const id = setInterval(() => (nowMs = Date.now()), 60_000);
		return () => clearInterval(id);
	});

	const nowMin = $derived(tz ? localMinutesOfDay(new Date(nowMs).toISOString(), tz) : 0);
	const today = $derived(clinic ? todayInZone(clinic.timezone) : '');
	const showNow = $derived(!!tz && nowMin >= startMin && nowMin <= endMin);
	const nowLabel = $derived(
		`${Math.floor(nowMin / 60)
			.toString()
			.padStart(2, '0')}:${(nowMin % 60).toString().padStart(2, '0')}`
	);
	// Crumb date: long, readable; week shows the range start.

	// ---- Surgeon / status display helpers --------------------------------
	function surgeonName(id: string): string {
		return surgeons.find((s) => s.id === id)?.displayName ?? 'Unknown';
	}
	function initialsOf(name: string): string {
		return (
			name
				.split(/\s+/)
				.filter(Boolean)
				.slice(0, 2)
				.map((p) => p[0]?.toUpperCase() ?? '')
				.join('') || '?'
		);
	}
	function statusLabel(s: BookingDto['status']): string {
		return s.replace('_', ' ');
	}

	// Toolbar "New booking" — opens create prefilled with a sensible default
	// slot (now, snapped) on the visible OR/day.
	function useSlot(operatingRoomId: string, time: string, duration: number) {
		if (scheduleLoading || schedule?.date !== date) return;
		finding = false;
		dialogPrefill = { date, operatingRoomId, time, duration };
		dialogExisting = undefined;
		dialogMode = 'create';
		dialogOpen = true;
	}
	function openCreateCta() {
		if (!clinic || rooms.length === 0) return;
		const base = showNow ? Math.round(nowMin / SLOT_MINUTES) * SLOT_MINUTES : startMin;
		const time = `${Math.floor(base / 60)
			.toString()
			.padStart(2, '0')}:${(base % 60).toString().padStart(2, '0')}`;
		dialogPrefill = {
			date: view === 'week' ? weekFrom : date,
			time,
			operatingRoomId: view === 'week' ? (weekOrId ?? rooms[0].id) : rooms[0].id
		};
		dialogExisting = undefined;
		dialogMode = 'create';
		dialogOpen = true;
	}
</script>

<svelte:head>
	<title>Schedule · Kliniq</title>
</svelte:head>

<div class="contents">
	<div class="mx-auto w-full">
		<header class="k-heading">
			<div>
				<h1 class="t-h1">Schedule</h1>
				{#if clinic}<p>{clinic.name} · {clinic.timezone}</p>{/if}
			</div>
			<div class="cta">
				{#if view === 'day' && schedule?.date === date && schedule.operatingRooms.some((r) => r.status === 'ACTIVE')}
					<Button
						variant="outline"
						aria-label="Find a slot"
						title="Find a slot"
						disabled={scheduleLoading}
						onclick={() => (finding = true)}
						><ScanSearch class="size-4" /><span class="find-label">Find a slot</span></Button
					>
				{/if}
				<Button
					class="cta-gradient"
					onclick={openCreateCta}
					disabled={loading || !clinic || !rooms.length}
					><PlusIcon class="size-4" />New booking</Button
				>
			</div>
		</header>
		<div class="k-bar">
			<div class="jump">
				<!-- Prev / date / next -->
				<Button
					variant="outline"
					size="icon-sm"
					onclick={() => (view === 'week' ? shiftWeek(-7) : shiftDate(-1))}
					disabled={loading}
					aria-label="Previous"
				>
					<ChevronLeftIcon class="size-4" />
				</Button>
				{#if view === 'day'}
					<Input
						type="date"
						aria-label="Schedule date"
						bind:value={date}
						onchange={dateChanged}
						disabled={loading}
						class="h-9 w-36 sm:w-44"
					/>
				{:else}
					<Input
						type="date"
						aria-label="Schedule date"
						bind:value={weekFrom}
						onchange={loadSchedule}
						disabled={loading}
						class="h-9 w-36 sm:w-44"
					/>
				{/if}
				<Button
					variant="outline"
					size="icon-sm"
					onclick={() => (view === 'week' ? shiftWeek(7) : shiftDate(1))}
					disabled={loading}
					aria-label="Next"
				>
					<ChevronRightIcon class="size-4" />
				</Button>
				<Button
					variant="outline"
					size="sm"
					onclick={() => {
						if (!clinic) return;
						if (view === 'week') weekFrom = todayInZone(clinic.timezone);
						else date = todayInZone(clinic.timezone);
						void loadSchedule();
					}}
					disabled={loading}
				>
					{view === 'week' ? 'This week' : 'Today'}
				</Button>
			</div>
			<div class="views">
				<!-- Day / Week segmented control -->
				<div class="inline-flex rounded-[10px] bg-muted p-[3px]" role="group" aria-label="View">
					<button
						type="button"
						class="rounded-[7px] px-3.5 py-1.5 text-sm font-medium transition-colors {view === 'day'
							? 'bg-card text-foreground shadow-sm'
							: 'text-muted-foreground hover:text-foreground'}"
						onclick={() => setView('day')}
						aria-pressed={view === 'day'}
					>
						Day
					</button>
					<button
						type="button"
						class="rounded-[7px] px-3.5 py-1.5 text-sm font-medium transition-colors {view ===
						'week'
							? 'bg-card text-foreground shadow-sm'
							: 'text-muted-foreground hover:text-foreground'}"
						onclick={() => setView('week')}
						aria-pressed={view === 'week'}
					>
						Week
					</button>
				</div>

				{#if view === 'week'}
					<select
						aria-label="Operating room for week"
						bind:value={weekOrId}
						onchange={loadSchedule}
						disabled={loading || rooms.length === 0}
						class="h-9 rounded-[10px] border border-input bg-card px-3 text-sm font-medium"
					>
						{#each rooms as r (r.id)}
							<option value={r.id}>{r.code} · {r.name}</option>
						{/each}
					</select>
				{/if}
			</div>
		</div>

		{#if loading}
			<p class="text-sm text-muted-foreground">Loading…</p>
		{:else if bootError}
			<p
				class="rounded-md border border-destructive/30 bg-destructive/10 px-3 py-2 text-sm text-destructive"
				role="alert"
			>
				{bootError}
			</p>
		{:else if rooms.length === 0}
			<div class="rounded-2xl border p-8 text-center">
				<p class="text-sm text-muted-foreground">
					No operating rooms to show. <a href="/operating-rooms" class="underline">Add one</a> to start
					scheduling.
				</p>
			</div>
		{:else if view === 'day' && schedule}
			{@const ors = schedule.operatingRooms}
			<!--
				Day-view: a single board — a CSS grid of [time-gutter | OR columns].
				The gutter (sticky-left) and the OR headers (sticky-top) stay pinned
				while the board scrolls. Columns are minmax(260px,1fr): ~3 share the
				width, more scroll horizontally. Booking blocks are absolutely placed
				inside each slot column by time; a dashed "now" line spans all columns.
			-->
			<div class="relative">
				{#if dayBookingCount === 0}
					<!-- Grid still renders (slots stay clickable / drop targets); this
						floats over it as a hint and is click-through. -->
					<div class="pointer-events-none absolute inset-x-0 top-24 z-20 flex justify-center">
						<div class="glass rounded-2xl px-6 py-4 text-center">
							<h3 class="text-sm font-semibold">No bookings on {date}</h3>
							<p class="mt-1 text-xs text-muted-foreground">
								Click an empty slot to book a procedure.
							</p>
						</div>
					</div>
				{/if}
				<div class="board glass overflow-hidden rounded-2xl">
					<div class="board-scroll">
						<div
							class="sched-grid"
							style="grid-template-columns: 56px repeat({ors.length}, minmax(260px, 1fr))"
						>
							<div class="axis-h"><Clock size={17} /></div>
							{#each ors as or, index (or.id)}
								<div class="col-h">
									<img src={roomArt(index)} alt="" />
									<span class="t-mono text-[12px] text-muted-foreground">{or.code}</span>
									<span class="truncate text-[15px] font-semibold">{or.name}</span>
									{#if or.status !== 'ACTIVE'}<span class="or-pill">{or.status}</span>{/if}
								</div>
							{/each}

							<div class="axis" style:height="{totalPx}px">
								{#each hourTicks as t (t.minute)}
									<span class="tk" style:top="{(t.minute - startMin) * PIXELS_PER_MINUTE}px">
										{t.label}
									</span>
								{/each}
							</div>
							{#each ors as or (or.id)}
								<!-- svelte-ignore a11y_click_events_have_key_events -->
								<!-- svelte-ignore a11y_no_static_element_interactions -->
								<div
									class="slots"
									class:dragover={dragOverOrId === or.id}
									style:height="{totalPx}px"
									onclick={(e) => openCreate(or.id, date, e)}
									ondragover={(e) => handleSlotDragOver(e, or.id)}
									ondragleave={() => handleSlotDragLeave(or.id)}
									ondrop={(e) => handleSlotDrop(e, or.id)}
									aria-label="Create booking in {or.code}"
								>
									{#each hourTicks as t (t.minute)}
										<div
											class="line"
											style:top="{(t.minute - startMin) * PIXELS_PER_MINUTE}px"
										></div>
									{/each}
									{#each or.bookings as b (b.id)}
										{@const canDrag = b.status === 'SCHEDULED' || b.status === 'IN_PROGRESS'}
										{@const compact = bookingHeight(b) < COMPACT_PX}
										<button
											type="button"
											class="bk"
											data-tone={surgeonTone(b.surgeonId)}
											class:short={bookingHeight(b) < 37}
											title={b.opType +
												' · ' +
												surgeonName(b.surgeonId) +
												' · ' +
												statusLabel(b.status)}
											class:SCHEDULED={b.status === 'SCHEDULED'}
											class:IN_PROGRESS={b.status === 'IN_PROGRESS'}
											class:COMPLETED={b.status === 'COMPLETED'}
											class:CANCELLED={b.status === 'CANCELLED'}
											class:compact
											class:sel={selectedBooking?.id === b.id}
											class:drag={draggingId === b.id}
											style:top="{bookingTop(b)}px"
											style:height="{bookingHeight(b)}px"
											draggable={canDrag}
											ondragstart={(e) => handleBookingDragStart(e, b)}
											ondragend={handleBookingDragEnd}
											onclick={(e) => {
												e.stopPropagation();
												selectBooking(b);
											}}
										>
											<span class="tm">
												{formatLocalTime(b.startsAt, schedule.timezone)}–{formatLocalTime(
													b.endsAt,
													schedule.timezone
												)}
											</span>
											<span class="op">{b.opType}</span>
											{#if !compact}
												<span class="ft">
													<span class="mav">{initialsOf(surgeonName(b.surgeonId))}</span>
													<span class="who">{surgeonName(b.surgeonId)}</span>
													<span class="stp">{statusLabel(b.status)}</span>
												</span>
											{/if}
										</button>
									{/each}
								</div>
							{/each}

							{#if showNow && date === today}
								<div
									class="now"
									style:top="{HEADER_PX + (nowMin - startMin) * PIXELS_PER_MINUTE}px"
								>
									<span class="now-tag">{nowLabel}</span>
								</div>
							{/if}
						</div>
					</div>
				</div>
			</div>

			{#if scheduleLoading}
				<p class="text-xs text-muted-foreground">Refreshing…</p>
			{/if}
		{:else if view === 'week' && weekSchedule}
			{@const ws = weekSchedule}
			<!--
				Week-view: same board, 7 day-columns for the selected OR. The
				"today" column is tinted and carries its own per-day now-line.
			-->
			<div class="board glass overflow-hidden rounded-2xl">
				<div class="board-scroll">
					<div
						class="sched-grid week"
						style="grid-template-columns: 56px repeat(7, minmax(132px, 1fr))"
					>
						<div class="axis-h">
							<span class="t-mono text-[12px] text-muted-foreground">{ws.operatingRoom.code}</span>
						</div>
						{#each ws.days as day (day.date)}
							<div class="col-h wk" class:today={day.date === today}>
								<span class="c">
									{new Date(`${day.date}T00:00:00Z`).toLocaleDateString(undefined, {
										weekday: 'short',
										timeZone: 'UTC'
									})}
								</span>
								<span class="n">{day.date.slice(5)}</span>
							</div>
						{/each}

						<div class="axis" style:height="{totalPx}px">
							{#each hourTicks as t (t.minute)}
								<span class="tk" style:top="{(t.minute - startMin) * PIXELS_PER_MINUTE}px">
									{t.label}
								</span>
							{/each}
						</div>
						{#each ws.days as day (day.date)}
							{@const isToday = day.date === today}
							<!-- svelte-ignore a11y_click_events_have_key_events -->
							<!-- svelte-ignore a11y_no_static_element_interactions -->
							<div
								class="slots"
								class:today={isToday}
								style:height="{totalPx}px"
								data-testid="week-col-{day.date}"
								onclick={(e) => openCreate(ws.operatingRoom.id, day.date, e)}
								aria-label="Create booking on {day.date} in {ws.operatingRoom.code}"
							>
								{#each hourTicks as t (t.minute)}
									<div class="line" style:top="{(t.minute - startMin) * PIXELS_PER_MINUTE}px"></div>
								{/each}
								{#if isToday && showNow}
									<div
										class="now-local"
										style:top="{(nowMin - startMin) * PIXELS_PER_MINUTE}px"
									></div>
								{/if}
								{#each day.bookings as b (b.id)}
									{@const compact = bookingHeight(b) < COMPACT_PX}
									<button
										type="button"
										class="bk"
										data-tone={surgeonTone(b.surgeonId)}
										class:short={bookingHeight(b) < 37}
										title={b.opType +
											' · ' +
											surgeonName(b.surgeonId) +
											' · ' +
											statusLabel(b.status)}
										class:SCHEDULED={b.status === 'SCHEDULED'}
										class:IN_PROGRESS={b.status === 'IN_PROGRESS'}
										class:COMPLETED={b.status === 'COMPLETED'}
										class:CANCELLED={b.status === 'CANCELLED'}
										class:compact
										class:sel={selectedBooking?.id === b.id}
										style:top="{bookingTop(b)}px"
										style:height="{bookingHeight(b)}px"
										onclick={(e) => {
											e.stopPropagation();
											selectBooking(b);
										}}
									>
										<span class="tm">
											{formatLocalTime(b.startsAt, ws.timezone)}–{formatLocalTime(
												b.endsAt,
												ws.timezone
											)}
										</span>
										<span class="op">{b.opType}</span>
										{#if !compact}<span class="ft"
												><span class="who">{surgeonName(b.surgeonId)}</span><span class="stp"
													>{statusLabel(b.status)}</span
												></span
											>{/if}
									</button>
								{/each}
							</div>
						{/each}
					</div>
				</div>
			</div>

			{#if scheduleLoading}
				<p class="text-xs text-muted-foreground">Refreshing…</p>
			{/if}
		{/if}
	</div>
</div>

{#if clinic}
	{#if finding && schedule && schedule.date === date}
		<SlotFinder
			{schedule}
			openAt={startMin}
			closeAt={endMin}
			minutes={clinic.defaultBookingMinutes}
			pending={scheduleLoading}
			onPick={useSlot}
			onClose={() => (finding = false)}
		/>
	{/if}
	<BookingFormDialog
		open={dialogOpen}
		mode={dialogMode}
		timezone={clinic.timezone}
		{rooms}
		{surgeons}
		existing={dialogExisting}
		prefill={dialogPrefill}
		defaultMinutes={dialogPrefill?.duration ?? clinic.defaultBookingMinutes}
		onClose={onDialogClose}
		onSaved={onDialogSaved}
	/>
	{#if selectedBooking}
		<BookingSidePanel
			booking={selectedBooking}
			timezone={clinic.timezone}
			{rooms}
			{surgeons}
			onClose={closePanel}
			onEdit={startEditFromPanel}
			onChanged={onPanelChanged}
		/>
	{/if}
{/if}

<style>
	.cta {
		gap: 9px;
	}
	@media (max-width: 710px) {
		.cta {
			gap: 5px;
		}
		.find-label {
			display: none;
		}
	}
	@media (max-width: 375px) {
		.k-heading.k-heading {
			display: flex;
			flex-direction: column;
			gap: 12px;
		}
		.k-heading.k-heading p {
			max-width: 100%;
		}
		.find-label {
			display: inline;
		}
	}
	.k-heading,
	.k-bar,
	.jump,
	.views,
	.cta,
	.col-h,
	.bk .ft,
	.axis-h {
		display: flex;
		align-items: center;
	}
	.k-heading,
	.k-bar {
		justify-content: space-between;
		gap: 12px;
		flex-wrap: wrap;
	}
	.k-heading p {
		color: var(--muted-foreground);
		font-size: 0.92rem;
		margin-top: 8px;
	}
	.cta :global(button) {
		min-height: 44px;
	}
	.k-bar {
		margin: 24px 0 18px;
	}
	.jump,
	.views {
		gap: 8px;
		max-width: 100%;
	}
	.jump :global(input) {
		max-width: 174px;
		font-size: 0.95rem;
		min-height: 40px;
	}
	.views select {
		max-width: min(18rem, 39vw);
		overflow: hidden;
		text-overflow: ellipsis;
	}
	.views [role='group'] {
		border: 1px solid var(--border);
		background: var(--muted);
		padding: 3px;
	}
	.views [role='group'] button {
		min-width: 75px;
	}
	.board {
		box-shadow: var(--shadow-lg);
		isolation: isolate;
	}
	.board-scroll {
		max-height: max(380px, calc(100dvh - clamp(270px, 21vw, 370px)));
		overflow: auto;
		scrollbar-width: thin;
		scrollbar-color: var(--input) transparent;
		scroll-padding: 66px 0 0 56px;
	}
	.sched-grid {
		display: grid;
		position: relative;
	}
	.axis-h,
	.col-h {
		height: 66px;
		position: sticky;
		top: 0;
		z-index: 4;
		background: var(--card);
		border-bottom: 1px solid var(--border);
		justify-content: center;
		min-width: 0;
	}
	.axis-h {
		left: 0;
		z-index: 5;
		color: var(--muted-foreground);
		overflow: hidden;
	}
	.col-h {
		flex-direction: column;
		align-items: start;
		gap: 2px;
		border-left: 1px solid var(--border);
		padding-inline: 16px 76px;
	}
	.col-h img {
		width: 72px;
		position: absolute;
		right: 7px;
		top: -3px;
	}
	.col-h span {
		max-width: 100%;
		overflow: hidden;
		text-overflow: ellipsis;
		white-space: nowrap;
	}
	.col-h.wk {
		align-items: center;
		padding: 0;
	}
	.col-h .c,
	.or-pill {
		font-size: 0.8rem;
		color: var(--muted-foreground);
	}
	.col-h .n {
		font-weight: 600;
	}
	.col-h.today {
		background: var(--accent);
		color: var(--accent-foreground);
	}
	.axis {
		position: sticky;
		left: 0;
		z-index: 3;
		background: var(--card);
	}
	.axis .tk {
		position: absolute;
		right: 8px;
		translate: 0 6px;
		font: 400 0.74rem var(--font-mono);
		color: var(--muted-foreground);
	}
	.slots {
		position: relative;
		cursor: cell;
		border-left: 1px solid var(--border);
		background-image: repeating-linear-gradient(
			180deg,
			transparent 0 41px,
			color-mix(in srgb, var(--border) 50%, transparent) 41px 42px,
			transparent 42px 84px
		);
	}
	.slots:hover,
	.slots.today {
		background-color: color-mix(in srgb, var(--primary) 2%, transparent);
	}
	.slots.dragover {
		box-shadow: inset 0 0 0 2px var(--primary);
	}
	.line {
		position: absolute;
		inset-inline: 0;
		border-top: 1px solid var(--border);
		pointer-events: none;
	}
	.now,
	.now-local {
		position: absolute;
		left: 0;
		right: 0;
		z-index: 2;
		border-top: 2px solid #fc6438;
		pointer-events: none;
	}
	.now {
		left: 56px;
	}
	.now-tag {
		font: 500 0.78rem var(--font-mono);
		background: #bb3713;
		color: white;
		position: absolute;
		left: 0;
		top: -1px;
		translate: 0 -50%;
		padding: 2px 6px;
		border-radius: 4px;
	}
	.bk {
		position: absolute;
		left: 5px;
		right: 5px;
		z-index: 1;
		border: 2px solid var(--card);
		border-left: 3px solid var(--tone);
		border-radius: 11px;
		background: var(--paper);
		color: var(--tone);
		text-align: left;
		overflow: hidden;
		padding: 7px 10px;
		display: flex;
		flex-direction: column;
		gap: 2px;
		transition: box-shadow 0.16s;
	}
	.bk[draggable='true'] {
		cursor: grab;
	}
	.bk:hover,
	.bk.sel,
	.bk:focus-visible {
		box-shadow: inset 0 0 0 1.6px var(--tone);
		z-index: 2;
	}
	.bk.drag {
		opacity: 0.42;
	}
	.bk .tm {
		font: 500 0.76rem/1.26 var(--font-mono);
		white-space: nowrap;
		flex-shrink: 0;
	}
	.bk .op,
	.who {
		display: block;
		max-width: 100%;
		overflow: hidden;
		white-space: nowrap;
		text-overflow: ellipsis;
	}
	.bk .op {
		font-weight: 600;
		line-height: 1.28;
		font-size: 0.95rem;
	}
	.bk .ft {
		margin-top: auto;
		gap: 6px;
		max-width: 100%;
		width: 100%;
		font-size: 0.8rem;
		white-space: nowrap;
	}
	.mav {
		display: inline-grid;
		place-items: center;
		flex: none;
		width: 21px;
		height: 21px;
		border-radius: 100%;
		font-size: 0.69rem;
		font-weight: 600;
		background: color-mix(in srgb, var(--tone) 12%, transparent);
	}
	.bk .stp {
		font-size: 0.72rem;
		margin-left: auto;
		text-transform: lowercase;
		letter-spacing: 0;
	}
	.bk .stp::first-letter {
		text-transform: uppercase;
	}
	.bk.IN_PROGRESS .stp {
		color: var(--status-progress);
		font-weight: 600;
	}
	.bk.COMPLETED,
	.bk.CANCELLED {
		--paper: var(--muted);
		--tone: var(--muted-foreground);
	}
	.bk.CANCELLED {
		background-image: repeating-linear-gradient(120deg, transparent 0 7px, var(--border) 7px 8px);
	}
	.bk.CANCELLED .op {
		text-decoration: line-through;
	}
	.bk.compact {
		gap: 0;
		justify-content: center;
		padding: 1px 8px;
	}
	.bk.compact .op,
	.week .op {
		font-size: 0.84rem;
	}
	.bk.short {
		flex-direction: row;
		align-items: center;
		justify-content: start;
		gap: 7px;
	}
	.bk.short .op {
		font-size: 0.77rem;
	}
	.week .bk {
		inset-inline: 2px;
		padding-inline: 6px;
	}
	.week .bk .ft {
		display: grid;
		gap: 0;
	}
	.week .bk .ft span {
		margin-left: 0;
		font-size: 0.75rem;
	}
	@media (max-width: 710px) {
		.k-bar {
			margin: 16px 0;
		}
		.views,
		.jump {
			width: 100%;
			justify-content: space-between;
			gap: 6px;
		}
		.views {
			flex-direction: row-reverse;
		}
		.views [role='group'] button {
			min-width: 60px;
		}
		.views select {
			flex: 1;
			max-width: 56%;
		}
		.jump :global(input) {
			flex: 1;
			width: 90px;
			min-width: 0;
			padding-inline: 5px;
			font-size: 0.84rem;
		}
		.jump :global(button) {
			padding-inline: 0.6rem;
			font-size: 0.8rem;
		}
		.board-scroll {
			max-height: max(330px, calc(100svh - 318px));
		}
		.k-heading p {
			font-size: 0.84rem;
		}
		.k-heading h1 {
			font-size: 1.9rem;
		}
		.k-heading {
			align-items: start;
			display: grid;
			grid-template-columns: 1fr auto;
			gap: 6px;
		}
		.cta :global(button) {
			font-size: 0.84rem;
			padding-inline: 0.7rem;
			min-height: 40px;
		}
		.k-heading p {
			max-width: 50vw;
		}
		.col-h {
			padding-inline: 10px 58px;
		}
		.col-h img {
			width: 52px;
			top: 5px;
		}
	}
</style>
