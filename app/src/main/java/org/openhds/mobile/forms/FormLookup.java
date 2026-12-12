package org.openhds.mobile.forms;

import org.openhds.mobile.FormsProviderAPI;

import android.content.ContentResolver;
import android.database.Cursor;

/**
 * Finds the blank form for an event. Events name their form by a prefix
 * (for example LOCATION for location_registration), so a plain prefix match
 * could also pick location_correction. Correction forms are only used when
 * asked for by name, and an exact name, then the shortest name, wins.
 */
public final class FormLookup {

	private FormLookup() {
	}

	/** SQL that keeps correction forms out unless the name asks for one. */
	public static String excludeCorrections(String column, String name) {
		if (name != null && name.toLowerCase(java.util.Locale.US).contains("correction")) {
			return "";
		}
		return " AND lower(" + column + ") NOT LIKE '%correction%'";
	}

	/** Columns jrFormId and formFilePath of the form to open for {@code name}, best match first. */
	public static Cursor find(ContentResolver resolver, String name) {
		String col = FormsProviderAPI.FormsColumns.JR_FORM_ID;
		return resolver.query(FormsProviderAPI.FormsColumns.CONTENT_URI,
				new String[] { col, FormsProviderAPI.FormsColumns.FORM_FILE_PATH },
				col + " LIKE ?" + excludeCorrections(col, name), new String[] { name + "%" },
				"CASE WHEN lower(" + col + ") = lower('" + name.replace("'", "''") + "') THEN 0 ELSE 1 END, length("
						+ col + ")");
	}
}
