package org.openhds.mobile.utilities;

import java.util.ArrayList;
import java.util.List;

import org.openhds.mobile.R;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A row of tabs: the selected one is teal with an underline. Works on every Android version. */
public class TabStrip extends HorizontalScrollView {

	public interface Listener {
		void onTabSelected(int index);
	}

	private final LinearLayout row;
	private final List<TextView> tabs = new ArrayList<TextView>();
	private int selected = 0;
	private Listener listener;

	public TabStrip(Context c) {
		super(c);
		setHorizontalScrollBarEnabled(false);
		setFillViewport(true);
		row = new LinearLayout(c);
		addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
		setBackgroundColor(c.getResources().getColor(R.color.ohds_surface));
	}

	public void setListener(Listener l) {
		listener = l;
	}

	public void addTab(CharSequence title, int iconRes) {
		final int index = tabs.size();
		TextView t = new TextView(getContext());
		t.setText(title);
		t.setGravity(Gravity.CENTER);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
		t.setTypeface(null, Typeface.BOLD);
		int pad = dp(14);
		t.setPadding(pad, dp(12), pad, dp(12));
		t.setTag(iconRes);
		t.setCompoundDrawablePadding(dp(6));
		t.setOnClickListener(new OnClickListener() {
			public void onClick(View v) {
				select(index, true);
			}
		});
		row.addView(t, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
		tabs.add(t);
		style();
	}

	/** Changes a tab's title, e.g. to add a count. */
	public void setTitle(int index, CharSequence title) {
		tabs.get(index).setText(title);
	}

	public int getSelected() {
		return selected;
	}

	public void select(int index, boolean notify) {
		selected = index;
		style();
		if (notify && listener != null) {
			listener.onTabSelected(index);
		}
	}

	private void style() {
		int teal = getResources().getColor(R.color.ohds_primary);
		int grey = getResources().getColor(R.color.ohds_text_secondary);
		for (int i = 0; i < tabs.size(); i++) {
			TextView t = tabs.get(i);
			boolean on = i == selected;
			t.setTextColor(on ? teal : grey);
			GradientDrawable line = new GradientDrawable();
			line.setColor(on ? teal : getResources().getColor(R.color.ohds_divider));
			GradientDrawable fill = new GradientDrawable();
			fill.setColor(getResources().getColor(R.color.ohds_surface));
			LayerDrawable bg = new LayerDrawable(new android.graphics.drawable.Drawable[] { line, fill });
			bg.setLayerInset(1, 0, 0, 0, on ? dp(3) : dp(1));
			t.setBackgroundDrawable(bg);
			Object icon = t.getTag();
			if (icon instanceof Integer && ((Integer) icon) != 0) {
				t.setCompoundDrawablesWithIntrinsicBounds((Integer) icon, 0, 0, 0);
				if (t.getCompoundDrawables()[0] != null) {
					t.getCompoundDrawables()[0].mutate().setAlpha(on ? 255 : 140);
				}
			}
		}
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density);
	}
}
