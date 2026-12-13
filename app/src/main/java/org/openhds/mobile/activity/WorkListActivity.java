package org.openhds.mobile.activity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.R;
import org.openhds.mobile.utilities.TabStrip;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationManager;
import android.os.AsyncTask;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The round's work list: the houses in the chosen area, those not visited yet in this round
 * first, nearest first. Tapping a house selects it on the field worker page.
 */
public class WorkListActivity extends Activity {

	public static final String EXTRA_AREA = "area";
	public static final String EXTRA_AREA_NAME = "areaName";
	public static final String EXTRA_ROUND = "round";
	/** Result: the chosen house's extId. */
	public static final String RESULT_EXT_ID = "extId";

	private String area, round;
	private TabStrip tabs;
	private TextView summary;
	private ProgressBar bar;
	private LinearLayout listBox;
	private final List<House> toVisit = new ArrayList<House>();
	private final List<House> visited = new ArrayList<House>();

	static class House {
		String extId, name;
		double lat, lng;
		boolean hasGps;
		boolean visited;
		int residents;
		float distance = -1;
	}

	public static Intent intent(Context c, String areaExtId, String areaName, String roundNumber) {
		Intent i = new Intent(c, WorkListActivity.class);
		i.putExtra(EXTRA_AREA, areaExtId);
		i.putExtra(EXTRA_AREA_NAME, areaName);
		i.putExtra(EXTRA_ROUND, roundNumber);
		return i;
	}

	@Override
	protected void attachBaseContext(Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		area = getIntent().getStringExtra(EXTRA_AREA);
		round = getIntent().getStringExtra(EXTRA_ROUND);
		String areaName = getIntent().getStringExtra(EXTRA_AREA_NAME);
		setTitle(getString(R.string.work_title, areaName == null ? area : areaName, round));
		if (getActionBar() != null) {
			getActionBar().setDisplayHomeAsUpEnabled(true);
		}
		LinearLayout outer = new LinearLayout(this);
		outer.setOrientation(LinearLayout.VERTICAL);
		outer.setBackgroundResource(R.color.ohds_background);

		LinearLayout head = new LinearLayout(this);
		head.setOrientation(LinearLayout.VERTICAL);
		head.setPadding(dp(16), dp(12), dp(16), dp(8));
		summary = new TextView(this);
		summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
		summary.setTextColor(getResources().getColor(R.color.ohds_text));
		head.addView(summary);
		bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
		bar.setMax(100);
		head.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12)));
		outer.addView(head);

		tabs = new TabStrip(this);
		tabs.addTab(getString(R.string.work_tab_to_visit), 0);
		tabs.addTab(getString(R.string.work_tab_visited), 0);
		tabs.setListener(new TabStrip.Listener() {
			public void onTabSelected(int index) {
				show();
			}
		});
		outer.addView(tabs);

		ScrollView scroll = new ScrollView(this);
		listBox = new LinearLayout(this);
		listBox.setOrientation(LinearLayout.VERTICAL);
		listBox.setPadding(dp(16), dp(8), dp(16), dp(16));
		scroll.addView(listBox);
		outer.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
		setContentView(outer);
		new LoadTask().execute();
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			finish();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	private class LoadTask extends AsyncTask<Void, Void, Void> {
		@Override
		protected Void doInBackground(Void... v) {
			load();
			return null;
		}

		@Override
		protected void onPostExecute(Void v) {
			int total = toVisit.size() + visited.size();
			int pct = total == 0 ? 0 : visited.size() * 100 / total;
			summary.setText(getString(R.string.work_summary, visited.size(), total, pct));
			bar.setProgress(pct);
			tabs.setTitle(0, getString(R.string.work_tab_to_visit) + " (" + toVisit.size() + ")");
			tabs.setTitle(1, getString(R.string.work_tab_visited) + " (" + visited.size() + ")");
			show();
			if (!hadPosition) {
				waitForPosition();
			}
		}
	}

	private boolean hadPosition;
	private android.location.LocationListener positionListener;

	/** No position yet: ask for one fix, then sort by distance. */
	@SuppressWarnings("MissingPermission")
	private void waitForPosition() {
		final LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
		positionListener = new android.location.LocationListener() {
			public void onLocationChanged(Location l) {
				lm.removeUpdates(this);
				positionListener = null;
				applyPosition(l);
				show();
			}

			public void onStatusChanged(String p, int s, Bundle b) {
			}

			public void onProviderEnabled(String p) {
			}

			public void onProviderDisabled(String p) {
			}
		};
		try {
			for (String p : lm.getProviders(true)) {
				if (!LocationManager.PASSIVE_PROVIDER.equals(p)) {
					lm.requestLocationUpdates(p, 0, 0, positionListener);
				}
			}
		} catch (SecurityException e) {
			positionListener = null;
		}
	}

	@Override
	protected void onDestroy() {
		if (positionListener != null) {
			((LocationManager) getSystemService(LOCATION_SERVICE)).removeUpdates(positionListener);
		}
		super.onDestroy();
	}

	private void applyPosition(Location here) {
		for (List<House> list : java.util.Arrays.asList(toVisit, visited)) {
			for (House h : list) {
				if (h.hasGps) {
					float[] r = new float[1];
					Location.distanceBetween(here.getLatitude(), here.getLongitude(), h.lat, h.lng, r);
					h.distance = r[0];
				}
			}
			Collections.sort(list, ORDER);
		}
	}

	private static final Comparator<House> ORDER = new Comparator<House>() {
		public int compare(House a, House b) {
			if (a.distance >= 0 && b.distance >= 0) {
				return Float.compare(a.distance, b.distance);
			}
			if (a.distance >= 0 != b.distance >= 0) {
				return a.distance >= 0 ? -1 : 1;
			}
			return String.valueOf(a.name).compareToIgnoreCase(String.valueOf(b.name));
		}
	};

	/** Reads the area's houses, this round's visits and the residents. Background thread. */
	private void load() {
		for (House h : loadHouses(this, area, round)) {
			(h.visited ? visited : toVisit).add(h);
		}
		Location here = lastKnown();
		hadPosition = here != null;
		if (here != null) {
			applyPosition(here);
		} else {
			Collections.sort(toVisit, ORDER);
			Collections.sort(visited, ORDER);
		}
	}

	/**
	 * The houses in the area (and every area below it), with this round's
	 * visits and the number of residents. Also used by the village map.
	 */
	static List<House> loadHouses(Context ctx, String area, String round) {
		Set<String> areas = descendants(ctx, area);
		Map<String, House> houses = new HashMap<String, House>();
		Cursor c = ctx.getContentResolver().query(OpenHDS.Locations.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.Locations.COLUMN_LOCATION_EXTID, OpenHDS.Locations.COLUMN_LOCATION_NAME,
						OpenHDS.Locations.COLUMN_LOCATION_LATITUDE, OpenHDS.Locations.COLUMN_LOCATION_LONGITUDE,
						OpenHDS.Locations.COLUMN_LOCATION_HIERARCHY },
				null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					if (!areas.contains(c.getString(4))) {
						continue;
					}
					House h = new House();
					h.extId = c.getString(0);
					h.name = c.getString(1);
					try {
						h.lat = Double.parseDouble(c.getString(2));
						h.lng = Double.parseDouble(c.getString(3));
						h.hasGps = !(h.lat == 0 && h.lng == 0);
					} catch (Exception e) {
						h.hasGps = false;
					}
					houses.put(h.extId, h);
				}
			} finally {
				c.close();
			}
		}
		Set<String> done = new HashSet<String>();
		c = ctx.getContentResolver().query(OpenHDS.Visits.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.Visits.COLUMN_VISIT_LOCATION }, OpenHDS.Visits.COLUMN_VISIT_ROUND + "=?",
				new String[] { round }, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					done.add(c.getString(0));
				}
			} finally {
				c.close();
			}
		}
		c = ctx.getContentResolver().query(OpenHDS.Individuals.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE, OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE },
				null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					House h = houses.get(c.getString(0));
					String end = c.getString(1);
					if (h != null && !"DTH".equals(end) && !"OMG".equals(end)) {
						h.residents++;
					}
				}
			} finally {
				c.close();
			}
		}
		List<House> out = new ArrayList<House>(houses.values());
		for (House h : out) {
			h.visited = done.contains(h.extId);
		}
		return out;
	}

	/** The area and every hierarchy item below it. */
	static Set<String> descendants(Context ctx, String root) {
		Map<String, List<String>> children = new HashMap<String, List<String>>();
		Cursor c = ctx.getContentResolver().query(OpenHDS.HierarchyItems.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.HierarchyItems.COLUMN_HIERARCHY_EXTID, OpenHDS.HierarchyItems.COLUMN_HIERARCHY_PARENT },
				null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					List<String> l = children.get(c.getString(1));
					if (l == null) {
						l = new ArrayList<String>();
						children.put(c.getString(1), l);
					}
					l.add(c.getString(0));
				}
			} finally {
				c.close();
			}
		}
		Set<String> out = new HashSet<String>();
		List<String> todo = new ArrayList<String>();
		todo.add(root);
		while (!todo.isEmpty()) {
			String x = todo.remove(todo.size() - 1);
			if (x != null && out.add(x) && children.containsKey(x)) {
				todo.addAll(children.get(x));
			}
		}
		return out;
	}

	@SuppressWarnings("MissingPermission")
	private Location lastKnown() {
		try {
			LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
			Location best = null;
			for (String p : lm.getProviders(true)) {
				Location l = lm.getLastKnownLocation(p);
				if (l != null && (best == null || l.getTime() > best.getTime())) {
					best = l;
				}
			}
			return best;
		} catch (SecurityException e) {
			return null;
		}
	}

	private void show() {
		listBox.removeAllViews();
		List<House> list = tabs.getSelected() == 0 ? toVisit : visited;
		if (list.isEmpty()) {
			TextView t = new TextView(this);
			t.setText(tabs.getSelected() == 0 ? R.string.work_all_done : R.string.work_none_visited);
			t.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
			t.setPadding(dp(4), dp(12), dp(4), dp(12));
			listBox.addView(t);
			return;
		}
		for (final House h : list) {
			LinearLayout row = new LinearLayout(this);
			row.setOrientation(LinearLayout.VERTICAL);
			row.setBackgroundResource(R.drawable.card_bg);
			row.setPadding(dp(16), dp(12), dp(16), dp(12));
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.bottomMargin = dp(8);
			TextView name = new TextView(this);
			name.setText(h.name + "  (" + h.extId + ")");
			name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
			name.setTypeface(Typeface.DEFAULT_BOLD);
			name.setTextColor(getResources().getColor(R.color.ohds_text));
			row.addView(name);
			TextView sub = new TextView(this);
			String dist = h.distance < 0 ? getString(R.string.work_no_distance)
					: h.distance < 1000 ? getString(R.string.work_meters, Math.round(h.distance))
							: getString(R.string.work_km, String.format(java.util.Locale.US, "%.1f", h.distance / 1000));
			sub.setText(getString(R.string.work_row, h.residents, dist));
			sub.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
			row.addView(sub);
			row.setClickable(true);
			row.setOnClickListener(new View.OnClickListener() {
				public void onClick(View v) {
					setResult(RESULT_OK, new Intent().putExtra(RESULT_EXT_ID, h.extId));
					finish();
				}
			});
			listBox.addView(row, lp);
		}
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
	}
}
