<script lang="ts">
	import Brand from '$lib/components/Brand.svelte';
	import Menu from '@lucide/svelte/icons/menu';
	import ChevronRight from '@lucide/svelte/icons/chevron-right';
	import Users from '@lucide/svelte/icons/users';
	import Mail from '@lucide/svelte/icons/mail';
	import { page } from '$app/state';
	import { goto, invalidateAll } from '$app/navigation';
	import { toast } from 'svelte-sonner';
	import { ApiError_, authApi } from '$lib/auth/api';
	import ModeToggle from '$lib/components/ModeToggle.svelte';
	import LayoutDashboardIcon from '@lucide/svelte/icons/layout-dashboard';
	import CalendarDaysIcon from '@lucide/svelte/icons/calendar-days';
	import DoorOpenIcon from '@lucide/svelte/icons/door-open';
	import ScrollTextIcon from '@lucide/svelte/icons/scroll-text';
	import SettingsIcon from '@lucide/svelte/icons/settings';
	import PanelLeftCloseIcon from '@lucide/svelte/icons/panel-left-close';
	import PanelLeftOpenIcon from '@lucide/svelte/icons/panel-left-open';
	import LogOutIcon from '@lucide/svelte/icons/log-out';
	import type { Snippet } from 'svelte';
	import type { LayoutData } from './$types';

	let { data, children }: { data: LayoutData; children: Snippet } = $props();

	const isManager = $derived(data.user.role === 'MANAGER' || data.user.role === 'ADMIN');
	const isAdmin = $derived(data.user.role === 'ADMIN');

	type NavItem = { href: string; label: string; icon: typeof LayoutDashboardIcon; show: boolean };
	const nav = $derived<NavItem[]>(
		[
			{ href: '/', label: 'Dashboard', icon: LayoutDashboardIcon, show: true },
			{ href: '/schedule', label: 'Schedule', icon: CalendarDaysIcon, show: true },
			{ href: '/operating-rooms', label: 'Operating rooms', icon: DoorOpenIcon, show: isManager },
			{ href: '/admin/users', label: 'Users', icon: Users, show: isAdmin },
			{ href: '/admin/invitations', label: 'Invitations', icon: Mail, show: isAdmin },
			{ href: '/admin/audit', label: 'Audit log', icon: ScrollTextIcon, show: isAdmin },
			{ href: '/settings/profile', label: 'Settings', icon: SettingsIcon, show: true }
		].filter((i) => i.show)
	);

	function isActive(href: string): boolean {
		if (href === '/') return page.url.pathname === '/';
		// Settings groups all of /settings/* under their item.
		if (href === '/settings/profile') return page.url.pathname.startsWith('/settings');
		if (href === '/admin/audit') return page.url.pathname === '/admin/audit';
		return page.url.pathname === href || page.url.pathname.startsWith(`${href}/`);
	}

	const initials = $derived(
		data.user.displayName
			.split(/\s+/)
			.filter(Boolean)
			.slice(0, 2)
			.map((p) => p[0]?.toUpperCase() ?? '')
			.join('') || data.user.email[0]?.toUpperCase()
	);

	let mobile: HTMLDialogElement;
	let collapsed = $state(false);
	let signingOut = $state(false);

	async function logout() {
		signingOut = true;
		try {
			await authApi.logout();
			toast.success('Signed out');
			await invalidateAll();
			await goto('/login');
		} catch (e) {
			signingOut = false;
			const msg =
				e instanceof ApiError_ ? e.payload.message || 'Sign-out failed.' : 'Sign-out failed.';
			toast.error(msg);
		}
	}
</script>

<svelte:window
	onkeydown={(e) => {
		if (e.key === 'Escape') mobile?.close();
	}}
/>
{#snippet navigation()}
	<div class="rail-head">
		<Brand href="/" /><button
			class="fold"
			aria-label="Collapse sidebar"
			title="Collapse sidebar"
			onclick={() => {
				if (mobile?.open) mobile.close();
				else collapsed = true;
			}}><PanelLeftCloseIcon size={18} /></button
		>
	</div>
	<nav aria-label="Primary">
		{#each nav as item (item.href)}
			{@const Icon = item.icon}
			{#if item.href === '/admin/users' || item.href === '/settings/profile'}<hr />{/if}
			<a
				href={item.href}
				title={item.label}
				aria-label={item.label}
				aria-current={isActive(item.href) ? 'page' : undefined}
				onclick={() => mobile?.close()}><Icon size={19} /><span>{item.label}</span></a
			>
		{/each}
	</nav>
	<div class="rail-end">
		<a href="/welcome" class="site-link" onclick={() => mobile?.close()}>Kliniq overview</a>
		<div class="user">
			<strong>{initials}</strong>
			<div><b>{data.user.displayName}</b><small>{data.user.role.toLowerCase()}</small></div>
			<button aria-label="Sign out" title="Sign out" onclick={logout} disabled={signingOut}
				><LogOutIcon size={17} /></button
			>
		</div>
	</div>
{/snippet}
<div class="studio" class:collapsed>
	<aside class="rail">
		{#if collapsed}
			<button
				class="expand"
				onclick={() => (collapsed = false)}
				aria-label="Open sidebar"
				title="Open sidebar"><PanelLeftOpenIcon size={21} /></button
			>
			<nav aria-label="Primary">
				{#each nav as item (item.href)}{@const Icon = item.icon}
					<a
						href={item.href}
						title={item.label}
						aria-label={item.label}
						aria-current={isActive(item.href) ? 'page' : undefined}><Icon size={19} /></a
					>
				{/each}
			</nav>
			<button
				class="expand mt-auto"
				onclick={logout}
				disabled={signingOut}
				title="Sign out"
				aria-label="Sign out"><LogOutIcon size={18} /></button
			>
		{:else}{@render navigation()}{/if}
	</aside>
	<dialog bind:this={mobile} aria-label="Workspace navigation" class="rail drawer">
		{@render navigation()}
	</dialog>
	<div class="area">
		<div class="mast">
			<button class="open" onclick={() => mobile.showModal()} aria-label="Open sidebar"
				><Menu size={23} /></button
			>
			<div class="mobile-brand"><Brand href="/" /></div>
			<span class="crumb"
				><span>Workspace</span><ChevronRight size={14} />{nav.find((item) => isActive(item.href))
					?.label ?? 'Kliniq'}</span
			>
			<div class="mast-right">
				<ModeToggle /><a
					href="/settings/profile"
					class="avatar"
					title={data.user.displayName}
					aria-label="My profile">{initials}</a
				>
			</div>
		</div>
		<main class="k-main">
			<div class="enter">{@render children()}</div>
		</main>
	</div>
</div>

<style>
	.studio {
		display: grid;
		grid-template-columns: 235px minmax(0, 1fr);
		min-height: 100svh;
	}
	.studio.collapsed {
		grid-template-columns: 74px minmax(0, 1fr);
	}
	.area {
		min-width: 0;
	}
	.rail {
		display: flex;
		flex-direction: column;
		background: var(--card);
		border-right: 1px solid var(--border);
		height: 100dvh;
		position: sticky;
		top: 0;
		padding: 0 15px 20px;
		overflow: auto;
		scrollbar-width: thin;
	}
	.drawer {
		margin: 0;
		width: min(296px, 92vw);
		position: fixed;
		max-height: 100dvh;
		z-index: 60;
		border: 0;
		border-radius: 0 18px 18px 0;
	}
	.drawer:not([open]) {
		display: none;
	}
	.rail-head,
	.mast,
	.crumb,
	.user,
	.mast-right,
	nav a {
		display: flex;
		align-items: center;
	}
	.rail-head,
	.mast {
		height: 74px;
		flex-shrink: 0;
		justify-content: space-between;
	}
	.rail-head {
		padding-inline: 9px 0;
	}
	.rail :global(.k-brand) {
		font-size: 1.55rem;
	}
	.mast {
		border-bottom: 1px solid var(--border);
		padding-inline: clamp(22px, 3vw, 68px);
		background: var(--card);
		gap: 14px;
	}
	.crumb {
		gap: 10px;
		font-size: 0.88rem;
		font-weight: 500;
	}
	.crumb span,
	.crumb :global(svg) {
		color: var(--muted-foreground);
	}
	.mast-right {
		gap: 18px;
		margin-left: auto;
	}
	.mast-right :global(button) {
		border: 0;
		box-shadow: none;
		background: var(--muted);
	}
	.user strong,
	.avatar {
		display: grid;
		place-items: center;
		width: 37px;
		height: 37px;
		border-radius: 50%;
		background: var(--accent);
		color: var(--accent-foreground);
		font-size: 0.875rem;
		font-weight: 600;
		flex-shrink: 0;
	}
	.avatar:hover {
		box-shadow: 0 0 0 2px var(--primary);
	}
	button {
		display: grid;
		place-items: center;
		border-radius: 10px;
		width: 36px;
		height: 36px;
		flex-shrink: 0;
		color: var(--muted-foreground);
	}
	button:hover,
	nav a:hover {
		color: var(--foreground);
		background: var(--muted);
	}
	button.expand {
		align-self: center;
		margin-block: 19px;
	}
	button.expand:last-child {
		margin-top: auto;
		margin-bottom: 0;
	}
	nav {
		display: grid;
		gap: 4px;
		padding-block: 22px;
	}
	nav a {
		min-height: 44px;
		gap: 12px;
		padding: 0 12px;
		color: var(--muted-foreground);
		font-size: 0.91rem;
		letter-spacing: -0.02em;
		border-radius: 10px;
		font-weight: 500;
		transition: background 0.16s;
	}
	nav a[aria-current='page'] {
		color: var(--accent-foreground);
		background: var(--accent);
	}
	hr {
		margin: 12px 9px;
	}
	.rail-end {
		margin-top: auto;
		display: grid;
		gap: 14px;
	}
	.site-link {
		font-size: 0.845rem;
		color: var(--muted-foreground);
		padding-inline: 9px;
	}
	.site-link:hover {
		color: var(--primary);
	}
	.user {
		border-top: 1px solid var(--border);
		padding: 19px 0 0 6px;
		gap: 10px;
	}
	.user div {
		min-width: 0;
		flex: 1;
	}
	.user b {
		display: block;
		font-size: 0.85rem;
		font-weight: 600;
		text-overflow: ellipsis;
		overflow: hidden;
		white-space: nowrap;
	}
	.user small {
		font-size: 0.8rem;
		color: var(--muted-foreground);
		text-transform: capitalize;
	}
	.open,
	.mobile-brand {
		display: none;
	}
	.enter > :global(:first-child) {
		animation: k-enter 0.26s var(--ease);
	}
	@media (max-width: 1020px) {
		.studio,
		.studio.collapsed {
			grid-template-columns: minmax(0, 1fr);
		}
		aside.rail,
		.crumb {
			display: none;
		}
		.open,
		.mobile-brand {
			display: flex;
			align-items: center;
			justify-content: center;
		}
		.mobile-brand :global(.k-brand) {
			font-size: 1.4rem;
		}
		.mast {
			height: 64px;
			gap: 8px;
			padding: 0 16px 0 9px;
		}
		.mast-right {
			gap: 11px;
		}
	}
</style>
