package org.openhds.mobile.utilities;

import org.json.JSONObject;
import org.openhds.mobile.OpenHDS;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.preference.PreferenceManager;

/**
 * How new IDs are built, as set on the web app (Configuration › ID settings,
 * GET /api/rest/tablet/idformat, downloaded at sync).
 *
 * When it is on, a new location is the lowest-level area's ID plus the next
 * number after the highest location of that area (no field worker letters),
 * and social groups, individuals and visits are the location ID plus the set
 * number of digits. When it is off, or was never downloaded, the old IDs are
 * used.
 */
public class IdFormat {

	public static final String PREF = "id_format_json";

	public boolean enabled;
	public int locationDigits = 6;
	public int socialGroupDigits = 2;
	public int individualDigits = 3;
	public int visitDigits = 3;
	/** Number blocks for villages where more than one field worker creates houses. */
	public java.util.List<Block> blocks = new java.util.ArrayList<Block>();

	/** Location numbers from..to in one area, kept for one field worker. */
	public static class Block {
		public String area;
		public String fieldWorker;
		public long from;
		public long to;
	}

	private static Context app;

	public static void init(Context c) {
		app = c.getApplicationContext();
	}

	/** The current settings; disabled when nothing was downloaded. */
	public static IdFormat get() {
		IdFormat f = new IdFormat();
		if (app == null) {
			return f;
		}
		String json = PreferenceManager.getDefaultSharedPreferences(app).getString(PREF, null);
		if (json == null) {
			return f;
		}
		try {
			return parse(json);
		} catch (Exception e) {
			return f;
		}
	}

	public static IdFormat parse(String json) throws org.json.JSONException {
		IdFormat f = new IdFormat();
		JSONObject o = new JSONObject(json);
		f.enabled = o.optBoolean("enabled", false);
		f.locationDigits = digits(o, "location", f.locationDigits);
		f.socialGroupDigits = digits(o, "socialGroup", f.socialGroupDigits);
		f.individualDigits = digits(o, "individual", f.individualDigits);
		f.visitDigits = digits(o, "visit", f.visitDigits);
		org.json.JSONArray a = o.optJSONArray("locationBlocks");
		if (a != null) {
			for (int i = 0; i < a.length(); i++) {
				JSONObject x = a.optJSONObject(i);
				if (x == null) {
					continue;
				}
				Block b = new Block();
				b.area = x.optString("area", "");
				b.fieldWorker = x.optString("fieldWorker", "");
				b.from = x.optLong("from", 0);
				b.to = x.optLong("to", 0);
				if (b.area.length() > 0 && b.fieldWorker.length() > 0 && b.from > 0 && b.to >= b.from) {
					f.blocks.add(b);
				}
			}
		}
		return f;
	}

	/** Saves what the server sent; null (no endpoint) turns it off. */
	public static void save(Context c, String json) {
		android.content.SharedPreferences.Editor e = PreferenceManager.getDefaultSharedPreferences(c).edit();
		if (json == null) {
			e.remove(PREF);
		} else {
			e.putString(PREF, json);
		}
		e.apply();
	}

	private static int digits(JSONObject o, String key, int fallback) {
		JSONObject x = o.optJSONObject(key);
		int d = x == null ? fallback : x.optInt("digits", fallback);
		return d < 1 || d > 12 ? fallback : d;
	}

	// ---------------- building IDs ----------------

	/** prefix + the next number after the highest "prefix + digits" ID in the table, zero-padded. */
	public static String next(ContentResolver resolver, android.net.Uri table, String column, String prefix, int digits) {
		long max = 0;
		Cursor c = resolver.query(table, new String[] { column }, column + " LIKE ?", new String[] { prefix + "%" }, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					long n = number(c.getString(0), prefix, digits);
					if (n > max) {
						max = n;
					}
				}
			} finally {
				c.close();
			}
		}
		return prefix + pad(max + 1, digits);
	}

	/** The number after the prefix, or -1 when the ID doesn't have exactly that shape. */
	public static long number(String id, String prefix, int digits) {
		if (id == null || prefix == null || !id.startsWith(prefix) || id.length() != prefix.length() + digits) {
			return -1;
		}
		String tail = id.substring(prefix.length());
		for (int i = 0; i < tail.length(); i++) {
			if (!Character.isDigit(tail.charAt(i))) {
				return -1;
			}
		}
		try {
			return Long.parseLong(tail);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	public static String pad(long n, int digits) {
		String s = Long.toString(n);
		StringBuilder b = new StringBuilder();
		for (int i = s.length(); i < digits; i++) {
			b.append('0');
		}
		return b.append(s).toString();
	}

	public String nextLocation(ContentResolver r, String area) {
		return nextLocation(r, area, null);
	}

	/**
	 * The next location of the area. When the web app gave this field worker a
	 * number block in the area, the number is taken inside that block.
	 */
	public String nextLocation(ContentResolver r, String area, String fieldWorker) {
		Block b = block(area, fieldWorker);
		if (b == null) {
			return next(r, OpenHDS.Locations.CONTENT_ID_URI_BASE, OpenHDS.Locations.COLUMN_LOCATION_EXTID, area,
					locationDigits);
		}
		long max = 0;
		Cursor c = r.query(OpenHDS.Locations.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.Locations.COLUMN_LOCATION_EXTID },
				OpenHDS.Locations.COLUMN_LOCATION_EXTID + " LIKE ?", new String[] { area + "%" }, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					long n = number(c.getString(0), area, locationDigits);
					if (n >= b.from && n <= b.to && n > max) {
						max = n;
					}
				}
			} finally {
				c.close();
			}
		}
		return area + pad(inBlock(b, max), locationDigits);
	}

	/** The next number in the block after the highest one used (0 = none used). */
	public static long inBlock(Block b, long highestUsed) {
		return highestUsed < b.from ? b.from : highestUsed + 1;
	}

	public Block block(String area, String fieldWorker) {
		if (area == null || fieldWorker == null) {
			return null;
		}
		for (Block b : blocks) {
			if (b.area.equals(area) && b.fieldWorker.equalsIgnoreCase(fieldWorker)) {
				return b;
			}
		}
		return null;
	}

	public String nextSocialGroup(ContentResolver r, String location) {
		return next(r, OpenHDS.SocialGroups.CONTENT_ID_URI_BASE, OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID,
				location, socialGroupDigits);
	}

	public String nextIndividual(ContentResolver r, String location) {
		return next(r, OpenHDS.Individuals.CONTENT_ID_URI_BASE, OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID,
				location, individualDigits);
	}

	public String visit(String location, String roundNumber) {
		long round;
		try {
			round = Long.parseLong(roundNumber.trim());
		} catch (Exception e) {
			round = 0;
		}
		return location + pad(round, visitDigits);
	}
}
