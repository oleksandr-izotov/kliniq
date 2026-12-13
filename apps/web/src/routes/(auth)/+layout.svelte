<script lang="ts">
	import Brand from '$lib/components/Brand.svelte';
	import Badge from '$lib/components/Badge.svelte';
	import ModeToggle from '$lib/components/ModeToggle.svelte';

	let { children } = $props();

	// CSRF cookie seeding is handled lazily inside `apiRequest` — the first
	// state-changing call fetches /api/v1/auth/me to pick up the cookie if
	// it's missing. Doing it here on `onMount` would just add one console
	// error from the 401 the anonymous probe earns, with no functional gain.
</script>

<div class="auth-shell">
	<aside><Badge /></aside>
	<header><Brand /><ModeToggle /></header>
	<main><div class="auth-form">{@render children()}</div></main>
</div>

<style>
	.auth-shell {
		display: grid;
		grid-template-columns: 48fr 52fr;
		min-height: 100svh;
		background: var(--card);
		position: relative;
	}
	aside {
		position: sticky;
		top: 0;
		display: grid;
		place-items: center;
		grid-template-columns: 1fr;
		overflow: hidden;
		height: 100svh;
		background: radial-gradient(ellipse at 38% 30%, #46766c 3%, #1a4440 48%, #071516 110%);
		color: #142344;
	}
	:global(.dark) aside {
		background: radial-gradient(ellipse at 60% 30%, #29665a, #143a34 57%, #081613);
	}
	header {
		display: flex;
		align-items: center;
		justify-content: space-between;
		position: absolute;
		top: 0;
		width: 100%;
		padding: clamp(23px, 3vw, 58px);
		z-index: 2;
	}
	main {
		align-self: center;
		display: flex;
		justify-content: center;
		padding: 115px 32px 80px;
		min-width: 0;
	}
	.auth-form {
		width: min(100%, 400px);
		animation: k-enter 0.38s var(--ease);
	}
	.auth-form :global([data-slot='card']) {
		padding: 0;
		overflow: visible;
		border: none;
		box-shadow: none;
	}
	.auth-form :global([data-slot='card-header']),
	.auth-form :global([data-slot='card-content']) {
		padding: 0;
	}
	.auth-form :global([data-slot='card-title']) {
		font-size: clamp(2.4rem, 3.8vw, 4.4rem);
		line-height: 1.07;
		letter-spacing: -0.055em;
	}
	.auth-form :global([data-slot='card-description']) {
		margin-bottom: 14px;
	}
	.auth-form :global(input),
	.auth-form :global([data-slot='button']) {
		min-height: 48px;
	}
	@media (min-width: 821px) {
		header :global(.k-brand) {
			color: #fff;
		}
		header :global(.k-brand img) {
			filter: brightness(0) invert(1);
		}
	}
	@media (max-width: 820px) {
		.auth-shell {
			display: block;
		}
		aside {
			display: none;
		}
		header {
			position: relative;
		}
		main {
			padding: clamp(36px, 8vh, 85px) 25px 48px;
		}
	}
</style>
