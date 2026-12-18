package org.openhds.mobile.forms;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.database.CorrectionUpdate;
import org.openhds.mobile.utilities.FormChecks;

import android.content.ContentResolver;
import android.database.Cursor;

/** The tablet's synced and saved data, for {@link FormChecks}. */
class TabletData implements FormChecks.Tablet {

	private final ContentResolver r;
	private Map<String, PregnancyTracker.Pending> pending;

	TabletData(ContentResolver r) {
		this.r = r;
	}

	private static final String[] PERSON = { OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID,
			OpenHDS.Individuals.COLUMN_INDIVIDUAL_FIRSTNAME, OpenHDS.Individuals.COLUMN_INDIVIDUAL_LASTNAME,
			OpenHDS.Individuals.COLUMN_INDIVIDUAL_GENDER, OpenHDS.Individuals.COLUMN_INDIVIDUAL_DOB,
			OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE, OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE };

	private static FormChecks.Resident resident(Cursor c) {
		FormChecks.Resident p = new FormChecks.Resident();
		p.extId = c.getString(0);
		p.firstName = c.getString(1);
		p.lastName = c.getString(2);
		p.gender = c.getString(3);
		p.dob = CorrectionUpdate.parseTabletDate(c.getString(4));
		p.residence = c.getString(5);
		p.endType = c.getString(6);
		return p;
	}

	public FormChecks.Resident person(String extId) {
		Cursor c = r.query(OpenHDS.Individuals.CONTENT_ID_URI_BASE, PERSON,
				OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID + "=?", new String[] { extId }, null);
		if (c == null) {
			return null;
		}
		try {
			return c.moveToFirst() ? resident(c) : null;
		} finally {
			c.close();
		}
	}

	public List<FormChecks.Resident> residents(String location) {
		List<FormChecks.Resident> out = new ArrayList<FormChecks.Resident>();
		Cursor c = r.query(OpenHDS.Individuals.CONTENT_ID_URI_BASE, PERSON,
				OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE + "=? AND " + OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE
						+ "='NA'", new String[] { location }, null);
		if (c == null) {
			return out;
		}
		try {
			while (c.moveToNext()) {
				out.add(resident(c));
			}
		} finally {
			c.close();
		}
		return out;
	}

	public boolean locationExists(String extId) {
		return exists(OpenHDS.Locations.CONTENT_ID_URI_BASE, OpenHDS.Locations.COLUMN_LOCATION_EXTID + "=?", extId);
	}

	public List<FormChecks.Place> locationsIn(String area) {
		List<FormChecks.Place> out = new ArrayList<FormChecks.Place>();
		Cursor c = r.query(OpenHDS.Locations.CONTENT_ID_URI_BASE, new String[] { OpenHDS.Locations.COLUMN_LOCATION_EXTID,
				OpenHDS.Locations.COLUMN_LOCATION_NAME, OpenHDS.Locations.COLUMN_LOCATION_LATITUDE,
				OpenHDS.Locations.COLUMN_LOCATION_LONGITUDE }, OpenHDS.Locations.COLUMN_LOCATION_HIERARCHY + "=?",
				new String[] { area }, null);
		if (c == null) {
			return out;
		}
		try {
			while (c.moveToNext()) {
				FormChecks.Place p = new FormChecks.Place();
				p.extId = c.getString(0);
				p.name = c.getString(1);
				try {
					p.lat = Double.parseDouble(c.getString(2));
					p.lon = Double.parseDouble(c.getString(3));
					p.hasGps = p.lat != 0 || p.lon != 0;
				} catch (RuntimeException e) {
					p.hasGps = false;
				}
				out.add(p);
			}
		} finally {
			c.close();
		}
		return out;
	}

	public String groupHead(String group) {
		Cursor c = r.query(OpenHDS.SocialGroups.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_GROUPHEAD },
				OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID + "=?", new String[] { group }, null);
		if (c == null) {
			return null;
		}
		try {
			if (!c.moveToFirst()) {
				return null;
			}
			return c.getString(0) == null ? "" : c.getString(0);
		} finally {
			c.close();
		}
	}

	public List<String> groupsHeadedBy(String extId) {
		List<String> out = new ArrayList<String>();
		Cursor c = r.query(OpenHDS.SocialGroups.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID },
				OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_GROUPHEAD + "=?", new String[] { extId }, null);
		if (c == null) {
			return out;
		}
		try {
			while (c.moveToNext()) {
				out.add(c.getString(0));
			}
		} finally {
			c.close();
		}
		return out;
	}

	public boolean isMember(String individual, String group) {
		return exists(OpenHDS.IndividualGroups.CONTENT_ID_URI_BASE, OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID
				+ "=? AND " + OpenHDS.IndividualGroups.COLUMN_SOCIALGROUPUUID + "=?", individual, group);
	}

	public boolean relationshipExists(String a, String b) {
		return exists(OpenHDS.Relationships.CONTENT_ID_URI_BASE, OpenHDS.Relationships.COLUMN_RELATIONSHIP_INDIVIDUAL_A
				+ "=? AND " + OpenHDS.Relationships.COLUMN_RELATIONSHIP_INDIVIDUAL_B + "=?", a, b);
	}

	public Date[] round(String number) {
		if (number == null) {
			return null;
		}
		Cursor c = r.query(OpenHDS.Rounds.CONTENT_ID_URI_BASE, new String[] { OpenHDS.Rounds.COLUMN_ROUND_STARTDATE,
				OpenHDS.Rounds.COLUMN_ROUND_ENDDATE }, OpenHDS.Rounds.COLUMN_ROUND_NUMBER + "=?",
				new String[] { number }, null);
		if (c == null) {
			return null;
		}
		try {
			if (!c.moveToFirst()) {
				return null;
			}
			return new Date[] { CorrectionUpdate.parseTabletDate(c.getString(0)),
					CorrectionUpdate.parseTabletDate(c.getString(1)) };
		} finally {
			c.close();
		}
	}

	public String openPregnancySince(String mother) {
		if (mother == null) {
			return null;
		}
		if (pending == null) {
			try {
				pending = PregnancyTracker.pending(r);
			} catch (RuntimeException e) {
				pending = new java.util.HashMap<String, PregnancyTracker.Pending>();
			}
		}
		PregnancyTracker.Pending p = pending.get(mother);
		if (p == null) {
			return null;
		}
		return p.recordedDate == null || p.recordedDate.length() == 0 ? "?" : p.recordedDate;
	}

	public String lastEventDate(String extId, String type) {
		if (extId == null) {
			return null;
		}
		Cursor c;
		try {
			c = r.query(OpenHDS.Events.CONTENT_ID_URI_BASE, new String[] { OpenHDS.Events.COLUMN_DATE },
					OpenHDS.Events.COLUMN_INDIVIDUAL + "=? AND " + OpenHDS.Events.COLUMN_TYPE + "=?",
					new String[] { extId, type }, OpenHDS.Events.COLUMN_DATE + " DESC");
		} catch (RuntimeException e) {
			return null;
		}
		if (c == null) {
			return null;
		}
		try {
			return c.moveToFirst() ? c.getString(0) : null;
		} finally {
			c.close();
		}
	}

	public int minimumHeadAge() {
		try {
			Cursor c = org.openhds.mobile.database.queries.Queries.getAllSettings(r);
			org.openhds.mobile.model.Settings s = org.openhds.mobile.database.queries.Converter.convertToSettings(c);
			c.close();
			return s.getMinimumAgeOfHouseholdHead() == 0 ? 14 : s.getMinimumAgeOfHouseholdHead();
		} catch (RuntimeException e) {
			return 14;
		}
	}

	private boolean exists(android.net.Uri uri, String where, String... args) {
		Cursor c = r.query(uri, new String[] { "_id" }, where, args, null);
		if (c == null) {
			return false;
		}
		try {
			return c.moveToFirst();
		} finally {
			c.close();
		}
	}
}
