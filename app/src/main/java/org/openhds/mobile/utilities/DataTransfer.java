package org.openhds.mobile.utilities;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

import org.openhds.mobile.FormsProviderAPI.FormsColumns;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.forms.FormStorage;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.util.JsonReader;
import android.util.JsonToken;
import android.util.JsonWriter;

/**
 * Copies all data on the tablet into one password-protected file and merges
 * such a file into another tablet.
 *
 * The file is an ordinary .zip (so Bluetooth and Quick Share accept it) holding
 * a short README and openhds-data.enc. That entry is "OHDS1", a 16-byte salt, a
 * 16-byte IV and then an AES-256/CBC encrypted zip with the OpenHDS tables,
 * collected forms (rows and files) and blank forms.
 *
 * Import only adds what the receiving tablet does not have yet; it never
 * changes or deletes existing records.
 */
public class DataTransfer {

	public static final String DATA_ENTRY = "openhds-data.enc";
	private static final String MAGIC = "OHDS1";
	private static final String CHECK_ENTRY = "check.txt";
	private static final String CHECK_TEXT = "OPENHDS-DATA";
	private static final int ITERATIONS = 10000;

	public interface Progress {
		void step(String what);
	}

	/** One OpenHDS table and the columns that identify a record in it (null = all columns). */
	static class Table {
		final String name;
		final Uri uri;
		final String[] key;

		Table(String name, Uri uri, String... key) {
			this.name = name;
			this.uri = uri;
			this.key = key.length == 0 ? null : key;
		}
	}

	static final Table[] TABLES = {
			new Table(OpenHDS.HierarchyLevels.TABLE_NAME, OpenHDS.HierarchyLevels.CONTENT_ID_URI_BASE,
					OpenHDS.HierarchyLevels.COLUMN_LEVEL_NAME),
			new Table(OpenHDS.HierarchyItems.TABLE_NAME, OpenHDS.HierarchyItems.CONTENT_ID_URI_BASE,
					OpenHDS.HierarchyItems.COLUMN_HIERARCHY_EXTID),
			new Table(OpenHDS.Rounds.TABLE_NAME, OpenHDS.Rounds.CONTENT_ID_URI_BASE, OpenHDS.Rounds.COLUMN_ROUND_NUMBER),
			new Table(OpenHDS.FieldWorkers.TABLE_NAME, OpenHDS.FieldWorkers.CONTENT_ID_URI_BASE,
					OpenHDS.FieldWorkers.COLUMN_FIELDWORKER_EXTID),
			new Table(OpenHDS.Locations.TABLE_NAME, OpenHDS.Locations.CONTENT_ID_URI_BASE,
					OpenHDS.Locations.COLUMN_LOCATION_EXTID),
			new Table(OpenHDS.Individuals.TABLE_NAME, OpenHDS.Individuals.CONTENT_ID_URI_BASE,
					OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID),
			new Table(OpenHDS.SocialGroups.TABLE_NAME, OpenHDS.SocialGroups.CONTENT_ID_URI_BASE,
					OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID),
			new Table(OpenHDS.IndividualGroups.TABLE_NAME, OpenHDS.IndividualGroups.CONTENT_ID_URI_BASE,
					OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID, OpenHDS.IndividualGroups.COLUMN_SOCIALGROUPUUID),
			new Table(OpenHDS.Relationships.TABLE_NAME, OpenHDS.Relationships.CONTENT_ID_URI_BASE),
			new Table(OpenHDS.Visits.TABLE_NAME, OpenHDS.Visits.CONTENT_ID_URI_BASE, OpenHDS.Visits.COLUMN_VISIT_EXTID),
			new Table(OpenHDS.Forms.TABLE_NAME, OpenHDS.Forms.CONTENT_ID_URI_BASE),
			new Table(OpenHDS.Settings.TABLE_NAME, OpenHDS.Settings.CONTENT_ID_URI_BASE,
					OpenHDS.Settings.COLUMN_SETTINGS_NAME), };

	/** What an export or import did. */
	public static class Result {
		public final Map<String, int[]> tables = new LinkedHashMap<String, int[]>();
		public int instances, instancesSkipped, blankForms;
		public String deviceTime;

		int[] counter(String table) {
			int[] c = tables.get(table);
			if (c == null) {
				c = new int[2];
				tables.put(table, c);
			}
			return c;
		}

		public int totalRecords() {
			int n = 0;
			for (int[] c : tables.values()) {
				n += c[0];
			}
			return n;
		}

		public int totalSkipped() {
			int n = 0;
			for (int[] c : tables.values()) {
				n += c[1];
			}
			return n;
		}
	}

	public static class WrongPasswordException extends IOException {
		private static final long serialVersionUID = 1L;

		WrongPasswordException() {
			super("wrong password");
		}
	}

	// ---- Export ----

	public static Result export(ContentResolver r, File out, char[] password, String readme, Progress p)
			throws IOException, GeneralSecurityException {
		Result res = new Result();
		byte[] salt = new byte[16];
		byte[] iv = new byte[16];
		SecureRandom rnd = new SecureRandom();
		rnd.nextBytes(salt);
		rnd.nextBytes(iv);
		Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
		cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), new IvParameterSpec(iv));

		ZipOutputStream outer = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)));
		try {
			outer.putNextEntry(new ZipEntry("README.txt"));
			outer.write(readme.getBytes("UTF-8"));
			outer.closeEntry();

			outer.putNextEntry(new ZipEntry(DATA_ENTRY));
			outer.write(MAGIC.getBytes("US-ASCII"));
			outer.write(salt);
			outer.write(iv);
			CipherOutputStream cos = new CipherOutputStream(new KeepOpenOutput(outer), cipher);
			ZipOutputStream inner = new ZipOutputStream(cos);

			inner.putNextEntry(new ZipEntry(CHECK_ENTRY));
			inner.write(CHECK_TEXT.getBytes("UTF-8"));
			inner.closeEntry();

			// Files first, so import can place them before it adds the rows that point to them.
			p.step("files");
			Set<String> written = new HashSet<String>();
			for (String path : column(r, InstanceColumns.CONTENT_URI, InstanceColumns.INSTANCE_FILE_PATH)) {
				File f = path == null ? null : new File(path);
				if (f == null || !f.isFile()) {
					continue;
				}
				String rel = relOf(path);
				int slash = rel.lastIndexOf('/');
				if (slash < 0) {
					// A form saved straight into the instances folder: only its own file.
					if (written.add(rel)) {
						addFile(inner, "instances/" + rel, f);
					}
					continue;
				}
				// One folder per form: take its attachments too.
				File[] files = f.getParentFile().listFiles();
				for (File file : files == null ? new File[0] : files) {
					String entry = rel.substring(0, slash + 1) + file.getName();
					if (file.isFile() && written.add(entry)) {
						addFile(inner, "instances/" + entry, file);
					}
				}
			}
			Set<String> writtenForms = new HashSet<String>();
			for (String path : column(r, FormsColumns.CONTENT_URI, FormsColumns.FORM_FILE_PATH)) {
				File f = path == null ? null : new File(path);
				if (f != null && f.isFile() && writtenForms.add(f.getName())) {
					addFile(inner, "forms/" + f.getName(), f);
				}
			}

			p.step("forms");
			inner.putNextEntry(new ZipEntry("instances.json"));
			res.instances = writeRows(r, InstanceColumns.CONTENT_URI, inner, true);
			inner.closeEntry();
			inner.putNextEntry(new ZipEntry("blankforms.json"));
			res.blankForms = writeRows(r, FormsColumns.CONTENT_URI, inner, false);
			inner.closeEntry();

			for (Table t : TABLES) {
				p.step(t.name);
				inner.putNextEntry(new ZipEntry("tables/" + t.name + ".json"));
				res.counter(t.name)[0] = writeRows(r, t.uri, inner, false);
				inner.closeEntry();
			}
			inner.finish();
			cos.close();
			outer.closeEntry();
		} finally {
			outer.close();
		}
		return res;
	}

	private static List<String> column(ContentResolver r, Uri uri, String col) {
		List<String> out = new ArrayList<String>();
		Cursor c = r.query(uri, new String[] { col }, null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					out.add(c.getString(0));
				}
			} finally {
				c.close();
			}
		}
		return out;
	}

	private static void addFile(ZipOutputStream z, String name, File f) throws IOException {
		z.putNextEntry(new ZipEntry(name));
		InputStream in = new FileInputStream(f);
		try {
			copy(in, z);
		} finally {
			in.close();
		}
		z.closeEntry();
	}

	/** Where an instance file sits relative to the instances folder; the same on every tablet. */
	static String relOf(String path) {
		File f = new File(path);
		String root = canonical(FormStorage.instancesDir()) + "/";
		String abs = canonical(f);
		if (abs.startsWith(root)) {
			return abs.substring(root.length());
		}
		File parent = f.getParentFile();
		return "external/" + (parent == null ? "" : parent.getName() + "/") + f.getName();
	}

	private static String canonical(File f) {
		try {
			return f.getCanonicalPath();
		} catch (IOException e) {
			return f.getAbsolutePath();
		}
	}

	private static final String REL = "_rel";

	private static int writeRows(ContentResolver r, Uri uri, OutputStream out, boolean withRel) throws IOException {
		JsonWriter w = new JsonWriter(new OutputStreamWriter(new KeepOpenOutput(out), "UTF-8"));
		int n = 0;
		w.beginArray();
		Cursor c = r.query(uri, null, null, null, null);
		if (c != null) {
			try {
				String[] cols = c.getColumnNames();
				while (c.moveToNext()) {
					w.beginObject();
					for (int i = 0; i < cols.length; i++) {
						// fullname is computed by the provider, not stored.
						if ("_id".equals(cols[i]) || OpenHDS.Individuals.COLUMN_INDIVIDUAL_FULLNAME.equals(cols[i])) {
							continue;
						}
						w.name(cols[i]);
						if (c.isNull(i)) {
							w.nullValue();
						} else {
							w.value(c.getString(i));
						}
					}
					if (withRel) {
						int pi = c.getColumnIndex(InstanceColumns.INSTANCE_FILE_PATH);
						if (pi >= 0 && !c.isNull(pi)) {
							w.name(REL).value(relOf(c.getString(pi)));
						}
					}
					w.endObject();
					n++;
				}
			} finally {
				c.close();
			}
		}
		w.endArray();
		w.flush();
		w.close();
		return n;
	}

	// ---- Import ----

	public static Result importFile(ContentResolver r, InputStream source, char[] password, Progress p)
			throws IOException, GeneralSecurityException {
		Result res = new Result();
		ZipInputStream outer = new ZipInputStream(new BufferedInputStream(source));
		try {
			ZipEntry e;
			while ((e = outer.getNextEntry()) != null) {
				if (DATA_ENTRY.equals(e.getName())) {
					break;
				}
			}
			if (e == null) {
				throw new IOException("not an OpenHDS data file");
			}
			byte[] magic = new byte[MAGIC.length()];
			byte[] salt = new byte[16];
			byte[] iv = new byte[16];
			readFully(outer, magic);
			readFully(outer, salt);
			readFully(outer, iv);
			if (!MAGIC.equals(new String(magic, "US-ASCII"))) {
				throw new IOException("not an OpenHDS data file");
			}
			Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
			cipher.init(Cipher.DECRYPT_MODE, key(password, salt), new IvParameterSpec(iv));
			ZipInputStream inner = new ZipInputStream(new CipherInputStream(new KeepOpenInput(outer), cipher));

			ZipEntry first;
			try {
				first = inner.getNextEntry();
			} catch (IOException ex) {
				throw new WrongPasswordException();
			}
			if (first == null || !CHECK_ENTRY.equals(first.getName())) {
				throw new WrongPasswordException();
			}

			Set<String> haveInstances = new HashSet<String>();
			for (String path : column(r, InstanceColumns.CONTENT_URI, InstanceColumns.INSTANCE_FILE_PATH)) {
				if (path != null) {
					haveInstances.add(relOf(path));
				}
			}
			Set<String> haveForms = new HashSet<String>(column(r, FormsColumns.CONTENT_URI, FormsColumns.JR_FORM_ID));
			File instRoot = FormStorage.instancesDir();
			File formRoot = FormStorage.formsDir();

			ZipEntry e2;
			while ((e2 = inner.getNextEntry()) != null) {
				String name = e2.getName();
				if (name.contains("..") || name.endsWith("/")) {
					continue;
				}
				if (name.startsWith("instances/")) {
					File f = new File(instRoot, name.substring("instances/".length()));
					if (!f.exists()) {
						f.getParentFile().mkdirs();
						writeFile(inner, f);
					}
				} else if (name.startsWith("forms/")) {
					File f = new File(formRoot, name.substring("forms/".length()));
					if (!f.exists()) {
						writeFile(inner, f);
					}
				} else if ("instances.json".equals(name)) {
					p.step("forms");
					for (ContentValues v : readRows(inner)) {
						String rel = v.getAsString(REL);
						v.remove(REL);
						if (rel == null || rel.contains("..")) {
							res.instancesSkipped++;
							continue;
						}
						if (haveInstances.contains(rel)) {
							res.instancesSkipped++;
							continue;
						}
						v.put(InstanceColumns.INSTANCE_FILE_PATH, new File(instRoot, rel).getAbsolutePath());
						if (r.insert(InstanceColumns.CONTENT_URI, v) != null) {
							haveInstances.add(rel);
							res.instances++;
						}
					}
				} else if ("blankforms.json".equals(name)) {
					for (ContentValues v : readRows(inner)) {
						String id = v.getAsString(FormsColumns.JR_FORM_ID);
						String path = v.getAsString(FormsColumns.FORM_FILE_PATH);
						if (id == null || path == null || haveForms.contains(id)) {
							continue;
						}
						v.put(FormsColumns.FORM_FILE_PATH, new File(formRoot, new File(path).getName()).getAbsolutePath());
						if (r.insert(FormsColumns.CONTENT_URI, v) != null) {
							haveForms.add(id);
							res.blankForms++;
						}
					}
				} else if (name.startsWith("tables/") && name.endsWith(".json")) {
					String tname = name.substring(7, name.length() - 5);
					Table t = table(tname);
					if (t == null) {
						continue;
					}
					p.step(tname);
					importTable(r, t, readRows(inner), res.counter(tname));
				}
			}
		} finally {
			outer.close();
		}
		return res;
	}

	private static Table table(String name) {
		for (Table t : TABLES) {
			if (t.name.equals(name)) {
				return t;
			}
		}
		return null;
	}

	private static void importTable(ContentResolver r, Table t, List<ContentValues> rows, int[] counter) {
		if (rows.isEmpty()) {
			return;
		}
		Set<String> existing = new HashSet<String>();
		String[] cols = t.key != null ? t.key : new String[0];
		Cursor c = r.query(t.uri, t.key, null, null, null);
		if (c != null) {
			try {
				if (t.key == null) {
					cols = c.getColumnNames();
				}
				while (c.moveToNext()) {
					StringBuilder k = new StringBuilder();
					for (String col : cols) {
						if ("_id".equals(col) || OpenHDS.Individuals.COLUMN_INDIVIDUAL_FULLNAME.equals(col)) {
							continue;
						}
						int i = c.getColumnIndex(col);
						k.append(i < 0 ? "" : c.getString(i)).append('\u0001');
					}
					existing.add(k.toString());
				}
			} finally {
				c.close();
			}
		}
		for (ContentValues v : rows) {
			StringBuilder k = new StringBuilder();
			for (String col : cols) {
				if (!"_id".equals(col) && !OpenHDS.Individuals.COLUMN_INDIVIDUAL_FULLNAME.equals(col)) {
					k.append(v.containsKey(col) ? v.getAsString(col) : "").append('\u0001');
				}
			}
			String key = k.toString();
			if (existing.contains(key)) {
				counter[1]++;
				continue;
			}
			try {
				if (r.insert(t.uri, v) != null) {
					existing.add(key);
					counter[0]++;
				} else {
					counter[1]++;
				}
			} catch (RuntimeException ex) {
				counter[1]++;
			}
		}
	}

	private static List<ContentValues> readRows(InputStream in) throws IOException {
		List<ContentValues> rows = new ArrayList<ContentValues>();
		JsonReader jr = new JsonReader(new InputStreamReader(new KeepOpenInput(in), "UTF-8"));
		jr.beginArray();
		while (jr.hasNext()) {
			ContentValues v = new ContentValues();
			jr.beginObject();
			while (jr.hasNext()) {
				String col = jr.nextName();
				if (jr.peek() == JsonToken.NULL) {
					jr.nextNull();
					v.putNull(col);
				} else {
					v.put(col, jr.nextString());
				}
			}
			jr.endObject();
			rows.add(v);
		}
		jr.endArray();
		return rows;
	}

	// ---- Helpers ----

	private static SecretKeySpec key(char[] password, byte[] salt) throws GeneralSecurityException {
		SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
		byte[] k = f.generateSecret(new PBEKeySpec(password, salt, ITERATIONS, 256)).getEncoded();
		return new SecretKeySpec(k, "AES");
	}

	private static void writeFile(InputStream in, File f) throws IOException {
		OutputStream out = new BufferedOutputStream(new FileOutputStream(f));
		try {
			copy(in, out);
		} finally {
			out.close();
		}
	}

	private static void copy(InputStream in, OutputStream out) throws IOException {
		byte[] buf = new byte[16 * 1024];
		int n;
		while ((n = in.read(buf)) > 0) {
			out.write(buf, 0, n);
		}
	}

	private static void readFully(InputStream in, byte[] b) throws IOException {
		int off = 0;
		while (off < b.length) {
			int n = in.read(b, off, b.length - off);
			if (n < 0) {
				throw new IOException("not an OpenHDS data file");
			}
			off += n;
		}
	}

	/** Lets an inner stream be closed without closing the zip it writes into. */
	static class KeepOpenOutput extends FilterOutputStream {
		KeepOpenOutput(OutputStream out) {
			super(out);
		}

		@Override
		public void write(byte[] b, int off, int len) throws IOException {
			out.write(b, off, len);
		}

		@Override
		public void close() throws IOException {
			flush();
		}
	}

	static class KeepOpenInput extends FilterInputStream {
		KeepOpenInput(InputStream in) {
			super(in);
		}

		@Override
		public void close() {
		}
	}
}
