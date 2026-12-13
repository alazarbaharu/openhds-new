package org.openhds.mobile.utilities;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.LruCache;

/**
 * An offline map file in the MBTiles format (raster tiles in SQLite), for
 * example made with QGIS "Generate XYZ tiles (MBTiles)" from satellite or
 * OpenStreetMap images of the site's villages. Files are kept in the app's
 * maps folder (Android/data/org.openhds.mobile/files/maps), where they can
 * also be copied over USB.
 */
public final class MbTiles {

	private final SQLiteDatabase db;
	public final String name;
	public final int minZoom, maxZoom;
	/** west, south, east, north, or null when the file does not say */
	public final double[] bounds;
	private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
		@Override
		protected int sizeOf(String key, Bitmap b) {
			return b.getByteCount();
		}
	};

	private MbTiles(File f) {
		db = SQLiteDatabase.openDatabase(f.getAbsolutePath(), null,
				SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
		String n = meta("name");
		name = n != null ? n : f.getName();
		int lo = 0, hi = 0;
		Cursor c = db.rawQuery("SELECT MIN(zoom_level), MAX(zoom_level) FROM tiles", null);
		try {
			if (c.moveToFirst()) {
				lo = c.getInt(0);
				hi = c.getInt(1);
			}
		} finally {
			c.close();
		}
		minZoom = lo;
		maxZoom = hi;
		double[] b = null;
		String bs = meta("bounds");
		if (bs != null) {
			String[] p = bs.split(",");
			if (p.length == 4) {
				try {
					b = new double[] { Double.parseDouble(p[0].trim()), Double.parseDouble(p[1].trim()),
							Double.parseDouble(p[2].trim()), Double.parseDouble(p[3].trim()) };
				} catch (NumberFormatException e) {
					b = null;
				}
			}
		}
		bounds = b;
	}

	public static MbTiles open(File f) {
		try {
			return new MbTiles(f);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private String meta(String key) {
		try {
			Cursor c = db.rawQuery("SELECT value FROM metadata WHERE name=?", new String[] { key });
			try {
				return c.moveToFirst() ? c.getString(0) : null;
			} finally {
				c.close();
			}
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** The tile in XYZ numbering (y from the top), or null. */
	public Bitmap tile(int z, int x, int y) {
		String key = z + "/" + x + "/" + y;
		Bitmap b = cache.get(key);
		if (b != null) {
			return b;
		}
		int tmsY = (1 << z) - 1 - y; // MBTiles rows count from the bottom
		Cursor c = db.rawQuery("SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=?",
				new String[] { String.valueOf(z), String.valueOf(x), String.valueOf(tmsY) });
		try {
			if (c.moveToFirst()) {
				byte[] data = c.getBlob(0);
				b = BitmapFactory.decodeByteArray(data, 0, data.length);
			}
		} catch (RuntimeException e) {
			b = null;
		} finally {
			c.close();
		}
		if (b != null) {
			cache.put(key, b);
		}
		return b;
	}

	public void close() {
		cache.evictAll();
		db.close();
	}

	// ---- The maps folder ----

	public static File folder(Context c) {
		File base = c.getExternalFilesDir(null);
		File dir = new File(base == null ? c.getFilesDir() : base, "maps");
		dir.mkdirs();
		return dir;
	}

	public static List<File> files(Context c) {
		List<File> out = new ArrayList<File>();
		File[] all = folder(c).listFiles();
		if (all != null) {
			for (File f : all) {
				if (f.getName().toLowerCase(java.util.Locale.US).endsWith(".mbtiles")) {
					out.add(f);
				}
			}
		}
		return out;
	}

	/** Copies a chosen file into the maps folder. Background thread. Returns the new file. */
	public static File importFile(Context c, Uri uri, String displayName) throws Exception {
		String name = displayName == null || displayName.trim().length() == 0 ? "map.mbtiles" : displayName.trim();
		name = name.replaceAll("[^A-Za-z0-9._ -]", "_");
		if (!name.toLowerCase(java.util.Locale.US).endsWith(".mbtiles")) {
			name += ".mbtiles";
		}
		File target = new File(folder(c), name);
		File tmp = new File(folder(c), name + ".part");
		InputStream in = c.getContentResolver().openInputStream(uri);
		if (in == null) {
			throw new java.io.IOException("Cannot read the file");
		}
		OutputStream out = new FileOutputStream(tmp);
		try {
			byte[] b = new byte[65536];
			int n;
			while ((n = in.read(b)) != -1) {
				out.write(b, 0, n);
			}
		} finally {
			out.close();
			in.close();
		}
		MbTiles check = open(tmp);
		if (check == null || check.maxZoom == 0) {
			if (check != null) {
				check.close();
			}
			tmp.delete();
			throw new java.io.IOException("not an MBTiles map file");
		}
		check.close();
		if (target.exists()) {
			target.delete();
		}
		if (!tmp.renameTo(target)) {
			throw new java.io.IOException("Cannot save the map file");
		}
		return target;
	}
}
