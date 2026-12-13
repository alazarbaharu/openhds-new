package org.openhds.mobile.activity;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.openhds.mobile.R;
import org.openhds.mobile.utilities.MapNavigation;
import org.openhds.mobile.utilities.MbTiles;
import org.openhds.mobile.utilities.VillageMapView;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.provider.OpenableColumns;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Offline village map: the houses of the chosen area as points (orange: not
 * visited this round, green: visited), the tablet's position, and an
 * optional offline map file underneath. Works without internet. Tapping a
 * house shows it; "Open house" selects it on the field worker page.
 */
public class VillageMapActivity extends Activity {

	private static final int PICK_MAP = 41;
	private static final String PREF_MAP_FILE = "village_map_file";

	private String area, round;
	private VillageMapView map;
	private TextView legend;
	private LinearLayout card;
	private TextView cardTitle, cardText;
	private VillageMapView.Point chosen;
	private final List<WorkListActivity.House> houses = new ArrayList<WorkListActivity.House>();
	private MbTiles tiles;
	private Location here;
	private LocationListener gps;

	public static Intent intent(Context c, String areaExtId, String areaName, String roundNumber) {
		return new Intent(c, VillageMapActivity.class).putExtra(WorkListActivity.EXTRA_AREA, areaExtId)
				.putExtra(WorkListActivity.EXTRA_AREA_NAME, areaName).putExtra(WorkListActivity.EXTRA_ROUND, roundNumber);
	}

	@Override
	protected void attachBaseContext(Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		area = getIntent().getStringExtra(WorkListActivity.EXTRA_AREA);
		round = getIntent().getStringExtra(WorkListActivity.EXTRA_ROUND);
		String areaName = getIntent().getStringExtra(WorkListActivity.EXTRA_AREA_NAME);
		setTitle(getString(R.string.vmap_title, areaName == null ? area : areaName));
		if (getActionBar() != null) {
			getActionBar().setDisplayHomeAsUpEnabled(true);
		}

		FrameLayout root = new FrameLayout(this);
		map = new VillageMapView(this);
		root.addView(map);
		map.setListener(new VillageMapView.Listener() {
			public void onPointSelected(VillageMapView.Point p) {
				showCard(p);
			}
		});

		legend = new TextView(this);
		legend.setBackgroundResource(R.drawable.card_bg);
		legend.setPadding(dp(12), dp(8), dp(12), dp(8));
		legend.setTextColor(getResources().getColor(R.color.ohds_text));
		legend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
		FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
		llp.setMargins(dp(10), dp(10), dp(80), 0);
		root.addView(legend, llp);

		LinearLayout tools = new LinearLayout(this);
		tools.setOrientation(LinearLayout.VERTICAL);
		tools.addView(tool("+", new View.OnClickListener() {
			public void onClick(View v) {
				map.zoomBy(1);
			}
		}));
		tools.addView(tool("−", new View.OnClickListener() {
			public void onClick(View v) {
				map.zoomBy(-1);
			}
		}));
		tools.addView(tool("◎", new View.OnClickListener() {
			public void onClick(View v) {
				if (!map.centreOnMe()) {
					Toast.makeText(VillageMapActivity.this, R.string.vmap_no_position, Toast.LENGTH_SHORT).show();
				}
			}
		}));
		tools.addView(tool("↔", new View.OnClickListener() {
			public void onClick(View v) {
				map.fitAll();
			}
		}));
		FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
		tlp.setMargins(0, dp(10), dp(10), 0);
		root.addView(tools, tlp);

		card = new LinearLayout(this);
		card.setOrientation(LinearLayout.VERTICAL);
		card.setBackgroundResource(R.drawable.card_bg);
		card.setPadding(dp(16), dp(12), dp(16), dp(12));
		cardTitle = new TextView(this);
		cardTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
		cardTitle.setTypeface(Typeface.DEFAULT_BOLD);
		cardTitle.setTextColor(getResources().getColor(R.color.ohds_text));
		card.addView(cardTitle);
		cardText = new TextView(this);
		cardText.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
		card.addView(cardText);
		LinearLayout buttons = new LinearLayout(this);
		Button open = new Button(this);
		open.setText(R.string.house_qr_open);
		open.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				if (chosen != null) {
					setResult(RESULT_OK, new Intent().putExtra(WorkListActivity.RESULT_EXT_ID, chosen.id));
					finish();
				}
			}
		});
		Button nav = new Button(this);
		nav.setText(R.string.navigate_to_location);
		nav.setBackgroundResource(R.drawable.btn_secondary);
		nav.setTextColor(getResources().getColorStateList(R.color.btn_secondary_text));
		nav.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				if (chosen != null) {
					MapNavigation.navigate(VillageMapActivity.this, chosen.lat, chosen.lng, chosen.label);
				}
			}
		});
		LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
		buttons.addView(open, half);
		LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
		half2.leftMargin = dp(8);
		buttons.addView(nav, half2);
		LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		blp.topMargin = dp(8);
		card.addView(buttons, blp);
		FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
		clp.setMargins(dp(10), 0, dp(10), dp(36));
		root.addView(card, clp);
		card.setVisibility(View.GONE);

		setContentView(root);
		openMapFile(PreferenceManager.getDefaultSharedPreferences(this).getString(PREF_MAP_FILE, null));
		new LoadTask().execute();
	}

	private Button tool(String text, View.OnClickListener l) {
		Button b = new Button(this);
		b.setText(text);
		b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
		b.setPadding(0, 0, 0, 0);
		b.setOnClickListener(l);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(52), dp(52));
		lp.bottomMargin = dp(6);
		b.setLayoutParams(lp);
		return b;
	}

	private class LoadTask extends AsyncTask<Void, Void, List<WorkListActivity.House>> {
		@Override
		protected List<WorkListActivity.House> doInBackground(Void... v) {
			return WorkListActivity.loadHouses(VillageMapActivity.this, area, round);
		}

		@Override
		protected void onPostExecute(List<WorkListActivity.House> list) {
			houses.clear();
			houses.addAll(list);
			List<VillageMapView.Point> pts = new ArrayList<VillageMapView.Point>();
			for (WorkListActivity.House h : list) {
				if (h.hasGps) {
					pts.add(new VillageMapView.Point(h.extId, h.name == null || h.name.length() == 0 ? h.extId : h.name,
							h.lat, h.lng, h.visited));
				}
			}
			map.setPoints(pts);
			updateLegend();
		}
	}

	private void updateLegend() {
		int visited = 0, noGps = 0;
		for (WorkListActivity.House h : houses) {
			if (h.visited) {
				visited++;
			}
			if (!h.hasGps) {
				noGps++;
			}
		}
		StringBuilder s = new StringBuilder();
		s.append(getString(R.string.vmap_legend, houses.size() - visited, visited));
		if (noGps > 0) {
			s.append("\n").append(getString(R.string.vmap_no_gps, noGps));
		}
		s.append("\n").append(tiles == null ? getString(R.string.vmap_points_only) : getString(R.string.vmap_map_file, tiles.name));
		legend.setText(s.toString());
	}

	private void showCard(VillageMapView.Point p) {
		chosen = p;
		if (p == null) {
			card.setVisibility(View.GONE);
			return;
		}
		WorkListActivity.House h = null;
		for (WorkListActivity.House x : houses) {
			if (x.extId.equals(p.id)) {
				h = x;
			}
		}
		cardTitle.setText(p.label + " (" + p.id + ")");
		StringBuilder t = new StringBuilder();
		t.append(getString(p.done ? R.string.vmap_visited : R.string.vmap_not_visited, round));
		if (h != null) {
			t.append(" · ").append(getString(R.string.vmap_residents, h.residents));
		}
		if (here != null) {
			float[] r = new float[1];
			Location.distanceBetween(here.getLatitude(), here.getLongitude(), p.lat, p.lng, r);
			t.append(" · ").append(r[0] >= 1000 ? String.format(Locale.US, "%.1f km", r[0] / 1000)
					: String.format(Locale.US, "%.0f m", r[0]));
		}
		cardText.setText(t.toString());
		card.setVisibility(View.VISIBLE);
	}

	// ---------------- position ----------------

	@Override
	protected void onResume() {
		super.onResume();
		startGps();
	}

	@Override
	protected void onPause() {
		stopGps();
		super.onPause();
	}

	@SuppressWarnings("MissingPermission")
	private void startGps() {
		final LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
		gps = new LocationListener() {
			public void onLocationChanged(Location l) {
				if (here == null || l.getAccuracy() <= here.getAccuracy() + 10
						|| l.getTime() - here.getTime() > 30000) {
					here = l;
					map.setMyLocation(l.getLatitude(), l.getLongitude(), l.getAccuracy());
					if (chosen != null) {
						showCard(chosen);
					}
				}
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
				if (LocationManager.PASSIVE_PROVIDER.equals(p)) {
					continue;
				}
				Location last = lm.getLastKnownLocation(p);
				if (last != null && (here == null || last.getTime() > here.getTime())) {
					here = last;
				}
				lm.requestLocationUpdates(p, 3000, 2, gps);
			}
			if (here != null) {
				map.setMyLocation(here.getLatitude(), here.getLongitude(), here.getAccuracy());
			}
		} catch (SecurityException e) {
			gps = null;
		}
	}

	private void stopGps() {
		if (gps != null) {
			((LocationManager) getSystemService(LOCATION_SERVICE)).removeUpdates(gps);
			gps = null;
		}
	}

	// ---------------- map files ----------------

	private void openMapFile(String path) {
		if (tiles != null) {
			tiles.close();
			tiles = null;
		}
		File f = null;
		if (path != null && new File(path).isFile()) {
			f = new File(path);
		} else if (path == null) {
			List<File> all = MbTiles.files(this);
			f = all.isEmpty() ? null : all.get(0); // first file when none was chosen
		}
		if (f != null) {
			tiles = MbTiles.open(f);
		}
		map.setTiles(tiles);
		if (legend != null) {
			updateLegend();
		}
	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		menu.add(0, 1, 0, R.string.vmap_choose_file);
		menu.add(0, 2, 1, R.string.vmap_add_file);
		return true;
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			finish();
			return true;
		}
		if (item.getItemId() == 1) {
			chooseFile();
			return true;
		}
		if (item.getItemId() == 2) {
			Intent i = new Intent(android.os.Build.VERSION.SDK_INT >= 19 ? Intent.ACTION_OPEN_DOCUMENT
					: Intent.ACTION_GET_CONTENT);
			i.addCategory(Intent.CATEGORY_OPENABLE);
			i.setType("*/*");
			try {
				startActivityForResult(i, PICK_MAP);
			} catch (RuntimeException e) {
				Toast.makeText(this, R.string.vmap_how_to_copy, Toast.LENGTH_LONG).show();
			}
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	private void chooseFile() {
		final List<File> files = MbTiles.files(this);
		final CharSequence[] names = new CharSequence[files.size() + 1];
		names[0] = getString(R.string.vmap_points_only);
		for (int i = 0; i < files.size(); i++) {
			names[i + 1] = files.get(i).getName();
		}
		new AlertDialog.Builder(this).setTitle(R.string.vmap_choose_file)
				.setItems(names, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int which) {
						String path = which == 0 ? "" : files.get(which - 1).getAbsolutePath();
						PreferenceManager.getDefaultSharedPreferences(VillageMapActivity.this).edit()
								.putString(PREF_MAP_FILE, path).commit();
						openMapFile(path);
					}
				}).setNeutralButton(R.string.vmap_help, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int w) {
						new AlertDialog.Builder(VillageMapActivity.this).setTitle(R.string.vmap_add_file)
								.setMessage(getString(R.string.vmap_how_to_copy) + "\n\n" + MbTiles.folder(VillageMapActivity.this))
								.setPositiveButton(android.R.string.ok, null).show();
					}
				}).show();
	}

	@Override
	protected void onActivityResult(int requestCode, int resultCode, final Intent data) {
		if (requestCode != PICK_MAP || resultCode != RESULT_OK || data == null || data.getData() == null) {
			super.onActivityResult(requestCode, resultCode, data);
			return;
		}
		final Uri uri = data.getData();
		final ProgressDialog progress = ProgressDialog.show(this, null, getString(R.string.vmap_copying), true, false);
		new AsyncTask<Void, Void, Object>() {
			@Override
			protected Object doInBackground(Void... v) {
				try {
					return MbTiles.importFile(VillageMapActivity.this, uri, displayName(uri));
				} catch (Exception e) {
					return e;
				}
			}

			@Override
			protected void onPostExecute(Object r) {
				progress.dismiss();
				if (r instanceof File) {
					String path = ((File) r).getAbsolutePath();
					PreferenceManager.getDefaultSharedPreferences(VillageMapActivity.this).edit()
							.putString(PREF_MAP_FILE, path).commit();
					openMapFile(path);
					map.fitAll();
				} else {
					Toast.makeText(VillageMapActivity.this,
							getString(R.string.vmap_bad_file, ((Exception) r).getMessage()), Toast.LENGTH_LONG).show();
				}
			}
		}.execute();
	}

	private String displayName(Uri uri) {
		Cursor c = getContentResolver().query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null);
		if (c == null) {
			return uri.getLastPathSegment();
		}
		try {
			return c.moveToFirst() ? c.getString(0) : uri.getLastPathSegment();
		} finally {
			c.close();
		}
	}

	@Override
	protected void onDestroy() {
		if (tiles != null) {
			tiles.close();
		}
		super.onDestroy();
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
	}
}
