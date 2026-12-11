package org.openhds.mobile.utilities;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import org.openhds.mobile.R;
import org.openhds.mobile.forms.FormStorage;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.core.content.FileProvider;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

/**
 * Encrypted, incremental backups of the data collected on this tablet.
 *
 * Each backup is a Share data file (see {@link DataTransfer}) locked with the
 * tablet's backup password. The first backup, and one every 7 days, is full;
 * the others only hold forms and records collected or changed since the
 * previous backup. Backups go to Documents/OpenHDS Backups, which stays when
 * the app is removed and can be copied to a computer over USB.
 *
 * To restore, import the newest full backup and then each newer backup in
 * Share data. Import only adds what is missing, so the order is not critical.
 */
public final class Backup {

	public static final String FOLDER = "OpenHDS Backups";
	private static final String PREFIX = "openhds-backup-";
	private static final String PREFS = "openhds_backup";
	private static final String KEY_PASSWORD = "password";
	private static final String KEY_LAST = "last_time";
	private static final String KEY_LAST_FULL = "last_full_time";
	private static final String KEY_COLLECTOR = "collector";
	private static final long FULL_EVERY = TimeUnit.DAYS.toMillis(7);
	private static final String WORK_NAME = "openhds-auto-backup";
	private static final Object LOCK = new Object();

	private Backup() {
	}

	/** A backup file on the tablet. */
	public static class Item {
		public final String name;
		public final long size;
		public final long time;
		public final Uri uri;

		Item(String name, long size, long time, Uri uri) {
			this.name = name;
			this.size = size;
			this.time = time;
			this.uri = uri;
		}

		public boolean isFull() {
			return name.contains("-full");
		}
	}

	/** What one backup run did. */
	public static class Outcome {
		/** null when there was nothing new to back up */
		public Item item;
		public boolean full;
		public int forms, records;
	}

	public static class NoPasswordException extends IOException {
		private static final long serialVersionUID = 1L;

		NoPasswordException() {
			super("no backup password");
		}
	}

	// ---- Settings ----

	private static SharedPreferences prefs(Context c) {
		return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
	}

	public static String password(Context c) {
		String p = prefs(c).getString(KEY_PASSWORD, null);
		return p == null || p.length() == 0 ? null : p;
	}

	public static void setPassword(Context c, String password) {
		prefs(c).edit().putString(KEY_PASSWORD, password).commit();
	}

	/** The field worker using the tablet, used in backup file names. */
	public static void setCollector(Context c, String extId) {
		if (extId != null) {
			prefs(c).edit().putString(KEY_COLLECTOR, extId).commit();
		}
	}

	public static long lastBackupTime(Context c) {
		return prefs(c).getLong(KEY_LAST, 0);
	}

	/** Runs a backup about every 12 hours (twice a day), also after a restart. */
	public static void schedule(Context c) {
		try {
			PeriodicWorkRequest req = new PeriodicWorkRequest.Builder(BackupWorker.class, 12, TimeUnit.HOURS).build();
			WorkManager.getInstance(c.getApplicationContext()).enqueueUniquePeriodicWork(WORK_NAME,
					ExistingPeriodicWorkPolicy.KEEP, req);
		} catch (RuntimeException e) {
			// WorkManager not available: manual backups still work
		}
	}

	// ---- Making a backup ----

	public static Outcome run(Context context) throws Exception {
		Context c = context.getApplicationContext();
		synchronized (LOCK) {
			String pw = password(c);
			if (pw == null) {
				throw new NoPasswordException();
			}
			FormStorage.init(c);
			SharedPreferences sp = prefs(c);
			long now = System.currentTimeMillis();
			long last = sp.getLong(KEY_LAST, 0);
			long lastFull = sp.getLong(KEY_LAST_FULL, 0);
			boolean haveFull = false;
			for (Item i : list(c)) {
				haveFull |= i.isFull();
			}
			// A full backup when there is none on the tablet (first time, or deleted), and once a week.
			boolean full = last == 0 || !haveFull || now - lastFull >= FULL_EVERY;

			File dir = new File(c.getCacheDir(), "backup");
			dir.mkdirs();
			File tmp = new File(dir, "backup.tmp");
			Outcome out = new Outcome();
			out.full = full;
			try {
				DataTransfer.Result res = DataTransfer.export(c.getContentResolver(), tmp, pw.toCharArray(),
						c.getString(R.string.backup_readme), new DataTransfer.Progress() {
							public void step(String what) {
							}
						}, full ? 0 : last);
				out.forms = res.instances;
				out.records = res.totalRecords();
				if (!full && out.forms == 0 && out.records == 0) {
					return out; // nothing new: no empty files
				}
				String collector = sp.getString(KEY_COLLECTOR, null);
				String name = PREFIX + (collector == null ? "" : safe(collector) + "-")
						+ new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date(now))
						+ (full ? "-full" : "-inc") + ".zip";
				out.item = save(c, tmp, name);
				SharedPreferences.Editor e = sp.edit().putLong(KEY_LAST, now);
				if (full) {
					e.putLong(KEY_LAST_FULL, now);
				}
				e.commit();
				return out;
			} finally {
				tmp.delete();
			}
		}
	}

	private static String safe(String s) {
		return s.replaceAll("[^A-Za-z0-9_-]", "_");
	}

	// ---- Storage ----

	/** Documents/OpenHDS Backups (shared storage), or the app's own folder if that can't be written. */
	private static File legacyDir(Context c) {
		File docs = Environment.getExternalStoragePublicDirectory(
				Build.VERSION.SDK_INT >= 19 ? Environment.DIRECTORY_DOCUMENTS : "Documents");
		File dir = new File(docs, FOLDER);
		dir.mkdirs();
		if (dir.isDirectory() && dir.canWrite()) {
			return dir;
		}
		return appDir(c);
	}

	private static File appDir(Context c) {
		File base = c.getExternalFilesDir(null);
		File dir = new File(base == null ? c.getFilesDir() : base, "backups");
		dir.mkdirs();
		return dir;
	}

	private static Item save(Context c, File tmp, String name) throws IOException {
		if (Build.VERSION.SDK_INT >= 29) {
			ContentResolver r = c.getContentResolver();
			ContentValues v = new ContentValues();
			v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
			v.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
			v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/" + FOLDER);
			v.put(MediaStore.MediaColumns.IS_PENDING, 1);
			Uri uri = r.insert(MediaStore.Files.getContentUri("external"), v);
			if (uri == null) {
				throw new IOException("could not create " + name);
			}
			try {
				OutputStream os = r.openOutputStream(uri);
				copy(tmp, os);
			} catch (IOException e) {
				r.delete(uri, null, null);
				throw e;
			}
			v.clear();
			v.put(MediaStore.MediaColumns.IS_PENDING, 0);
			r.update(uri, v, null, null);
			return new Item(name, tmp.length(), System.currentTimeMillis(), uri);
		}
		File dir = legacyDir(c);
		File f = new File(dir, name);
		copy(tmp, new FileOutputStream(f));
		MediaScannerConnection.scanFile(c, new String[] { f.getAbsolutePath() }, null, null);
		return new Item(name, f.length(), f.lastModified(), fileUri(c, f));
	}

	private static Uri fileUri(Context c, File f) {
		try {
			return FileProvider.getUriForFile(c, c.getPackageName() + ".fileprovider", f);
		} catch (IllegalArgumentException e) {
			return Uri.fromFile(f);
		}
	}

	private static void copy(File from, OutputStream os) throws IOException {
		InputStream in = new FileInputStream(from);
		try {
			byte[] buf = new byte[16 * 1024];
			int n;
			while ((n = in.read(buf)) > 0) {
				os.write(buf, 0, n);
			}
		} finally {
			in.close();
			os.close();
		}
	}

	/** Backups on this tablet, newest first. */
	public static List<Item> list(Context context) {
		Context c = context.getApplicationContext();
		List<Item> items = new ArrayList<Item>();
		if (Build.VERSION.SDK_INT >= 29) {
			Uri files = MediaStore.Files.getContentUri("external");
			Cursor cur = null;
			try {
				cur = c.getContentResolver().query(files,
						new String[] { MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
								MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED },
						MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?",
						new String[] { Environment.DIRECTORY_DOCUMENTS + "/" + FOLDER + "/", PREFIX + "%" }, null);
				while (cur != null && cur.moveToNext()) {
					items.add(new Item(cur.getString(1), cur.getLong(2), cur.getLong(3) * 1000,
							ContentUris.withAppendedId(files, cur.getLong(0))));
				}
			} catch (RuntimeException e) {
				// fall through: nothing listed
			} finally {
				if (cur != null) {
					cur.close();
				}
			}
		} else {
			List<File> all = new ArrayList<File>();
			for (File dir : new File[] { legacyDir(c), appDir(c) }) {
				File[] fs = dir.listFiles();
				if (fs != null) {
					all.addAll(Arrays.asList(fs));
				}
			}
			for (File f : all) {
				if (f.isFile() && f.getName().startsWith(PREFIX)) {
					items.add(new Item(f.getName(), f.length(), f.lastModified(), fileUri(c, f)));
				}
			}
		}
		// The time is in the name, so sorting by name puts them in order.
		Collections.sort(items, new Comparator<Item>() {
			public int compare(Item a, Item b) {
				return stamp(b.name).compareTo(stamp(a.name));
			}
		});
		return items;
	}

	private static String stamp(String name) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{8}-\\d{4})").matcher(name);
		return m.find() ? m.group(1) : name;
	}
}
