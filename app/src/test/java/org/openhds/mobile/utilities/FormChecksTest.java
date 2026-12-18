package org.openhds.mobile.utilities;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.openhds.mobile.R;
import org.openhds.mobile.database.CorrectionUpdate;

public class FormChecksTest {

	private static final Date TODAY = CorrectionUpdate.parseTabletDate("2026-12-18");

	private static FormChecks.Resident r(String id, String first, String last, String g, String dob, String loc,
			String end) {
		FormChecks.Resident p = new FormChecks.Resident();
		p.extId = id;
		p.firstName = first;
		p.lastName = last;
		p.gender = g;
		p.dob = CorrectionUpdate.parseTabletDate(dob);
		p.residence = loc;
		p.endType = end;
		return p;
	}

	private static final Map<String, FormChecks.Resident> PEOPLE = new HashMap<String, FormChecks.Resident>();
	static {
		PEOPLE.put("H1", r("H1", "Abebe", "Kebede", "M", "1980-01-01", "LOC1", "NA"));
		PEOPLE.put("W1", r("W1", "Almaz", "Kebede", "F", "1990-01-01", "LOC1", "NA"));
		PEOPLE.put("KID", r("KID", "Sara", "Abebe", "F", "2016-01-01", "LOC1", "NA"));
		PEOPLE.put("GONE", r("GONE", "Tolu", "Bekele", "M", "1970-01-01", "LOC1", "OMG"));
		PEOPLE.put("DEAD", r("DEAD", "Kassa", "Bekele", "M", "1940-01-01", "LOC1", "DTH"));
	}

	private static final FormChecks.Tablet TABLET = new FormChecks.Tablet() {
		public FormChecks.Resident person(String id) {
			return PEOPLE.get(id);
		}

		public List<FormChecks.Resident> residents(String loc) {
			List<FormChecks.Resident> l = new ArrayList<FormChecks.Resident>();
			for (FormChecks.Resident p : PEOPLE.values()) {
				if (loc.equals(p.residence) && "NA".equals(p.endType)) l.add(p);
			}
			return l;
		}

		public boolean locationExists(String id) {
			return "LOC1".equals(id);
		}

		public List<FormChecks.Place> locationsIn(String area) {
			FormChecks.Place p = new FormChecks.Place();
			p.extId = "LOC1";
			p.name = "House 1";
			p.lat = 6.0341;
			p.lon = 37.5502;
			p.hasGps = true;
			return Arrays.asList(p);
		}

		public String groupHead(String g) {
			return "SG1".equals(g) ? "H1" : null;
		}

		public List<String> groupsHeadedBy(String id) {
			return "H1".equals(id) ? Arrays.asList("SG1") : new ArrayList<String>();
		}

		public boolean isMember(String i, String g) {
			return "SG1".equals(g) && ("H1".equals(i) || "W1".equals(i));
		}

		public boolean relationshipExists(String a, String b) {
			return "H1".equals(a) && "W1".equals(b);
		}

		public Date[] round(String n) {
			return "3".equals(n) ? new Date[] { CorrectionUpdate.parseTabletDate("2026-12-01"),
					CorrectionUpdate.parseTabletDate("2026-12-31") } : null;
		}

		public String openPregnancySince(String m) {
			return "W1".equals(m) ? "2026-10-01" : null;
		}

		public String lastEventDate(String id, String type) {
			if ("H1".equals(id) && "inmigration".equals(type)) return "2025-06-01";
			if ("GONE".equals(id) && "outmigration".equals(type)) return "2026-11-01";
			return null;
		}

		public int minimumHeadAge() {
			return 14;
		}
	};

	private static List<ConsistencyCheck.Problem> run(String form, String... kv) {
		Map<String, String> v = new HashMap<String, String>();
		for (int i = 0; i < kv.length; i += 2) v.put(kv[i], kv[i + 1]);
		return FormChecks.check(form, v, TABLET, new ConsistencyCheck.Limits(), TODAY);
	}

	private static boolean has(List<ConsistencyCheck.Problem> l, int msg, boolean error) {
		for (ConsistencyCheck.Problem p : l) {
			if (p.message == msg && p.error == error) return true;
		}
		return false;
	}

	@Test
	public void visitOutsideRoundAndIntervieweeElsewhere() {
		List<ConsistencyCheck.Problem> l = run("visit_registration", "visitDate", "2027-01-15", "roundNumber", "3",
				"intervieweeId", "H1", "locationId", "LOC2");
		assertTrue(has(l, R.string.fc_visit_outside_round, false));
		assertTrue(has(l, R.string.fc_interviewee_elsewhere, false));
		assertTrue(run("visit_registration", "visitDate", "2026-12-10", "roundNumber", "3", "intervieweeId", "H1",
				"locationId", "LOC1").isEmpty());
	}

	@Test
	public void locationIdNameAndGps() {
		assertTrue(has(run("location_registration", "locationId", "LOC1"), R.string.fc_id_taken, true));
		List<ConsistencyCheck.Problem> l = run("location_registration", "locationId", "LOC5", "hierarchyId", "VIL",
				"locationName", "house 1", "geopoint", "6.03411 37.55021 0 5");
		assertTrue(has(l, R.string.fc_location_name_dup, false));
		assertTrue(has(l, R.string.fc_location_near, false));
		assertTrue(run("location_registration", "locationId", "LOC9", "hierarchyId", "VIL", "locationName", "House 9",
				"geopoint", "6.0400 37.5600 0 5").isEmpty());
	}

	@Test
	public void inMigrations() {
		assertTrue(has(run("in_migration", "migrationType", "INTERNAL_INMIGRATION", "individualId", "H1", "locationId",
				"LOC1"), R.string.fc_already_lives_here, true));
		assertTrue(has(run("in_migration", "migrationType", "INTERNAL_INMIGRATION", "individualId", "GONE", "locationId",
				"LOC2", "dateOfMigration", "2026-10-01"), R.string.fc_before_last_outmigration, true));
		assertTrue(has(run("in_migration", "migrationType", "EXTERNAL_INMIGRATION", "individualId", "W1"),
				R.string.fc_id_taken, true));
		assertTrue(has(run("in_migration", "migrationType", "EXTERNAL_INMIGRATION", "individualId", "NEW1", "locationId",
				"LOC1", "firstName", "Almaz", "lastName", "Kebede", "dateOfBirth", "1990-06-01"),
				R.string.fc_same_person_in_house, false));
		// Editing an earlier saved copy: its own person is already on the tablet.
		assertFalse(has(run("baseline", "individualId", "W1", "_editing", "1"), R.string.fc_id_taken, true));
	}

	@Test
	public void outMigrationAndDeath() {
		assertTrue(has(run("out_migration_registration", "individualId", "GONE"), R.string.fc_moved_out, true));
		assertTrue(has(run("out_migration_registration", "individualId", "H1", "dateOfMigration", "2025-01-01"),
				R.string.fc_before_last_inmigration, true));
		assertTrue(has(run("death_registration", "individualId", "H1", "dateOfDeath", "2025-01-01"),
				R.string.fc_before_last_inmigration, false));
		assertTrue(has(run("death_to_hoh", "individualId", "H1", "new_hoh_id", "DEAD"), R.string.fc_head_dead_or_moved,
				true));
	}

	@Test
	public void pregnancies() {
		assertTrue(has(run("pregnancy_observation", "individualId", "W1"), R.string.fc_pregnancy_open, false));
		assertTrue(has(run("pregnancy_observation", "individualId", "KID", "recordedDate", "2026-12-01",
				"expectedDeliveryDate", "2026-11-01"), R.string.fc_edd_before, true));
		assertTrue(has(run("pregnancy_observation", "individualId", "KID", "recordedDate", "2026-01-01",
				"expectedDeliveryDate", "2027-03-01"), R.string.fc_edd_far, false));
		assertTrue(has(run("pregnancy_outcome", "motherId", "W1", "recordedDate", "2026-09-01"),
				R.string.fc_outcome_before_pregnancy, true));
		assertTrue(has(run("pregnancy_outcome", "motherId", "W1", "fatherId", "W1"), R.string.fc_mother_father_same,
				true));
		assertTrue(has(run("pregnancy_outcome", "motherId", "W1", "childId", "KID"), R.string.fc_id_taken, true));
	}

	@Test
	public void households() {
		List<ConsistencyCheck.Problem> l = run("social_group_registration", "householdId", "SG1", "individualId", "H1");
		assertTrue(has(l, R.string.fc_id_taken, true));
		assertTrue(has(run("social_group_registration", "householdId", "SG2", "individualId", "H1"),
				R.string.fc_head_of_other, false));
		assertTrue(has(run("social_group_registration", "householdId", "SG2", "individualId", "KID"),
				R.string.fc_head_young, false));
		assertTrue(has(run("membership", "individualId", "W1", "householdId", "SG1"), R.string.fc_already_member, true));
		assertTrue(has(run("membership", "individualId", "KID", "householdId", "SG1", "relationshipToGroupHead", "1"),
				R.string.fc_second_head, false));
		assertTrue(has(run("membership", "individualId", "KID", "householdId", "SG9"), R.string.fc_group_unknown, false));
		assertTrue(has(run("change_hoh", "individualId", "H1", "new_hoh_id", "H1"), R.string.fc_new_head_same, true));
		assertTrue(has(run("change_hoh", "individualId", "H1", "new_hoh_id", "GONE"), R.string.fc_head_dead_or_moved,
				true));
	}

	@Test
	public void relationships() {
		assertTrue(has(run("relationship", "individualA", "H1", "individualB", "H1"), R.string.fc_relationship_self, true));
		assertTrue(has(run("relationship", "individualA", "W1", "individualB", "H1"), R.string.fc_relationship_exists,
				false));
		assertTrue(has(run("relationship", "individualA", "KID", "individualB", "H1", "relationshipType", "2"),
				R.string.fc_spouse_young, false));
		assertTrue(has(run("relationship", "individualA", "XX", "individualB", "H1"), R.string.fc_person_unknown, false));
	}

	@Test
	public void unknownParentsAreNotTheSamePerson() {
		assertFalse(has(run("individual", "individualId", "NEW1", "motherId", "UNK", "fatherId", "UNK"),
				R.string.fc_mother_father_same, true));
		assertFalse(has(run("individual", "individualId", "NEW1", "motherId", "unk", "fatherId", "UNK"),
				R.string.fc_mother_father_same, true));
		assertFalse(has(run("individual", "individualId", "UNK", "motherId", "UNK"), R.string.fc_parent_self, true));
		assertFalse(has(run("relationship", "individualA", "UNK", "individualB", "UNK"), R.string.fc_relationship_self, true));
	}

	@Test
	public void corrections() {
		assertTrue(has(run("individual_correction", "individualId", "W1", "gender", "M"), R.string.fc_male_pregnant, false));
		assertTrue(has(run("individual_correction", "individualId", "W1", "motherId", "W1"), R.string.fc_parent_self, true));
		assertTrue(has(run("socialgroup_correction", "groupHeadId", "DEAD"), R.string.fc_head_dead_or_moved, true));
	}
}
