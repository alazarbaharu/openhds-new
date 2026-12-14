package org.openhds.mobile.forms;

import org.openhds.mobile.R;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A full-width box where a person signs with a finger; gives back a PNG-ready bitmap. */
public class SignaturePad extends View {

	public interface Listener {
		void onSigned(Bitmap signature);
	}

	private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path path = new Path();
	private final RectF drawn = new RectF();
	private boolean empty = true;
	private float lastX, lastY;

	public SignaturePad(Context c) {
		super(c);
		ink.setColor(Color.rgb(0x10, 0x18, 0x40));
		ink.setStyle(Paint.Style.STROKE);
		ink.setStrokeCap(Paint.Cap.ROUND);
		ink.setStrokeJoin(Paint.Join.ROUND);
		ink.setStrokeWidth(dp(3));
		line.setColor(Color.rgb(0xB0, 0xB8, 0xC0));
		line.setStrokeWidth(dp(1));
		setBackgroundColor(Color.WHITE);
	}

	private float dp(float v) {
		return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
	}

	@Override
	protected void onDraw(Canvas c) {
		float y = getHeight() * 0.75f;
		c.drawLine(dp(16), y, getWidth() - dp(16), y, line);
		c.drawPath(path, ink);
	}

	@Override
	public boolean onTouchEvent(MotionEvent e) {
		float x = e.getX(), y = e.getY();
		switch (e.getActionMasked()) {
		case MotionEvent.ACTION_DOWN:
			getParent().requestDisallowInterceptTouchEvent(true);
			path.moveTo(x, y);
			path.lineTo(x + 0.1f, y + 0.1f);
			break;
		case MotionEvent.ACTION_MOVE:
			for (int i = 0; i < e.getHistorySize(); i++) {
				quad(e.getHistoricalX(i), e.getHistoricalY(i));
			}
			quad(x, y);
			break;
		default:
			return true;
		}
		lastX = x;
		lastY = y;
		if (empty) {
			drawn.set(x, y, x, y);
		} else {
			drawn.union(x, y);
		}
		empty = false;
		invalidate();
		return true;
	}

	private void quad(float x, float y) {
		path.quadTo(lastX, lastY, (x + lastX) / 2, (y + lastY) / 2);
		drawn.union(x, y);
		lastX = x;
		lastY = y;
	}

	public void clear() {
		path.reset();
		empty = true;
		invalidate();
	}

	/** True when almost nothing was drawn (a tap or a dot). */
	public boolean isEmpty() {
		return empty || (drawn.width() < dp(20) && drawn.height() < dp(20));
	}

	/** The signature on white, cropped to the ink with a small margin, at most 1000 px wide. */
	public Bitmap toBitmap() {
		float m = dp(12);
		RectF r = new RectF(Math.max(0, drawn.left - m), Math.max(0, drawn.top - m),
				Math.min(getWidth(), drawn.right + m), Math.min(getHeight(), drawn.bottom + m));
		float scale = Math.min(1f, 1000f / Math.max(1f, r.width()));
		Bitmap b = Bitmap.createBitmap(Math.max(1, (int) (r.width() * scale)), Math.max(1, (int) (r.height() * scale)),
				Bitmap.Config.ARGB_8888);
		Canvas c = new Canvas(b);
		c.drawColor(Color.WHITE);
		c.scale(scale, scale);
		c.translate(-r.left, -r.top);
		c.drawPath(path, ink);
		return b;
	}

	/** Shows the pad in a dialog with Clear, Cancel and Done. */
	public static void show(final Activity a, final Listener listener) {
		final SignaturePad pad = new SignaturePad(a);
		LinearLayout box = new LinearLayout(a);
		box.setOrientation(LinearLayout.VERTICAL);
		int p = (int) pad.dp(12);
		box.setPadding(p, p, p, 0);
		TextView hint = new TextView(a);
		hint.setText(R.string.consent_sign_here);
		box.addView(hint);
		int h = Math.min((int) pad.dp(320), (int) (a.getResources().getDisplayMetrics().heightPixels * 0.5f));
		box.addView(pad, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));
		final AlertDialog d = new AlertDialog.Builder(a).setTitle(R.string.consent_signature_title).setView(box)
				.setPositiveButton(R.string.consent_sign_done, null).setNeutralButton(R.string.form_clear, null)
				.setNegativeButton(android.R.string.cancel, null).create();
		d.setCanceledOnTouchOutside(false);
		d.setOnShowListener(new DialogInterface.OnShowListener() {
			public void onShow(DialogInterface di) {
				d.getButton(Dialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
					public void onClick(View v) {
						pad.clear();
					}
				});
				d.getButton(Dialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
					public void onClick(View v) {
						if (pad.isEmpty()) {
							android.widget.Toast.makeText(a, R.string.consent_sign_empty, android.widget.Toast.LENGTH_SHORT).show();
							return;
						}
						Bitmap b = pad.toBitmap();
						d.dismiss();
						listener.onSigned(b);
					}
				});
			}
		});
		d.show();
		if (d.getWindow() != null) {
			d.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
		}
	}
}
