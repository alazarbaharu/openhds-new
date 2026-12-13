package org.openhds.mobile.utilities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.openhds.mobile.R;
import org.openhds.mobile.database.CorrectionUpdate;

public class ConsistencyCheckTest {

	private static final Date TODAY = CorrectionUpdate.parseTabletDate("2026-12-13");

	private static ConsistencyCheck.Person p(String g, String dob, String end) {
		ConsistencyCheck.Person x = new ConsistencyCheck.Person();
		x.gender = g;
		x.dob = CorrectionUpdate.parseTabletDate(dob);
		x.endType = end;
		return x;
	}

	private static final ConsistencyCheck.People PEOPLE = new ConsistencyCheck.People() {
		public ConsistencyCheck.Person get(String id) {
			if ("MOM".equals(id)) return p("F", "1990-01-01", null);
			if ("OLDMOM".equals(id)) return p("F", "1960-01-01", null);
			if ("DAD".equals(id)) return p("M", "1985-01-01", null);
			if ("DEAD".equals(id)) return p("M", "1950-01-01", "DTH");
			return null;
		}

		public List<ConsistencyCheck.Event> events(String id) {
			List<ConsistencyCheck.Event> l = new java.util.ArrayList<ConsistencyCheck.Event>();
			if ("DAD".equals(id)) {
				l.add(new ConsistencyCheck.Event("death", "2026-11-01", "V_OTHER"));
				l.add(new ConsistencyCheck.Event("outmigration", "2026-10-01", "V_OTHER"));
			}
			if ("MOM".equals(id)) {
				l.add(new ConsistencyCheck.Event("pregnancyobservation", "2026-08-15", "V1"));
				l.add(new ConsistencyCheck.Event("pregnancyoutcome", "2026-11-20", "V_OTHER"));
			}
			return l;
		}

		public boolean hasPendingPregnancy(String m) {
			return "MOM".equals(m);
		}
	};

	private static List<ConsistencyCheck.Problem> run(String form, String... kv) {
		Map<String, String> v = new HashMap<String, String>();
		for (int i = 0; i < kv.length; i += 2) v.put(kv[i], kv[i + 1]);
		return ConsistencyCheck.check(form, v, PEOPLE, new ConsistencyCheck.Limits(), TODAY);
	}

	private static boolean has(List<ConsistencyCheck.Problem> l, int msg, boolean error) {
		for (ConsistencyCheck.Problem p : l) if (p.message == msg && p.error == error) return true;
		return false;
	}

	@Test
	public void goodBirthHasNoProblems() {
		assertEquals(0, run("baseline", "dateOfBirth", "2020-05-01", "motherId", "MOM", "fatherId", "DAD").size());
	}

	@Test
	public void impossibleAnswersAreErrors() {
		assertTrue(has(run("baseline", "dateOfBirth", "2027-01-01"), R.string.chk_future, true));
		assertTrue(has(run("baseline", "dateOfBirth", "2020-05-01", "motherId", "DAD"), R.string.chk_mother_male, true));
		assertTrue(has(run("baseline", "dateOfBirth", "2020-05-01", "fatherId", "MOM"), R.string.chk_father_female, true));
		assertTrue(has(run("baseline", "dateOfBirth", "1980-05-01", "motherId", "MOM"), R.string.chk_parent_younger, true));
		assertTrue(has(run("in_migration", "dateOfBirth", "2020-05-01", "dateOfMigration", "2019-01-01"), R.string.chk_before_birth, true));
		assertTrue(has(run("pregnancy_observation", "individualId", "DAD", "recordedDate", "2026-12-01"), R.string.chk_pregnant_male, true));
	}

	@Test
	public void unusualAnswersAreWarnings() {
		assertTrue(has(run("baseline", "dateOfBirth", "2026-05-01", "motherId", "OLDMOM"), R.string.chk_mother_age, false));
		assertTrue(has(run("death_registration", "individualId", "DEAD", "dateOfDeath", "2026-12-01"), R.string.chk_death_twice, false));
		assertTrue(has(run("pregnancy_outcome", "motherId", "OLDMOM", "recordedDate", "2026-12-01"), R.string.chk_no_pregnancy, false));
		assertTrue(has(run("baseline", "dateOfBirth", "1900-01-01"), R.string.chk_too_old, false));
	}

	@Test
	public void eventsFromOtherTabletsAreWarnings() {
		assertTrue(has(run("death_registration", "individualId", "DAD", "visitId", "V9", "dateOfDeath", "2026-12-01"), R.string.evt_death, false));
		assertEquals(0, ConsistencyCheck.alreadyRecorded("death_registration", map("individualId", "DAD", "visitId", "V_OTHER"), PEOPLE).size());
		assertTrue(has(run("out_migration_registration", "individualId", "DAD", "visitId", "V9"), R.string.evt_outmigration, false));
		assertTrue(has(run("pregnancy_outcome", "motherId", "MOM", "visitId", "V9", "recordedDate", "2026-12-01"), R.string.evt_outcome, false));
		assertEquals(0, ConsistencyCheck.alreadyRecorded("pregnancy_observation", map("individualId", "MOM", "visitId", "V9", "recordedDate", "2026-12-01"), PEOPLE).size());
	}

	private static Map<String, String> map(String... kv) {
		Map<String, String> v = new HashMap<String, String>();
		for (int i = 0; i < kv.length; i += 2) v.put(kv[i], kv[i + 1]);
		return v;
	}
}
