package org.openhds.mobile.utilities;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

import org.junit.Test;

public class EthiopianCalendarTest {

	@Test
	public void knownDates() {
		assertArrayEquals(new int[] { 2019, 1, 1 }, EthiopianCalendar.toEthiopian(2026, 9, 11));
		assertArrayEquals(new int[] { 2019, 4, 2 }, EthiopianCalendar.toEthiopian(2026, 12, 11));
		// 2019 E.C. has a 6-day Pagume (2019 mod 4 == 3), so 2020 E.C. starts on 12 September 2027.
		assertArrayEquals(new int[] { 2019, 13, 6 }, EthiopianCalendar.toEthiopian(2027, 9, 11));
		assertArrayEquals(new int[] { 2020, 1, 1 }, EthiopianCalendar.toEthiopian(2027, 9, 12));
		// 7 January 2024 (Genna) was 28 Tahsas 2016: the year after a 6-day Pagume
		assertArrayEquals(new int[] { 2016, 4, 28 }, EthiopianCalendar.toEthiopian(2024, 1, 7));
		assertArrayEquals(new int[] { 2024, 1, 7 }, EthiopianCalendar.toGregorian(2016, 4, 28));
		assertEquals(6, EthiopianCalendar.daysInMonth(2019, 13));
		assertEquals(5, EthiopianCalendar.daysInMonth(2018, 13));
	}

	@Test
	public void roundTripEveryDay1900To2100() {
		GregorianCalendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
		c.clear();
		c.set(1900, 0, 1);
		while (c.get(Calendar.YEAR) < 2100) {
			int y = c.get(Calendar.YEAR), m = c.get(Calendar.MONTH) + 1, d = c.get(Calendar.DAY_OF_MONTH);
			int[] ec = EthiopianCalendar.toEthiopian(y, m, d);
			if (ec[2] < 1 || ec[2] > EthiopianCalendar.daysInMonth(ec[0], ec[1])) {
				throw new AssertionError("bad day " + ec[2] + "/" + ec[1] + "/" + ec[0]);
			}
			assertArrayEquals(y + "-" + m + "-" + d, new int[] { y, m, d }, EthiopianCalendar.toGregorian(ec[0], ec[1], ec[2]));
			c.add(Calendar.DAY_OF_MONTH, 1);
		}
	}
}
