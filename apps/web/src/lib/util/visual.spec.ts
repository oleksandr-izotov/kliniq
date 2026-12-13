import { describe, expect, it } from 'vitest';
import { surgeonTone, roomArt, overlapMinutes } from './visual';
describe('Welcome demonstration', () => {
	it('starts with 45 minutes of shared room time', () =>
		expect(overlapMinutes(510, 600, 555, 630)).toBe(45));
	it('treats a shared boundary as available', () =>
		expect(overlapMinutes(510, 600, 600, 675)).toBe(0));
	it('clamps a gap to zero', () => expect(overlapMinutes(510, 600, 615, 690)).toBe(0));
	it('handles a shorter request inside a slot', () =>
		expect(overlapMinutes(510, 600, 525, 555)).toBe(30));
});
describe('Workspace visual identity', () => {
	it('keeps the surgeon tone independent of display order', () => {
		const ids = ['a', 'b', 'c', 'd', 'e', 'f', '9b71f37a-3bd3-4725-bcd3-e20aabdc563d'];
		const colours = ids.map(surgeonTone);
		expect(colours).toEqual(ids.reverse().map(surgeonTone).reverse());
		expect([...new Set(colours)].sort()).toEqual([0, 1, 2, 3, 4, 5]);
	});
	it('reuses the three renders if more rooms are added', () => {
		expect([0, 1, 2, 3].map(roomArt)).toEqual(
			[1, 2, 3, 1].map((n) => '/kliniq/room-' + n + '.webp')
		);
	});
});
