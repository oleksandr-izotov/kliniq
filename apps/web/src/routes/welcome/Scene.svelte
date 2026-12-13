<script lang="ts">
	import { onMount } from 'svelte';
	import { roomArt } from '$lib/util/visual';
	import { clouds } from './cloud';
	let {
		progress,
		level,
		room,
		conflict,
		angle,
		scan
	}: {
		progress: number;
		level: number;
		room: number;
		conflict: boolean;
		angle: number;
		scan: boolean;
	} = $props();
	let canvas: HTMLCanvasElement;
	let playing = $state(false);
	let calm = $state(false);
	let frame = 0;
	const move = $derived(Math.max(0, Math.min(1, (progress - 0.06) / 0.87)));
	const mix = $derived(playing && !calm);
	const scanned = $derived(scan && mix && move < 0.4);
	const visibility = $derived(mix ? Math.min(1, move * 4, (1 - move) * 4) : 0);
	const brightness = $derived(scanned ? Math.max(0.18, visibility) : visibility);
	const first = $derived(scanned ? 0.085 : Math.max(0, 1 - move * (mix ? 3.5 : 1.15)));
	const last = $derived(Math.max(0, 1 - (1 - move) * (mix ? 3.5 : 1.15)));
	let paint: Awaited<ReturnType<typeof clouds>> = null;
	let px = 1;
	function loop(t: number) {
		frame = 0;
		if (!paint || !mix || (!scanned && brightness <= 0) || document.hidden) return;
		paint.draw(t * 0.001, move, (angle * Math.PI) / 180, px);
		frame = requestAnimationFrame(loop);
	}
	function request() {
		if (!frame) frame = requestAnimationFrame(loop);
	}
	$effect(() => {
		if (mix && (scanned || brightness > 0)) request();
	});
	onMount(() => {
		const media = matchMedia('(prefers-reduced-motion: reduce)');
		const handle = () => (calm = media.matches);
		handle();
		const abort = new AbortController();
		media.addEventListener('change', handle);
		const size = () => {
			const w = Math.min(1680, Math.round(canvas.clientWidth * Math.min(devicePixelRatio, 1.8)));
			if (w > 0 && w !== canvas.width) canvas.width = canvas.height = w;
			px = Math.max(0.92, Math.min(2.4, w / 725));
		};
		size();
		const observer = new ResizeObserver(size);
		observer.observe(canvas);
		if (!media.matches)
			clouds(canvas, abort.signal)
				.then((p) => {
					if (abort.signal.aborted) {
						p?.dispose();
						return;
					}
					paint = p;
					playing = !!p;
				})
				.catch(() => {
					playing = false;
				});
		canvas.addEventListener(
			'webglcontextlost',
			() => {
				playing = false;
			},
			{ signal: abort.signal }
		);
		document.addEventListener('visibilitychange', request);
		return () => {
			abort.abort();
			cancelAnimationFrame(frame);
			observer.disconnect();
			paint?.dispose();
			media.removeEventListener('change', handle);
			document.removeEventListener('visibilitychange', request);
		};
	});
</script>

<div
	class="field"
	aria-hidden="true"
	style:--mix={progress}
	style:--turn={angle + 'deg'}
	style:--power={level / 100}
	class:conflict
>
	<div class="fixed">
		<div class="cinema">
			<div class="halo" style:opacity={0.16 + (level / 150) * first}></div>
			<div class="rays" style:opacity={first * level * 0.006}></div>
			<div class="instrument" class:lens={scan && !mix} style:opacity={first}>
				<img alt="" src="/kliniq/light-0.webp" width="1460" height="1460" draggable="false" />
				<img
					alt=""
					class="lit"
					src="/kliniq/light-1.webp"
					width="1830"
					height="1830"
					fetchpriority="high"
					draggable="false"
				/>
				<div class="bloom"></div>
			</div>
			<canvas bind:this={canvas} style:opacity={scanned ? 1 : brightness} class:scan={scanned}
			></canvas>
			<div class="theatre" style:opacity={last}>
				<div class="floor"></div>
				{#each [0, 1, 2] as i (i)}
					<img
						alt=""
						src={roomArt(i)}
						width="1350"
						height="1350"
						class:here={room === i}
						draggable="false"
					/>
				{/each}
			</div>
		</div>
	</div>
</div>

<style>
	.field {
		position: absolute;
		inset: 0;
		pointer-events: none;
		user-select: none;
		--glow: #58ffda;
	}
	.conflict {
		--glow: #ff8f5d;
	}
	.fixed {
		position: sticky;
		top: 0;
		height: var(--height);
		overflow: clip;
		isolation: isolate;
	}
	.cinema {
		position: absolute;
		width: min(66vw, 103svh);
		aspect-ratio: 1;
		left: calc(73% - 1.8% * var(--mix));
		top: 49%;
		translate: -50% -50%;
	}
	.instrument,
	.rays,
	.halo,
	.theatre,
	canvas,
	img,
	.bloom,
	.floor {
		position: absolute;
		inset: 0;
		width: 100%;
		height: 100%;
		max-width: none;
	}
	.halo {
		background: radial-gradient(closest-side, #46dbc247, #32868828 50%, transparent 100%);
		scale: 1.5;
		transition: opacity 0.42s;
	}
	.instrument {
		transform-origin: 72% 25%;
		rotate: var(--turn);
		animation:
			float 7s infinite alternate ease-in-out,
			swing 1.55s cubic-bezier(0.15, 0.76, 0.22, 1) backwards;
		mask-image: linear-gradient(90deg, black 91%, transparent 100%);
	}
	@keyframes swing {
		from {
			rotate: 12deg;
			translate: 5% -5%;
			scale: 1.13;
		}
		to {
			rotate: var(--turn);
			translate: 0 0;
			scale: 1;
		}
	}
	@keyframes warmup {
		0%,
		24% {
			opacity: 0;
		}
		65% {
			opacity: var(--power);
		}
	}
	@keyframes float {
		from {
			transform: translateY(-0.48%) rotate(-0.72deg);
		}
		to {
			transform: translateY(0.64%) rotate(0.68deg);
		}
	}
	.lit {
		animation: warmup 1.1s ease-out backwards;
		opacity: var(--power);
		transition: opacity 0.23s;
	}
	.lens {
		filter: contrast(1.3) saturate(0.48);
		mask-image: repeating-linear-gradient(0deg, #000 0 2px, #0003 2px 4px);
	}
	.bloom {
		background: radial-gradient(ellipse at 42% 48%, #bafff716, transparent 52%);
		opacity: var(--power);
		transition: opacity 0.4s;
	}
	.rays {
		width: 125%;
		height: 145%;
		inset: 17% auto auto -53%;
		background: conic-gradient(
			from 174deg at 78% 6%,
			transparent 0deg,
			#69ffe612 10deg,
			#5cf8d920 15deg,
			#81ffdf19 16deg,
			#c9fff92e 24deg,
			#95fffb1a 26deg,
			#61f8e326 37deg,
			#a4f3f22b 44deg,
			#82f3fa0e 52deg,
			transparent 64deg
		);
		mask-image: radial-gradient(ellipse at 77% 12%, #000 29%, transparent 70%);
		filter: blur(12px);
		transition: opacity 0.4s;
	}
	canvas {
		width: 134.2%;
		height: 134.2%;
		top: -17.1%;
		left: -17.1%;
		transition: opacity 0.12s;
	}
	.theatre {
		inset: 9.5%;
		width: 81%;
		height: 81%;
	}
	.theatre img {
		opacity: 0;
		transform: scale(0.91) translateY(3%) rotate(-6deg);
		transition:
			transform 0.68s var(--ease),
			opacity 0.4s;
	}
	.theatre .here {
		opacity: 1;
		transform: none;
	}
	.floor {
		top: 26%;
		background: radial-gradient(
			closest-side,
			color-mix(in srgb, var(--glow) 19%, transparent),
			transparent 90%
		);
		scale: 1.35 0.62;
		transition: background 0.3s;
	}
	@media (min-aspect-ratio: 19/10) {
		.cinema {
			left: 70%;
			width: 101svh;
		}
	}
	@media (max-width: 900px) {
		.cinema {
			width: 66vw;
			left: calc(76% - 4.5% * var(--mix));
		}
	}
	@media (max-width: 760px) {
		.cinema {
			width: min(116vw, 60svh, 530px);
			top: calc(68.7% - 38% * var(--mix));
			left: 53%;
		}
		.theatre {
			inset: 16%;
			width: 68%;
			height: 68%;
		}
	}
	@media (max-width: 760px) and (max-height: 750px) {
		.cinema {
			width: min(410px, 116vw);
		}
	}
	@media (prefers-reduced-motion: reduce) {
		.instrument,
		.lit {
			animation: none;
		}
	}
</style>
