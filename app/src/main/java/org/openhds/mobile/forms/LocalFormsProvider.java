package org.openhds.mobile.forms;

import org.openhds.mobile.FormsProviderAPI;
import org.openhds.mobile.FormsProviderAPI.FormsColumns;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;

import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.text.TextUtils;

/**
 * In-app replacement for ODK Collect's forms and instances content providers.
 * Same columns and URI shapes, so the existing OpenHDS code keeps working.
 */
public class LocalFormsProvider extends ContentProvider {

	private static final int FORMS = 1;
	private static final int FORM_ID = 2;
	private static final int INSTANCES = 3;
	private static final int INSTANCE_ID = 4;

	private static final UriMatcher MATCHER = new UriMatcher(UriMatcher.NO_MATCH);
	static {
		MATCHER.addURI(FormsProviderAPI.AUTHORITY, "forms", FORMS);
		MATCHER.addURI(FormsProviderAPI.AUTHORITY, "forms/#", FORM_ID);
		MATCHER.addURI(InstanceProviderAPI.AUTHORITY, "instances", INSTANCES);
		MATCHER.addURI(InstanceProviderAPI.AUTHORITY, "instances/#", INSTANCE_ID);
	}

	private FormsDatabaseHelper helper;

	@Override
	public boolean onCreate() {
		helper = new FormsDatabaseHelper(getContext());
		return true;
	}

	private static String table(int match) {
		switch (match) {
		case FORMS:
		case FORM_ID:
			return FormsDatabaseHelper.FORMS_TABLE;
		case INSTANCES:
		case INSTANCE_ID:
			return FormsDatabaseHelper.INSTANCES_TABLE;
		default:
			throw new IllegalArgumentException("Unknown URI");
		}
	}

	private static String withId(Uri uri, int match, String selection) {
		if (match == FORM_ID || match == INSTANCE_ID) {
			String idClause = "_id=" + ContentUris.parseId(uri);
			return TextUtils.isEmpty(selection) ? idClause : idClause + " AND (" + selection + ")";
		}
		return selection;
	}

	@Override
	public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
			String sortOrder) {
		int match = MATCHER.match(uri);
		Cursor c = helper.getReadableDatabase().query(table(match), projection,
				withId(uri, match, selection), selectionArgs, null, null, sortOrder);
		c.setNotificationUri(getContext().getContentResolver(), uri);
		return c;
	}

	@Override
	public String getType(Uri uri) {
		switch (MATCHER.match(uri)) {
		case FORMS:
			return FormsColumns.CONTENT_TYPE;
		case FORM_ID:
			return FormsColumns.CONTENT_ITEM_TYPE;
		case INSTANCES:
			return InstanceColumns.CONTENT_TYPE;
		case INSTANCE_ID:
			return InstanceColumns.CONTENT_ITEM_TYPE;
		default:
			return null;
		}
	}

	@Override
	public Uri insert(Uri uri, ContentValues values) {
		int match = MATCHER.match(uri);
		ContentValues v = values == null ? new ContentValues() : new ContentValues(values);
		long now = System.currentTimeMillis();
		Uri base;
		if (match == INSTANCES) {
			if (!v.containsKey(InstanceColumns.STATUS)) {
				v.put(InstanceColumns.STATUS, InstanceProviderAPI.STATUS_INCOMPLETE);
			}
			if (!v.containsKey(InstanceColumns.LAST_STATUS_CHANGE_DATE)) {
				v.put(InstanceColumns.LAST_STATUS_CHANGE_DATE, now);
			}
			if (!v.containsKey(InstanceColumns.DISPLAY_NAME)) {
				v.put(InstanceColumns.DISPLAY_NAME, v.getAsString(InstanceColumns.JR_FORM_ID));
			}
			base = InstanceColumns.CONTENT_URI;
		} else if (match == FORMS) {
			if (!v.containsKey(FormsColumns.DATE)) {
				v.put(FormsColumns.DATE, now);
			}
			base = FormsColumns.CONTENT_URI;
		} else {
			throw new IllegalArgumentException("Cannot insert into " + uri);
		}
		SQLiteDatabase db = helper.getWritableDatabase();
		long id = db.insert(table(match), null, v);
		if (id < 0) {
			return null;
		}
		Uri result = ContentUris.withAppendedId(base, id);
		getContext().getContentResolver().notifyChange(result, null);
		return result;
	}

	@Override
	public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
		int match = MATCHER.match(uri);
		ContentValues v = new ContentValues(values);
		if ((match == INSTANCES || match == INSTANCE_ID) && v.containsKey(InstanceColumns.STATUS)
				&& !v.containsKey(InstanceColumns.LAST_STATUS_CHANGE_DATE)) {
			v.put(InstanceColumns.LAST_STATUS_CHANGE_DATE, System.currentTimeMillis());
		}
		int count = helper.getWritableDatabase().update(table(match), v,
				withId(uri, match, selection), selectionArgs);
		getContext().getContentResolver().notifyChange(uri, null);
		return count;
	}

	@Override
	public int delete(Uri uri, String selection, String[] selectionArgs) {
		int match = MATCHER.match(uri);
		int count = helper.getWritableDatabase().delete(table(match),
				withId(uri, match, selection), selectionArgs);
		getContext().getContentResolver().notifyChange(uri, null);
		return count;
	}
}
