<script lang="ts">
	import { onMount } from 'svelte';
	import { surgeonTone } from '$lib/util/visual';
	import { Button } from '$lib/components/ui/button';
	import { clinicApi, type ClinicSettingsDto } from '$lib/api/clinic';
	import { operatingRoomsApi, type OperatingRoomDto } from '$lib/api/operatingRooms';
	import { usersApi, type SurgeonSummaryDto } from '$lib/api/users';
	import { scheduleApi, type ScheduleDto } from '$lib/api/schedule';
	import {
		formatLocalTime,
		localMinutesOfDay,
		timeStringToMinutes,
		todayInZone
	} from '$lib/util/datetime';
	import OnboardingWizard from '$lib/components/onboarding/OnboardingWizard.svelte';
	import DoorOpenIcon from '@lucide/svelte/icons/door-open';
	import CalendarDaysIcon from '@lucide/svelte/icons/calendar-days';
	import ScrollTextIcon from '@lucide/svelte/icons/scroll-text';
	import UserIcon from '@lucide/svelte/icons/user';
	import ShieldCheckIcon from '@lucide/svelte/icons/shield-check';
	import Building2Icon from '@lucide/svelte/icons/building-2';
	import UsersIcon from '@lucide/svelte/icons/users';
	import type { PageData } from './$types';

	let { data }: { data: PageData } = $props();

	const isManager = $derived(data.user.role === 'MANAGER' || data.user.role === 'ADMIN');
	const isAdmin = $derived(data.user.role === 'ADMIN');

	// ---- Dashboard data (opportunistic — failures degrade to placeholders) --
	let clinicSettings = $state<ClinicSettingsDto | null>(null);
	let rooms = $state<readonly OperatingRoomDto[]>([]);
	let surgeons = $state<readonly SurgeonSummaryDto[]>([]);
	let today = $state<ScheduleDto | null>(null);
	let loaded = $state(false);

	// Onboarding wizard: shown once per clinic when the first admin signs in
	// before `clinic_settings.onboarded_at` has been stamped.
	let wizardOpen = $state(false);

	onMount(async () => {
		const [clinicR, roomsR, surgeonsR] = await Promise.allSettled([
			clinicApi.get(),
			operatingRoomsApi.list(),
			usersApi.listSurgeons()
		]);
		if (clinicR.status === 'fulfilled') {
			clinicSettings = clinicR.value;
			if (isAdmin && !clinicR.value.onboardedAt) wizardOpen = true;
			try {
				today = await scheduleApi.day(todayInZone(clinicR.value.timezone));
			} catch {
				// Schedule is a nice-to-have on the dashboard; ignore failures.
			}
		}
		if (roomsR.status === 'fulfilled') rooms = roomsR.value;
		if (surgeonsR.status === 'fulfilled') surgeons = surgeonsR.value;
		loaded = true;
	});

	function onWizardDone() {
		wizardOpen = false;
		clinicApi.get().then((s) => (clinicSettings = s));
	}

	// ---- Derived stats ---------------------------------------------------
	const activeRooms = $derived(rooms.filter((r) => r.status === 'ACTIVE').length);
	const maintenanceRooms = $derived(rooms.filter((r) => r.status === 'MAINTENANCE').length);
	const todayBookings = $derived(
		today
			? today.operatingRooms.flatMap((o) => o.bookings).filter((b) => b.status !== 'CANCELLED')
			: []
	);
	const inProgress = $derived(todayBookings.filter((b) => b.status === 'IN_PROGRESS').length);
	const utilisation = $derived.by(() => {
		if (!clinicSettings || activeRooms === 0) return 0;
		const win =
			timeStringToMinutes(clinicSettings.workingHoursEnd) -
			timeStringToMinutes(clinicSettings.workingHoursStart);
		if (win <= 0) return 0;
		const booked = todayBookings.reduce(
			(sum, b) =>
				sum +
				(localMinutesOfDay(b.endsAt, clinicSettings!.timezone) -
					localMinutesOfDay(b.startsAt, clinicSettings!.timezone)),
			0
		);
		return Math.min(100, Math.round((booked / (activeRooms * win)) * 100));
	});

	const upNext = $derived.by(() => {
		if (!today)
			return [] as { b: ScheduleDto['operatingRooms'][number]['bookings'][number]; code: string }[];
		return today.operatingRooms
			.flatMap((o) => o.bookings.map((b) => ({ b, code: o.code })))
			.filter(({ b }) => b.status === 'SCHEDULED' || b.status === 'IN_PROGRESS')
			.sort((a, z) => a.b.startsAt.localeCompare(z.b.startsAt))
			.slice(0, 5);
	});

	function surgeonName(id: string): string {
		return surgeons.find((s) => s.id === id)?.displayName ?? 'Unknown';
	}

	function roleBadge(role: string): string {
		switch (role) {
			case 'ADMIN':
				return 'bg-primary/15 text-primary border-primary/30';
			case 'MANAGER':
				return 'bg-amber-500/20 text-amber-700 dark:text-amber-300 border-amber-500/40';
			default:
				return 'bg-muted text-muted-foreground border-border';
		}
	}

	// Quick-tiles — role-gated. testids preserved for e2e coverage.
	type Tile = {
		href: string;
		title: string;
		copy: string;
		cta: string;
		testid: string;
		icon: typeof DoorOpenIcon;
		show: boolean;
	};
	const tiles = $derived<Tile[]>(
		[
			{
				href: '/schedule',
				title: 'Schedule',
				copy: 'Day-view of every operating room. Click an empty slot to book.',
				cta: 'Open',
				testid: 'tile-schedule',
				icon: CalendarDaysIcon,
				show: true
			},
			{
				href: '/operating-rooms',
				title: 'Operating rooms',
				copy: 'Add, rename, mark for maintenance, or archive operating rooms.',
				cta: 'Manage',
				testid: 'tile-operating-rooms',
				icon: DoorOpenIcon,
				show: isManager
			},
			{
				href: '/settings/clinic',
				title: 'Clinic settings',
				copy: 'Name, timezone, working hours, and the default booking length.',
				cta: 'Configure',
				testid: 'tile-clinic-settings',
				icon: Building2Icon,
				show: isAdmin
			},
			{
				href: '/admin/users',
				title: 'Admin',
				copy: 'Manage users, send invitations, browse the audit log.',
				cta: 'Open',
				testid: 'tile-admin',
				icon: UsersIcon,
				show: isAdmin
			},
			{
				href: '/admin/audit',
				title: 'Audit log',
				copy: 'Every booking and account change, newest first.',
				cta: 'Review',
				testid: 'tile-audit',
				icon: ScrollTextIcon,
				show: isAdmin
			},
			{
				href: '/settings/profile',
				title: 'Profile',
				copy: 'Update the display name shown on bookings and the schedule.',
				cta: 'Open',
				testid: 'tile-profile',
				icon: UserIcon,
				show: true
			},
			{
				href: '/settings/security',
				title: 'Security',
				copy: 'Change your password and manage passkeys for this account.',
				cta: 'Open',
				testid: 'tile-security',
				icon: ShieldCheckIcon,
				show: true
			}
		].filter((t) => t.show)
	);
	const from = $derived(clinicSettings ? timeStringToMinutes(clinicSettings.workingHoursStart) : 0);
	const span = $derived(
		clinicSettings ? Math.max(1, timeStringToMinutes(clinicSettings.workingHoursEnd) - from) : 1
	);
	const dayLabel = $derived(
		clinicSettings
			? new Intl.DateTimeFormat('en-GB', {
					weekday: 'long',
					day: 'numeric',
					month: 'long',
					timeZone: clinicSettings.timezone
				}).format(new Date())
			: ''
	);
</script>

<svelte:head>
	<title>Kliniq</title>
</svelte:head>
<div class="dash">
	<header>
		<div>
			<h1 class="t-h1">Welcome back, {data.user.displayName}</h1>
			<div class="identity">
				<span>{data.user.email}</span><b class={roleBadge(data.user.role)}
					>{data.user.role.toLowerCase()}</b
				>
			</div>
		</div>
		<Button href="/schedule" class="cta-gradient"><CalendarDaysIcon /> Open schedule</Button>
	</header>
	<section class="summary">
		<div class="numbers">
			<div class="stamp">
				<span>{clinicSettings?.name ?? 'Clinic'}</span><small
					>{clinicSettings?.timezone ?? ''}</small
				>
			</div>
			<h2>{dayLabel || 'Today'}</h2>
			<div class="metrics">
				<div><b>{today ? todayBookings.length : '—'}</b>Bookings today</div>
				<div><b>{today ? inProgress : '—'}</b>In progress</div>
				<div><b>{today ? utilisation + '%' : '—'}</b>Utilisation</div>
			</div>
		</div>
		<img src="/kliniq/room-1.webp" alt="" width="620" height="620" />
	</section>
	<div class="columns">
		<section>
			<div class="section-title">
				<h2>Room activity</h2>
				<p>{loaded ? activeRooms : '—'} active · {maintenanceRooms} maintenance</p>
			</div>
			{#if today && clinicSettings && today.operatingRooms.length}
				{@const tz = today.timezone}
				<div class="track-list">
					<div class="scale">
						{#each [0, 0.25, 0.5, 0.75, 1] as progress (progress)}
							{@const at = Math.round(from + span * progress)}
							<small
								>{String(Math.floor(at / 60)).padStart(2, '0')}:{String(at % 60).padStart(
									2,
									'0'
								)}</small
							>
						{/each}
					</div>
					{#each today.operatingRooms as room (room.id)}
						<div class="plot">
							<strong title={room.name}>{room.code}</strong>
							<div class="track">
								{#each room.bookings.filter((b) => b.status !== 'CANCELLED') as b (b.id)}
									{@const start = Math.max(0, localMinutesOfDay(b.startsAt, tz) - from)}
									{@const end = Math.min(span, localMinutesOfDay(b.endsAt, tz) - from)}
									<a
										href={'/schedule#booking-' + encodeURIComponent(b.id)}
										aria-label={room.code +
											' · ' +
											b.opType +
											' · ' +
											formatLocalTime(b.startsAt, tz)}
										title={b.opType +
											' · ' +
											formatLocalTime(b.startsAt, tz) +
											'–' +
											formatLocalTime(b.endsAt, tz)}
										data-tone={surgeonTone(b.surgeonId)}
										style:left={(start / span) * 100 + '%'}
										style:width={(Math.max(0, end - start) / span) * 100 + '%'}
									></a>
								{/each}
							</div>
						</div>
					{/each}
				</div>
			{:else}<p class="placeholder">
					{!loaded
						? 'Loading…'
						: today
							? 'No rooms on the schedule.'
							: 'Room activity unavailable.'}
				</p>{/if}
			<div class="section-title">
				<h2>Up next</h2>
				<a href="/schedule">Full schedule</a>
			</div>
			{#each upNext as { b, code } (b.id)}
				<a
					class="item"
					href={'/schedule#booking-' + encodeURIComponent(b.id)}
					data-tone={surgeonTone(b.surgeonId)}
				>
					<time
						>{#if today}{formatLocalTime(b.startsAt, today.timezone)}–{formatLocalTime(
								b.endsAt,
								today.timezone
							)}{/if}</time
					>
					<div>
						<strong>{b.opType}</strong>
						<p>{surgeonName(b.surgeonId)}</p>
					</div>
					<b>{code}</b>
				</a>
			{:else}
				<p class="placeholder">
					{!loaded ? 'Loading…' : today ? 'No pending bookings today.' : 'Schedule unavailable.'}
				</p>
			{/each}
		</section>
		<section>
			<div class="section-title"><h2>Quick access</h2></div>
			<div class="links">
				{#each tiles as tile (tile.href)}
					{@const Icon = tile.icon}
					<a data-testid={tile.testid} href={tile.href} title={tile.copy}
						><Icon size={18} />{tile.title === 'Security' ? 'Security settings' : tile.title}</a
					>
				{/each}
			</div>
		</section>
	</div>
</div>
{#if clinicSettings && isAdmin}
	<OnboardingWizard open={wizardOpen} initialSettings={clinicSettings} onDone={onWizardDone} />
{/if}

<style>
	.dash {
		max-width: 1270px;
		margin: auto;
	}
	header,
	.section-title,
	.stamp,
	.identity,
	.metrics,
	.item,
	.links a,
	.scale {
		display: flex;
		align-items: center;
	}
	header,
	.section-title {
		justify-content: space-between;
		gap: 14px;
		flex-wrap: wrap;
	}
	.identity {
		gap: 12px;
		color: var(--muted-foreground);
		font-size: 0.92rem;
		margin-top: 8px;
		flex-wrap: wrap;
	}
	.identity b {
		border-radius: 8px;
		padding: 3px 8px;
		font-size: 0.78rem;
		text-transform: capitalize;
		font-weight: 500;
	}
	header :global(a) {
		min-height: 44px;
	}
	.summary {
		position: relative;
		overflow: hidden;
		background:
			radial-gradient(ellipse at 86% 67%, #245951, transparent 58%),
			linear-gradient(112deg, #0c2123, #0a1a1c);
		color: #f4fffb;
		--foreground: #f4fffb;
		--muted-foreground: #b6d2cf;
		--accent-foreground: #8bf3da;
		--grid: #91e6d639;
		border-radius: 24px;
		margin-top: 28px;
		display: grid;
		grid-template-columns: 1fr 34%;
		align-items: center;
		isolation: isolate;
	}
	.summary:before {
		content: '';
		position: absolute;
		inset: 0;
		background-image:
			linear-gradient(var(--grid) 1px, transparent 1px),
			linear-gradient(90deg, var(--grid) 1px, transparent 1px);
		background-size: 35px 35px;
		mask-image: linear-gradient(100deg, transparent 40%, black);
		opacity: 0.62;
		z-index: -1;
	}
	.numbers {
		padding: clamp(24px, 2.4vw, 48px);
	}
	.stamp {
		gap: 15px;
		flex-wrap: wrap;
		color: var(--accent-foreground);
		font-size: 0.96rem;
		font-weight: 600;
	}
	.stamp small {
		font: 400 0.78rem var(--font-mono);
	}
	.summary h2 {
		font-size: clamp(2rem, 3vw, 3.8rem);
		margin-top: 8px;
		letter-spacing: -0.05em;
	}
	.summary img {
		width: 100%;
		height: 100%;
		position: absolute;
		top: 0;
		right: 0;
		max-width: 38%;
		object-fit: contain;
		scale: 1.16;
		filter: drop-shadow(3px 14px 14px #18376c26);
		animation: place 0.75s var(--ease);
	}
	@keyframes place {
		from {
			transform: translateY(-13px);
		}
	}
	.metrics {
		margin-top: 36px;
		font-size: 0.9rem;
		gap: clamp(20px, 4.2vw, 86px);
		color: var(--muted-foreground);
	}
	.metrics b {
		display: block;
		font: 700 clamp(1.75rem, 2.2vw, 2.9rem) var(--font-display);
		letter-spacing: -0.05em;
		color: var(--foreground);
	}
	.columns {
		display: grid;
		grid-template-columns: minmax(0, 1.95fr) minmax(228px, 1fr);
		gap: clamp(24px, 3.2vw, 84px);
	}
	.section-title {
		margin: 31px 0 16px;
	}
	.section-title h2 {
		font-size: 1.38rem;
	}
	.section-title p,
	.section-title a {
		font-size: 0.84rem;
		color: var(--muted-foreground);
	}
	.section-title a {
		color: var(--primary);
	}
	.track-list,
	.links,
	.placeholder {
		background: var(--card);
		border-radius: 16px;
		border: 1px solid var(--border);
		padding: 16px 21px;
	}
	.placeholder {
		font-size: 0.94rem;
		color: var(--muted-foreground);
	}
	.scale {
		margin-left: 64px;
		justify-content: space-between;
	}
	.scale small,
	.plot strong,
	.item time,
	.item b {
		font: 500 0.78rem var(--font-mono);
	}
	.scale small {
		color: var(--muted-foreground);
	}
	.plot {
		display: grid;
		grid-template-columns: 64px minmax(0, 1fr);
		align-items: center;
		margin-top: 12px;
	}
	.plot strong {
		overflow: hidden;
		text-overflow: ellipsis;
		white-space: nowrap;
		padding-right: 6px;
	}
	.track {
		height: 27px;
		border-radius: 6px;
		overflow: hidden;
		background: repeating-linear-gradient(90deg, var(--border) 0 1px, var(--muted) 1px 5%);
		position: relative;
	}
	.track a {
		position: absolute;
		height: 100%;
		background: var(--tone);
		border-radius: 5px;
		border-right: 2px solid var(--card);
		opacity: 0.82;
	}
	.track a:hover,
	.track a:focus-visible {
		opacity: 1;
		outline-offset: -3px;
	}
	.item {
		border-top: 1px solid var(--border);
		padding: 15px 0;
		gap: 20px;
		line-height: 1.4;
		font-size: 0.95rem;
	}
	.item time,
	.item b {
		color: var(--tone);
		padding: 0.43rem 0.62rem;
		background: var(--paper);
		border-radius: 7px;
		white-space: nowrap;
	}
	.item b {
		margin-left: auto;
		background: var(--muted);
		color: var(--muted-foreground);
		max-width: 26%;
		text-overflow: ellipsis;
		overflow: hidden;
	}
	.item strong {
		font-weight: 600;
		overflow-wrap: anywhere;
	}
	.item p {
		font-size: 0.87rem;
		color: var(--muted-foreground);
	}
	.links {
		padding: 6px 18px;
	}
	.links a {
		padding: 15px 0;
		gap: 13px;
		font-size: 0.95rem;
		font-weight: 500;
	}
	.links a + a {
		border-top: 1px solid var(--border);
	}
	.links :global(svg) {
		color: var(--primary);
	}
	.links a:hover,
	.item:hover {
		color: var(--primary);
	}
	@media (max-width: 820px) {
		.columns {
			display: block;
		}
		.summary {
			grid-template-columns: 1fr;
		}
		.summary img {
			width: 30%;
			top: -12%;
			scale: 1.07;
		}
		.metrics {
			gap: 6.5vw;
		}
		.stamp {
			gap: 6px;
			flex-direction: column;
			align-items: flex-start;
		}
	}
	@media (max-width: 600px) {
		.summary {
			margin-top: 19px;
			border-radius: 16px;
		}
		.summary img {
			max-width: none;
			width: 38%;
			top: -16%;
			right: -2%;
		}
		.stamp,
		.summary h2 {
			max-width: 65%;
		}
		.summary h2 {
			font-size: 1.63rem;
		}
		.numbers {
			padding: 19px;
		}
		.metrics {
			justify-content: space-between;
			font-size: 0.8rem;
			margin-top: 18px;
			gap: 8px;
		}
		.item {
			gap: 9px;
			font-size: 0.9rem;
		}
		.item time,
		.item b {
			padding: 5px;
			font-size: 0.71rem;
		}
		.track-list {
			padding: 13px;
		}
		.scale small {
			font-size: 0.66rem;
		}
		.scale small:nth-child(2n) {
			display: none;
		}
	}
</style>
