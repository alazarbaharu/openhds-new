package org.openhds.mobile.utilities;

import java.util.Locale;

import org.openhds.mobile.R;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.location.GnssStatus;
import android.location.GpsSatellite;
import android.location.GpsStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Live GPS capture dialog. It shows the satellites in use, the time elapsed and
 * the current and best accuracy. It saves on its own as soon as a reading is at
 * or under the target accuracy; until then it keeps the most accurate reading,
 * which the user can save at any time.
 */
public class GpsCapture {

	/** Default accuracy, in metres, at which a reading is saved without asking. */
	public static final float DEFAULT_TARGET_ACCURACY = 5f;

	public interface Listener {
		void onLocation(Location best);
	}

	private final Activity activity;
	private final float target;
	private final Listener listener;
	private final Handler handler = new Handler(Looper.getMainLooper());

	private LocationManager lm;
	private LocationListener locationListener;
	private Object statusCallback;
	private AlertDialog dialog;
	private TextView accuracyText, bestText, satText, timeText;
	private Location best;
	private long startedAt;
	private int satUsed = -1, satInView = -1;
	private boolean finished;

	private GpsCapture(Activity activity, float target, Listener listener) {
		this.activity = activity;
		this.target = target;
		this.listener = listener;
	}

	/** Opens the capture dialog. Does nothing but warn if location permission is missing. */
	public static GpsCapture start(Activity activity, float targetAccuracy, int titleRes, Listener listener) {
		if (!PermissionsHelper.hasLocationPermission(activity)) {
			Toast.makeText(activity, R.string.permission_location_needed, Toast.LENGTH_LONG).show();
			PermissionsHelper.requestMissing(activity);
			return null;
		}
		GpsCapture c = new GpsCapture(activity, targetAccuracy, listener);
		c.show(titleRes);
		return c;
	}

	public static String formatDistance(Context c, float metres) {
		if (metres < 1000) {
			return c.getString(R.string.distance_m, Math.round(metres));
		}
		return c.getString(R.string.distance_km, metres / 1000f);
	}

	private TextView row(LinearLayout box, float sp, boolean bold) {
		TextView t = new TextView(activity);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
		if (bold) {
			t.setTypeface(Typeface.DEFAULT_BOLD);
		}
		t.setPadding(0, dp(4), 0, dp(4));
		box.addView(t);
		return t;
	}

	private int dp(int v) {
		return (int) (v * activity.getResources().getDisplayMetrics().density + 0.5f);
	}

	@SuppressLint("MissingPermission")
	private void show(int titleRes) {
		LinearLayout box = new LinearLayout(activity);
		box.setOrientation(LinearLayout.VERTICAL);
		box.setPadding(dp(24), dp(16), dp(24), dp(8));

		LinearLayout top = new LinearLayout(activity);
		top.setOrientation(LinearLayout.HORIZONTAL);
		top.setGravity(Gravity.CENTER_VERTICAL);
		ProgressBar spinner = new ProgressBar(activity);
		spinner.setIndeterminate(true);
		top.addView(spinner, new LinearLayout.LayoutParams(dp(36), dp(36)));
		accuracyText = new TextView(activity);
		accuracyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
		accuracyText.setTypeface(Typeface.DEFAULT_BOLD);
		accuracyText.setTextColor(activity.getResources().getColor(R.color.ohds_value));
		accuracyText.setPadding(dp(12), 0, 0, 0);
		top.addView(accuracyText);
		box.addView(top);

		satText = row(box, 16, false);
		timeText = row(box, 16, false);
		bestText = row(box, 16, false);
		TextView hint = row(box, 14, false);
		hint.setText(activity.getString(R.string.gps_auto_save_hint, Math.round(target)));
		hint.setTextColor(activity.getResources().getColor(R.color.ohds_text_secondary));

		dialog = new AlertDialog.Builder(activity)
				.setTitle(titleRes)
				.setView(box)
				.setCancelable(true)
				.setPositiveButton(R.string.gps_save_best, null)
				.setNegativeButton(R.string.cancel_lbl, null)
				.create();
		dialog.setOnShowListener(new DialogInterface.OnShowListener() {
			public void onShow(DialogInterface d) {
				Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
				save.setEnabled(false);
				save.setOnClickListener(new android.view.View.OnClickListener() {
					public void onClick(android.view.View v) {
						if (best != null) {
							finish(true);
						}
					}
				});
			}
		});
		dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
			public void onDismiss(DialogInterface d) {
				finish(false);
			}
		});
		dialog.show();

		startedAt = SystemClock.elapsedRealtime();
		lm = (LocationManager) activity.getSystemService(Context.LOCATION_SERVICE);
		locationListener = new LocationListener() {
			public void onLocationChanged(Location l) {
				onFix(l);
			}

			public void onStatusChanged(String p, int s, Bundle b) {
			}

			public void onProviderEnabled(String p) {
			}

			public void onProviderDisabled(String p) {
			}
		};
		boolean gps = false;
		for (String provider : lm.getProviders(true)) {
			if (LocationManager.GPS_PROVIDER.equals(provider)) {
				gps = true;
				lm.requestLocationUpdates(provider, 1000, 0, locationListener, Looper.getMainLooper());
			} else if (LocationManager.NETWORK_PROVIDER.equals(provider)) {
				lm.requestLocationUpdates(provider, 1000, 0, locationListener, Looper.getMainLooper());
			}
		}
		if (!gps) {
			Toast.makeText(activity, R.string.gps_turn_on, Toast.LENGTH_LONG).show();
		}
		try {
			if (Build.VERSION.SDK_INT >= 24) {
				statusCallback = GnssCallback.register(lm, this);
			} else {
				statusCallback = LegacyStatus.register(lm, this);
			}
		} catch (RuntimeException e) {
			statusCallback = null;
		}
		tick.run();
	}

	private final Runnable tick = new Runnable() {
		public void run() {
			if (finished) {
				return;
			}
			updateText();
			handler.postDelayed(this, 1000);
		}
	};

	void onSatellites(int used, int inView) {
		satUsed = used;
		satInView = inView;
		updateText();
	}

	private void onFix(Location l) {
		if (finished || l == null) {
			return;
		}
		// Old status APIs report nothing on some devices; the GPS fix often carries the count.
		if (satUsed < 0 && l.getExtras() != null && l.getExtras().getInt("satellites", 0) > 0) {
			satUsed = l.getExtras().getInt("satellites");
		}
		if (best == null || (l.hasAccuracy() && l.getAccuracy() <= best.getAccuracy())) {
			best = l;
		}
		accuracyText.setText(activity.getString(R.string.gps_accuracy_now, l.getAccuracy()));
		updateText();
		if (dialog != null && dialog.isShowing()) {
			Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
			if (save != null) {
				save.setEnabled(true);
				save.setText(activity.getString(R.string.gps_save_best_value, best.getAccuracy()));
			}
		}
		if (best.hasAccuracy() && best.getAccuracy() <= target) {
			finish(true);
		}
	}

	private void updateText() {
		long secs = (SystemClock.elapsedRealtime() - startedAt) / 1000;
		timeText.setText(activity.getString(R.string.gps_time_elapsed,
				String.format(Locale.US, "%d:%02d", secs / 60, secs % 60)));
		if (satUsed < 0) {
			satText.setText(activity.getString(R.string.gps_satellites_unknown));
		} else if (satInView < 0) {
			satText.setText(activity.getString(R.string.gps_satellites_used, satUsed));
		} else {
			satText.setText(activity.getString(R.string.gps_satellites, satUsed, satInView));
		}
		if (best == null) {
			accuracyText.setText(R.string.gps_searching);
			bestText.setText(R.string.gps_no_fix_yet);
		} else {
			bestText.setText(activity.getString(R.string.gps_best_so_far, best.getAccuracy()));
		}
	}

	private void finish(boolean save) {
		if (finished) {
			return;
		}
		finished = true;
		handler.removeCallbacks(tick);
		if (lm != null) {
			if (locationListener != null) {
				lm.removeUpdates(locationListener);
			}
			try {
				if (statusCallback != null) {
					if (Build.VERSION.SDK_INT >= 24) {
						GnssCallback.unregister(lm, statusCallback);
					} else {
						LegacyStatus.unregister(lm, statusCallback);
					}
				}
			} catch (RuntimeException ignored) {
			}
		}
		if (dialog != null && dialog.isShowing()) {
			dialog.dismiss();
		}
		if (save && best != null) {
			listener.onLocation(best);
		}
	}

	/** Kept in its own class so devices older than Android 7 never load GnssStatus. */
	@TargetApi(24)
	static class GnssCallback extends GnssStatus.Callback {
		private final GpsCapture owner;

		GnssCallback(GpsCapture owner) {
			this.owner = owner;
		}

		@SuppressLint("MissingPermission")
		static Object register(LocationManager lm, GpsCapture owner) {
			GnssCallback cb = new GnssCallback(owner);
			lm.registerGnssStatusCallback(cb, new Handler(Looper.getMainLooper()));
			return cb;
		}

		static void unregister(LocationManager lm, Object cb) {
			lm.unregisterGnssStatusCallback((GnssStatus.Callback) cb);
		}

		@Override
		public void onSatelliteStatusChanged(GnssStatus status) {
			int used = 0;
			for (int i = 0; i < status.getSatelliteCount(); i++) {
				if (status.usedInFix(i)) {
					used++;
				}
			}
			owner.onSatellites(used, status.getSatelliteCount());
		}
	}

	@SuppressWarnings("deprecation")
	static class LegacyStatus implements GpsStatus.Listener {
		private final GpsCapture owner;
		private final LocationManager lm;

		LegacyStatus(GpsCapture owner, LocationManager lm) {
			this.owner = owner;
			this.lm = lm;
		}

		@SuppressLint("MissingPermission")
		static Object register(LocationManager lm, GpsCapture owner) {
			LegacyStatus s = new LegacyStatus(owner, lm);
			lm.addGpsStatusListener(s);
			return s;
		}

		static void unregister(LocationManager lm, Object s) {
			lm.removeGpsStatusListener((GpsStatus.Listener) s);
		}

		@SuppressLint("MissingPermission")
		public void onGpsStatusChanged(int event) {
			if (event != GpsStatus.GPS_EVENT_SATELLITE_STATUS) {
				return;
			}
			GpsStatus status = lm.getGpsStatus(null);
			if (status == null) {
				return;
			}
			int used = 0, all = 0;
			for (GpsSatellite s : status.getSatellites()) {
				all++;
				if (s.usedInFix()) {
					used++;
				}
			}
			if (all > 0) {
				owner.onSatellites(used, all);
			}
		}
	}
}
