import { describe, expect, it } from 'vitest';
import { roomWindows, clock } from './windows';
const date = '2026-01-21';
function slot(start: string, end: string, cancel = false) {
	return {
		startsAt: date + 'T' + start + '+01:00',
		endsAt: date + 'T' + end + '+01:00',
		status: cancel ? ('CANCELLED' as const) : ('SCHEDULED' as const)
	};
}
function windows(...appointments: ReturnType<typeof slot>[]) {
	return roomWindows(appointments, date, 'Europe/Berlin', 420, 720).map((s) => [
		clock(s.start),
		clock(s.end)
	]);
}
describe('Day view room availability', () => {
	it('ignores cancelled entries', () =>
		expect(windows(slot('08:15', '11:30', true))).toEqual([['07:00', '12:00']]));
	it('sorts, merges overlaps and clamps to working hours', () =>
		expect(
			windows(
				slot('11:00', '13:15'),
				slot('07:30', '09:00'),
				slot('06:30', '08:00'),
				slot('09:00', '09:45')
			)
		).toEqual([['09:45', '11:00']]));
	it('returns no gaps for a fully occupied room', () =>
		expect(windows(slot('07:00', '12:00'))).toEqual([]));
	it('handles local dates regardless of the browser zone', () =>
		expect(
			windows({
				...slot('07:00', '08:00'),
				startsAt: '2026-01-20T22:00Z',
				endsAt: '2026-01-21T07:25:30Z'
			})
		).toEqual([['08:26', '12:00']]));
	it('keeps exact boundaries between bookings', () =>
		expect(windows(slot('07:00', '09:00'), slot('10:15', '12:00'))).toEqual([['09:00', '10:15']]));
});
