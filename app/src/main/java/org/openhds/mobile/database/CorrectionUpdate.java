package org.openhds.mobile.database;

import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Locale;

import javax.xml.parsers.DocumentBuilderFactory;

import org.openhds.mobile.OpenHDS;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.util.Log;

/**
 * Applies a finished correction form (individual_correction,
 * location_correction or socialgroup_correction) to the data on this tablet,
 * so the corrected values show at once. The form itself goes to the form
 * server with the other forms, where the server side applies it.
 */
public class CorrectionUpdate implements Updatable {

	public static final String INDIVIDUAL = "individual_correction";
	public static final String LOCATION = "location_correction";
	public static final String SOCIAL_GROUP = "socialgroup_correction";

	public void updateDatabase(ContentResolver resolver, String filepath, String jrFormId) {
		Document doc;
		try {
			doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(filepath));
		} catch (Exception e) {
			Log.e("CorrectionUpdate", "Could not read " + filepath, e);
			return;
		}
		if (jrFormId == null) {
			jrFormId = doc.getDocumentElement().getAttribute("id");
		}
		if (jrFormId.startsWith(INDIVIDUAL)) {
			String id = text(doc, "individualId");
			if (id == null) {
				return;
			}
			ContentValues cv = new ContentValues();
			put(cv, OpenHDS.Individuals.COLUMN_INDIVIDUAL_FIRSTNAME, text(doc, "firstName"));
			put(cv, OpenHDS.Individuals.COLUMN_INDIVIDUAL_LASTNAME, text(doc, "lastName"));
			put(cv, OpenHDS.Individuals.COLUMN_INDIVIDUAL_GENDER, text(doc, "gender"));
			put(cv, OpenHDS.Individuals.COLUMN_INDIVIDUAL_DOB, toTabletDate(text(doc, "dateOfBirth")));
			put(cv, OpenHDS.Individuals.COLUMN_INDIVIDUAL_MOTHER, text(doc, "motherId"));
			put(cv, OpenHDS.Individuals.COLUMN_INDIVIDUAL_FATHER, text(doc, "fatherId"));
			String first = text(doc, "firstName"), last = text(doc, "lastName");
			if (first != null || last != null) {
				cv.put(OpenHDS.Individuals.COLUMN_INDIVIDUAL_FULLNAME,
						((first == null ? "" : first) + " " + (last == null ? "" : last)).trim());
			}
			resolver.update(OpenHDS.Individuals.CONTENT_ID_URI_BASE, cv,
					OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID + "=?", new String[] { id });
		} else if (jrFormId.startsWith(LOCATION)) {
			String id = text(doc, "locationId");
			if (id == null) {
				return;
			}
			ContentValues cv = new ContentValues();
			put(cv, OpenHDS.Locations.COLUMN_LOCATION_NAME, text(doc, "locationName"));
			String gps = text(doc, "gps");
			if (gps != null) {
				String[] p = gps.trim().split("\\s+");
				if (p.length >= 2) {
					cv.put(OpenHDS.Locations.COLUMN_LOCATION_LATITUDE, p[0]);
					cv.put(OpenHDS.Locations.COLUMN_LOCATION_LONGITUDE, p[1]);
				}
			}
			resolver.update(OpenHDS.Locations.CONTENT_ID_URI_BASE, cv,
					OpenHDS.Locations.COLUMN_LOCATION_EXTID + "=?", new String[] { id });
		} else if (jrFormId.startsWith(SOCIAL_GROUP)) {
			String id = text(doc, "socialGroupId");
			if (id == null) {
				return;
			}
			ContentValues cv = new ContentValues();
			put(cv, OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_GROUPNAME, text(doc, "groupName"));
			put(cv, OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_GROUPHEAD, text(doc, "groupHeadId"));
			resolver.update(OpenHDS.SocialGroups.CONTENT_ID_URI_BASE, cv,
					OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID + "=?", new String[] { id });
		}
	}

	private static void put(ContentValues cv, String column, String value) {
		if (value != null) {
			cv.put(column, value);
		}
	}

	/** The text of the first element with this name, or null when missing or empty. */
	static String text(Document doc, String name) {
		NodeList l = doc.getElementsByTagName(name);
		if (l.getLength() == 0) {
			return null;
		}
		String v = l.item(0).getTextContent();
		v = v == null ? null : v.trim();
		return v == null || v.length() == 0 ? null : v;
	}

	/** Form dates are yyyy-MM-dd; the tablet stores dd-MM-yyyy. */
	public static String toTabletDate(String formDate) {
		if (formDate == null) {
			return null;
		}
		try {
			SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
			in.setLenient(false);
			return new SimpleDateFormat("dd-MM-yyyy", Locale.US).format(in.parse(formDate.length() > 10
					? formDate.substring(0, 10) : formDate));
		} catch (ParseException e) {
			return null;
		}
	}

	/** The reverse of {@link #toTabletDate}. Also accepts dates already in yyyy-MM-dd. */
	public static String toFormDate(String tabletDate) {
		java.util.Date d = parseTabletDate(tabletDate);
		return d == null ? null : new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d);
	}

	/** Dates on the tablet are dd-MM-yyyy, but some sources store yyyy-MM-dd: read both. */
	public static java.util.Date parseTabletDate(String s) {
		if (s == null) {
			return null;
		}
		s = s.trim();
		String pattern = s.matches("\\d{1,2}-\\d{1,2}-\\d{4}.*") ? "dd-MM-yyyy"
				: s.matches("\\d{4}-\\d{1,2}-\\d{1,2}.*") ? "yyyy-MM-dd" : null;
		if (pattern == null) {
			return null;
		}
		try {
			SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
			f.setLenient(false);
			return f.parse(s.length() > 10 ? s.substring(0, 10) : s);
		} catch (ParseException e) {
			return null;
		}
	}
}
