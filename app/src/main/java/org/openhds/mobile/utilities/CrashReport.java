package org.openhds.mobile.utilities;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import org.openhds.mobile.R;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Build;

/**
 * When the app stops because of an error, the details are saved on the
 * tablet. At the next start the login screen says so and lets the user send
 * them (Telegram, email, ...) so the problem can be found and fixed.
 */
public final class CrashReport {

	private static final String FILE = "last_crash.txt";

	private CrashReport() {
	}

	public static void install(final Context context) {
		final Context app = context.getApplicationContext();
		final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
		Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
			public void uncaughtException(Thread t, Throwable e) {
				try {
					save(app, t, e);
				} catch (Throwable ignored) {
					// never hide the original error
				}
				if (previous != null) {
					previous.uncaughtException(t, e);
				}
			}
		});
	}

	private static void save(Context c, Thread t, Throwable e) throws Exception {
		StringWriter sw = new StringWriter();
		PrintWriter pw = new PrintWriter(sw);
		pw.println("OpenHDS Mobile error report");
		pw.println("Time: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));
		try {
			pw.println("App version: " + c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName);
		} catch (Exception ignored) {
		}
		pw.println("Device: " + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE
				+ " (API " + Build.VERSION.SDK_INT + ")");
		pw.println("Language: " + Locale.getDefault());
		pw.println("Thread: " + t.getName());
		pw.println();
		e.printStackTrace(pw);
		pw.flush();
		FileOutputStream out = new FileOutputStream(new File(c.getFilesDir(), FILE));
		try {
			out.write(sw.toString().getBytes("UTF-8"));
		} finally {
			out.close();
		}
	}

	private static String read(Context c) {
		File f = new File(c.getFilesDir(), FILE);
		if (!f.exists()) {
			return null;
		}
		try {
			FileInputStream in = new FileInputStream(f);
			try {
				byte[] b = new byte[(int) f.length()];
				int n = 0;
				while (n < b.length) {
					int r = in.read(b, n, b.length - n);
					if (r < 0) break;
					n += r;
				}
				return new String(b, 0, n, "UTF-8");
			} finally {
				in.close();
			}
		} catch (Exception e) {
			return null;
		}
	}

	/** Shows the saved error report, if the app stopped last time. */
	public static void offer(final Activity a) {
		final String report = read(a);
		if (report == null) {
			return;
		}
		final File f = new File(a.getFilesDir(), FILE);
		new AlertDialog.Builder(a).setTitle(R.string.crash_title).setMessage(R.string.crash_message)
				.setPositiveButton(R.string.crash_send, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int w) {
						Intent send = new Intent(Intent.ACTION_SEND);
						send.setType("text/plain");
						send.putExtra(Intent.EXTRA_SUBJECT, "OpenHDS Mobile error report");
						send.putExtra(Intent.EXTRA_TEXT, report);
						f.delete();
						a.startActivity(Intent.createChooser(send, a.getString(R.string.crash_send)));
					}
				}).setNegativeButton(R.string.crash_dismiss, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int w) {
						f.delete();
					}
				}).setCancelable(false).show();
	}
}
