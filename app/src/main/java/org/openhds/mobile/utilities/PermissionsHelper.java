package org.openhds.mobile.utilities;

import java.util.ArrayList;
import java.util.List;

import org.openhds.mobile.R;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

/**
 * Asks for the permissions that Android 6+ only grants at runtime, and for
 * "All files access" on Android 11+, which the app needs to keep using the
 * shared /sdcard/odk folders that ODK Collect reads.
 */
public final class PermissionsHelper {

	public static final int REQUEST_CODE = 4201;

	private PermissionsHelper() {
	}

	/** Runtime permissions the app needs on this Android version. */
	private static String[] requiredPermissions() {
		List<String> perms = new ArrayList<String>();
		perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
		perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
		perms.add(Manifest.permission.READ_PHONE_STATE);
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
			// Android 11+ uses "All files access" instead (see below).
			perms.add(Manifest.permission.READ_EXTERNAL_STORAGE);
			perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
		}
		return perms.toArray(new String[perms.size()]);
	}

	public static boolean hasLocationPermission(Context context) {
		return ContextCompat.checkSelfPermission(context,
				Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
				|| ContextCompat.checkSelfPermission(context,
						Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
	}

	public static boolean hasPhoneStatePermission(Context context) {
		return ContextCompat.checkSelfPermission(context,
				Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
	}

	/**
	 * Requests any missing runtime permissions, then (on Android 11+) sends the
	 * user to the "All files access" screen if it is not granted yet.
	 * Safe to call on every resume: it does nothing once everything is granted.
	 */
	public static void requestMissing(Activity activity) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
			return;
		}
		List<String> missing = new ArrayList<String>();
		for (String p : requiredPermissions()) {
			if (ContextCompat.checkSelfPermission(activity, p) != PackageManager.PERMISSION_GRANTED) {
				missing.add(p);
			}
		}
		if (!missing.isEmpty()) {
			ActivityCompat.requestPermissions(activity,
					missing.toArray(new String[missing.size()]), REQUEST_CODE);
			return;
		}
		requestAllFilesAccessIfNeeded(activity);
	}

	/** Call from Activity.onRequestPermissionsResult. */
	public static void onRequestPermissionsResult(Activity activity, int requestCode) {
		if (requestCode == REQUEST_CODE) {
			requestAllFilesAccessIfNeeded(activity);
		}
	}

	private static void requestAllFilesAccessIfNeeded(final Activity activity) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R
				|| Environment.isExternalStorageManager()) {
			return;
		}
		new AlertDialog.Builder(activity)
				.setTitle(R.string.permission_all_files_title)
				.setMessage(R.string.permission_all_files_message)
				.setCancelable(false)
				.setPositiveButton(R.string.permission_open_settings,
						new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface dialog, int which) {
								openAllFilesAccessSettings(activity);
							}
						})
				.setNegativeButton(android.R.string.cancel, null)
				.show();
	}

	private static void openAllFilesAccessSettings(Activity activity) {
		try {
			Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
					Uri.parse("package:" + activity.getPackageName()));
			activity.startActivity(intent);
		} catch (ActivityNotFoundException e) {
			activity.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
		}
	}
}
