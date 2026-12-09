package org.openhds.mobile.utilities;

import java.util.ArrayList;
import java.util.List;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

/**
 * Asks for the permissions that Android 6+ only grants at runtime.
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
	 * Requests any missing runtime permissions.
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
		}
	}

	/** Call from Activity.onRequestPermissionsResult. */
	public static void onRequestPermissionsResult(Activity activity, int requestCode) {
		// Nothing else to ask for: forms are stored in the app's own folders.
	}
}
