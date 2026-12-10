package org.openhds.mobile.utilities;

import java.io.ByteArrayOutputStream;
import java.util.zip.Inflater;

import org.json.JSONException;
import org.json.JSONObject;
import org.openhds.mobile.R;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.preference.PreferenceManager;
import android.util.Base64;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

/**
 * Reads and makes the QR codes that set up the OpenHDS server and the form
 * server on a tablet.
 *
 * Our own format is JSON:
 * {"openhds":{"url":"http://..."},"forms":{"url":"...","username":"...","password":"..."}}
 * Either part may be left out. ODK Collect / ODK Central settings QR codes
 * (zlib-compressed, base64 JSON with "general":{"server_url",...}) are also
 * accepted and set the form server.
 */
public final class ConfigQr {

	private ConfigQr() {
	}

	/** The current settings as QR text. */
	public static String build(Context c, boolean includePassword) {
		SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(c);
		try {
			JSONObject root = new JSONObject();
			JSONObject openhds = new JSONObject();
			openhds.put("url", p.getString(c.getString(R.string.openhds_server_url_key),
					c.getString(R.string.default_openhds_server_url)));
			root.put("openhds", openhds);
			JSONObject forms = new JSONObject();
			forms.put("url", p.getString(c.getString(R.string.form_server_url_key), ""));
			forms.put("username", p.getString(c.getString(R.string.form_server_username_key), ""));
			if (includePassword) {
				forms.put("password", p.getString(c.getString(R.string.form_server_password_key), ""));
			}
			root.put("forms", forms);
			return root.toString();
		} catch (JSONException e) {
			throw new IllegalStateException(e);
		}
	}

	/**
	 * Saves the settings found in a scanned QR code. Returns a short summary
	 * of what changed; throws IllegalArgumentException if the code is not a
	 * settings code.
	 */
	public static String apply(Context c, String contents) {
		JSONObject json = parse(contents);
		SharedPreferences.Editor e = PreferenceManager.getDefaultSharedPreferences(c).edit();
		StringBuilder done = new StringBuilder();
		JSONObject openhds = json.optJSONObject("openhds");
		if (openhds != null && openhds.optString("url", "").length() > 0) {
			e.putString(c.getString(R.string.openhds_server_url_key), openhds.optString("url").trim());
			done.append(c.getString(R.string.qr_set_openhds, openhds.optString("url").trim())).append('\n');
		}
		JSONObject forms = json.optJSONObject("forms");
		if (forms == null && json.optJSONObject("general") != null) {
			// ODK Collect / Central settings code
			JSONObject g = json.optJSONObject("general");
			forms = new JSONObject();
			try {
				forms.put("url", g.optString("server_url", ""));
				if (g.has("username")) {
					forms.put("username", g.optString("username"));
				}
				if (g.has("password")) {
					forms.put("password", g.optString("password"));
				}
			} catch (JSONException ignored) {
				// cannot happen with string values
			}
		}
		if (forms != null) {
			if (forms.optString("url", "").length() > 0) {
				e.putString(c.getString(R.string.form_server_url_key), forms.optString("url").trim());
				done.append(c.getString(R.string.qr_set_forms, forms.optString("url").trim())).append('\n');
			}
			if (forms.has("username")) {
				e.putString(c.getString(R.string.form_server_username_key), forms.optString("username"));
				done.append(c.getString(R.string.qr_set_username, forms.optString("username"))).append('\n');
			}
			if (forms.has("password")) {
				e.putString(c.getString(R.string.form_server_password_key), forms.optString("password"));
				done.append(c.getString(R.string.qr_set_password)).append('\n');
			}
		}
		if (done.length() == 0) {
			throw new IllegalArgumentException(c.getString(R.string.qr_not_settings));
		}
		e.commit();
		return done.toString().trim();
	}

	static JSONObject parse(String contents) {
		if (contents == null) {
			throw new IllegalArgumentException("empty");
		}
		String t = contents.trim();
		try {
			if (t.startsWith("{")) {
				return new JSONObject(t);
			}
			// ODK format: base64 of zlib-compressed JSON
			byte[] packed = Base64.decode(t, Base64.DEFAULT);
			Inflater inf = new Inflater();
			inf.setInput(packed);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buf = new byte[1024];
			while (!inf.finished()) {
				int n = inf.inflate(buf);
				if (n == 0 && (inf.needsInput() || inf.needsDictionary())) {
					break;
				}
				out.write(buf, 0, n);
			}
			inf.end();
			return new JSONObject(new String(out.toByteArray(), "UTF-8"));
		} catch (Exception e) {
			throw new IllegalArgumentException("not a settings code", e);
		}
	}

	public static Bitmap encode(String text, int size) throws Exception {
		java.util.Map<EncodeHintType, Object> hints = new java.util.HashMap<EncodeHintType, Object>();
		hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
		hints.put(EncodeHintType.MARGIN, 1);
		BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
		int w = m.getWidth(), h = m.getHeight();
		int[] px = new int[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				px[y * w + x] = m.get(x, y) ? Color.BLACK : Color.WHITE;
			}
		}
		Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
		b.setPixels(px, 0, w, 0, 0, w, h);
		return b;
	}

	/** Shows the settings QR so another tablet can scan it. */
	public static void show(final Activity a) {
		new AlertDialog.Builder(a).setTitle(R.string.qr_show_title).setMessage(R.string.qr_show_password_question)
				.setPositiveButton(R.string.qr_with_password, new android.content.DialogInterface.OnClickListener() {
					public void onClick(android.content.DialogInterface d, int w) {
						showCode(a, true);
					}
				}).setNegativeButton(R.string.qr_without_password, new android.content.DialogInterface.OnClickListener() {
					public void onClick(android.content.DialogInterface d, int w) {
						showCode(a, false);
					}
				}).show();
	}

	private static void showCode(Activity a, boolean withPassword) {
		int size = (int) (300 * a.getResources().getDisplayMetrics().density);
		LinearLayout box = new LinearLayout(a);
		box.setOrientation(LinearLayout.VERTICAL);
		int pad = size / 15;
		box.setPadding(pad, pad, pad, pad);
		ImageView iv = new ImageView(a);
		try {
			iv.setImageBitmap(encode(build(a, withPassword), size));
		} catch (Exception e) {
			return;
		}
		box.addView(iv, new LinearLayout.LayoutParams(size, size));
		TextView note = new TextView(a);
		note.setText(withPassword ? R.string.qr_show_note_password : R.string.qr_show_note);
		note.setPadding(0, pad / 2, 0, 0);
		box.addView(note);
		new AlertDialog.Builder(a).setTitle(R.string.qr_show_title).setView(box)
				.setPositiveButton(android.R.string.ok, null).show();
	}

	/** Starts the camera scanner; the result comes back in onActivityResult. */
	public static void scan(Activity a) {
		com.google.zxing.integration.android.IntentIntegrator i = new com.google.zxing.integration.android.IntentIntegrator(a);
		configure(a, i);
		i.initiateScan();
	}

	public static void scan(android.app.Fragment f) {
		com.google.zxing.integration.android.IntentIntegrator i =
				com.google.zxing.integration.android.IntentIntegrator.forFragment(f);
		configure(f.getActivity(), i);
		i.initiateScan();
	}

	private static void configure(Activity a, com.google.zxing.integration.android.IntentIntegrator i) {
		i.setPrompt(a.getString(R.string.qr_scan_prompt));
		i.setDesiredBarcodeFormats(com.google.zxing.integration.android.IntentIntegrator.QR_CODE);
		i.setBeepEnabled(true);
		i.setOrientationLocked(false);
	}

	/**
	 * Call from onActivityResult. Returns true if it was a scan result (and
	 * shows what was set, or why the code was refused).
	 */
	public static boolean handleResult(Activity a, int requestCode, int resultCode, android.content.Intent data) {
		com.google.zxing.integration.android.IntentResult r =
				com.google.zxing.integration.android.IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
		if (r == null) {
			return false;
		}
		if (r.getContents() == null) {
			return true; // cancelled
		}
		String msg;
		try {
			msg = a.getString(R.string.qr_applied) + "\n\n" + apply(a, r.getContents());
		} catch (IllegalArgumentException e) {
			msg = a.getString(R.string.qr_not_settings);
		}
		new AlertDialog.Builder(a).setTitle(R.string.qr_scan_title).setMessage(msg)
				.setPositiveButton(android.R.string.ok, null).show();
		return true;
	}
}
