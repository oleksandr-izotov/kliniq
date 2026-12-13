<script lang="ts">
	let {
		name = 'Clinic staff',
		role = 'Operating rooms',
		compact = false
	}: { name?: string; role?: string; compact?: boolean } = $props();
</script>

<div class="stand" class:compact aria-hidden="true">
	<div class="hanger">
		<div class="strap"></div>
		<div class="case">
			<div class="tag">
				<strong><img src="/kliniq/mark.svg" alt="" width="44" height="44" />Kliniq</strong>
				<div class="art">
					<svg viewBox="0 0 320 156" fill="none" stroke="currentColor" stroke-width=".92">
						{#each Array.from({ length: 48 }, (_, n) => n) as i (i)}
							<path
								d={'M-20 ' +
									(30 + 2 * i) +
									' C85 ' +
									(225 - 2 * i) +
									' 80 ' +
									(-165 + 6 * i) +
									' 183 ' +
									(64 + i) +
									' S280 ' +
									(78 - 3 * i) +
									' 350 ' +
									(14 + i * 2.7)}
							/>
						{/each}
					</svg>
				</div>
				<section>
					<div><b>{name}</b><small>{role}</small></div>
					<svg
						viewBox="0 0 42 42"
						width="36"
						fill="none"
						stroke="currentColor"
						stroke-linecap="round"
						stroke-width="2.5"
					>
						{#each [4, 10, 16, 22] as r (r)}<path
								d={'M' +
									(18 + 0.83 * r) +
									' ' +
									(21 - 0.59 * r) +
									'a' +
									r +
									' ' +
									r +
									' 0 0 1 0 ' +
									1.18 * r}
							/>{/each}
					</svg>
				</section>
			</div>
		</div>
		<div class="clip"><div></div></div>
	</div>
</div>

<style>
	.stand {
		position: relative;
		width: min(64%, 43vh, 404px);
		aspect-ratio: 0.716;
		container-type: inline-size;
		perspective: 1600px;
		user-select: none;
		pointer-events: none;
	}
	.hanger {
		position: absolute;
		inset: 0;
		transform-origin: 50% -50%;
		transform: rotateZ(6deg) rotateY(-12deg) rotateX(7deg);
		animation: sway 9s ease-in-out infinite alternate;
	}
	@keyframes sway {
		to {
			transform: rotateZ(3deg) rotateY(5deg) rotateX(-2deg);
		}
	}
	.case {
		position: absolute;
		inset: 0;
		border-radius: 6cqw;
		background: linear-gradient(
			123deg,
			#ffffffbb 0%,
			#dceaff77 19%,
			#9fb5e73d 49%,
			#e0e9fa8c 76%,
			#c4deff66
		);
		box-shadow:
			inset 1px 2px 2px white,
			inset 0 0 0 1.5cqw #dce5ff33,
			1px 1.5cqw 2px -1cqw #698783,
			0 1.3cqw 2cqw -1cqw #121c3966,
			6cqw 10cqw 14cqw #010e0e88;
	}
	.tag {
		position: absolute;
		inset: 13% 4% 3%;
		background: linear-gradient(155deg, #fff, #d0f4e9 80%);
		box-shadow:
			inset 0 0 0 2px white,
			0 1px 3px #162b5155;
		border-radius: 3.85cqw;
		color: #0d2421;
		overflow: hidden;
		display: flex;
		flex-direction: column;
		justify-content: space-between;
	}
	.tag:after {
		content: '';
		position: absolute;
		inset: 0;
		background: linear-gradient(133deg, #fff0 20%, #fff5 40%, #fff0 58%);
		mix-blend-mode: screen;
	}
	.strap {
		position: absolute;
		width: 18%;
		left: 41%;
		bottom: 101%;
		height: 130vh;
		background:
			repeating-linear-gradient(45deg, #ffffff23 0 0.45px, transparent 1px 2px),
			repeating-linear-gradient(95deg, #071d6722 0 1px, transparent 1px 3px),
			linear-gradient(90deg, #06584b, #2eb89b 5%, #0b9474 12%, #01564c 88%, #0a8067 98%, #022822);
		box-shadow: 3cqw 0 5cqw #0319574d;
		border-radius: 0 0 1.9cqw 1.9cqw;
	}
	.clip {
		width: 25%;
		left: 37.5%;
		top: -10%;
		height: 17%;
		position: absolute;
		background: linear-gradient(
			90deg,
			#49566f,
			#fafbfd 5%,
			#c1d1e4 11%,
			#f9fcff 21%,
			#8496bd 47%,
			#485776 71%,
			#a7b3cd 85%,
			#f5f9ff 94%,
			#4a6081
		);
		border-radius: 1.6cqw 1.6cqw 3cqw 3cqw;
		box-shadow:
			1cqw 2cqw 2.8cqw #172b6266,
			inset 0 2px 2px white,
			inset 0 -2px 3px #091a3c;
	}
	.clip div {
		position: absolute;
		inset: 15% 29% 42%;
		border-radius: 100%;
		background: radial-gradient(circle at 30% 20%, white, #b7c8e0 35%, #5a6c85 69%, #fbffff);
		box-shadow: 1px 2px 2px #12274d80;
	}
	.clip:after {
		content: '';
		height: 5cqw;
		position: absolute;
		bottom: -1.3cqw;
		left: -18%;
		right: -18%;
		border-radius: 5cqw;
		z-index: -1;
		background: #062f29;
		box-shadow: 0 2px 1px white;
	}
	strong,
	section {
		display: flex;
		align-items: center;
		margin-inline: 7cqw;
	}
	strong {
		font: 700 8.6cqw var(--font-display);
		letter-spacing: -0.07em;
		gap: 2cqw;
		margin-top: 8cqw;
	}
	strong img {
		width: 10cqw;
		height: 10cqw;
	}
	section {
		margin-bottom: 7cqw;
		justify-content: space-between;
		gap: 1cqw;
	}
	section div {
		min-width: 0;
	}
	section svg {
		width: 12cqw;
		flex: none;
		color: #078069;
	}
	b,
	small {
		display: block;
		white-space: nowrap;
		overflow: hidden;
		text-overflow: ellipsis;
	}
	b {
		font: 700 6cqw var(--font-display);
		letter-spacing: -0.04em;
	}
	small {
		font: 400 3.2cqw var(--font-mono);
		text-transform: uppercase;
		letter-spacing: 0.045em;
		margin-top: 1cqw;
		color: #425e57;
	}
	.art svg {
		width: 100%;
		color: #04745e;
	}
	.compact {
		width: 154px;
	}
	.compact .hanger {
		animation: none;
		transform: rotate(11deg);
	}
</style>
