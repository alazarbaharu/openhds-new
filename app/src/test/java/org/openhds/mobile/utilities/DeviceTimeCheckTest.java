package org.openhds.mobile.utilities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Calendar;

import org.junit.Test;
import org.openhds.mobile.model.Round;

public class DeviceTimeCheckTest {

	private static Round round(String n, String start, String end) {
		Round r = new Round();
		r.setRoundNumber(n);
		r.setStartDate(start);
		r.setEndDate(end);
		return r;
	}

	private static long at(int y, int m, int d, int h) {
		Calendar c = Calendar.getInstance();
		c.clear();
		c.set(y, m - 1, d, h, 0);
		return c.getTimeInMillis();
	}

	@Test
	public void parsesDatesWithOrWithoutTime() {
		assertTrue(DeviceTimeCheck.parseDay("2026-01-01") != null);
		assertTrue(DeviceTimeCheck.parseDay("2026-01-01 00:00:00.0") != null);
		assertTrue(DeviceTimeCheck.parseDay("2026-01-01T08:00:00") != null);
		assertNull(DeviceTimeCheck.parseDay("01/01/2026"));
		assertNull(DeviceTimeCheck.parseDay(null));
	}

	@Test
	public void endDayCountsAndSlackApplies() {
		Round r = round("1", "2026-01-01", "2026-06-30");
		assertTrue(DeviceTimeCheck.inRound(r, at(2026, 6, 30, 23), 0));
		assertFalse(DeviceTimeCheck.inRound(r, at(2026, 7, 1, 10), 0));
		assertTrue(DeviceTimeCheck.inRound(r, at(2026, 7, 1, 10), 24L * 3600 * 1000));
		assertFalse(DeviceTimeCheck.inRound(r, at(2025, 12, 1, 10), 24L * 3600 * 1000));
		assertFalse(DeviceTimeCheck.inRound(r, at(2016, 3, 1, 10), 24L * 3600 * 1000));
	}

	@Test
	public void currentRoundIsTheOneTodayFallsIn() {
		Round r1 = round("1", "2026-01-01", "2026-06-30");
		Round r2 = round("2", "2026-07-01", "2026-12-31");
		assertEquals("1", DeviceTimeCheck.currentRound(Arrays.asList(r2, r1), at(2026, 3, 1, 9)).getRoundNumber());
		assertEquals("2", DeviceTimeCheck.currentRound(Arrays.asList(r1, r2), at(2026, 9, 1, 9)).getRoundNumber());
		// Outside both: the latest round.
		assertEquals("2", DeviceTimeCheck.currentRound(Arrays.asList(r2, r1), at(2027, 3, 1, 9)).getRoundNumber());
	}
}
