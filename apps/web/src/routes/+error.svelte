<script lang="ts">
	import { page } from '$app/state';
	import { Button } from '$lib/components/ui/button';

	// `page.status` is whatever SvelteKit set when routing failed (404 for an
	// unknown path) or whatever a load function threw. `page.error.message`
	// is the human-readable text either of those produced — duplicates the
	// title for plain 404s ("Not Found") so we don't render it separately.
	const status = $derived(page.status);
	const title = $derived(
		status === 404
			? 'Page not found'
			: status === 403
				? 'Not authorised'
				: status === 401
					? 'Sign-in required'
					: 'Something went wrong'
	);
	const blurb = $derived(
		status === 404
			? "We couldn't find that page. It might have moved, or never existed in the first place."
			: status === 403
				? "You're signed in, but this clinic area is locked to admins."
				: status === 401
					? 'Your session ran out. Sign in again to pick up where you left off.'
					: 'An unexpected error stopped the page from loading. Try again or head back home.'
	);
	const cta = $derived(
		status === 401 ? { href: '/login', label: 'Sign in' } : { href: '/', label: 'Back to home' }
	);
	const isServerError = $derived(status >= 500);
</script>

<svelte:head>
	<title>{status} · {title} · Kliniq</title>
</svelte:head>

<main>
	<div class="logo"><img src="/kliniq/mark.svg" alt="" width="34" />Kliniq</div>
	<div class="error-page">
		<img class="light" src="/kliniq/light-0.webp" alt="" />
		<section>
			<strong>{status}</strong>
			<h1 class="t-h1">{title}</h1>
			<p>{blurb}</p>
			<div class="flex flex-wrap gap-3">
				<Button href={cta.href}>{cta.label}</Button>
				{#if isServerError}<Button variant="outline" onclick={() => location.reload()}
						>Try again</Button
					>{/if}
			</div>
		</section>
	</div>
</main>

<style>
	main {
		min-height: 100svh;
		display: grid;
		place-items: center;
		padding: 80px 7vw;
		background: linear-gradient(105deg, var(--background), var(--paint));
		overflow: hidden;
	}
	.logo {
		position: absolute;
		left: 7vw;
		top: 32px;
		display: flex;
		align-items: center;
		gap: 9px;
		font: 700 1.65rem var(--font-display);
	}
	.error-page {
		display: grid;
		grid-template-columns: 1fr 1fr;
		align-items: center;
		max-width: 1160px;
	}
	.light {
		width: 100%;
		scale: 1.35;
		rotate: -18deg;
	}
	strong {
		font: 700 clamp(6rem, 10vw, 11rem)/1.1 var(--font-display);
		letter-spacing: -0.08em;
		color: var(--primary);
	}
	p {
		max-width: 43ch;
		margin: 17px 0 29px;
		color: var(--muted-foreground);
	}
	@media (max-width: 690px) {
		.error-page {
			display: block;
		}
		.light {
			width: min(70vw, 260px);
			margin: auto;
		}
		strong {
			font-size: 4rem;
		}
	}
</style>
