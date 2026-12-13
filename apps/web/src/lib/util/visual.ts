/** Stable across the day, week, dashboard and detail drawer. Text identifies the surgeon. */
export function surgeonTone(id: string) {
	let hash = 0;
	for (let i = 0; i < id.length; i++) hash = (Math.imul(hash, 31) + id.charCodeAt(i)) >>> 0;
	return hash % 6;
}
export function roomArt(index: number) {
	return '/kliniq/room-' + ((index % 3) + 1) + '.webp';
}

/** Two half-open time ranges in minutes. This is only used for the welcome simulation. */
export function overlapMinutes(aStart: number, aEnd: number, bStart: number, bEnd: number) {
	return Math.max(0, Math.min(aEnd, bEnd) - Math.max(aStart, bStart));
}
