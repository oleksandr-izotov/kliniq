import { isoToLocalParts, timeStringToMinutes } from './datetime';
import type { BookingDto } from '$lib/api/bookings';

type BookingTimes = Pick<BookingDto, 'status' | 'startsAt' | 'endsAt'>;
export type Interval = { start: number; end: number };
export function clock(n: number) {
	return String(Math.floor(n / 60)).padStart(2, '0') + ':' + String(n % 60).padStart(2, '0');
}

/**
 * Suggestions for the visible room and day only. No hold, surgeon check or server mutation.
 * With `now`, time that has already passed in the clinic's zone is left out: today starts at
 * the next five-minute mark, and a past day has no windows at all.
 */
export function roomWindows(
	bookings: readonly BookingTimes[],
	date: string,
	timezone: string,
	open: number,
	close: number,
	now?: string
) {
	if (now) {
		const today = isoToLocalParts(now, timezone);
		if (today.date > date) return [];
		if (today.date === date) {
			const minute = timeStringToMinutes(today.time) + (Date.parse(now) % 60000 !== 0 ? 1 : 0);
			open = Math.max(open, Math.ceil(minute / 5) * 5);
		}
	}
	if (close <= open) return [];
	function minute(iso: string, ceil = false) {
		const value = isoToLocalParts(iso, timezone);
		if (value.date < date) return 0;
		if (value.date > date) return 1440;
		return timeStringToMinutes(value.time) + (ceil && Date.parse(iso) % 60000 !== 0 ? 1 : 0);
	}
	const occupied = bookings
		.filter((b) => b.status !== 'CANCELLED')
		.map((b) => ({ start: minute(b.startsAt), end: minute(b.endsAt, true) }))
		.filter((b) => b.start < close && b.end > open && b.end > b.start)
		.sort((a, b) => a.start - b.start);
	let cursor = open;
	const gaps: Interval[] = [];
	for (const slot of occupied) {
		if (cursor < slot.start) gaps.push({ start: cursor, end: slot.start });
		cursor = Math.max(cursor, slot.end);
	}
	if (cursor < close) gaps.push({ start: cursor, end: close });
	return gaps;
}
