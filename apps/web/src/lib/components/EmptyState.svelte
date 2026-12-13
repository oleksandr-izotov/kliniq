<script lang="ts">
	import type { Snippet } from 'svelte';

	import Calendar from '@lucide/svelte/icons/calendar-days';
	import Staff from '@lucide/svelte/icons/users';
	import Door from '@lucide/svelte/icons/door-open';
	type Props = {
		/** Legacy illustration identifier, e.g. "/illustrations/empty-bookings.webp". */
		image: string;
		title: string;
		/** One-line hint. Omit when `children` renders richer guidance (e.g. a link). */
		description?: string;
		/** Icon size, smaller for dense lists like the audit log. */
		size?: 'sm' | 'md';
		/** Optional action area (CTA button, link) rendered below the copy. */
		children?: Snippet;
	};

	let { image, title, description, size = 'md', children }: Props = $props();
	const SymbolIcon = $derived(
		image.includes('rooms') ? Door : image.includes('users') ? Staff : Calendar
	);
</script>

<div class="flex flex-col items-center justify-center px-6 py-10 text-center">
	<div class="empty-art" class:small={size === 'sm'} aria-hidden="true">
		<SymbolIcon size={34} strokeWidth={1.5} />
	</div>
	<h3 class="text-base font-semibold text-foreground">{title}</h3>
	{#if description}
		<p class="mt-1 max-w-sm text-sm leading-relaxed text-muted-foreground">{description}</p>
	{/if}
	{#if children}
		<div class="mt-4">
			{@render children()}
		</div>
	{/if}
</div>

<style>
	.empty-art {
		display: grid;
		place-items: center;
		position: relative;
		isolation: isolate;
		width: 84px;
		aspect-ratio: 1;
		margin: 7px 0 27px;
		background: var(--card);
		color: var(--primary);
		border-radius: 24px;
		border: 1px solid var(--border);
		box-shadow: 0 6px 24px #2851c713;
	}
	.empty-art:after {
		content: '';
		position: absolute;
		inset: 5px;
		border-radius: 20px;
		z-index: -1;
		background: var(--accent);
		rotate: -9deg;
	}
	.small {
		width: 62px;
		border-radius: 18px;
	}
</style>
