package org.openhds.mobile.utilities;

import java.util.Locale;

import org.openhds.mobile.R;
import org.openhds.mobile.database.queries.Converter;
import org.openhds.mobile.database.queries.Queries;
import org.openhds.mobile.model.Location;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;

import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

/**
 * House QR codes: the label on the door holds the house's location ID (as
 * printed by the LocationQrgenerator tool, e.g. "TEB000071"). Scanning it
 * opens that house on the tablet.
 */
public final class HouseQr {

	public static final int REQUEST_CODE = 0x0000c0df;

	private HouseQr() {
	}

	public static void scan(Activity a) {
		IntentIntegrator i = new IntentIntegrator(a);
		i.setRequestCode(REQUEST_CODE);
		i.setPrompt(a.getString(R.string.house_qr_prompt));
		i.setDesiredBarcodeFormats(IntentIntegrator.QR_CODE);
		i.setBeepEnabled(true);
		i.setOrientationLocked(false);
		i.initiateScan();
	}

	/** The location ID read from the scan, or null when cancelled. */
	public static String result(int resultCode, Intent data) {
		IntentResult r = IntentIntegrator.parseActivityResult(resultCode, data);
		if (r == null || r.getContents() == null) {
			return null;
		}
		return extIdFrom(r.getContents());
	}

	/**
	 * The location ID in a QR text. Plain IDs are used as they are; for a link
	 * or "key=value" text the last value is used, so labels that hold a web
	 * address ending in the ID also work.
	 */
	static String extIdFrom(String text) {
		String t = text.trim();
		int q = t.indexOf("extId=");
		if (q >= 0) {
			t = t.substring(q + 6);
			int amp = t.indexOf('&');
			if (amp >= 0) {
				t = t.substring(0, amp);
			}
		} else if (t.contains("/")) {
			while (t.endsWith("/")) {
				t = t.substring(0, t.length() - 1);
			}
			t = t.substring(t.lastIndexOf('/') + 1);
		}
		int eq = t.lastIndexOf('=');
		if (eq >= 0 && eq < t.length() - 1) {
			t = t.substring(eq + 1);
		}
		return t.trim();
	}

	/** The house on this tablet with that ID (also tried in capitals), or null. */
	public static Location find(ContentResolver resolver, String extId) {
		if (extId == null || extId.length() == 0) {
			return null;
		}
		Location l = lookup(resolver, extId);
		if (l == null) {
			String upper = extId.toUpperCase(Locale.US);
			if (!upper.equals(extId)) {
				l = lookup(resolver, upper);
			}
		}
		return l;
	}

	private static Location lookup(ContentResolver resolver, String extId) {
		Cursor c = Queries.getLocationByExtId(resolver, extId);
		if (c == null) {
			return null;
		}
		try {
			if (c.getCount() == 0) {
				return null;
			}
			Location l = Converter.toLocation(c);
			return l == null || l.getExtId() == null || l.getExtId().length() == 0 ? null : l;
		} finally {
			try {
				c.close();
			} catch (RuntimeException e) {
				// Converter may already have closed it
			}
		}
	}
}
