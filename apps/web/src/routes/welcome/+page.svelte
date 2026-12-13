<script lang="ts">
	import { page } from '$app/state';
	import { onMount } from 'svelte';
	import { copy } from './copy';
	import { overlapMinutes, roomArt } from '$lib/util/visual';
	import Scene from './Scene.svelte';
	import Brand from '$lib/components/Brand.svelte';
	import AudioLines from '@lucide/svelte/icons/audio-lines';
	import ChevronDown from '@lucide/svelte/icons/chevron-down';
	import Play from '@lucide/svelte/icons/play';
	import Calendar from '@lucide/svelte/icons/calendar-days';
	import Mouse from '@lucide/svelte/icons/mouse';
	import Scan from '@lucide/svelte/icons/scan';
	import Power from '@lucide/svelte/icons/power';
	import Plus from '@lucide/svelte/icons/plus';
	import Minus from '@lucide/svelte/icons/minus';
	import Check from '@lucide/svelte/icons/check';
	import Warning from '@lucide/svelte/icons/circle-alert';
	import Reset from '@lucide/svelte/icons/rotate-ccw';
	import './welcome.css';
	let locale = $state<keyof typeof copy | undefined>();
	const lang = $derived(
		locale ??
			(page.url.searchParams.get('lang') === 'ru'
				? 'ru'
				: page.url.searchParams.get('lang') === 'en'
					? 'en'
					: 'de')
	);
	const t = $derived(copy[lang]);
	let intro: HTMLElement, lab: HTMLElement, day: HTMLElement;
	let progress = $state(0),
		level = $state(87),
		scan = $state(false),
		sound = $state(false),
		room = $state(0),
		time = $state(555),
		saved = $state(false),
		angle = $state(0);
	let last = 87,
		dragX = 0,
		startAngle = 0,
		dragID = -1,
		moved = false,
		travel = 0,
		ctx: AudioContext | undefined;
	const rows = [
		[
			[510, 600],
			[735, 840],
			[900, 990]
		],
		[
			[480, 570],
			[600, 705],
			[810, 930]
		],
		[
			[480, 540],
			[660, 780],
			[870, 960]
		]
	];
	const names = ['Dr. Lena Fischer', 'Dr. Anna Weber', 'Dr. Raj Patel'];
	const clock = (n: number) =>
		String(Math.floor(n / 60)).padStart(2, '0') + ':' + String(n % 60).padStart(2, '0');
	const conflicts = (m: number, r: number) =>
		rows[r].reduce((sum, [a, b]) => sum + overlapMinutes(a, b, m, m + 75), 0);
	const overlap = $derived(conflicts(time, room));
	const status = $derived(saved ? t.done : overlap ? overlap + ' ' + t.overlap : t.available);
	const options = Array.from({ length: 12 }, (_, i) => 480 + i * 15);
	function tone(freq: number, length = 0.22, offset = 0, volume = 0.047) {
		if (!ctx || !sound || ctx.state !== 'running') return;
		const at = ctx.currentTime + offset,
			o = ctx.createOscillator(),
			v = ctx.createGain();
		o.type = 'sine';
		o.frequency.value = freq;
		v.gain.setValueAtTime(0, at);
		v.gain.linearRampToValueAtTime(volume, at + 0.013);
		v.gain.exponentialRampToValueAtTime(0.0001, at + length);
		o.connect(v);
		v.connect(ctx.destination);
		o.start(at);
		o.stop(at + length + 0.03);
	}
	async function toggleSound() {
		if (sound) {
			sound = false;
			return;
		}
		try {
			ctx ??= new AudioContext();
			await ctx.resume();
			sound = true;
			tone(330, 0.43);
			tone(494, 0.7, 0.095);
		} catch {
			sound = false;
		}
	}
	function stop() {
		cancelAnimationFrame(travel);
	}
	function go(el: HTMLElement) {
		stop();
		const top = scrollY,
			dy = el.getBoundingClientRect().top;
		if (matchMedia('(prefers-reduced-motion: reduce)').matches || Math.abs(dy) < 8) {
			el.scrollIntoView();
			el.focus({ preventScroll: true });
			return;
		}
		const start = performance.now(),
			duration = el === lab && progress < 0.7 ? 1330 : 740;
		const step = (ms: number) => {
			const n = Math.max(0, Math.min(1, (ms - start) / duration));
			window.scrollTo({ top: top + dy * n * n * (3 - 2 * n), behavior: 'instant' });
			if (n < 1) travel = requestAnimationFrame(step);
			else el.focus({ preventScroll: true });
		};
		travel = requestAnimationFrame(step);
	}
	function enter() {
		tone(196, 0.71);
		tone(294, 0.51, 0.11);
		tone(392, 0.61, 0.29);
		go(lab);
	}
	function pick(i: number) {
		if (saved) return;
		room = i;
		tone(300 + room * 50);
	}
	function adjust(m: number) {
		time = Math.max(480, Math.min(645, m));
		tone(overlap ? 170 : 335, 0.16, 0, 0.027);
	}
	function act() {
		if (saved) {
			go(day);
			return;
		}
		if (overlap) {
			const found = options
				.filter((m) => !conflicts(m, room))
				.sort((a, b) => Math.abs(a - time) - Math.abs(b - time))[0];
			if (found !== undefined) adjust(found);
			else {
				for (let i = 0; i < rows.length; i++) {
					const m = options.find((m) => !conflicts(m, i));
					if (m !== undefined) {
						pick(i);
						adjust(m);
						break;
					}
				}
			}
			return;
		}
		saved = true;
		tone(329, 0.5);
		tone(494, 0.48, 0.12);
		tone(659, 0.74, 0.24);
		go(day);
	}
	function reset() {
		saved = false;
		room = 0;
		time = 555;
		go(lab);
	}
	function power() {
		if (level) {
			last = level;
			level = 0;
		} else level = last;
		tone(level ? 460 : 160);
	}
	function grip(e: PointerEvent & { currentTarget: HTMLButtonElement }) {
		if (e.button !== 0) return;
		dragID = e.pointerId;
		dragX = e.clientX;
		startAngle = angle;
		moved = false;
		e.currentTarget.setPointerCapture(e.pointerId);
	}
	function steer(e: PointerEvent) {
		if (e.pointerId === dragID && Math.abs(e.clientX - dragX) > 4) {
			moved = true;
			angle = Math.max(-16, Math.min(17, startAngle + (dragX - e.clientX) / 7));
		}
	}
	onMount(() => {
		let requested = 0;
		function measure() {
			requested = 0;
			const height = intro.offsetHeight;
			progress = Math.max(0, Math.min(1, -intro.getBoundingClientRect().top / height));
		}
		function listen() {
			if (!requested) requested = requestAnimationFrame(measure);
		}
		window.addEventListener('scroll', listen, { passive: true });
		const observer = new ResizeObserver(listen);
		observer.observe(intro);
		measure();
		return () => {
			stop();
			cancelAnimationFrame(requested);
			observer.disconnect();
			window.removeEventListener('scroll', listen);
			void ctx?.close();
		};
	});
</script>

<svelte:head>
	<title>Kliniq · {t.label}</title>
	<meta name="theme-color" content="#071516" />
	<link rel="preload" href="/kliniq/light-1.webp" as="image" />
	<link
		rel="preload"
		href="/kliniq/Editorial.woff"
		as="font"
		type="font/woff"
		crossorigin="anonymous"
	/>
</svelte:head>
<svelte:window onwheel={stop} ontouchstart={stop} onkeydown={stop} />
<main {lang} class="launch" id="top">
	<div class="show">
		<Scene {room} {level} {progress} {angle} {scan} conflict={!!overlap} />
		<section style:--hud={Math.max(0, 1 - progress * 5)} class="intro" bind:this={intro}>
			<header>
				<Brand href="#top" />
				<nav>
					<button onclick={enter}>{t.sim}</button><button onclick={() => go(day)}>{t.board}</button
					><a href="#about">{t.aboutProject}</a>
				</nav>
				<div class="utility">
					<button
						class="audio"
						aria-label={t.sound}
						title={t.sound}
						aria-pressed={sound}
						onclick={toggleSound}
					>
						{#each [6, 14, 21, 10, 16, 6] as height, i (i)}<i
								style:height={height + 'px'}
								style:animation-delay={i * -0.21 + 's'}
							></i>{/each}
					</button>
					<label class="locale"
						>{lang.toUpperCase()}<ChevronDown size={14} />
						<select
							aria-label={t.language}
							value={lang}
							onchange={(e) => (locale = e.currentTarget.value as keyof typeof copy)}
						>
							<option value="de">Deutsch</option><option value="en">English</option><option
								value="ru">Русский</option
							>
						</select>
					</label>
					<a class="sign" href="/login">{t.sign}</a>
				</div>
			</header>
			<div class="identity">
				<div class="eyebrow">
					<svg
						viewBox="0 0 42 23"
						width="43"
						fill="none"
						stroke="currentColor"
						stroke-width="1.7"
						stroke-linejoin="round"
						aria-hidden="true"><path d="M0 12h10l4-7 6 16L26 1l4 11h12" /></svg
					>{t.label}
				</div>
				<h1>{t.one}<em>{t.two}</em></h1>
				<p>{t.lead}</p>
				<div class="actions">
					<button class="action" onclick={enter}
						><Play size={16} fill="currentColor" />{t.enter}</button
					>
					<a href="/schedule"><Calendar size={18} />{t.schedule}</a>
				</div>
			</div>
			<button
				class="grip"
				aria-pressed={level > 0}
				aria-label={t.light}
				onpointerdown={grip}
				onpointermove={steer}
				onlostpointercapture={() => (dragID = -1)}
				onclick={(e) => {
					if (!e.detail || !moved) power();
				}}
				onkeydown={(e) => {
					if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
						e.preventDefault();
						angle = Math.max(-16, Math.min(17, angle + (e.key === 'ArrowLeft' ? 2 : -2)));
					}
				}}
			></button>
			<div class="deck">
				<button class="scroll" onclick={enter} aria-label={t.scroll}
					><Mouse size={19} /><span>{t.scroll}</span></button
				>
				<svg class="trace" viewBox="0 0 600 50" preserveAspectRatio="none" aria-hidden="true">
					<path
						id="rhythm"
						d="M0 26H156q6-10 12 0h19l4 5 5-30 6 46 6-21h17q9-15 18 0H415q6-9 12 0h19l4 5 5-30 6 46 6-21h17q9-15 18 0H600"
					/>
					<use href="#rhythm" style:opacity={0.3 + level / 150} />
				</svg>
				<div class="dimmer">
					<button
						title={t.points}
						aria-label={t.points}
						class="scanner"
						aria-pressed={scan}
						onclick={() => {
							scan = !scan;
							tone(scan ? 590 : 280);
						}}><Scan size={21} /></button
					>
					<button title={t.lamp} aria-label={t.lamp} aria-pressed={level > 0} onclick={power}
						><Power size={18} /></button
					>
					<div class="power" style:--lit={level + '%'}>
						<div></div>
						<input aria-label={t.dim} type="range" min="0" max="100" step="1" bind:value={level} />
					</div>
					<output>{level}%</output>
				</div>
			</div>
		</section>
		<section
			style:--hud={Math.max(0, progress * 5 - 4)}
			class="lab"
			id="check"
			bind:this={lab}
			tabindex="-1"
		>
			<div class="prompt">
				<div class="eyebrow"><AudioLines size={21} />{t.sim}</div>
				<h2>{saved ? t.done : t.task}</h2>
				<p>{saved ? t.specialties[room] + ' · ' + names[room] : t.ask}</p>
				<div class="rooms" role="group" aria-label={t.change}>
					{#each t.specialties as spec, i (i)}
						<button
							disabled={saved && i !== room}
							aria-pressed={room === i}
							onclick={() => pick(i)}
							title={spec}>{t.room} {i + 1}</button
						>
					{/each}
				</div>
				<div class="slot"><time>{clock(time)}</time><span>– {clock(time + 75)}</span></div>
				<div class="result" class:issue={!!overlap} aria-live="polite">
					{#if overlap}<Warning size={19} />{:else}<Check size={19} />{/if}{status}
				</div>
			</div>
			<div class="roomtag"><span>{t.room} 0{room + 1}</span> {t.specialties[room]}</div>
			<div class="control">
				<div class="line">
					<span>{t.start}</span>
					{#if saved}<button onclick={reset}><Reset size={16} />{t.reset}</button>{:else}<span
							class="key"><i></i>{t.booked}</span
						>{/if}
				</div>
				<div class="ruler">
					<button
						disabled={time === 480 || saved}
						aria-label="−15 min"
						onclick={() => adjust(time - 15)}><Minus size={19} /></button
					>
					<div class="hours">
						<div class="lane">
							{#each rows[room] as [a, b] (a)}
								{#if a < 720}<i
										style:left={(a - 480) / 2.4 + '%'}
										style:width={(Math.min(b, 720) - a) / 2.4 + '%'}
									></i>{/if}
							{/each}
						</div>
						<div class="runner" class:issue={!!overlap} style:left={(time - 480) / 2.4 + '%'}>
							{t.request}
						</div>
						<input
							id="request"
							type="range"
							min="480"
							max="645"
							step="15"
							disabled={saved}
							value={time}
							aria-label={t.start}
							aria-valuetext={clock(time)}
							oninput={(e) => adjust(+e.currentTarget.value)}
						/>
						<div class="hourlabel">
							{#each [8, 9, 10, 11, 12] as h (h)}<span>{clock(h * 60)}</span>{/each}
						</div>
					</div>
					<button
						disabled={time === 645 || saved}
						aria-label="+15 min"
						onclick={() => adjust(time + 15)}><Plus size={19} /></button
					>
				</div>
				<button class="action" onclick={act}
					>{#if !overlap && !saved}<Plus size={18} />{/if}{saved
						? t.board
						: overlap
							? t.suggest
							: t.save}</button
				>
			</div>
		</section>
	</div>
	<section class="plan" id="rooms" bind:this={day} tabindex="-1">
		<div class="eyebrow"><Calendar size={18} />{t.dummy}</div>
		<div class="headline">
			<h2>{saved ? t.shift : t.board}</h2>
			{#if saved}<button class="plain" onclick={reset}><Reset size={17} />{t.reset}</button
				>{:else}<button class="plain" onclick={enter}><Play size={15} />{t.sim}</button>{/if}
		</div>
		<div class="agenda">
			{#each t.specialties as spec, i (i)}
				<div class="roster" class:booked={saved && room === i}>
					<div class="portrait">
						<img src={roomArt(i)} alt="" width="360" height="360" loading="lazy" />
						<div>
							<span>{t.room} 0{i + 1}</span>
							<h3>{spec}</h3>
							<p>{names[i]}</p>
						</div>
					</div>
					{#each [...rows[i].map( ([a, b], n) => ({ a, b, text: t.events[i * 3 + n] as string, own: false }) ), ...(saved && room === i ? [{ a: time, b: time + 75, text: t.your, own: true }] : [])].sort((a, b) => a.a - b.a) as entry (entry.a + (entry.own ? '+' : ''))}
						<div class="event" class:own={entry.own}>
							<time>{clock(entry.a)}–{clock(entry.b)}</time><span>{entry.text}</span
							>{#if entry.own}<Check size={17} />{/if}
						</div>
					{/each}
				</div>
			{/each}
		</div>
		<a class="action" href="/schedule"><Calendar size={18} />{t.go}</a>
	</section>
	<section class="about" id="about">
		<div>
			<h2>{t.behind}</h2>
			<a href="https://github.com/oleksandr-izotov/kliniq" target="_blank" rel="noreferrer"
				>GitHub</a
			>
		</div>
		<div class="qa">
			{#each t.items as [question, answer] (question)}
				<details>
					<summary>{question}<Plus size={19} /></summary>
					<p>{answer}</p>
				</details>
			{/each}
		</div>
	</section>
	<footer>
		<Brand href="#top" /><a href="https://izotov.dev">Oleksandr Izotov</a><a href="/register"
			>{t.register}</a
		><a href="#top">{t.top}</a>
	</footer>
</main>
