<script lang="ts">
	import Fingerprint from '@lucide/svelte/icons/fingerprint';
	import Play from '@lucide/svelte/icons/play';
	import { dev } from '$app/environment';
	import { env as publicEnv } from '$env/dynamic/public';
	import { onMount } from 'svelte';
	import { goto, invalidateAll } from '$app/navigation';
	import { page } from '$app/state';
	import { toast } from 'svelte-sonner';
	import { Button } from '$lib/components/ui/button';
	import * as Card from '$lib/components/ui/card';
	import { Input } from '$lib/components/ui/input';
	import { Label } from '$lib/components/ui/label';
	import { ApiError_, authApi } from '$lib/auth/api';
	import { passkeyApi, PasskeyCeremonyError, passkeysSupported } from '$lib/auth/passkeys';

	let email = $state('');
	let password = $state('');
	let submitting = $state(false);
	let passkeySubmitting = $state(false);
	let canUsePasskeys = $state(false);
	let formError = $state<string | null>(null);
	let demoSubmitting = $state(false);

	// One-click entry for the public demo (PUBLIC_DEMO=true) and local dev.
	// The account is seeded by DemoDataSeeder and its password is published
	// in the README, so showing it here leaks nothing.
	const showDemo = dev || publicEnv.PUBLIC_DEMO === 'true';
	const DEMO_EMAIL = 'drsmith@kliniq-demo.local';
	const DEMO_PASSWORD = 'DemoSurgeon2026!';
	const busy = $derived(submitting || passkeySubmitting || demoSubmitting);

	async function onDemo() {
		formError = null;
		email = DEMO_EMAIL;
		password = DEMO_PASSWORD;
		demoSubmitting = true;
		try {
			const user = await authApi.login({ email: DEMO_EMAIL, password: DEMO_PASSWORD });
			toast.success(`Welcome to the demo, ${user.displayName}`);
			await afterSignIn();
		} catch (e) {
			formError = handleApiError(e);
		} finally {
			demoSubmitting = false;
		}
	}

	onMount(() => {
		canUsePasskeys = passkeysSupported();
	});

	/** Only honour same-origin paths from `?next=` — never an external URL. */
	function safeNext(raw: string | null): string {
		if (!raw) return '/';
		if (!raw.startsWith('/') || raw.startsWith('//')) return '/';
		return raw;
	}

	async function onSubmit(event: SubmitEvent) {
		event.preventDefault();
		formError = null;
		submitting = true;
		try {
			const user = await authApi.login({ email: email.trim(), password });
			toast.success(`Welcome back, ${user.displayName}`);
			await afterSignIn();
		} catch (e) {
			formError = handleApiError(e);
		} finally {
			submitting = false;
		}
	}

	async function onPasskey() {
		formError = null;
		passkeySubmitting = true;
		try {
			// `email` is optional. If the user typed one, narrow the prompt to
			// their credentials; otherwise the browser shows discoverable keys.
			const trimmed = email.trim();
			const user = await passkeyApi.signIn(trimmed.length > 0 ? trimmed : undefined);
			toast.success(`Welcome back, ${user.displayName}`);
			await afterSignIn();
		} catch (e) {
			if (e instanceof PasskeyCeremonyError) {
				formError = e.message;
			} else {
				formError = handleApiError(e);
			}
		} finally {
			passkeySubmitting = false;
		}
	}

	async function afterSignIn() {
		// Refresh server load functions so locals.user picks up the new session.
		await invalidateAll();
		await goto(safeNext(page.url.searchParams.get('next')));
	}

	function handleApiError(e: unknown): string {
		if (!(e instanceof ApiError_)) return 'Something went wrong. Please try again.';
		switch (e.payload.code) {
			case 'INVALID_CREDENTIALS':
				return 'Email or password is incorrect.';
			case 'EMAIL_NOT_VERIFIED':
				return 'Please verify your email before signing in. Check your inbox for the verification link.';
			case 'ACCOUNT_DISABLED':
				return 'This account has been disabled. Contact your administrator.';
			case 'RATE_LIMITED':
				return 'Too many attempts. Please wait a minute and try again.';
			case 'PASSKEY_INVALID':
				return 'Could not verify that passkey. Try again, or sign in with your password.';
			case 'PASSKEY_CHALLENGE_EXPIRED':
				return 'The passkey prompt timed out. Try again.';
			default:
				return e.payload.message || 'Something went wrong. Please try again.';
		}
	}
</script>

<svelte:head>
	<title>Sign in · Kliniq</title>
</svelte:head>

<Card.Root class="rounded-[24px] border-border/40 p-2 shadow-2xl">
	<Card.Header class="space-y-2 px-6 pt-6">
		<Card.Title class="text-3xl font-bold tracking-tight">Sign in</Card.Title>
		<Card.Description class="text-base">
			New here?
			<a href="/register" class="font-medium text-primary hover:underline"> Create an account </a>.
		</Card.Description>
	</Card.Header>
	<Card.Content class="px-6 pb-6">
		<form onsubmit={onSubmit} novalidate class="space-y-4">
			<div class="space-y-2">
				<Label for="email">Email</Label>
				<Input
					id="email"
					type="email"
					autocomplete="email webauthn"
					bind:value={email}
					required
					disabled={busy}
					placeholder="you@clinic.example"
				/>
			</div>

			<div class="space-y-2">
				<div class="flex items-center justify-between">
					<Label for="password">Password</Label>
					<a href="/reset" class="text-xs text-muted-foreground hover:text-foreground"> Forgot? </a>
				</div>
				<Input
					id="password"
					type="password"
					autocomplete="current-password"
					bind:value={password}
					required
					disabled={busy}
					minlength={12}
				/>
			</div>

			{#if formError}
				<p
					class="rounded-md border border-destructive/30 bg-destructive/10 px-3 py-2 text-sm text-destructive"
					role="alert"
				>
					{formError}
				</p>
			{/if}

			<Button type="submit" class="cta-gradient w-full" disabled={busy}>
				{submitting ? 'Signing in…' : 'Sign in'}
			</Button>

			{#if canUsePasskeys}
				<div class="relative my-2">
					<div class="absolute inset-0 flex items-center border-border/60">
						<span class="w-full border-t"></span>
					</div>
					<div class="relative flex justify-center text-xs uppercase">
						<span class="bg-card px-2 text-muted-foreground">or</span>
					</div>
				</div>

				<Button type="button" variant="outline" class="w-full" onclick={onPasskey} disabled={busy}>
					<Fingerprint />
					{passkeySubmitting ? 'Waiting for prompt…' : 'Sign in with a passkey'}
				</Button>
			{/if}
		</form>

		{#if showDemo}
			<aside class="demo" aria-labelledby="demo-heading" data-testid="demo-access">
				<div class="demo-text">
					<p id="demo-heading" class="demo-label">Public demo</p>
					<p class="demo-lead">
						No sign-up needed. Explore a live board with four theatres and fictional cases.
					</p>
				</div>
				<Button type="button" class="w-full" onclick={onDemo} disabled={busy}>
					<Play />
					{demoSubmitting ? 'Opening the demo…' : 'Try the demo'}
				</Button>
				<p class="demo-creds">
					Manager · <span>{DEMO_EMAIL}</span> · <span>{DEMO_PASSWORD}</span>
				</p>
			</aside>
		{/if}
	</Card.Content>
</Card.Root>

<style>
	.demo {
		margin-top: 28px;
		padding: 18px;
		display: grid;
		gap: 14px;
		border: 1px dashed color-mix(in oklab, var(--primary) 45%, var(--border));
		border-radius: 16px;
		background: color-mix(in oklab, var(--primary) 7%, transparent);
	}
	.demo-label {
		font: 500 0.72rem var(--font-mono);
		letter-spacing: 0.14em;
		text-transform: uppercase;
		color: var(--primary);
	}
	.demo-lead {
		margin-top: 4px;
		font-size: 0.9rem;
		line-height: 1.45;
		color: var(--muted-foreground);
	}
	.demo-creds {
		font: 0.74rem var(--font-mono);
		color: var(--muted-foreground);
		text-align: center;
		overflow-wrap: anywhere;
	}
	.demo-creds span {
		color: var(--foreground);
		user-select: all;
	}
</style>
