package org.openhds.mobile.activity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.openhds.mobile.R;
import org.openhds.mobile.database.queries.Converter;
import org.openhds.mobile.database.queries.Queries;
import org.openhds.mobile.utilities.GpsCapture;
import org.openhds.mobile.utilities.LayoutUtils;
import org.openhds.mobile.utilities.MapNavigation;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.location.Location;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

/**
 * Finds locations near the field worker. It takes a GPS reading (with live
 * satellites and accuracy), lists every location that has coordinates from the
 * nearest to the farthest with its distance and direction, and lets the user
 * either select a location or navigate to it on the map.
 */
public class ShowMapActivity extends Activity {

	@Override
	protected void attachBaseContext(android.content.Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}


	/** A reading this accurate is good enough to sort houses by distance. */
	private static final float SEARCH_ACCURACY = 10f;
	private static final int MAX_ROWS = 200;

	private static class Row {
		org.openhds.mobile.model.Location loc;
		double lat, lon;
		float distance, bearing;
	}

	private final List<Row> all = new ArrayList<Row>();
	private final List<Row> shown = new ArrayList<Row>();
	private Location here;
	private TextView status;
	private EditText filter;
	private RowAdapter adapter;

	public void onCreate(Bundle bundle) {
		super.onCreate(bundle);
		setTitle(R.string.nearby_title);
		if (getActionBar() != null) {
			getActionBar().setDisplayHomeAsUpEnabled(true);
		}

		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setBackgroundResource(R.color.ohds_background);
		int pad = dp(12);
		root.setPadding(pad, pad, pad, 0);

		LinearLayout top = new LinearLayout(this);
		top.setOrientation(LinearLayout.HORIZONTAL);
		top.setGravity(Gravity.CENTER_VERTICAL);
		status = new TextView(this);
		status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
		status.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
		top.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
		Button refresh = new Button(this);
		refresh.setText(R.string.nearby_refresh);
		LayoutUtils.setIcon(refresh, R.drawable.ic_gps);
		refresh.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				locate();
			}
		});
		top.addView(refresh);
		root.addView(top);

		filter = new EditText(this);
		filter.setHint(R.string.list_filter_hint);
		filter.setSingleLine(true);
		filter.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_search_teal, 0, 0, 0);
		filter.setCompoundDrawablePadding(dp(8));
		filter.addTextChangedListener(new TextWatcher() {
			public void beforeTextChanged(CharSequence s, int a, int b, int c) {
			}

			public void onTextChanged(CharSequence s, int a, int b, int c) {
			}

			public void afterTextChanged(Editable s) {
				applyFilter();
			}
		});
		root.addView(filter);

		ListView list = new ListView(this);
		adapter = new RowAdapter();
		list.setAdapter(adapter);
		list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
			public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
				choose(shown.get(position));
			}
		});
		TextView empty = new TextView(this);
		empty.setText(R.string.nearby_empty);
		empty.setPadding(0, dp(24), 0, 0);
		empty.setGravity(Gravity.CENTER_HORIZONTAL);
		root.addView(empty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT));
		list.setEmptyView(empty);
		root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
		setContentView(root);

		loadLocations();
		status.setText(R.string.nearby_no_fix);
		locate();
	}

	@Override
	public boolean onOptionsItemSelected(android.view.MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			finish();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
	}

	private void loadLocations() {
		all.clear();
		Cursor cursor = Queries.allLocations(getContentResolver());
		List<org.openhds.mobile.model.Location> locations = Converter.toLocationList(cursor);
		for (org.openhds.mobile.model.Location loc : locations) {
			Double lat = parse(loc.getLatitude());
			Double lon = parse(loc.getLongitude());
			if (lat == null || lon == null || (lat == 0 && lon == 0)) {
				continue;
			}
			Row r = new Row();
			r.loc = loc;
			r.lat = lat;
			r.lon = lon;
			all.add(r);
		}
	}

	static Double parse(String s) {
		if (s == null) {
			return null;
		}
		try {
			double d = Double.parseDouble(s.trim());
			return Double.isNaN(d) ? null : d;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private void locate() {
		GpsCapture.start(this, SEARCH_ACCURACY, R.string.nearby_gps_title, new GpsCapture.Listener() {
			public void onLocation(Location best) {
				here = best;
				sortByDistance();
			}
		});
	}

	private void sortByDistance() {
		float[] out = new float[2];
		for (Row r : all) {
			Location.distanceBetween(here.getLatitude(), here.getLongitude(), r.lat, r.lon, out);
			r.distance = out[0];
			r.bearing = out[1];
		}
		Collections.sort(all, new Comparator<Row>() {
			public int compare(Row a, Row b) {
				return Float.compare(a.distance, b.distance);
			}
		});
		status.setText(getString(R.string.nearby_status, here.getAccuracy(), all.size()));
		applyFilter();
	}

	private void applyFilter() {
		String q = filter.getText().toString().trim().toLowerCase(Locale.getDefault());
		shown.clear();
		if (here != null) {
			for (Row r : all) {
				if (q.length() == 0 || contains(r.loc.getName(), q) || contains(r.loc.getExtId(), q)) {
					shown.add(r);
					if (shown.size() >= MAX_ROWS) {
						break;
					}
				}
			}
		}
		adapter.notifyDataSetChanged();
	}

	private static boolean contains(String s, String q) {
		return s != null && s.toLowerCase(Locale.getDefault()).contains(q);
	}

	private void choose(final Row r) {
		String[] items = { getString(R.string.nearby_select), getString(R.string.navigate_lbl),
				getString(R.string.show_on_map_lbl) };
		new AlertDialog.Builder(this)
				.setTitle(r.loc.getName() + " (" + r.loc.getExtId() + ")")
				.setItems(items, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int which) {
						if (which == 0) {
							Intent i = new Intent();
							i.putExtra("name", r.loc.getName());
							i.putExtra("extId", r.loc.getExtId());
							setResult(Activity.RESULT_OK, i);
							finish();
						} else if (which == 1) {
							MapNavigation.navigate(ShowMapActivity.this, r.lat, r.lon, r.loc.getName());
						} else {
							MapNavigation.showOnMap(ShowMapActivity.this, r.lat, r.lon, r.loc.getName());
						}
					}
				}).show();
	}

	private class RowAdapter extends BaseAdapter {
		public int getCount() {
			return shown.size();
		}

		public Object getItem(int position) {
			return shown.get(position);
		}

		public long getItemId(int position) {
			return position;
		}

		public View getView(int position, View convertView, ViewGroup parent) {
			final Row r = shown.get(position);
			LinearLayout row = new LinearLayout(ShowMapActivity.this);
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(dp(8), dp(10), dp(4), dp(10));

			LinearLayout text = new LinearLayout(ShowMapActivity.this);
			text.setOrientation(LinearLayout.VERTICAL);
			TextView name = new TextView(ShowMapActivity.this);
			name.setText(r.loc.getName());
			name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
			name.setTypeface(Typeface.DEFAULT_BOLD);
			name.setTextColor(getResources().getColor(R.color.ohds_text));
			TextView id = new TextView(ShowMapActivity.this);
			id.setText(r.loc.getExtId());
			id.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
			text.addView(name);
			text.addView(id);
			row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

			TextView dist = new TextView(ShowMapActivity.this);
			String where = GpsCapture.formatDistance(ShowMapActivity.this, r.distance);
			if (r.distance >= 5) {
				where += "\n" + MapNavigation.compassPoint(ShowMapActivity.this, r.bearing);
			}
			dist.setText(where);
			dist.setGravity(Gravity.RIGHT);
			dist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
			dist.setTextColor(getResources().getColor(R.color.ohds_value));
			dist.setPadding(dp(8), 0, dp(8), 0);
			row.addView(dist);

			ImageButton nav = new ImageButton(ShowMapActivity.this);
			nav.setImageResource(R.drawable.ic_navigate_teal);
			nav.setBackgroundResource(android.R.color.transparent);
			nav.setContentDescription(getString(R.string.navigate_lbl));
			nav.setPadding(dp(8), dp(8), dp(8), dp(8));
			nav.setScaleType(android.widget.ImageView.ScaleType.CENTER);
			nav.setFocusable(false);
			nav.setOnClickListener(new View.OnClickListener() {
				public void onClick(View v) {
					MapNavigation.navigate(ShowMapActivity.this, r.lat, r.lon, r.loc.getName());
				}
			});
			row.addView(nav, new LinearLayout.LayoutParams(dp(48), dp(48)));
			return row;
		}
	}
}
