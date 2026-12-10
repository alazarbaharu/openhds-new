package org.openhds.mobile.utilities;

import java.util.Locale;

import org.openhds.mobile.R;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/** Opens a location in the tablet's map app, either to show it or to get directions. */
public class MapNavigation {

	private static final String GOOGLE_MAPS = "com.google.android.apps.maps";

	/** Turn-by-turn directions (walking) in Google Maps, or any map app as a fallback. */
	public static void navigate(Context c, double lat, double lon, String label) {
		String latLon = coords(lat, lon);
		Intent google = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + latLon + "&mode=w"));
		google.setPackage(GOOGLE_MAPS);
		if (start(c, google)) {
			return;
		}
		// Any app that understands map links (OsmAnd, Maps.me, Organic Maps, a browser...).
		Intent dir = new Intent(Intent.ACTION_VIEW,
				Uri.parse("https://www.google.com/maps/dir/?api=1&travelmode=walking&destination=" + latLon));
		if (start(c, geo(lat, lon, label)) || start(c, dir)) {
			return;
		}
		Toast.makeText(c, R.string.no_map_app, Toast.LENGTH_LONG).show();
	}

	/** Shows a pin at the location. */
	public static void showOnMap(Context c, double lat, double lon, String label) {
		if (!start(c, geo(lat, lon, label))) {
			Toast.makeText(c, R.string.no_map_app, Toast.LENGTH_LONG).show();
		}
	}

	static Intent geo(double lat, double lon, String label) {
		String latLon = coords(lat, lon);
		String q = latLon;
		if (label != null && label.trim().length() > 0) {
			q += "(" + Uri.encode(label.trim()) + ")";
		}
		return new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + latLon + "?q=" + q));
	}

	static String coords(double lat, double lon) {
		return String.format(Locale.US, "%.7f,%.7f", lat, lon);
	}

	private static boolean start(Context c, Intent i) {
		if (!(c instanceof android.app.Activity)) {
			i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		}
		try {
			c.startActivity(i);
			return true;
		} catch (ActivityNotFoundException e) {
			return false;
		}
	}

	/** N, NE, E... for a bearing in degrees, using translated names. */
	public static String compassPoint(Context c, float bearing) {
		String[] names = c.getResources().getStringArray(R.array.compass_points);
		float b = (bearing % 360 + 360) % 360;
		int i = Math.round(b / 45f) % 8;
		return names[i];
	}
}
