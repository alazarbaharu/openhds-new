package org.openhds.mobile.utilities;

import java.util.Calendar;
import java.util.Date;

import org.openhds.mobile.R;
import org.openhds.mobile.database.CorrectionUpdate;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

/**
 * Ethiopian calendar (Amete Mihret): 12 months of 30 days and Pagume of 5
 * days (6 when year mod 4 == 3). Conversion goes through the Julian day
 * number, with the same epoch as the server (EthiopianDate, 1723856), so both
 * agree on every date.
 *
 * The site setting comes from the server (/api/rest/branding "calendar") at
 * sync; Settings can override it. Only what people see changes: forms and the
 * database still store Gregorian yyyy-MM-dd dates.
 */
public final class EthiopianCalendar {

	private static final long EPOCH = 1723856L;
	/** Preference written at sync: "EC" or "GC" from the server. */
	public static final String PREF_SERVER = "server_calendar";
	/** Settings choice: "auto" (follow the server), "EC" or "GC". */
	public static final String PREF_MODE = "calendar_mode";

	private EthiopianCalendar() {
	}

	/** Whether dates should be shown and picked in the Ethiopian calendar. */
	public static boolean isOn(Context c) {
		SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(c.getApplicationContext());
		String mode = p.getString(PREF_MODE, "auto");
		if ("EC".equals(mode)) {
			return true;
		}
		if ("GC".equals(mode)) {
			return false;
		}
		return "EC".equals(p.getString(PREF_SERVER, "GC"));
	}

	public static void setServerCalendar(Context c, String value) {
		PreferenceManager.getDefaultSharedPreferences(c.getApplicationContext()).edit()
				.putString(PREF_SERVER, "EC".equalsIgnoreCase(value) ? "EC" : "GC").commit();
	}

	public static int daysInMonth(int year, int month) {
		return month < 13 ? 30 : (floorMod(year, 4) == 3 ? 6 : 5);
	}

	/** Gregorian (year, month 1-12, day) to Ethiopian {year, month 1-13, day}. */
	public static int[] toEthiopian(int gy, int gm, int gd) {
		long jdn = gregorianToJdn(gy, gm, gd);
		long r = floorMod(jdn - EPOCH, 1461L);
		long n = floorMod(r, 365L) + 365L * (r / 1460L);
		int year = (int) (4L * floorDiv(jdn - EPOCH, 1461L) + r / 365L - r / 1460L);
		return new int[] { year, (int) (n / 30L) + 1, (int) (n % 30L) + 1 };
	}

	/** Ethiopian (year, month 1-13, day) to Gregorian {year, month 1-12, day}. */
	public static int[] toGregorian(int ey, int em, int ed) {
		long jdn = EPOCH + 365L + 365L * (ey - 1) + floorDiv(ey, 4) + 30L * em + ed - 31L;
		return jdnToGregorian(jdn);
	}

	public static int[] toEthiopian(Date d) {
		Calendar c = Calendar.getInstance();
		c.setTime(d);
		return toEthiopian(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
	}

	/** For example "3 Tahsas 2019" (month names follow the app language). */
	public static String format(Context c, int[] ec) {
		String[] months = c.getResources().getStringArray(R.array.ec_months);
		return ec[2] + " " + months[ec[1] - 1] + " " + ec[0];
	}

	/** A date for display: Ethiopian when the calendar is on, else the usual Gregorian text. */
	public static String format(Context c, Date d, java.text.DateFormat gregorian) {
		if (d == null) {
			return "";
		}
		if (!isOn(c)) {
			return gregorian.format(d);
		}
		return c.getString(R.string.ec_date, format(c, toEthiopian(d)));
	}

	/**
	 * A date from the tablet's database (yyyy-MM-dd or dd-MM-yyyy) for display.
	 * Returns it unchanged when the calendar is off or it isn't a date.
	 */
	public static String display(Context c, String stored) {
		if (stored == null || !isOn(c)) {
			return stored;
		}
		Date d = CorrectionUpdate.parseTabletDate(stored);
		if (d == null) {
			return stored;
		}
		return c.getString(R.string.ec_date, format(c, toEthiopian(d)));
	}

	// Gregorian <-> Julian day number (Fliegel & Van Flandern).
	static long gregorianToJdn(int y, int m, int d) {
		long a = floorDiv(14 - m, 12);
		long yy = y + 4800L - a;
		long mm = m + 12L * a - 3;
		return d + floorDiv(153 * mm + 2, 5) + 365 * yy + floorDiv(yy, 4) - floorDiv(yy, 100) + floorDiv(yy, 400) - 32045;
	}

	static int[] jdnToGregorian(long jdn) {
		long a = jdn + 32044;
		long b = floorDiv(4 * a + 3, 146097);
		long c = a - floorDiv(146097 * b, 4);
		long d = floorDiv(4 * c + 3, 1461);
		long e = c - floorDiv(1461 * d, 4);
		long m = floorDiv(5 * e + 2, 153);
		int day = (int) (e - floorDiv(153 * m + 2, 5) + 1);
		int month = (int) (m + 3 - 12 * floorDiv(m, 10));
		int year = (int) (100 * b + d - 4800 + floorDiv(m, 10));
		return new int[] { year, month, day };
	}

	private static long floorDiv(long a, long b) {
		long q = a / b;
		if ((a % b != 0) && ((a ^ b) < 0)) {
			q--;
		}
		return q;
	}

	private static long floorMod(long a, long b) {
		return a - floorDiv(a, b) * b;
	}

	private static int floorMod(int a, int b) {
		return (int) floorMod((long) a, (long) b);
	}
}
