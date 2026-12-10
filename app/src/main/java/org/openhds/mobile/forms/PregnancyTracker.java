package org.openhds.mobile.forms;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;

import android.content.ContentResolver;
import android.database.Cursor;

/**
 * Finds pregnancies that still need an outcome. It uses the pregnancy
 * observations and outcomes downloaded from the server at sync, and the
 * pregnancy observation and outcome forms saved on this tablet since: a mother
 * whose latest observation is newer than her latest outcome is still pending.
 * Forms on the tablet are newer than the server data, so they decide for any
 * mother they mention.
 */
public class PregnancyTracker {

	/** A recorded pregnancy with no outcome after it. */
	public static class Pending {
		public final String motherId;
		public final String visitId;
		public final String recordedDate;
		public final String expectedDeliveryDate;

		Pending(String motherId, String visitId, String recordedDate, String expectedDeliveryDate) {
			this.motherId = motherId;
			this.visitId = visitId;
			this.recordedDate = recordedDate;
			this.expectedDeliveryDate = expectedDeliveryDate;
		}
	}

	/** Pending pregnancies by mother ID, from the server data and the forms on this tablet. */
	public static Map<String, Pending> pending(ContentResolver resolver) {
		Map<String, Pending> result = fromServer(resolver);
		java.util.Set<String> mentionedLocally = new java.util.HashSet<String>();
		Map<String, Pending> local = fromForms(resolver, mentionedLocally);
		result.keySet().removeAll(mentionedLocally);
		result.putAll(local);
		return result;
	}

	/** Pending pregnancies in the events downloaded from the server. */
	static Map<String, Pending> fromServer(ContentResolver resolver) {
		Map<String, Pending> result = new HashMap<String, Pending>();
		Map<String, String> lastOutcome = new HashMap<String, String>();
		Cursor c = null;
		try {
			c = resolver.query(OpenHDS.Events.CONTENT_ID_URI_BASE,
					new String[] { OpenHDS.Events.COLUMN_TYPE, OpenHDS.Events.COLUMN_INDIVIDUAL,
							OpenHDS.Events.COLUMN_VISIT, OpenHDS.Events.COLUMN_DATE, OpenHDS.Events.COLUMN_DATE2 },
					OpenHDS.Events.COLUMN_TYPE + " IN (?,?)",
					new String[] { OpenHDS.Events.TYPE_PREGNANCY_OBSERVATION, OpenHDS.Events.TYPE_PREGNANCY_OUTCOME },
					OpenHDS.Events.COLUMN_DATE);
		} catch (RuntimeException e) {
			// no events table (not synced since the update): nothing from the server
		}
		if (c == null) {
			return result;
		}
		try {
			while (c.moveToNext()) {
				String mother = c.getString(1);
				String date = c.getString(3);
				if (mother == null) {
					continue;
				}
				if (OpenHDS.Events.TYPE_PREGNANCY_OUTCOME.equals(c.getString(0))) {
					lastOutcome.put(mother, date == null ? "" : date);
				} else {
					result.put(mother, new Pending(mother, c.getString(2), date, c.getString(4)));
				}
			}
		} finally {
			c.close();
		}
		java.util.Iterator<Map.Entry<String, Pending>> it = result.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<String, Pending> e = it.next();
			String outcome = lastOutcome.get(e.getKey());
			String observed = e.getValue().recordedDate == null ? "" : e.getValue().recordedDate;
			if (outcome != null && outcome.compareTo(observed) >= 0) {
				it.remove();
			}
		}
		return result;
	}

	/** Pending pregnancies in this tablet's forms; mothers named in any of them are added to mentioned. */
	static Map<String, Pending> fromForms(ContentResolver resolver, java.util.Set<String> mentioned) {
		Map<String, long[]> lastOutcome = new HashMap<String, long[]>();
		Map<String, Object[]> lastObservation = new HashMap<String, Object[]>();
		Cursor c = resolver.query(InstanceColumns.CONTENT_URI,
				new String[] { InstanceColumns.JR_FORM_ID, InstanceColumns._ID, FormsDatabaseHelper.INSTANCE_XML },
				"(" + InstanceColumns.JR_FORM_ID + " LIKE 'pregnancy_observation%' OR " + InstanceColumns.JR_FORM_ID
						+ " LIKE 'pregnancy_outcome%') AND " + InstanceColumns.STATUS + "!=?",
				new String[] { InstanceProviderAPI.STATUS_INCOMPLETE }, InstanceColumns._ID);
		if (c == null) {
			return new HashMap<String, Pending>();
		}
		try {
			while (c.moveToNext()) {
				String form = c.getString(0);
				long id = c.getLong(1); // row ids grow, so a higher id is a later form
				String xml = c.getString(2);
				if (xml == null) {
					continue;
				}
				if (form.startsWith("pregnancy_outcome")) {
					String mother = tag(xml, "motherId");
					if (mother != null) {
						lastOutcome.put(mother, new long[] { id });
						mentioned.add(mother);
					}
				} else {
					String mother = tag(xml, "individualId");
					if (mother != null) {
						mentioned.add(mother);
						lastObservation.put(mother, new Object[] { id, new Pending(mother, tag(xml, "visitId"),
								tag(xml, "recordedDate"), tag(xml, "expectedDeliveryDate")) });
					}
				}
			}
		} finally {
			c.close();
		}
		Map<String, Pending> result = new HashMap<String, Pending>();
		for (Map.Entry<String, Object[]> e : lastObservation.entrySet()) {
			long observedAt = (Long) e.getValue()[0];
			long[] outcome = lastOutcome.get(e.getKey());
			if (outcome == null || outcome[0] < observedAt) {
				result.put(e.getKey(), (Pending) e.getValue()[1]);
			}
		}
		return result;
	}

	static String tag(String xml, String name) {
		Matcher m = Pattern.compile("<" + name + ">([^<]*)</" + name + ">").matcher(xml);
		if (!m.find()) {
			return null;
		}
		String v = m.group(1).trim();
		return v.length() == 0 ? null : v;
	}
}
