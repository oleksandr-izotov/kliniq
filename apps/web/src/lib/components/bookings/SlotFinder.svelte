<script lang="ts">
	import { onMount } from 'svelte';
	import type { ScheduleDto } from '$lib/api/schedule';
	import { roomArt } from '$lib/util/visual';
	import { clock, roomWindows } from '$lib/util/windows';
	import Arrow from '@lucide/svelte/icons/arrow-up-right';
	import Close from '@lucide/svelte/icons/x';
	import Left from '@lucide/svelte/icons/chevron-left';
	import Right from '@lucide/svelte/icons/chevron-right';
	import Scan from '@lucide/svelte/icons/scan-line';
	let {
		schedule,
		openAt,
		closeAt,
		minutes,
		pending,
		onPick,
		onClose
	}: {
		schedule: ScheduleDto;
		openAt: number;
		closeAt: number;
		minutes: number;
		pending: boolean;
		onPick: (room: string, time: string, duration: number) => void;
		onClose: () => void;
	} = $props();
	let modal: HTMLDialogElement;
	onMount(() => {
		const el = modal;
		el.showModal();
		return () => el.close();
	});
	let custom = $state<number>();
	const duration = $derived(custom ?? minutes);
	const durations = $derived([...new Set([30, 60, 75, 90, 120, minutes])].sort((a, b) => a - b));
	const rooms = $derived(
		schedule.operatingRooms
			.map((r, index) => ({ ...r, index }))
			.filter((r) => r.status === 'ACTIVE')
			.map((r) => ({
				...r,
				gaps: roomWindows(
					r.bookings,
					schedule.date,
					schedule.timezone,
					openAt,
					closeAt,
					new Date().toISOString()
				)
			}))
	);
	const choices = $derived(
		rooms
			.flatMap((r) =>
				r.gaps
					.filter((g) => g.end - g.start >= duration)
					.map((g) => ({ ...g, r, key: r.id + '-' + g.start }))
			)
			.sort((a, b) => a.start - b.start)
	);
	let selected = $state<string>();
	let offset = $state(0);
	const index = $derived(selected === undefined ? 0 : choices.findIndex((w) => w.key === selected));
	const slot = $derived(choices[index]);
	const slack = $derived(slot ? slot.end - slot.start - duration : 0);
	const start = $derived(slot ? slot.start + Math.min(offset, slack) : 0);
	function select(key: string | undefined) {
		selected = key;
		offset = 0;
	}
	function next(by: number) {
		select(choices[(index + by + choices.length) % choices.length]?.key);
	}
	const percent = (n: number) => (100 * n) / (closeAt - openAt) + '%';
	const when = $derived(
		new Intl.DateTimeFormat('en-GB', {
			weekday: 'short',
			day: 'numeric',
			month: 'short',
			year: 'numeric',
			timeZone: 'UTC'
		}).format(new Date(schedule.date + 'T12:00Z'))
	);
</script>

<dialog bind:this={modal} aria-labelledby="finder-title" oncancel={onClose} class="finder">
	<header>
		<h2 id="finder-title"><Scan size={22} /> Find a slot</h2>
		<p>{when} <span> · {schedule.timezone}</span></p>
		<button class="round" aria-label="Close slot finder" onclick={onClose}
			><Close size={19} /></button
		>
	</header>
	<div class="focus-area">
		<div class="visual" aria-hidden="true">
			{#key slot?.r.id}<img src={roomArt(slot?.r.index ?? 0)} alt="" />{/key}
		</div>
		<div class="controls">
			<div class="duration" role="group" aria-label="Duration in minutes">
				{#each durations as d (d)}<button
						aria-label={d + ' minutes'}
						aria-pressed={duration === d}
						onclick={() => {
							custom = d;
							select(undefined);
						}}>{d}</button
					>{/each}
				<span>min</span>
			</div>
			<div aria-live="polite">
				{#if slot}
					<p class="room">{slot.r.code} <span>{slot.r.name}</span></p>
					<div class="period">{clock(start)}<span>–</span>{clock(start + duration)}</div>
				{:else}
					<p class="reason">{choices.length ? 'This opening has changed.' : 'No opening fits.'}</p>
					<p>
						{choices.length
							? 'Pick another time below.'
							: 'Try a shorter duration or a different day.'}
					</p>
				{/if}
			</div>
			{#if slot}
				{#if slack}
					<div class="shift" title="Earliest and latest start time">
						<span>{clock(slot.start)}</span>
						<input
							type="range"
							min="0"
							max={slack}
							step="1"
							disabled={!slack}
							aria-label="Adjust start within opening"
							aria-valuetext={clock(start)}
							value={start - slot.start}
							oninput={(e) => {
								selected = slot.key;
								const v = e.currentTarget.valueAsNumber;
								offset = v === slack ? slack : Math.min(slack, Math.round(v / 5) * 5);
							}}
							onkeydown={(e) => {
								if (['ArrowRight', 'ArrowLeft', 'ArrowUp', 'ArrowDown'].includes(e.key)) {
									e.preventDefault();
									selected = slot.key;
									offset = Math.max(
										0,
										Math.min(
											slack,
											start - slot.start + (['ArrowRight', 'ArrowUp'].includes(e.key) ? 5 : -5)
										)
									);
								}
							}}
						/>
						<span>{clock(slot.end - duration)}</span>
					</div>
				{:else}<div class="shift exact">Exact fit · No extra time in this opening</div>{/if}
			{/if}
			<div class="actions">
				{#if slot}
					<button
						class="pick"
						disabled={pending}
						onclick={() => onPick(slot.r.id, clock(start), duration)}
						>Use this slot <Arrow size={18} /></button
					>
				{:else if choices.length}<button class="pick" onclick={() => select(undefined)}
						>Show openings</button
					>{/if}
				{#if choices.length > 1 && slot}
					<button class="round" aria-label="Previous opening" onclick={() => next(-1)}
						><Left size={17} /></button
					>
					<span>{index + 1} / {choices.length}</span>
					<button class="round" aria-label="Next opening" onclick={() => next(1)}
						><Right size={17} /></button
					>
				{/if}
			</div>
		</div>
	</div>
	<div class="map">
		<div class="row">
			<span>Rooms</span>
			<div class="axis">
				<span>{clock(openAt)}</span><span>{clock(Math.round((openAt + closeAt) / 2))}</span><span
					>{clock(closeAt)}</span
				>
			</div>
		</div>
		{#each rooms as room (room.id)}
			<div class="row" class:current={room.id === slot?.r.id}>
				<span title={room.name}>{room.code}</span>
				<div class="track">
					{#each room.gaps as gap (gap.start)}
						{@const key = room.id + '-' + gap.start}
						{@const text = room.code + ' · ' + clock(gap.start) + '–' + clock(gap.end)}
						<button
							aria-pressed={slot?.key === key}
							disabled={gap.end - gap.start < duration}
							aria-label={text}
							title={text}
							style:left={percent(gap.start - openAt)}
							style:width={percent(gap.end - gap.start)}
							onclick={() => select(key)}
						></button>
					{/each}
					{#if room.id === slot?.r.id}<div
							class="cursor"
							style:left={percent(start - openAt)}
							style:width={percent(duration)}
						></div>{/if}
				</div>
			</div>
		{/each}
		<div class="legend">
			<span>Fits {duration} min</span><span>Selected</span><span>Booked</span>
		</div>
	</div>
	<footer>
		Room openings only. Confirm the surgeon in the booking form. The slot is not reserved yet.
	</footer>
</dialog>

<style>
	.finder {
		--mint: #93f4da;
		--rule: #ddfffc26;
		background: radial-gradient(ellipse at 82% 32%, #1d4546, transparent 47%), #081719;
		color: #f1faf8;
		color-scheme: dark;
		position: fixed;
		inset: 0;
		width: min(940px, 94vw);
		max-width: 100%;
		margin: auto;
		border: 1px solid var(--rule);
		border-radius: 26px;
		padding: 0;
		max-height: 92dvh;
		overflow: auto;
		overscroll-behavior: contain;
		box-shadow: 0 40px 160px #00191452;
	}
	.finder[open] {
		animation: arrive 0.32s ease-out;
	}
	.finder::backdrop {
		background: #051414ad;
	}
	@keyframes arrive {
		from {
			opacity: 0;
			translate: 0 9px;
		}
	}
	header,
	footer,
	.focus-area,
	.map {
		padding-inline: clamp(20px, 4.2vw, 50px);
	}
	header,
	.duration,
	.shift,
	.actions,
	.legend,
	.axis,
	h2,
	button {
		display: flex;
		align-items: center;
	}
	header {
		height: 79px;
		border-bottom: 1px solid var(--rule);
		gap: 22px;
	}
	header p {
		margin-left: auto;
		color: #c2d7d2;
		font-size: 0.85rem;
	}
	h2 {
		font-size: 1.32rem;
		letter-spacing: -0.04em;
		gap: 12px;
		font-weight: 600;
	}
	h2 :global(svg) {
		color: var(--mint);
	}
	button {
		cursor: pointer;
		justify-content: center;
		transition: background 0.18s;
	}
	button:disabled,
	input:disabled {
		cursor: default;
	}
	button:focus-visible,
	input:focus-visible {
		outline: 2px solid white;
		outline-offset: 3px;
	}
	.round,
	.duration button {
		border: 1px solid #d5fff532;
		border-radius: 50px;
		height: 40px;
		min-width: 40px;
	}
	.round:hover,
	.duration button:hover,
	.duration [aria-pressed='true'] {
		color: var(--mint);
		background: #8fffe814;
		border-color: #96ebcd;
	}
	.focus-area {
		position: relative;
		display: grid;
		grid-template-columns: 55% 45%;
		isolation: isolate;
		overflow: hidden;
	}
	.visual {
		position: absolute;
		inset: 0 -1% 0 52%;
		z-index: -1;
		background:
			repeating-linear-gradient(#a2f5ff0b 0 1px, transparent 1px 42px),
			repeating-linear-gradient(90deg, #a2f5ff0b 0 1px, transparent 1px 42px);
		mask-image: linear-gradient(90deg, transparent, #000 20%, #000 85%, transparent);
		display: grid;
		place-items: center;
	}
	.visual img {
		width: 100%;
		position: absolute;
		animation: rotate 0.56s cubic-bezier(0.15, 0.64, 0.24, 1);
	}
	@keyframes rotate {
		from {
			opacity: 0.2;
			transform: translateX(10px) rotate(7deg) scale(0.93);
		}
	}
	.controls {
		padding: 34px 0 36px;
	}
	.duration {
		gap: 7px;
		flex-wrap: wrap;
		font-size: 0.89rem;
	}
	.duration button {
		min-width: 50px;
		min-height: 36px;
		height: auto;
		padding: 6px 9px;
	}
	.duration span,
	.actions span,
	.shift,
	.axis,
	.legend,
	footer,
	.row {
		color: #afc7c5;
		font-size: 0.82rem;
	}
	.room {
		margin: 31px 0 7px;
		font: 500 0.92rem var(--font-mono);
		color: var(--mint);
		max-width: 100%;
		overflow: hidden;
		white-space: nowrap;
		text-overflow: ellipsis;
	}
	.room span {
		font-family: var(--font-sans);
		margin-left: 0.5em;
		color: #d4e5e3;
	}
	.period {
		font: 500 clamp(2.4rem, 5.75vw, 3.98rem)/1.14 var(--font-mono);
		letter-spacing: -0.085em;
		white-space: nowrap;
	}
	.period span {
		margin-inline: 0.13em;
		color: #77a09e;
	}
	.shift {
		max-width: 398px;
		gap: 14px;
		font-family: var(--font-mono);
		margin-top: 12px;
	}
	.exact {
		min-height: 28px;
		font-family: inherit;
	}
	.shift input {
		min-width: 0;
		width: 100%;
		height: 28px;
		accent-color: var(--mint);
		cursor: ew-resize;
	}
	.reason {
		margin: 36px 0 7px;
		font-size: 1.9rem;
		letter-spacing: -0.055em;
	}
	.actions {
		gap: 12px;
		margin-top: 24px;
	}
	.pick {
		border-radius: 26px;
		background: var(--mint);
		color: #082422;
		font-weight: 600;
		min-height: 46px;
		padding: 0 23px;
		margin-right: 10px;
		gap: 14px;
	}
	.pick:hover {
		background: #cbfff1;
	}
	.pick:disabled {
		opacity: 0.6;
	}
	.map {
		border-block: 1px solid var(--rule);
		padding-block: 22px;
		display: grid;
		gap: 11px;
		background: #02101054;
	}
	.row {
		display: grid;
		grid-template-columns: minmax(64px, 12%) 1fr;
		gap: 10px;
		align-items: center;
		font-family: var(--font-mono);
	}
	.row > span {
		overflow-wrap: anywhere;
	}
	.current {
		color: var(--mint);
	}
	.axis {
		justify-content: space-between;
		font-size: 0.75rem;
	}
	.track {
		height: 32px;
		border-radius: 7px;
		position: relative;
		background: repeating-linear-gradient(115deg, #d2faf31a 0 2px, #ffffff08 2px 6px);
	}
	.track button,
	.cursor {
		position: absolute;
		inset-block: 0;
		border-radius: 6px;
	}
	.track button {
		background: #285953;
		border: 1px solid #47877a;
	}
	.track button:disabled {
		background: #1c3133;
		border-color: transparent;
	}
	.track button:enabled:hover,
	.track [aria-pressed='true'] {
		background: #418779;
	}
	.cursor {
		background: var(--mint);
		pointer-events: none;
		transition:
			left 0.2s,
			width 0.2s;
	}
	.legend {
		gap: 20px;
		margin-top: 4px;
		justify-content: flex-end;
		font-size: 0.76rem;
	}
	.legend span:before {
		content: '';
		display: inline-block;
		width: 11px;
		height: 11px;
		background: #387469;
		vertical-align: -1px;
		margin-right: 7px;
		border-radius: 3px;
	}
	.legend span:nth-child(2):before {
		background: var(--mint);
	}
	.legend span:last-child:before {
		background: repeating-linear-gradient(115deg, #d2faf341 0 2px, #ffffff0d 2px 5px);
	}
	footer {
		padding-block: 18px;
	}
	@media (max-width: 780px) {
		header {
			gap: 10px;
		}
		header p span {
			display: none;
		}
		.focus-area {
			grid-template-columns: 60% 40%;
		}
		.duration button {
			min-width: 38px;
			font-size: 0.8rem;
		}
		.actions {
			gap: 7px;
		}
		.pick {
			margin-right: 0;
			padding: 0 15px;
			gap: 6px;
			font-size: 0.89rem;
		}
	}
	@media (max-width: 640px) {
		.finder {
			border-radius: 18px;
			max-height: 96dvh;
			width: 96vw;
		}
		header {
			height: 66px;
		}
		h2 {
			font-size: 1.1rem;
			gap: 7px;
		}
		header p {
			font-size: 0.76rem;
		}
		.focus-area {
			display: block;
		}
		.visual {
			inset: 56px -3% auto auto;
			height: 107px;
			width: min(41%, 140px);
		}
		.controls {
			padding-block: 18px;
		}
		.duration {
			gap: 5px;
		}
		.duration button {
			min-width: 36px;
			padding: 5px;
		}
		.room {
			margin-top: 24px;
			max-width: 68%;
			font-size: 0.8rem;
		}
		.period {
			font-size: clamp(1.46rem, 6.8vw, 2.4rem);
		}
		.shift {
			margin-top: 25px;
		}
		.actions {
			margin-top: 13px;
			justify-content: space-between;
		}
		.map {
			padding-block: 16px;
		}
		.row {
			grid-template-columns: 54px auto;
			gap: 6px;
			font-size: 0.75rem;
		}
		.track {
			height: 35px;
		}
		.legend {
			gap: 11px;
		}
		footer {
			padding-block: 14px;
			font-size: 0.76rem;
		}
		.reason {
			max-width: 62%;
			font-size: 1.3rem;
		}
		.reason + p {
			max-width: 67%;
			font-size: 0.85rem;
		}
	}
	@media (max-width: 380px) {
		header p {
			max-width: 76px;
		}
		.pick {
			font-size: 0.82rem;
			padding: 0 11px;
		}
		.actions {
			gap: 4px;
		}
		.round {
			min-width: 35px;
			height: 36px;
		}
	}
	@media (prefers-reduced-motion: reduce) {
		.finder[open],
		.visual img {
			animation: none;
		}
		.cursor {
			transition: none;
		}
	}
</style>
