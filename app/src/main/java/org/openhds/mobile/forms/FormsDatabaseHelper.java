package org.openhds.mobile.forms;

import org.openhds.mobile.FormsProviderAPI.FormsColumns;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/** SQLite store for installed forms and collected form data (replaces ODK Collect's databases). */
public class FormsDatabaseHelper extends SQLiteOpenHelper {

	public static final String DATABASE_NAME = "openhds_forms.db";
	private static final int DATABASE_VERSION = 2;

	public static final String FORMS_TABLE = "forms";
	public static final String INSTANCES_TABLE = "instances";

	/** Full XML of the filled-in form, kept in SQLite alongside the file. */
	public static final String INSTANCE_XML = "instanceXml";
	/** Time the instance was last sent to the server (ms), or null. */
	public static final String SUBMITTED_DATE = "submittedDate";
	/** Last upload error message, or null. */
	public static final String LAST_ERROR = "lastError";
	/** Return-to-field id on the web app, the data manager's note, and the fields to check. */
	public static final String RETURNED_ID = "returnedId";
	public static final String RETURNED_NOTE = "returnedNote";
	public static final String RETURNED_FIELDS = "returnedFields";

	public FormsDatabaseHelper(Context context) {
		super(context, DATABASE_NAME, null, DATABASE_VERSION);
	}

	@Override
	public void onCreate(SQLiteDatabase db) {
		db.execSQL("CREATE TABLE " + FORMS_TABLE + " ("
				+ FormsColumns._ID + " INTEGER PRIMARY KEY, "
				+ FormsColumns.DISPLAY_NAME + " TEXT NOT NULL, "
				+ FormsColumns.DESCRIPTION + " TEXT, "
				+ FormsColumns.JR_FORM_ID + " TEXT NOT NULL UNIQUE, "
				+ FormsColumns.JR_VERSION + " TEXT, "
				+ FormsColumns.FORM_FILE_PATH + " TEXT NOT NULL, "
				+ FormsColumns.SUBMISSION_URI + " TEXT, "
				+ FormsColumns.MD5_HASH + " TEXT, "
				+ FormsColumns.DATE + " INTEGER, "
				+ FormsColumns.LANGUAGE + " TEXT)");
		db.execSQL("CREATE TABLE " + INSTANCES_TABLE + " ("
				+ InstanceColumns._ID + " INTEGER PRIMARY KEY, "
				+ InstanceColumns.DISPLAY_NAME + " TEXT NOT NULL, "
				+ InstanceColumns.SUBMISSION_URI + " TEXT, "
				+ InstanceColumns.CAN_EDIT_WHEN_COMPLETE + " TEXT, "
				+ InstanceColumns.INSTANCE_FILE_PATH + " TEXT NOT NULL, "
				+ InstanceColumns.JR_FORM_ID + " TEXT NOT NULL, "
				+ InstanceColumns.JR_VERSION + " TEXT, "
				+ InstanceColumns.STATUS + " TEXT NOT NULL, "
				+ InstanceColumns.LAST_STATUS_CHANGE_DATE + " INTEGER NOT NULL, "
				+ InstanceColumns.DISPLAY_SUBTEXT + " TEXT, "
				+ InstanceColumns.DELETED_DATE + " INTEGER, "
				+ INSTANCE_XML + " TEXT, "
				+ SUBMITTED_DATE + " INTEGER, "
				+ LAST_ERROR + " TEXT, "
				+ RETURNED_ID + " INTEGER, "
				+ RETURNED_NOTE + " TEXT, "
				+ RETURNED_FIELDS + " TEXT)");
	}

	@Override
	public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
		if (oldVersion < 2) {
			db.execSQL("ALTER TABLE " + INSTANCES_TABLE + " ADD COLUMN " + RETURNED_ID + " INTEGER");
			db.execSQL("ALTER TABLE " + INSTANCES_TABLE + " ADD COLUMN " + RETURNED_NOTE + " TEXT");
			db.execSQL("ALTER TABLE " + INSTANCES_TABLE + " ADD COLUMN " + RETURNED_FIELDS + " TEXT");
		}
	}
}
