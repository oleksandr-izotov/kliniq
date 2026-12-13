<script lang="ts">
	let { href = '/welcome' }: { href?: string } = $props();
</script>

<a class="k-brand" {href}><img src="/kliniq/mark.svg" width="36" height="36" alt="" />Kliniq</a>
