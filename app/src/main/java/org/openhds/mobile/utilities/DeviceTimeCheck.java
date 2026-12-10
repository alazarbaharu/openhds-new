package org.openhds.mobile.utilities;

import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.openhds.mobile.R;
import org.openhds.mobile.database.queries.Converter;
import org.openhds.mobile.database.queries.Queries;
import org.openhds.mobile.model.Round;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.provider.Settings;

/**
 * Checks at login that the tablet's date falls inside one of the rounds on the
 * tablet, so forms are not stamped with a wrong date. One day of slack on each
 * side allows for time zones.
 */
public final class DeviceTimeCheck {

	private static final long SLACK_MS = 24L * 60 * 60 * 1000;

	private DeviceTimeCheck() {
	}

	/** Parses the start of a round date ("2026-01-01", "2026-01-01 00:00:00" or "2026-01-01T..."). */
	public static Date parseDay(String s) {
		if (s == null || s.trim().length() < 10) {
			return null;
		}
		try {
			SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
			f.setLenient(false);
			return f.parse(s.trim().substring(0, 10));
		} catch (ParseException e) {
			return null;
		}
	}

	/** True if now is within the round, including the whole end day. */
	public static boolean inRound(Round r, long now, long slack) {
		Date start = parseDay(r.getStartDate());
		Date end = parseDay(r.getEndDate());
		if (start == null || end == null) {
			return true;
		}
		long endOfDay = end.getTime() + 24L * 60 * 60 * 1000 - 1;
		return now >= start.getTime() - slack && now <= endOfDay + slack;
	}

	/** The round that today falls in, or else the round with the latest start date. */
	public static Round currentRound(List<Round> rounds, long now) {
		Round latest = null;
		Date latestStart = null;
		for (Round r : rounds) {
			if (inRound(r, now, 0)) {
				return r;
			}
			Date s = parseDay(r.getStartDate());
			if (latest == null || (s != null && (latestStart == null || s.after(latestStart)))) {
				latest = r;
				latestStart = s;
			}
		}
		return latest;
	}

	public static List<Round> rounds(ContentResolver resolver) {
		Cursor c = Queries.allRounds(resolver);
		try {
			return Converter.toRoundList(c);
		} finally {
			if (c != null && !c.isClosed()) {
				c.close();
			}
		}
	}

	/**
	 * Returns null when the date is fine (or there are no rounds yet), otherwise a
	 * message explaining what is wrong.
	 */
	public static String problem(Context c, List<Round> rounds, long now) {
		if (rounds == null || rounds.isEmpty()) {
			return null;
		}
		StringBuilder list = new StringBuilder();
		for (Round r : rounds) {
			if (parseDay(r.getStartDate()) == null || parseDay(r.getEndDate()) == null) {
				return null;
			}
			if (inRound(r, now, SLACK_MS)) {
				return null;
			}
			list.append("\n• ").append(c.getString(R.string.time_check_round_line, r.getRoundNumber(),
					r.getStartDate().substring(0, 10), r.getEndDate().substring(0, 10)));
		}
		String today = DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT).format(new Date(now));
		return c.getString(R.string.time_check_message, today) + list;
	}

	/**
	 * Shows the blocking dialog if the date is wrong and returns false; returns
	 * true when the user may continue.
	 */
	public static boolean checkOrWarn(final Activity a) {
		String msg = problem(a, rounds(a.getContentResolver()), System.currentTimeMillis());
		if (msg == null) {
			return true;
		}
		new AlertDialog.Builder(a)
				.setTitle(R.string.time_check_title)
				.setMessage(msg)
				.setCancelable(false)
				.setPositiveButton(R.string.time_check_open_settings, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int w) {
						try {
							a.startActivity(new Intent(Settings.ACTION_DATE_SETTINGS));
						} catch (ActivityNotFoundException e) {
							a.startActivity(new Intent(Settings.ACTION_SETTINGS));
						}
					}
				})
				.setNegativeButton(R.string.cancel_lbl, null)
				.show();
		return false;
	}
}
