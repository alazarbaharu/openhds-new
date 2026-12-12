package org.openhds.mobile.activity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.openhds.mobile.R;
import org.openhds.mobile.model.Round;
import org.openhds.mobile.utilities.CoverageReport;
import org.openhds.mobile.utilities.CoverageReport.Area;
import org.openhds.mobile.utilities.CoverageReport.FormCount;
import org.openhds.mobile.utilities.CoverageReport.House;
import org.openhds.mobile.utilities.CoverageReport.Node;
import org.openhds.mobile.utilities.DeviceTimeCheck;
import org.openhds.mobile.utilities.MapNavigation;
import org.openhds.mobile.utilities.TabStrip;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Round dashboard: coverage per kebele and village, the houses with residents
 * that are not visited yet, and how many of each form were collected in the
 * round. Started for a result from the field-worker screen, "Select" on a house
 * returns it like the nearby-locations screen does.
 */
public class DashboardActivity extends Activity {

	@Override
	protected void attachBaseContext(android.content.Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}


	public static final String EXTRA_CAN_SELECT = "canSelect";
	/** Optional hierarchy extId to open the dashboard on (the field worker's current area). */
	public static final String EXTRA_AREA = "area";
	private static final String PREFS = "dashboard";
	private static final String PREF_PATH = "areaPath";
	private static final String PREF_ALL = "areaAll";

	private CoverageReport.Hierarchy hierarchy;
	/** Chosen hierarchy items, from the top level down. */
	private final List<Node> path = new ArrayList<Node>();
	/** "All villages" chosen under the last item of path. */
	private boolean allUnderLast;
	private LinearLayout areaBox;
	private int loadSeq;

	private List<Round> rounds;
	private Round round;
	private CoverageReport report;

	private TextView roundText;
	private TabStrip tabs;
	private ScrollView summaryView, eventsView;
	private LinearLayout summaryBox, eventsBox, notVisitedBox;
	private ProgressBar loading;
	private EditText filter;
	private final List<House> shown = new ArrayList<House>();
	private HouseAdapter adapter;
	private TextView emptyNotVisited;

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		setTitle(R.string.dashboard_title);
		if (getActionBar() != null) {
			getActionBar().setDisplayHomeAsUpEnabled(true);
		}

		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setBackgroundResource(R.color.ohds_background);

		roundText = new TextView(this);
		roundText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
		roundText.setTextColor(getResources().getColor(R.color.ohds_value));
		roundText.setTypeface(Typeface.DEFAULT_BOLD);
		roundText.setPadding(dp(16), dp(12), dp(16), dp(4));
		roundText.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_event_teal, 0, 0, 0);
		roundText.setCompoundDrawablePadding(dp(8));
		roundText.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				chooseRound();
			}
		});
		root.addView(roundText);

		areaBox = new LinearLayout(this);
		areaBox.setOrientation(LinearLayout.VERTICAL);
		areaBox.setPadding(dp(12), 0, dp(12), dp(4));
		root.addView(areaBox);

		tabs = new TabStrip(this);
		tabs.addTab(getString(R.string.dashboard_tab_coverage), R.drawable.ic_chart);
		tabs.addTab(getString(R.string.dashboard_tab_not_visited), R.drawable.ic_place);
		tabs.addTab(getString(R.string.dashboard_tab_events), R.drawable.ic_list);
		tabs.setListener(new TabStrip.Listener() {
			public void onTabSelected(int index) {
				showTab(index);
			}
		});
		root.addView(tabs);

		FrameLayout content = new FrameLayout(this);
		root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

		summaryView = new ScrollView(this);
		summaryBox = column();
		summaryView.addView(summaryBox);
		content.addView(summaryView);

		notVisitedBox = column();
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
		notVisitedBox.addView(filter);
		ListView list = new ListView(this);
		adapter = new HouseAdapter();
		list.setAdapter(adapter);
		list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
			public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
				choose(shown.get(pos));
			}
		});
		emptyNotVisited = new TextView(this);
		emptyNotVisited.setGravity(Gravity.CENTER_HORIZONTAL);
		emptyNotVisited.setPadding(0, dp(24), 0, 0);
		notVisitedBox.addView(emptyNotVisited);
		list.setEmptyView(emptyNotVisited);
		notVisitedBox.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
		content.addView(notVisitedBox);

		eventsView = new ScrollView(this);
		eventsBox = column();
		eventsView.addView(eventsBox);
		content.addView(eventsView);

		loading = new ProgressBar(this);
		FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER);
		content.addView(loading, lp);

		setContentView(root);

		rounds = DeviceTimeCheck.rounds(getContentResolver());
		round = DeviceTimeCheck.currentRound(rounds, System.currentTimeMillis());
		int tab = state == null ? 0 : state.getInt("tab", 0);
		tabs.select(tab, false);
		showTab(tab);
		roundText.setText(roundLabel(round) + (rounds != null && rounds.size() > 1 ? "  ▾" : ""));
		loadHierarchy();
	}

	// ---- Area (hierarchy) choice ----

	private void loadHierarchy() {
		loading.setVisibility(View.VISIBLE);
		new AsyncTask<Void, Void, CoverageReport.Hierarchy>() {
			@Override
			protected CoverageReport.Hierarchy doInBackground(Void... v) {
				return CoverageReport.loadHierarchy(getContentResolver());
			}

			@Override
			protected void onPostExecute(CoverageReport.Hierarchy h) {
				if (isFinishing()) {
					return;
				}
				hierarchy = h;
				restorePath();
				buildAreaChoosers();
				load();
			}
		}.execute();
	}

	/** Opens on the field worker's current area if given, else on the last area used. */
	private void restorePath() {
		path.clear();
		allUnderLast = false;
		String area = getIntent().getStringExtra(EXTRA_AREA);
		if (area != null && hierarchy.byId.containsKey(area)) {
			Node n = hierarchy.byId.get(area);
			while (n != null && !path.contains(n)) {
				path.add(0, n);
				n = n.parent == null ? null : hierarchy.byId.get(n.parent);
			}
			// A kebele chosen on the main screen: show all its villages.
			allUnderLast = !path.isEmpty() && !path.get(path.size() - 1).isLeaf() && allLeaves(path.get(path.size() - 1));
			if (!path.isEmpty() && (path.get(path.size() - 1).isLeaf() || allUnderLast)) {
				return;
			}
			path.clear();
			allUnderLast = false;
		}
		SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
		String saved = p.getString(PREF_PATH, "");
		List<Node> options = hierarchy.roots;
		for (String id : TextUtils.split(saved, "\\|")) {
			Node found = null;
			for (Node o : options) {
				if (o.extId.equals(id)) {
					found = o;
				}
			}
			if (found == null) {
				break;
			}
			path.add(found);
			options = found.children;
		}
		allUnderLast = p.getBoolean(PREF_ALL, false) && !path.isEmpty() && allLeaves(path.get(path.size() - 1));
	}

	private void savePath() {
		List<String> ids = new ArrayList<String>();
		for (Node n : path) {
			ids.add(n.extId);
		}
		getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(PREF_PATH, TextUtils.join("|", ids))
				.putBoolean(PREF_ALL, allUnderLast).apply();
	}

	private static boolean allLeaves(Node n) {
		if (n.children.isEmpty()) {
			return false;
		}
		for (Node c : n.children) {
			if (!c.isLeaf()) {
				return false;
			}
		}
		return true;
	}

	/** The area to report on, or null while no village (or "all villages") is chosen yet. */
	private Node scope() {
		if (path.isEmpty()) {
			return null;
		}
		Node last = path.get(path.size() - 1);
		return last.isLeaf() || allUnderLast ? last : null;
	}

	/** One drop-down per level, from the top of the hierarchy down to the villages. */
	private void buildAreaChoosers() {
		areaBox.removeAllViews();
		List<Node> options = hierarchy.roots;
		Node parent = null;
		for (int depth = 0; !options.isEmpty(); depth++) {
			Node chosen = depth < path.size() ? path.get(depth) : null;
			addChooser(depth, parent, options, chosen);
			if (chosen == null || chosen.isLeaf()) {
				break;
			}
			parent = chosen;
			options = chosen.children;
		}
	}

	private void addChooser(final int depth, final Node parent, final List<Node> options, Node chosen) {
		String level = options.get(0).level;
		if (level == null || level.length() == 0) {
			level = getString(R.string.dashboard_area);
		}
		final boolean canAll = parent != null && allLeaves(parent);
		List<String> labels = new ArrayList<String>();
		labels.add(getString(R.string.dashboard_choose_level, level));
		if (canAll) {
			labels.add(getString(R.string.dashboard_all_in, parent.toString(), options.size()));
		}
		int selected = 0;
		for (int i = 0; i < options.size(); i++) {
			labels.add(options.get(i).toString());
			if (options.get(i) == chosen) {
				selected = i + (canAll ? 2 : 1);
			}
		}
		if (canAll && chosen == null && allUnderLast && depth == path.size()) {
			selected = 1;
		}

		LinearLayout row = new LinearLayout(this);
		row.setOrientation(LinearLayout.HORIZONTAL);
		row.setGravity(Gravity.CENTER_VERTICAL);
		TextView label = new TextView(this);
		label.setText(level);
		label.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
		label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
		row.addView(label, new LinearLayout.LayoutParams(dp(130), ViewGroup.LayoutParams.WRAP_CONTENT));
		Spinner spinner = new Spinner(this);
		ArrayAdapter<String> a = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, labels);
		a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
		spinner.setAdapter(a);
		spinner.setSelection(selected, false);
		final int[] current = { selected };
		spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
			public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
				if (pos == current[0]) {
					return;
				}
				current[0] = pos;
				while (path.size() > depth) {
					path.remove(path.size() - 1);
				}
				allUnderLast = false;
				if (canAll && pos == 1) {
					allUnderLast = true;
				} else if (pos > 0) {
					path.add(options.get(pos - (canAll ? 2 : 1)));
				}
				savePath();
				areaBox.post(new Runnable() {
					public void run() {
						buildAreaChoosers();
						load();
					}
				});
			}

			public void onNothingSelected(AdapterView<?> p) {
			}
		});
		row.addView(spinner, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
		areaBox.addView(row);
	}

	@Override
	protected void onSaveInstanceState(Bundle out) {
		super.onSaveInstanceState(out);
		out.putInt("tab", tabs.getSelected());
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			finish();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	private LinearLayout column() {
		LinearLayout l = new LinearLayout(this);
		l.setOrientation(LinearLayout.VERTICAL);
		l.setPadding(dp(12), dp(8), dp(12), dp(12));
		return l;
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
	}

	private void showTab(int i) {
		summaryView.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
		notVisitedBox.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
		eventsView.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
	}

	private void chooseRound() {
		if (rounds == null || rounds.size() < 2) {
			return;
		}
		String[] names = new String[rounds.size()];
		int checked = -1;
		for (int i = 0; i < rounds.size(); i++) {
			names[i] = roundLabel(rounds.get(i));
			if (rounds.get(i) == round) {
				checked = i;
			}
		}
		new AlertDialog.Builder(this).setTitle(R.string.dashboard_choose_round)
				.setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int which) {
						d.dismiss();
						round = rounds.get(which);
						load();
					}
				}).show();
	}

	private String roundLabel(Round r) {
		if (r == null) {
			return getString(R.string.dashboard_no_round);
		}
		return getString(R.string.dashboard_round, r.getRoundNumber(), org.openhds.mobile.utilities.EthiopianCalendar.display(this, day(r.getStartDate())),
				org.openhds.mobile.utilities.EthiopianCalendar.display(this, day(r.getEndDate())));
	}

	private static String day(String s) {
		return s == null ? "" : (s.length() > 10 ? s.substring(0, 10) : s);
	}

	private void load() {
		roundText.setText(roundLabel(round) + (rounds != null && rounds.size() > 1 ? "  ▾" : ""));
		if (hierarchy == null) {
			return;
		}
		final int seq = ++loadSeq;
		final Node scope = scope();
		if (scope == null) {
			loading.setVisibility(View.GONE);
			report = null;
			renderChooseArea();
			return;
		}
		loading.setVisibility(View.VISIBLE);
		new AsyncTask<Void, Void, CoverageReport>() {
			@Override
			protected CoverageReport doInBackground(Void... v) {
				return CoverageReport.build(getContentResolver(), round, hierarchy, scope);
			}

			@Override
			protected void onPostExecute(CoverageReport r) {
				if (isFinishing() || seq != loadSeq) {
					return; // an older load; a newer choice is on its way
				}
				report = r;
				loading.setVisibility(View.GONE);
				render();
			}
		}.execute();
	}

	// ---- Rendering ----

	private void render() {
		tabs.setTitle(1, getString(R.string.dashboard_tab_not_visited) + " (" + report.notVisited.size() + ")");
		renderSummary();
		applyFilter();
		renderEvents();
	}

	/** Shown until a village is chosen: nothing is read yet, so the screen opens at once. */
	private void renderChooseArea() {
		tabs.setTitle(1, getString(R.string.dashboard_tab_not_visited));
		summaryBox.removeAllViews();
		eventsBox.removeAllViews();
		shown.clear();
		adapter.notifyDataSetChanged();
		String msg = hierarchy.byId.isEmpty() ? getString(R.string.dashboard_no_locations)
				: getString(R.string.dashboard_choose_area_hint);
		summaryBox.addView(small(msg));
		eventsBox.addView(small(msg));
		emptyNotVisited.setText(msg);
	}

	private String pct(Area a) {
		float c = a.coverage();
		return c < 0 ? "–" : String.format(Locale.getDefault(), "%.0f%%", c);
	}

	private void renderSummary() {
		summaryBox.removeAllViews();
		Area t = report.total;

		LinearLayout card = card();
		LinearLayout stats = new LinearLayout(this);
		stats.setOrientation(LinearLayout.HORIZONTAL);
		stats.addView(stat(String.valueOf(t.withResidents), getString(R.string.dashboard_houses), R.color.ohds_text), weight());
		stats.addView(stat(String.valueOf(t.visited), getString(R.string.dashboard_visited), R.color.ohds_success), weight());
		stats.addView(stat(String.valueOf(t.notVisited()), getString(R.string.dashboard_not_visited), R.color.ohds_warning), weight());
		stats.addView(stat(pct(t), getString(R.string.dashboard_coverage), R.color.ohds_primary), weight());
		card.addView(stats);
		card.addView(bar(t.coverage()));
		TextView note = small(getString(R.string.dashboard_note, t.empty, report.visitsInRound));
		note.setPadding(0, dp(8), 0, 0);
		card.addView(note);
		summaryBox.addView(card);

		if (report.kebeles.isEmpty()) {
			summaryBox.addView(small(getString(R.string.dashboard_no_locations)));
			return;
		}

		LinearLayout table = card();
		String kebeleLevel = report.kebeleLevel == null ? getString(R.string.dashboard_kebele) : report.kebeleLevel;
		String villageLevel = report.villageLevel == null ? getString(R.string.dashboard_village) : report.villageLevel;
		table.addView(row(kebeleLevel + " / " + villageLevel, getString(R.string.dashboard_houses),
				getString(R.string.dashboard_visited), getString(R.string.dashboard_not_visited),
				getString(R.string.dashboard_coverage), true, false));
		for (Area k : report.kebeles) {
			table.addView(divider());
			table.addView(row(k.name, "" + k.withResidents, "" + k.visited, "" + k.notVisited(), pct(k), true, true));
			for (Area v : k.children) {
				table.addView(row("   " + v.name, "" + v.withResidents, "" + v.visited, "" + v.notVisited(), pct(v),
						false, false));
			}
		}
		summaryBox.addView(table);
	}

	private void renderEvents() {
		eventsBox.removeAllViews();
		LinearLayout card = card();
		TextView head = new TextView(this);
		head.setText(R.string.dashboard_events_title);
		head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
		head.setTypeface(Typeface.DEFAULT_BOLD);
		head.setTextColor(getResources().getColor(R.color.ohds_text));
		card.addView(head);
		if (report.forms.isEmpty()) {
			card.addView(small(getString(R.string.dashboard_no_events)));
		} else {
			card.addView(row(getString(R.string.dashboard_form), getString(R.string.dashboard_finished),
					getString(R.string.dashboard_drafts), null, null, true, false));
			int total = 0, drafts = 0;
			for (FormCount f : report.forms) {
				card.addView(divider());
				card.addView(row(f.name, "" + f.finished, "" + f.drafts, null, null, false, false));
				total += f.finished;
				drafts += f.drafts;
			}
			card.addView(divider());
			card.addView(row(getString(R.string.dashboard_total), "" + total, "" + drafts, null, null, true, true));
		}
		eventsBox.addView(card);
		eventsBox.addView(small(getString(R.string.dashboard_events_note)));
	}

	private LinearLayout.LayoutParams weight() {
		return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
	}

	private LinearLayout card() {
		LinearLayout l = new LinearLayout(this);
		l.setOrientation(LinearLayout.VERTICAL);
		l.setBackgroundResource(R.drawable.card_bg);
		l.setPadding(dp(16), dp(12), dp(16), dp(12));
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.bottomMargin = dp(12);
		l.setLayoutParams(lp);
		return l;
	}

	private View stat(String value, String label, int color) {
		LinearLayout l = new LinearLayout(this);
		l.setOrientation(LinearLayout.VERTICAL);
		l.setGravity(Gravity.CENTER_HORIZONTAL);
		TextView v = new TextView(this);
		v.setText(value);
		v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
		v.setTypeface(Typeface.DEFAULT_BOLD);
		v.setTextColor(getResources().getColor(color));
		TextView t = new TextView(this);
		t.setText(label);
		t.setGravity(Gravity.CENTER_HORIZONTAL);
		t.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
		l.addView(v);
		l.addView(t);
		return l;
	}

	private View bar(float coverage) {
		ProgressBar p = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
		p.setMax(1000);
		p.setProgress(coverage < 0 ? 0 : Math.round(coverage * 10));
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12));
		lp.topMargin = dp(12);
		p.setLayoutParams(lp);
		return p;
	}

	private TextView small(String s) {
		TextView t = new TextView(this);
		t.setText(s);
		t.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
		t.setPadding(dp(4), dp(4), dp(4), dp(4));
		return t;
	}

	private View divider() {
		View v = new View(this);
		v.setBackgroundResource(R.color.ohds_divider);
		v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
		return v;
	}

	private View row(String name, String a, String b, String c, String d, boolean bold, boolean shaded) {
		LinearLayout l = new LinearLayout(this);
		l.setOrientation(LinearLayout.HORIZONTAL);
		l.setPadding(dp(4), dp(8), dp(4), dp(8));
		if (shaded) {
			l.setBackgroundResource(R.color.ohds_primary_light);
		}
		l.addView(cell(name, bold, Gravity.LEFT), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2.2f));
		for (String s : new String[] { a, b, c, d }) {
			if (s != null) {
				l.addView(cell(s, bold, Gravity.RIGHT), weight());
			}
		}
		return l;
	}

	private TextView cell(String s, boolean bold, int gravity) {
		TextView t = new TextView(this);
		t.setText(s);
		t.setGravity(gravity);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
		t.setTextColor(getResources().getColor(R.color.ohds_text));
		if (bold) {
			t.setTypeface(Typeface.DEFAULT_BOLD);
		}
		return t;
	}

	// ---- Not visited ----

	private void applyFilter() {
		shown.clear();
		if (report != null) {
			String q = filter.getText().toString().trim().toLowerCase(Locale.getDefault());
			for (House h : report.notVisited) {
				if (q.length() == 0 || has(h.name, q) || has(h.extId, q) || has(h.village, q)) {
					shown.add(h);
				}
			}
			emptyNotVisited.setText(report.notVisited.isEmpty() ? R.string.dashboard_all_visited
					: R.string.dashboard_no_match);
		}
		adapter.notifyDataSetChanged();
	}

	private static boolean has(String s, String q) {
		return s != null && s.toLowerCase(Locale.getDefault()).contains(q);
	}

	private void choose(final House h) {
		final boolean canSelect = getIntent().getBooleanExtra(EXTRA_CAN_SELECT, false);
		final boolean hasGps = h.lat != null && h.lon != null;
		List<String> items = new ArrayList<String>();
		if (canSelect) {
			items.add(getString(R.string.nearby_select));
		}
		if (hasGps) {
			items.add(getString(R.string.navigate_lbl));
			items.add(getString(R.string.show_on_map_lbl));
		}
		if (items.isEmpty()) {
			return;
		}
		new AlertDialog.Builder(this).setTitle(h.name + " (" + h.extId + ")")
				.setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int which) {
						int i = canSelect ? which : which + 1;
						if (i == 0) {
							Intent r = new Intent();
							r.putExtra("name", h.name);
							r.putExtra("extId", h.extId);
							setResult(RESULT_OK, r);
							finish();
						} else if (i == 1) {
							MapNavigation.navigate(DashboardActivity.this, h.lat, h.lon, h.name);
						} else {
							MapNavigation.showOnMap(DashboardActivity.this, h.lat, h.lon, h.name);
						}
					}
				}).show();
	}

	private class HouseAdapter extends BaseAdapter {
		public int getCount() {
			return shown.size();
		}

		public Object getItem(int p) {
			return shown.get(p);
		}

		public long getItemId(int p) {
			return p;
		}

		public View getView(int position, View convertView, ViewGroup parent) {
			final House h = shown.get(position);
			Context c = DashboardActivity.this;
			LinearLayout row = new LinearLayout(c);
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(dp(8), dp(10), dp(4), dp(10));
			LinearLayout text = new LinearLayout(c);
			text.setOrientation(LinearLayout.VERTICAL);
			TextView name = new TextView(c);
			name.setText(h.name + "  ·  " + h.extId);
			name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
			name.setTypeface(Typeface.DEFAULT_BOLD);
			name.setTextColor(getResources().getColor(R.color.ohds_text));
			TextView sub = new TextView(c);
			sub.setText(h.village + "  ·  "
					+ getResources().getQuantityString(R.plurals.dashboard_residents, h.residents, h.residents));
			sub.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
			text.addView(name);
			text.addView(sub);
			row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
			if (h.lat != null && h.lon != null) {
				ImageButton nav = new ImageButton(c);
				nav.setImageResource(R.drawable.ic_navigate_teal);
				nav.setBackgroundResource(android.R.color.transparent);
				nav.setContentDescription(getString(R.string.navigate_lbl));
				nav.setFocusable(false);
				nav.setOnClickListener(new View.OnClickListener() {
					public void onClick(View v) {
						MapNavigation.navigate(DashboardActivity.this, h.lat, h.lon, h.name);
					}
				});
				row.addView(nav, new LinearLayout.LayoutParams(dp(48), dp(48)));
			}
			return row;
		}
	}
}
