package org.openhds.mobile.utilities;

import java.security.SecureRandom;
import java.security.spec.KeySpec;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import org.openhds.mobile.R;
import org.openhds.mobile.activity.OpeningActivity;
import org.openhds.mobile.activity.PinActivity;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.text.InputType;
import android.util.Base64;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

/**
 * The app PIN. One PIN per tablet, set at the first login. When the app has
 * been in the background for longer than the lock time (Preferences, 2
 * minutes by default), or Android restarts it on a screen other than the
 * login, the PIN screen covers the app until the PIN is entered. "Forgot PIN"
 * goes back to the login, and the next login sets a new PIN.
 *
 * The PIN is stored only as a salted PBKDF2 hash.
 */
public final class AppLock implements Application.ActivityLifecycleCallbacks {

	public static final String PREF_TIMEOUT = "pin_timeout_minutes";
	private static final String PREFS = "openhds_app_lock";
	private static final String KEY_HASH = "hash";
	private static final String KEY_SALT = "salt";
	private static final String KEY_FAILS = "fails";
	private static final String KEY_BLOCKED_UNTIL = "blocked_until";
	private static final String KEY_RESET = "reset_pending";
	private static final String KEY_SECURE_WARNED = "secure_warned_day";
	private static final int ITERATIONS = 10000;
	public static final int MIN_LENGTH = 4, MAX_LENGTH = 8;

	private static AppLock instance;

	private int started;
	private long backgroundSince = -1;
	/** The process just started: lock unless the first screen is the login. */
	private boolean freshProcess = true;
	private boolean locked;

	private AppLock() {
	}

	public static void install(Application app) {
		if (instance == null) {
			instance = new AppLock();
			app.registerActivityLifecycleCallbacks(instance);
		}
	}

	private static SharedPreferences prefs(Context c) {
		return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
	}

	// ---------------- PIN ----------------

	public static boolean hasPin(Context c) {
		return prefs(c).getString(KEY_HASH, null) != null;
	}

	public static void setPin(Context c, String pin) {
		byte[] salt = new byte[16];
		new SecureRandom().nextBytes(salt);
		prefs(c).edit().putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
				.putString(KEY_HASH, hash(pin, salt)).putInt(KEY_FAILS, 0).putLong(KEY_BLOCKED_UNTIL, 0)
				.putBoolean(KEY_RESET, false).commit();
	}

	static String hash(String pin, byte[] salt) {
		try {
			KeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256);
			byte[] h = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
			return Base64.encodeToString(h, Base64.NO_WRAP);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	public static boolean isValidPin(String pin) {
		return pin != null && pin.matches("[0-9]{" + MIN_LENGTH + "," + MAX_LENGTH + "}");
	}

	/** Milliseconds to wait before the next try, after too many wrong PINs. */
	public static long waitMillis(Context c) {
		long until = prefs(c).getLong(KEY_BLOCKED_UNTIL, 0);
		long now = System.currentTimeMillis();
		return until > now ? until - now : 0;
	}

	/** Checks a PIN; after 5 wrong tries each further wrong try makes the user wait longer. */
	public static boolean check(Context c, String pin) {
		SharedPreferences p = prefs(c);
		String stored = p.getString(KEY_HASH, null);
		String salt = p.getString(KEY_SALT, null);
		if (stored == null || salt == null) {
			return true;
		}
		if (pin == null || pin.length() == 0) {
			return false; // nothing typed: not counted as a wrong try
		}
		boolean ok = stored.equals(hash(pin, Base64.decode(salt, Base64.NO_WRAP)));
		if (ok) {
			p.edit().putInt(KEY_FAILS, 0).putLong(KEY_BLOCKED_UNTIL, 0).commit();
			if (instance != null) {
				instance.locked = false;
				instance.freshProcess = false;
			}
		} else {
			int fails = p.getInt(KEY_FAILS, 0) + 1;
			long wait = fails < 5 ? 0 : Math.min(300000L, 30000L << Math.min(4, fails - 5));
			p.edit().putInt(KEY_FAILS, fails).putLong(KEY_BLOCKED_UNTIL, System.currentTimeMillis() + wait).commit();
		}
		return ok;
	}

	/** "Forgot PIN": the next successful login asks for a new PIN. */
	public static void requestReset(Context c) {
		prefs(c).edit().putBoolean(KEY_RESET, true).commit();
	}

	public static boolean resetPending(Context c) {
		return prefs(c).getBoolean(KEY_RESET, false);
	}

	/** After a successful login: the user proved who they are, so the app is open. */
	public static void loggedIn() {
		if (instance != null) {
			instance.locked = false;
			instance.freshProcess = false;
		}
	}

	private static long timeoutMillis(Context c) {
		String v = PreferenceManager.getDefaultSharedPreferences(c).getString(PREF_TIMEOUT, "2");
		try {
			return Math.max(0, Long.parseLong(v)) * 60000L;
		} catch (NumberFormatException e) {
			return 120000L;
		}
	}

	// ---------------- locking ----------------

	private static boolean exempt(Activity a) {
		return a instanceof PinActivity || a instanceof OpeningActivity;
	}

	public void onActivityStarted(Activity a) {
		if (started == 0 && backgroundSince >= 0
				&& SystemClock.elapsedRealtime() - backgroundSince >= timeoutMillis(a)) {
			locked = true;
		}
		started++;
	}

	public void onActivityResumed(Activity a) {
		if (a instanceof OpeningActivity) {
			// The login screen itself needs no PIN; logging in unlocks.
			freshProcess = false;
			return;
		}
		if (freshProcess) {
			// Android brought back a screen after the app was closed in the background.
			locked = true;
			freshProcess = false;
		}
		if (locked && !exempt(a) && hasPin(a)) {
			a.startActivity(new Intent(a, PinActivity.class).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
			a.overridePendingTransition(0, 0);
		} else if (!hasPin(a)) {
			locked = false;
		}
	}

	public void onActivityStopped(Activity a) {
		started = Math.max(0, started - 1);
		if (started == 0) {
			backgroundSince = SystemClock.elapsedRealtime();
		}
	}

	public void onActivityCreated(Activity a, Bundle b) {
	}

	public void onActivityPaused(Activity a) {
	}

	public void onActivitySaveInstanceState(Activity a, Bundle b) {
	}

	public void onActivityDestroyed(Activity a) {
	}

	// ---------------- setting the PIN ----------------

	/**
	 * Asks for a new PIN (twice). With {@code required}, the dialog can't be
	 * dismissed without one. {@code then} runs after the PIN is saved.
	 */
	public static void askNewPin(final Activity a, final boolean required, final Runnable then) {
		LinearLayout box = new LinearLayout(a);
		box.setOrientation(LinearLayout.VERTICAL);
		int pad = (int) (20 * a.getResources().getDisplayMetrics().density);
		box.setPadding(pad, pad / 2, pad, 0);
		final EditText pin = pinField(a, R.string.pin_new_hint);
		final EditText again = pinField(a, R.string.pin_again_hint);
		box.addView(pin);
		box.addView(again);
		AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(R.string.pin_set_title)
				.setMessage(R.string.pin_set_message).setView(box).setPositiveButton(android.R.string.ok, null)
				.setCancelable(!required);
		if (!required) {
			b.setNegativeButton(android.R.string.cancel, null);
		}
		final AlertDialog d = b.create();
		d.setCanceledOnTouchOutside(!required);
		d.setOnShowListener(new DialogInterface.OnShowListener() {
			public void onShow(DialogInterface di) {
				d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
					public void onClick(View v) {
						String p = pin.getText().toString();
						if (!isValidPin(p)) {
							pin.setError(a.getString(R.string.pin_invalid, MIN_LENGTH, MAX_LENGTH));
							return;
						}
						if (!p.equals(again.getText().toString())) {
							again.setError(a.getString(R.string.transfer_password_mismatch));
							return;
						}
						setPin(a, p);
						loggedIn();
						d.dismiss();
						Toast.makeText(a, R.string.pin_saved, Toast.LENGTH_LONG).show();
						if (then != null) {
							then.run();
						}
					}
				});
			}
		});
		d.show();
	}

	public static EditText pinField(Context c, int hint) {
		EditText e = new EditText(c);
		e.setHint(hint);
		e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
		e.setTypeface(Typeface.DEFAULT);
		e.setFilters(new android.text.InputFilter[] { new android.text.InputFilter.LengthFilter(MAX_LENGTH) });
		return e;
	}

	/**
	 * After login: asks for a PIN if there is none (or "Forgot PIN" was used),
	 * then runs {@code then}. Runs {@code then} at once when a PIN is set.
	 */
	public static void afterLogin(final Activity a, final Runnable then) {
		loggedIn();
		Runnable next = new Runnable() {
			public void run() {
				if (then != null) {
					then.run();
				}
				warnIfDeviceUnsecured(a);
			}
		};
		if (!hasPin(a) || resetPending(a)) {
			askNewPin(a, true, next);
		} else {
			next.run();
		}
	}

	/** From Preferences: asks for the current PIN, then a new one. */
	public static void changePin(final Activity a) {
		if (!hasPin(a)) {
			askNewPin(a, false, null);
			return;
		}
		final EditText current = pinField(a, R.string.pin_current_hint);
		LinearLayout box = new LinearLayout(a);
		int pad = (int) (20 * a.getResources().getDisplayMetrics().density);
		box.setPadding(pad, pad / 2, pad, 0);
		box.addView(current, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
				LinearLayout.LayoutParams.WRAP_CONTENT));
		final AlertDialog d = new AlertDialog.Builder(a).setTitle(R.string.pin_change_title).setView(box)
				.setPositiveButton(android.R.string.ok, null).setNegativeButton(android.R.string.cancel, null).create();
		d.setOnShowListener(new DialogInterface.OnShowListener() {
			public void onShow(DialogInterface di) {
				d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
					public void onClick(View v) {
						long wait = waitMillis(a);
						if (wait > 0) {
							current.setError(a.getString(R.string.pin_wait, (wait + 999) / 1000));
							return;
						}
						if (!check(a, current.getText().toString())) {
							current.setText("");
							current.setError(a.getString(R.string.pin_wrong));
							return;
						}
						d.dismiss();
						askNewPin(a, false, null);
					}
				});
			}
		});
		d.show();
	}

	/** Once a day at most: warns when the tablet itself has no screen lock. */
	@SuppressWarnings("deprecation")
	public static void warnIfDeviceUnsecured(Activity a) {
		KeyguardManager km = (KeyguardManager) a.getSystemService(Context.KEYGUARD_SERVICE);
		if (km == null) {
			return;
		}
		boolean secure = Build.VERSION.SDK_INT >= 23 ? km.isDeviceSecure() : km.isKeyguardSecure();
		if (secure) {
			return;
		}
		long day = System.currentTimeMillis() / 86400000L;
		if (prefs(a).getLong(KEY_SECURE_WARNED, -1) == day) {
			return;
		}
		prefs(a).edit().putLong(KEY_SECURE_WARNED, day).commit();
		new AlertDialog.Builder(a).setTitle(R.string.secure_title).setMessage(R.string.secure_message)
				.setPositiveButton(R.string.secure_open_settings, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int w) {
						try {
							a.startActivity(new Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS));
						} catch (RuntimeException e) {
							// no settings screen
						}
					}
				}).setNegativeButton(R.string.update_later, null).show();
	}
}
