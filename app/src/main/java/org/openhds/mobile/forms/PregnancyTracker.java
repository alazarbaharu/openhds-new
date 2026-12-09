package org.openhds.mobile.forms;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;

import android.content.ContentResolver;
import android.database.Cursor;

/**
 * Finds pregnancies that still need an outcome, from the pregnancy observation
 * and pregnancy outcome forms saved on this tablet: a mother whose latest
 * observation is newer than her latest outcome is still pending.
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

	/** Pending pregnancies by mother ID. */
	public static Map<String, Pending> pending(ContentResolver resolver) {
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
					}
				} else {
					String mother = tag(xml, "individualId");
					if (mother != null) {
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
