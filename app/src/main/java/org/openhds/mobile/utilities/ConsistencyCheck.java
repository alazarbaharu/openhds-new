package org.openhds.mobile.utilities;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.openhds.mobile.R;
import org.openhds.mobile.database.CorrectionUpdate;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

/**
 * Checks a finished form against the people on the tablet before it is saved. Errors are
 * impossible answers (a death before the birth, a father who is female) and block saving;
 * warnings are unusual answers (a 60-year-old mother) that the field worker can confirm.
 * Age limits come from the web app at sync (prefs check_*), with these defaults.
 */
public final class ConsistencyCheck {

	private ConsistencyCheck() {
	}

	public static final String PREF_MOTHER_MIN = "check_mother_min_age";
	public static final String PREF_MOTHER_MAX = "check_mother_max_age";
	public static final String PREF_FATHER_MIN = "check_father_min_age";
	public static final String PREF_MAX_AGE = "check_max_age";

	/** What the check needs to know about a person already on the tablet. */
	public static class Person {
		public String gender;
		public Date dob;
		public String endType;
	}

	/** An event the server already has (from sync), e.g. recorded by another tablet. */
	public static class Event {
		public String type, date, visit;

		public Event(String type, String date, String visit) {
			this.type = type;
			this.date = date;
			this.visit = visit;
		}
	}

	public interface People {
		Person get(String extId);

		/** Events the server already has for this person, oldest first. */
		List<Event> events(String extId);

		/** True when this woman has a recorded pregnancy without an outcome. */
		boolean hasPendingPregnancy(String motherId);
	}

	public static class Limits {
		public int motherMin = 12, motherMax = 55, fatherMin = 15, maxAge = 110;

		public static Limits from(Context c) {
			SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(c);
			Limits l = new Limits();
			l.motherMin = p.getInt(PREF_MOTHER_MIN, l.motherMin);
			l.motherMax = p.getInt(PREF_MOTHER_MAX, l.motherMax);
			l.fatherMin = p.getInt(PREF_FATHER_MIN, l.fatherMin);
			l.maxAge = p.getInt(PREF_MAX_AGE, l.maxAge);
			return l;
		}
	}

	public static class Problem {
		public final boolean error;
		/** String resource and its arguments. */
		public final int message;
		public final Object[] args;

		Problem(boolean error, int message, Object... args) {
			this.error = error;
			this.message = message;
			this.args = args;
		}
	}

	private static final String[] EVENT_DATES = { "dateOfDeath", "dateOfMigration", "recordedDate", "visitDate" };

	/**
	 * values: the form's answers by field name (dates as yyyy-MM-dd). formId tells which form it is.
	 */
	public static List<Problem> check(String formId, Map<String, String> values, People people, Limits lim,
			Date today) {
		List<Problem> out = new ArrayList<Problem>();
		String f = formId == null ? "" : formId;
		Date dob = date(values.get("dateOfBirth"));
		Date todayEnd = new Date(today.getTime() + 86400000L);

		// 1. No dates in the future.
		if (dob != null && dob.after(todayEnd)) {
			out.add(new Problem(true, R.string.chk_future, "dateOfBirth"));
		}
		Date eventDate = null;
		for (String k : EVENT_DATES) {
			Date d = date(values.get(k));
			if (d == null) {
				continue;
			}
			if (eventDate == null) {
				eventDate = d;
			}
			if (d.after(todayEnd)) {
				out.add(new Problem(true, R.string.chk_future, k));
			}
		}

		// 2. Age limits for a new person.
		if (dob != null && years(dob, today) > lim.maxAge) {
			out.add(new Problem(false, R.string.chk_too_old, years(dob, today), lim.maxAge));
		}

		// 3. The person the event is about must be born before it, and alive.
		Person subject = person(people, values.get("individualId"));
		Date subjectDob = dob != null ? dob : subject == null ? null : subject.dob;
		if (subjectDob != null) {
			for (String k : EVENT_DATES) {
				Date d = date(values.get(k));
				if (d != null && d.before(subjectDob)) {
					out.add(new Problem(true, R.string.chk_before_birth, k));
				}
			}
		}
		if (subject != null && "DTH".equals(subject.endType) && !f.startsWith("death")) {
			out.add(new Problem(false, R.string.chk_already_dead, values.get("individualId")));
		}
		if (subject != null && "DTH".equals(subject.endType) && f.startsWith("death")) {
			out.add(new Problem(false, R.string.chk_death_twice, values.get("individualId")));
		}

		// 4. Pregnancy observation: a woman of child-bearing age.
		if (f.startsWith("pregnancy_observation") && subject != null) {
			if ("M".equals(subject.gender)) {
				out.add(new Problem(true, R.string.chk_pregnant_male));
			} else if (subject.dob != null) {
				ageWarning(out, subject.dob, eventDate != null ? eventDate : today, lim.motherMin, lim.motherMax,
						R.string.chk_mother_age);
			}
		}

		// 5. Parents: sex and age at the child's birth.
		Date birth = dob != null ? dob : f.startsWith("pregnancy_outcome") ? date(values.get("recordedDate")) : null;
		Person mother = person(people, values.get("motherId"));
		if (mother != null) {
			if ("M".equals(mother.gender)) {
				out.add(new Problem(true, R.string.chk_mother_male, values.get("motherId")));
			} else if (mother.dob != null && birth != null) {
				if (birth.before(mother.dob)) {
					out.add(new Problem(true, R.string.chk_parent_younger, values.get("motherId")));
				} else {
					ageWarning(out, mother.dob, birth, lim.motherMin, lim.motherMax, R.string.chk_mother_age);
				}
			}
		}
		Person father = person(people, values.get("fatherId"));
		if (father != null) {
			if ("F".equals(father.gender)) {
				out.add(new Problem(true, R.string.chk_father_female, values.get("fatherId")));
			} else if (father.dob != null && birth != null) {
				if (birth.before(father.dob)) {
					out.add(new Problem(true, R.string.chk_parent_younger, values.get("fatherId")));
				} else if (years(father.dob, birth) < lim.fatherMin) {
					out.add(new Problem(false, R.string.chk_father_age, years(father.dob, birth), lim.fatherMin));
				}
			}
		}

		out.addAll(alreadyRecorded(f, values, people));

		// 6. A birth needs a recorded pregnancy.
		String motherId = values.get("motherId");
		if (f.startsWith("pregnancy_outcome") && motherId != null && mother != null
				&& !people.hasPendingPregnancy(motherId)) {
			out.add(new Problem(false, R.string.chk_no_pregnancy, motherId));
		}
		return out;
	}

	/**
	 * Events the server already has, usually recorded by another tablet: the same death,
	 * out-migration, birth or pregnancy should not be recorded twice. Events from the same
	 * visit (this form being edited again) are ignored.
	 */
	public static List<Problem> alreadyRecorded(String formId, Map<String, String> values, People people) {
		List<Problem> out = new ArrayList<Problem>();
		String f = formId == null ? "" : formId;
		String visit = values.get("visitId");
		if (f.startsWith("death")) {
			Event e = last(people, values.get("individualId"), "death", visit);
			if (e != null) {
				out.add(new Problem(false, R.string.evt_death, values.get("individualId"), e.date, e.visit));
			}
		} else if (f.startsWith("out_migration")) {
			Event e = last(people, values.get("individualId"), "outmigration", visit);
			Event in = last(people, values.get("individualId"), "inmigration", null);
			if (e != null && (in == null || after(e.date, in.date))) {
				out.add(new Problem(false, R.string.evt_outmigration, values.get("individualId"), e.date, e.visit));
			}
		} else if (f.startsWith("pregnancy_outcome")) {
			Event e = last(people, values.get("motherId"), "pregnancyoutcome", visit);
			if (e != null && within(e.date, values.get("recordedDate"), 180)) {
				out.add(new Problem(false, R.string.evt_outcome, values.get("motherId"), e.date, e.visit));
			}
		} else if (f.startsWith("pregnancy_observation")) {
			Event e = last(people, values.get("individualId"), "pregnancyobservation", visit);
			Event outcome = last(people, values.get("individualId"), "pregnancyoutcome", null);
			if (e != null && (outcome == null || after(e.date, outcome.date))
					&& within(e.date, values.get("recordedDate"), 270)) {
				out.add(new Problem(false, R.string.evt_observation, values.get("individualId"), e.date, e.visit));
			}
		}
		return out;
	}

	private static Event last(People people, String extId, String type, String excludeVisit) {
		if (extId == null || extId.trim().length() == 0 || "UNK".equalsIgnoreCase(extId.trim())) {
			return null;
		}
		Event found = null;
		List<Event> events = people.events(extId.trim());
		if (events == null) {
			return null;
		}
		for (Event e : events) {
			if (type.equals(e.type) && (excludeVisit == null || !excludeVisit.equals(e.visit))) {
				found = e;
			}
		}
		return found;
	}

	private static boolean after(String a, String b) {
		Date da = date(a), db = date(b);
		return da != null && db != null && da.after(db);
	}

	/** True when the two dates are at most this many days apart (or either is unknown). */
	private static boolean within(String a, String b, int days) {
		Date da = date(a), db = date(b);
		if (da == null || db == null) {
			return true;
		}
		return Math.abs(da.getTime() - db.getTime()) <= days * 86400000L;
	}

	private static void ageWarning(List<Problem> out, Date dob, Date at, int min, int max, int msg) {
		int age = years(dob, at);
		if (age < min || age > max) {
			out.add(new Problem(false, msg, age, min, max));
		}
	}

	private static Person person(People people, String extId) {
		if (extId == null || extId.trim().length() == 0 || "UNK".equalsIgnoreCase(extId.trim())) {
			return null;
		}
		return people.get(extId.trim());
	}

	static Date date(String s) {
		return s == null ? null : CorrectionUpdate.parseTabletDate(s.length() > 10 ? s.substring(0, 10) : s);
	}

	static int years(Date from, Date to) {
		java.util.Calendar a = java.util.Calendar.getInstance(), b = java.util.Calendar.getInstance();
		a.setTime(from);
		b.setTime(to);
		int y = b.get(java.util.Calendar.YEAR) - a.get(java.util.Calendar.YEAR);
		if (b.get(java.util.Calendar.DAY_OF_YEAR) < a.get(java.util.Calendar.DAY_OF_YEAR)) {
			y--;
		}
		return y;
	}
}
