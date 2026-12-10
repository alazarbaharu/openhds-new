package org.openhds.mobile.utilities;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.R;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

/**
 * For the house list: each house's social group(s) and how many people live
 * there now. A house is linked to a social group through its residents'
 * memberships, as elsewhere in the app.
 */
public class HouseholdInfo {

	private static final int CHUNK = 400;

	public static Map<String, CharSequence> describe(Context context, ContentResolver r, List<String> locationIds) {
		if (context == null) {
			return null;
		}
		Map<String, Integer> residents = new HashMap<String, Integer>();
		Map<String, String> personHouse = new HashMap<String, String>();
		for (int i = 0; i < locationIds.size(); i += CHUNK) {
			String[] part = locationIds.subList(i, Math.min(locationIds.size(), i + CHUNK)).toArray(new String[0]);
			Cursor c = r.query(OpenHDS.Individuals.CONTENT_ID_URI_BASE, new String[] {
					OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID, OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE },
					in(OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE, part.length) + " AND "
							+ OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE + "='NA'", part, null);
			if (c == null) {
				continue;
			}
			try {
				while (c.moveToNext()) {
					personHouse.put(c.getString(0), c.getString(1));
					Integer n = residents.get(c.getString(1));
					residents.put(c.getString(1), n == null ? 1 : n + 1);
				}
			} finally {
				c.close();
			}
		}
		Map<String, Set<String>> groups = new HashMap<String, Set<String>>();
		List<String> people = new ArrayList<String>(personHouse.keySet());
		for (int i = 0; i < people.size(); i += CHUNK) {
			String[] part = people.subList(i, Math.min(people.size(), i + CHUNK)).toArray(new String[0]);
			Cursor c = r.query(OpenHDS.IndividualGroups.CONTENT_ID_URI_BASE, new String[] {
					OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID, OpenHDS.IndividualGroups.COLUMN_SOCIALGROUPUUID },
					in(OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID, part.length), part, null);
			if (c == null) {
				continue;
			}
			try {
				while (c.moveToNext()) {
					String house = personHouse.get(c.getString(0));
					if (house == null || c.getString(1) == null) {
						continue;
					}
					Set<String> s = groups.get(house);
					if (s == null) {
						s = new LinkedHashSet<String>();
						groups.put(house, s);
					}
					s.add(c.getString(1));
				}
			} finally {
				c.close();
			}
		}

		int warn = context.getResources().getColor(R.color.ohds_warning);
		Map<String, CharSequence> out = new HashMap<String, CharSequence>();
		for (String id : locationIds) {
			Integer n = residents.get(id);
			int count = n == null ? 0 : n;
			Set<String> g = groups.get(id);
			SpannableStringBuilder b = new SpannableStringBuilder();
			if (g != null && !g.isEmpty()) {
				b.append(context.getString(R.string.list_social_group, android.text.TextUtils.join(", ", g)));
			} else if (count > 0) {
				String s = context.getString(R.string.list_no_social_group);
				b.append(s);
				b.setSpan(new ForegroundColorSpan(warn), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
			}
			if (b.length() > 0) {
				b.append(" · ");
			}
			b.append(context.getResources().getQuantityString(R.plurals.list_residents, count, count));
			out.put(id, b);
		}
		return out;
	}

	private static String in(String column, int n) {
		StringBuilder b = new StringBuilder(column).append(" IN (");
		for (int i = 0; i < n; i++) {
			b.append(i == 0 ? "?" : ",?");
		}
		return b.append(')').toString();
	}
}
