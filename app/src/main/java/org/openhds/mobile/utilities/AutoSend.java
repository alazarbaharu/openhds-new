package org.openhds.mobile.utilities;

import java.util.concurrent.TimeUnit;

import org.openhds.mobile.forms.FormServerClient;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/**
 * Automatic sending of finished forms to the form server.
 *
 * Two jobs, both run only when the tablet has a connection (or Wi-Fi, when
 * "Wi-Fi only" is on): one right after a form is finished, and one every 15
 * minutes that picks up anything left over (forms finished offline, or a send
 * that failed). Android runs them in the background, even when the app is
 * closed, and again after a restart. The manual Send buttons still work.
 */
public final class AutoSend {

	public static final String PREF_ENABLED = "auto_send";
	public static final String PREF_WIFI_ONLY = "auto_send_wifi_only";

	private static final String STATE = "openhds_auto_send";
	private static final String KEY_TIME = "last_time";
	private static final String KEY_OK = "last_ok";
	private static final String KEY_FAILED = "last_failed";
	private static final String KEY_ERROR = "last_error";
	private static final String KEY_LAST_SENT = "last_sent_time";

	private static final String WORK_PERIODIC = "openhds-auto-send";
	private static final String WORK_NOW = "openhds-auto-send-now";

	/**
	 * Forms finished less than a minute ago wait: the visit screen reads a
	 * just-finished form to update the tablet's own database first.
	 */
	static final long SETTLE_MS = TimeUnit.SECONDS.toMillis(60);

	private AutoSend() {
	}

	public static boolean enabled(Context c) {
		return PreferenceManager.getDefaultSharedPreferences(c).getBoolean(PREF_ENABLED, true);
	}

	public static boolean wifiOnly(Context c) {
		return PreferenceManager.getDefaultSharedPreferences(c).getBoolean(PREF_WIFI_ONLY, false);
	}

	private static Constraints constraints(Context c) {
		return new Constraints.Builder()
				.setRequiredNetworkType(wifiOnly(c) ? NetworkType.UNMETERED : NetworkType.CONNECTED).build();
	}

	/**
	 * Starts (or, after a settings change, restarts) the 15-minute job. Call at
	 * app start and when the automatic sending settings change.
	 */
	public static void schedule(Context context, boolean settingsChanged) {
		Context c = context.getApplicationContext();
		try {
			WorkManager wm = WorkManager.getInstance(c);
			if (!enabled(c)) {
				wm.cancelUniqueWork(WORK_PERIODIC);
				wm.cancelUniqueWork(WORK_NOW);
				return;
			}
			PeriodicWorkRequest req = new PeriodicWorkRequest.Builder(Job.class, 15, TimeUnit.MINUTES)
					.setConstraints(constraints(c)).addTag(WORK_PERIODIC).build();
			wm.enqueueUniquePeriodicWork(WORK_PERIODIC,
					settingsChanged ? ExistingPeriodicWorkPolicy.UPDATE : ExistingPeriodicWorkPolicy.KEEP, req);
		} catch (RuntimeException e) {
			Log.w("OpenHDS", "Automatic sending not available", e);
		}
	}

	/** Sends finished forms as soon as there is a connection. Call after a form is finished. */
	public static void sendSoon(Context context) {
		Context c = context.getApplicationContext();
		if (!enabled(c)) {
			return;
		}
		try {
			OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(Job.class).setConstraints(constraints(c))
					.setInitialDelay(SETTLE_MS + 10000, TimeUnit.MILLISECONDS)
					.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build();
			WorkManager.getInstance(c).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.REPLACE, req);
		} catch (RuntimeException e) {
			Log.w("OpenHDS", "Automatic sending not available", e);
		}
	}

	/** What the last automatic run did, for My work. */
	public static class Status {
		public long time;
		public int ok, failed;
		public String error;
		/** when automatic sending last sent at least one form */
		public long lastSent;
	}

	public static Status lastRun(Context c) {
		SharedPreferences p = state(c);
		Status s = new Status();
		s.time = p.getLong(KEY_TIME, 0);
		s.ok = p.getInt(KEY_OK, 0);
		s.failed = p.getInt(KEY_FAILED, 0);
		s.error = p.getString(KEY_ERROR, null);
		s.lastSent = p.getLong(KEY_LAST_SENT, 0);
		return s;
	}

	private static SharedPreferences state(Context c) {
		return c.getApplicationContext().getSharedPreferences(STATE, Context.MODE_PRIVATE);
	}

	/** One automatic send. Returns null when there was nothing to do. */
	static FormServerClient.Result runOnce(Context c) {
		if (!enabled(c) || FormServerClient.countPending(c) == 0) {
			return null;
		}
		FormServerClient client = FormServerClient.fromPreferences(c);
		if (client == null) {
			return null; // no form server set
		}
		FormServerClient.Result r = client.uploadFinishedSettled(c, SETTLE_MS);
		if (r.ok == 0 && r.failed == 0) {
			return null; // only forms that were just finished
		}
		long now = System.currentTimeMillis();
		SharedPreferences.Editor e = state(c).edit().putLong(KEY_TIME, now).putInt(KEY_OK, r.ok)
				.putInt(KEY_FAILED, r.failed).putString(KEY_ERROR, r.errors.isEmpty() ? null : r.errors.get(0));
		if (r.ok > 0) {
			e.putLong(KEY_LAST_SENT, now);
		}
		e.commit();
		return r;
	}

	/** The WorkManager job. */
	public static class Job extends Worker {

		public Job(@NonNull Context context, @NonNull WorkerParameters params) {
			super(context, params);
		}

		@NonNull
		@Override
		public Result doWork() {
			try {
				FormServerClient.Result r = runOnce(getApplicationContext());
				// A one-time job retries soon when nothing went through (e.g. the
				// connection dropped); the 15-minute job catches the rest.
				if (r != null && r.ok == 0 && r.failed > 0 && getRunAttemptCount() < 3
						&& !getTags().contains(WORK_PERIODIC)) {
					return Result.retry();
				}
			} catch (Exception e) {
				Log.w("OpenHDS", "Automatic sending failed", e);
			}
			return Result.success();
		}
	}
}
