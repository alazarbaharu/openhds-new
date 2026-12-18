package org.openhds.mobile.utilities;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.openhds.mobile.R;
import org.openhds.mobile.utilities.ConsistencyCheck.Problem;

/**
 * Checks for every form against what is already on the tablet: the data synced
 * from the server and the forms saved here since. Runs at "Save and finish" next to
 * {@link ConsistencyCheck}. Errors (impossible answers) block saving; warnings can be
 * confirmed by the field worker.
 */
public final class FormChecks {

	private FormChecks() {
	}

	/** A person on the tablet. */
	public static class Resident {
		public String extId, firstName, lastName, gender, residence, endType;
		public Date dob;

		public String label() {
			String n = ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim();
			return n.length() == 0 ? extId : n + " (" + extId + ")";
		}
	}

	/** A house on the tablet. */
	public static class Place {
		public String extId, name;
		public double lat, lon;
		public boolean hasGps;
	}

	/** Read access to the tablet's data. */
	public interface Tablet {
		Resident person(String extId);

		List<Resident> residents(String locationExtId);

		boolean locationExists(String extId);

		List<Place> locationsIn(String hierarchyExtId);

		/** The head's extId, or null when the group is not on the tablet. "" for a group without head. */
		String groupHead(String socialGroupExtId);

		/** Social groups this person heads. */
		List<String> groupsHeadedBy(String extId);

		boolean isMember(String individualExtId, String socialGroupExtId);

		boolean relationshipExists(String a, String b);

		/** Start and end date of the round, or null. */
		Date[] round(String roundNumber);

		/** Date of the open pregnancy (yyyy-MM-dd) or null when none. */
		String openPregnancySince(String motherExtId);

		/** Latest event date of this type for the person (synced from the server), or null. */
		String lastEventDate(String extId, String type);

		int minimumHeadAge();
	}

	/**
	 * values: the form's answers by field name. "_editing" = "1" when an earlier saved
	 * copy of this form is being edited (its own records are then already on the tablet).
	 */
	public static List<Problem> check(String formId, Map<String, String> v, Tablet t, ConsistencyCheck.Limits lim,
			Date today) {
		List<Problem> out = new ArrayList<Problem>();
		String f = formId == null ? "" : formId.toLowerCase(java.util.Locale.US);
		boolean editing = "1".equals(v.get("_editing"));

		if (f.startsWith("visit_registration")) {
			visit(v, t, out);
		} else if (f.startsWith("location_registration")) {
			location(v, t, out, editing, true);
		} else if (f.startsWith("location_correction")) {
			location(v, t, out, true, false);
		} else if (f.startsWith("baseline") || f.startsWith("in_migration")) {
			inMigration(f, v, t, out, editing);
		} else if (f.startsWith("out_migration")) {
			outMigration(v, t, out);
		} else if (f.startsWith("death")) {
			death(f, v, t, lim, today, out);
		} else if (f.startsWith("pregnancy_observation")) {
			pregnancyObservation(v, t, out, editing);
		} else if (f.startsWith("pregnancy_outcome")) {
			pregnancyOutcome(v, t, out, editing);
		} else if (f.startsWith("social_group_registration")) {
			socialGroup(v, t, today, out, editing);
		} else if (f.startsWith("socialgroup_correction")) {
			newHead(v.get("groupHeadId"), null, t, today, out);
		} else if (f.startsWith("membership")) {
			membership(v, t, out, editing);
		} else if (f.startsWith("relationship")) {
			relationship(v, t, lim, today, out, editing);
		} else if (f.startsWith("change_hoh")) {
			newHead(v.get("new_hoh_id"), v.get("individualId"), t, today, out);
		} else if (f.startsWith("individual_correction")) {
			individualCorrection(v, t, out);
		} else if (f.startsWith("consent")) {
			known(v.get("individualId"), t, out);
		}

		// The person cannot be their own parent (every form with parents).
		String id = v.get("individualId");
		if (known(id) && (id.equals(v.get("motherId")) || id.equals(v.get("fatherId")))) {
			out.add(new Problem(true, R.string.fc_parent_self));
		}
		// UNK (unknown) for both parents is normal and is not the same person.
		if (known(v.get("motherId")) && v.get("motherId").trim().equalsIgnoreCase(String.valueOf(v.get("fatherId")).trim())) {
			out.add(new Problem(true, R.string.fc_mother_father_same));
		}
		return out;
	}

	private static void visit(Map<String, String> v, Tablet t, List<Problem> out) {
		Date day = ConsistencyCheck.date(v.get("visitDate"));
		Date[] round = t.round(v.get("roundNumber"));
		if (day != null && round != null && round[0] != null && round[1] != null
				&& (day.before(round[0]) || day.after(new Date(round[1].getTime() + 86400000L)))) {
			out.add(new Problem(false, R.string.fc_visit_outside_round, v.get("roundNumber"), iso(round[0]),
					iso(round[1])));
		}
		Resident who = person(t, v.get("intervieweeId"));
		String loc = v.get("locationId");
		if (who != null && set(loc) && (!loc.equals(who.residence) || !active(who))) {
			out.add(new Problem(false, R.string.fc_interviewee_elsewhere, who.label()));
		}
	}

	private static void location(Map<String, String> v, Tablet t, List<Problem> out, boolean editing,
			boolean isNew) {
		String id = v.get("locationId");
		if (isNew && set(id) && t.locationExists(id)) {
			out.add(new Problem(!editing, R.string.fc_id_taken, id));
		}
		String area = v.get("hierarchyId");
		if (!set(area)) {
			return;
		}
		String name = v.get("locationName");
		double[] gps = gps(v.get("geopoint") != null ? v.get("geopoint") : v.get("gps"));
		Place nearest = null;
		double nearestM = Double.MAX_VALUE;
		for (Place p : t.locationsIn(area)) {
			if (p.extId != null && p.extId.equals(id)) {
				continue;
			}
			if (set(name) && p.name != null && p.name.trim().equalsIgnoreCase(name.trim())) {
				out.add(new Problem(false, R.string.fc_location_name_dup, name.trim(), p.extId));
			}
			if (gps != null && p.hasGps) {
				double m = metres(gps[0], gps[1], p.lat, p.lon);
				if (m < nearestM) {
					nearestM = m;
					nearest = p;
				}
			}
		}
		if (nearest != null && nearestM < 5) {
			out.add(new Problem(false, R.string.fc_location_near, (int) Math.round(nearestM), nearest.extId));
		}
	}

	private static void inMigration(String f, Map<String, String> v, Tablet t, List<Problem> out, boolean editing) {
		String id = v.get("individualId");
		String loc = v.get("locationId");
		Resident p = person(t, id);
		boolean internal = "INTERNAL_INMIGRATION".equalsIgnoreCase(v.get("migrationType"));
		if (internal && p != null) {
			if (set(loc) && loc.equals(p.residence) && active(p) && !editing) {
				out.add(new Problem(true, R.string.fc_already_lives_here, p.label()));
			}
			String lastOut = t.lastEventDate(id, "outmigration");
			Date moved = ConsistencyCheck.date(v.get("dateOfMigration"));
			Date left = ConsistencyCheck.date(lastOut);
			if (moved != null && left != null && moved.before(left)) {
				out.add(new Problem(true, R.string.fc_before_last_outmigration, p.label(), lastOut));
			}
		} else if (internal && set(id)) {
			out.add(new Problem(false, R.string.fc_person_unknown, id));
		} else if (p != null) {
			// A new person (baseline or external in-migration) needs an ID nobody has yet.
			out.add(new Problem(!editing, R.string.fc_id_taken, id));
		}
		if (!internal && set(loc)) {
			sameNameInHouse(v, t, loc, out);
		}
	}

	private static void sameNameInHouse(Map<String, String> v, Tablet t, String loc, List<Problem> out) {
		String first = norm(v.get("firstName")), last = norm(v.get("lastName"));
		Date dob = ConsistencyCheck.date(v.get("dateOfBirth"));
		if (first.length() == 0) {
			return;
		}
		for (Resident r : t.residents(loc)) {
			if (r.extId != null && r.extId.equals(v.get("individualId"))) {
				continue;
			}
			boolean sameName = first.equals(norm(r.firstName)) && (last.length() == 0 || last.equals(norm(r.lastName)));
			boolean sameYear = dob == null || r.dob == null || year(dob) == year(r.dob);
			if (sameName && sameYear) {
				out.add(new Problem(false, R.string.fc_same_person_in_house, r.label()));
			}
		}
	}

	private static void outMigration(Map<String, String> v, Tablet t, List<Problem> out) {
		String id = v.get("individualId");
		Resident p = person(t, id);
		if (p == null) {
			known(id, t, out);
			return;
		}
		if ("OMG".equals(p.endType)) {
			out.add(new Problem(true, R.string.fc_moved_out, p.label()));
		}
		beforeMoveIn(id, p, v.get("dateOfMigration"), t, out, true);
	}

	private static void death(String f, Map<String, String> v, Tablet t, ConsistencyCheck.Limits lim, Date today,
			List<Problem> out) {
		String id = v.get("individualId");
		Resident p = person(t, id);
		if (p == null) {
			known(id, t, out);
			return;
		}
		if ("OMG".equals(p.endType)) {
			out.add(new Problem(false, R.string.fc_moved_out, p.label()));
		}
		beforeMoveIn(id, p, v.get("dateOfDeath") != null ? v.get("dateOfDeath") : v.get("date"), t, out, false);
		if (f.startsWith("death_to_hoh")) {
			newHead(v.get("new_hoh_id"), id, t, today, out);
		}
	}

	/** An event dated before the person's last move into the area. */
	private static void beforeMoveIn(String id, Resident p, String date, Tablet t, List<Problem> out, boolean error) {
		String lastIn = t.lastEventDate(id, "inmigration");
		Date d = ConsistencyCheck.date(date), in = ConsistencyCheck.date(lastIn);
		if (d != null && in != null && d.before(in)) {
			out.add(new Problem(error, R.string.fc_before_last_inmigration, p.label(), lastIn));
		}
	}

	private static void pregnancyObservation(Map<String, String> v, Tablet t, List<Problem> out, boolean editing) {
		String id = v.get("individualId");
		String since = editing ? null : t.openPregnancySince(id);
		Resident p = person(t, id);
		if (since != null) {
			out.add(new Problem(false, R.string.fc_pregnancy_open, p == null ? id : p.label(), since));
		}
		Date rec = ConsistencyCheck.date(v.get("recordedDate"));
		Date edd = ConsistencyCheck.date(v.get("expectedDeliveryDate"));
		if (rec != null && edd != null) {
			if (edd.before(rec)) {
				out.add(new Problem(true, R.string.fc_edd_before));
			} else if (edd.getTime() - rec.getTime() > 300L * 86400000L) {
				out.add(new Problem(false, R.string.fc_edd_far));
			}
		}
	}

	private static void pregnancyOutcome(Map<String, String> v, Tablet t, List<Problem> out, boolean editing) {
		String since = t.openPregnancySince(v.get("motherId"));
		Date rec = ConsistencyCheck.date(v.get("recordedDate"));
		Date start = ConsistencyCheck.date(since);
		if (rec != null && start != null && rec.before(start)) {
			out.add(new Problem(true, R.string.fc_outcome_before_pregnancy, since));
		}
		String child = v.get("childId");
		if (set(child) && person(t, child) != null) {
			out.add(new Problem(!editing, R.string.fc_id_taken, child));
		}
	}

	private static void socialGroup(Map<String, String> v, Tablet t, Date today, List<Problem> out, boolean editing) {
		String group = v.get("householdId");
		if (set(group) && t.groupHead(group) != null) {
			out.add(new Problem(!editing, R.string.fc_id_taken, group));
		}
		String head = v.get("individualId");
		newHead(head, null, t, today, out);
		if (set(head) && !editing) {
			for (String g : t.groupsHeadedBy(head)) {
				if (!g.equals(group)) {
					Resident p = person(t, head);
					out.add(new Problem(false, R.string.fc_head_of_other, p == null ? head : p.label(), g));
				}
			}
		}
	}

	/** The new head of a household must be alive, still living in the area, and old enough. */
	private static void newHead(String head, String oldHead, Tablet t, Date today, List<Problem> out) {
		if (!set(head)) {
			return;
		}
		if (known(head) && head.equals(oldHead)) {
			out.add(new Problem(true, R.string.fc_new_head_same));
			return;
		}
		Resident p = person(t, head);
		if (p == null) {
			known(head, t, out);
			return;
		}
		if (!active(p)) {
			out.add(new Problem(true, R.string.fc_head_dead_or_moved, p.label()));
		}
		if (p.dob != null && ConsistencyCheck.years(p.dob, today) < t.minimumHeadAge()) {
			out.add(new Problem(false, R.string.fc_head_young, ConsistencyCheck.years(p.dob, today),
					t.minimumHeadAge()));
		}
	}

	private static void membership(Map<String, String> v, Tablet t, List<Problem> out, boolean editing) {
		String id = v.get("individualId"), group = v.get("householdId");
		Resident p = person(t, id);
		if (p == null) {
			known(id, t, out);
		} else if (!active(p)) {
			out.add(new Problem(true, R.string.fc_head_dead_or_moved, p.label()));
		}
		if (!set(group)) {
			return;
		}
		String head = t.groupHead(group);
		if (head == null) {
			out.add(new Problem(false, R.string.fc_group_unknown, group));
			return;
		}
		if (!editing && set(id) && t.isMember(id, group)) {
			out.add(new Problem(true, R.string.fc_already_member, p == null ? id : p.label(), group));
		}
		if ("1".equals(v.get("relationshipToGroupHead")) && head.length() > 0 && !head.equals(id)) {
			Resident h = person(t, head);
			out.add(new Problem(false, R.string.fc_second_head, group, h == null ? head : h.label()));
		}
	}

	private static void relationship(Map<String, String> v, Tablet t, ConsistencyCheck.Limits lim, Date today,
			List<Problem> out, boolean editing) {
		String a = v.get("individualA"), b = v.get("individualB");
		if (known(a) && a.equals(b)) {
			out.add(new Problem(true, R.string.fc_relationship_self));
			return;
		}
		known(a, t, out);
		known(b, t, out);
		if (!editing && set(a) && set(b) && (t.relationshipExists(a, b) || t.relationshipExists(b, a))) {
			out.add(new Problem(false, R.string.fc_relationship_exists, label(t, a), label(t, b)));
		}
		String type = v.get("relationshipType");
		if ("2".equals(type) || "5".equals(type)) { // married or living together
			Date at = ConsistencyCheck.date(v.get("startDate"));
			for (String id : new String[] { a, b }) {
				Resident p = person(t, id);
				if (p != null && p.dob != null) {
					int age = ConsistencyCheck.years(p.dob, at != null ? at : today);
					if (age < lim.motherMin) {
						out.add(new Problem(false, R.string.fc_spouse_young, p.label(), age));
					}
				}
			}
		}
	}

	private static void individualCorrection(Map<String, String> v, Tablet t, List<Problem> out) {
		String id = v.get("individualId");
		known(id, t, out);
		if ("M".equalsIgnoreCase(v.get("gender")) && t.openPregnancySince(id) != null) {
			out.add(new Problem(false, R.string.fc_male_pregnant, label(t, id)));
		}
	}

	/** Warns when a person the form refers to is not on the tablet. */
	private static void known(String id, Tablet t, List<Problem> out) {
		if (set(id) && !"UNK".equalsIgnoreCase(id.trim()) && person(t, id) == null) {
			out.add(new Problem(false, R.string.fc_person_unknown, id));
		}
	}

	private static Resident person(Tablet t, String id) {
		return set(id) && !"UNK".equalsIgnoreCase(id.trim()) ? t.person(id.trim()) : null;
	}

	private static String label(Tablet t, String id) {
		Resident p = person(t, id);
		return p == null ? id : p.label();
	}

	private static boolean active(Resident p) {
		return p.endType == null || p.endType.length() == 0 || "NA".equals(p.endType);
	}

	/** Filled in with a real id: not blank and not UNK (unknown). */
	private static boolean known(String s) {
		return set(s) && !"UNK".equalsIgnoreCase(s.trim());
	}

	private static boolean set(String s) {
		return s != null && s.trim().length() > 0;
	}

	private static String norm(String s) {
		return s == null ? "" : s.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ");
	}

	static double[] gps(String s) {
		if (!set(s)) {
			return null;
		}
		String[] parts = s.trim().split("\\s+");
		if (parts.length < 2) {
			return null;
		}
		try {
			return new double[] { Double.parseDouble(parts[0]), Double.parseDouble(parts[1]) };
		} catch (NumberFormatException e) {
			return null;
		}
	}

	static double metres(double lat1, double lon1, double lat2, double lon2) {
		double r = 6371000, dLat = Math.toRadians(lat2 - lat1), dLon = Math.toRadians(lon2 - lon1);
		double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1))
				* Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
		return 2 * r * Math.asin(Math.min(1, Math.sqrt(a)));
	}

	private static int year(Date d) {
		java.util.Calendar c = java.util.Calendar.getInstance();
		c.setTime(d);
		return c.get(java.util.Calendar.YEAR);
	}

	private static String iso(Date d) {
		return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(d);
	}
}
