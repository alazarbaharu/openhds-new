package org.openhds.mobile.activity;

import org.openhds.mobile.R;
import org.openhds.mobile.utilities.AppLock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Covers the app until the PIN is entered. See {@link AppLock}. */
public class PinActivity extends Activity {

	private EditText pin;
	private TextView message;
	private Button unlock;
	private final Handler handler = new Handler();

	@Override
	protected void attachBaseContext(android.content.Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		// Nothing of the app shows in the recent-apps preview while locked.
		getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
		setTitle(R.string.app_name);

		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setGravity(Gravity.CENTER_HORIZONTAL);
		root.setBackgroundResource(R.color.ohds_background);
		root.setPadding(dp(24), dp(48), dp(24), dp(24));

		LinearLayout card = new LinearLayout(this);
		card.setOrientation(LinearLayout.VERTICAL);
		card.setGravity(Gravity.CENTER_HORIZONTAL);
		card.setBackgroundResource(R.drawable.card_bg);
		card.setPadding(dp(24), dp(24), dp(24), dp(24));
		root.addView(card, new LinearLayout.LayoutParams(Math.min(dp(420),
				getResources().getDisplayMetrics().widthPixels - dp(48)), LinearLayout.LayoutParams.WRAP_CONTENT));

		ImageView icon = new ImageView(this);
		icon.setImageResource(R.drawable.app_icon);
		card.addView(icon, new LinearLayout.LayoutParams(dp(64), dp(64)));

		TextView title = new TextView(this);
		title.setText(R.string.pin_enter_title);
		title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
		title.setTypeface(Typeface.DEFAULT_BOLD);
		title.setTextColor(getResources().getColor(R.color.ohds_text));
		title.setGravity(Gravity.CENTER);
		title.setPadding(0, dp(12), 0, dp(4));
		card.addView(title);

		message = new TextView(this);
		message.setText(R.string.pin_enter_message);
		message.setGravity(Gravity.CENTER);
		message.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
		card.addView(message);

		pin = AppLock.pinField(this, R.string.pin_hint);
		pin.setGravity(Gravity.CENTER);
		pin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
		pin.setImeOptions(EditorInfo.IME_ACTION_DONE);
		pin.setOnEditorActionListener(new TextView.OnEditorActionListener() {
			public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
				// The Done key, or Enter on a keyboard (only once, on key down)
				if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) {
					tryUnlock();
				}
				return true;
			}
		});
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
				LinearLayout.LayoutParams.WRAP_CONTENT);
		lp.topMargin = dp(16);
		card.addView(pin, lp);

		unlock = new Button(this);
		unlock.setText(R.string.pin_unlock);
		unlock.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				tryUnlock();
			}
		});
		LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
				LinearLayout.LayoutParams.WRAP_CONTENT);
		blp.topMargin = dp(16);
		card.addView(unlock, blp);

		TextView forgot = new TextView(this);
		forgot.setText(R.string.pin_forgot);
		forgot.setTextColor(getResources().getColor(R.color.ohds_primary));
		forgot.setPadding(dp(8), dp(16), dp(8), dp(8));
		forgot.setGravity(Gravity.CENTER);
		forgot.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				forgot();
			}
		});
		card.addView(forgot);

		setContentView(root);
	}

	@Override
	protected void onResume() {
		super.onResume();
		showWait();
	}

	private void showWait() {
		long wait = AppLock.waitMillis(this);
		if (wait > 0) {
			unlock.setEnabled(false);
			pin.setEnabled(false);
			message.setText(getString(R.string.pin_wait, (wait + 999) / 1000));
			handler.postDelayed(new Runnable() {
				public void run() {
					showWait();
				}
			}, 1000);
		} else {
			unlock.setEnabled(true);
			pin.setEnabled(true);
		}
	}

	private void tryUnlock() {
		if (AppLock.waitMillis(this) > 0 || pin.getText().length() == 0) {
			return;
		}
		if (AppLock.check(this, pin.getText().toString())) {
			finish();
			overridePendingTransition(0, 0);
			return;
		}
		pin.setText("");
		message.setText(R.string.pin_wrong);
		showWait();
	}

	private void forgot() {
		new AlertDialog.Builder(this).setTitle(R.string.pin_forgot).setMessage(R.string.pin_forgot_message)
				.setPositiveButton(R.string.pin_forgot_login, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int w) {
						AppLock.requestReset(PinActivity.this);
						startActivity(new Intent(PinActivity.this, OpeningActivity.class)
								.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
						finish();
					}
				}).setNegativeButton(android.R.string.cancel, null).show();
	}

	/** Back leaves the app instead of going around the PIN. */
	@Override
	public void onBackPressed() {
		moveTaskToBack(true);
	}

	@Override
	protected void onDestroy() {
		handler.removeCallbacksAndMessages(null);
		super.onDestroy();
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
	}
}
