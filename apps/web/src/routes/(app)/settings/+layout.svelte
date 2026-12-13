<script lang="ts">
	import { page } from '$app/state';
	import type { LayoutData } from './$types';
	import type { Snippet } from 'svelte';
	let { data, children }: { data: LayoutData; children: Snippet } = $props();
	const links = $derived([
		{ href: '/settings/profile', title: 'Profile' },
		{ href: '/settings/security', title: 'Security' },
		...(data.user.role === 'ADMIN' ? [{ href: '/settings/clinic', title: 'Clinic' }] : [])
	]);
</script>

<div class="settings">
	<nav class="k-tabs" aria-label="Settings">
		{#each links as item (item.href)}<a
				href={item.href}
				aria-current={page.url.pathname === item.href ? 'page' : undefined}>{item.title}</a
			>{/each}
	</nav>
	{@render children()}
</div>

<style>
	.settings {
		max-width: 780px;
		margin: auto;
	}
	.settings :global(.max-w-2xl) {
		max-width: none;
	}
</style>
