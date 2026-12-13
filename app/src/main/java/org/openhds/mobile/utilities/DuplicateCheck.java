package org.openhds.mobile.utilities;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.database.CorrectionUpdate;

import android.content.Context;
import android.database.Cursor;

/**
 * Looks for people already on the tablet who may be the person being registered: same sex, a
 * sound-alike first name, and a sound-alike last name or a birth date within a year.
 * Works offline on the individuals synced to the tablet.
 */
public final class DuplicateCheck {

	private DuplicateCheck() {
	}

	public static class Match {
		public String extId, firstName, lastName, dob, gender, residence, endType;
		public int score;
	}

	/** Up to 5 possible matches, best first. dob may be null; excludeExtId is the new person's own ID. */
	public static List<Match> find(Context context, String firstName, String lastName, String gender, Date dob,
			String excludeExtId) {
		List<Match> out = new ArrayList<Match>();
		if (firstName == null || firstName.trim().length() == 0) {
			return out;
		}
		String sel = null;
		String[] args = null;
		if (gender != null && gender.length() > 0) {
			sel = OpenHDS.Individuals.COLUMN_INDIVIDUAL_GENDER + "=?";
			args = new String[] { gender };
		}
		Cursor c = context.getContentResolver().query(OpenHDS.Individuals.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID, OpenHDS.Individuals.COLUMN_INDIVIDUAL_FIRSTNAME,
						OpenHDS.Individuals.COLUMN_INDIVIDUAL_LASTNAME, OpenHDS.Individuals.COLUMN_INDIVIDUAL_DOB,
						OpenHDS.Individuals.COLUMN_INDIVIDUAL_GENDER, OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE,
						OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE },
				sel, args, null);
		if (c == null) {
			return out;
		}
		String firstKey = NameMatcher.key(firstName);
		try {
			while (c.moveToNext()) {
				String ext = c.getString(0);
				if (ext == null || ext.equals(excludeExtId)) {
					continue;
				}
				String f = c.getString(1);
				if (f == null || !(NameMatcher.key(f).equals(firstKey) || NameMatcher.similar(f, firstName))) {
					continue;
				}
				boolean lastAlike = lastName != null && NameMatcher.similar(c.getString(2), lastName);
				Date d = CorrectionUpdate.parseTabletDate(c.getString(3));
				long days = dob == null || d == null ? Long.MAX_VALUE
						: Math.abs(dob.getTime() - d.getTime()) / 86400000L;
				boolean dobClose = days <= 366;
				if (!lastAlike && !dobClose) {
					continue;
				}
				Match m = new Match();
				m.extId = ext;
				m.firstName = f;
				m.lastName = c.getString(2);
				m.dob = c.getString(3);
				m.gender = c.getString(4);
				m.residence = c.getString(5);
				m.endType = c.getString(6);
				m.score = (NameMatcher.key(f).equals(firstKey) ? 3 : 2) + (lastAlike ? 3 : 0)
						+ (days == 0 ? 3 : days <= 31 ? 2 : dobClose ? 1 : 0);
				out.add(m);
			}
		} finally {
			c.close();
		}
		Collections.sort(out, new Comparator<Match>() {
			public int compare(Match a, Match b) {
				return b.score - a.score;
			}
		});
		return out.size() > 5 ? new ArrayList<Match>(out.subList(0, 5)) : out;
	}
}
