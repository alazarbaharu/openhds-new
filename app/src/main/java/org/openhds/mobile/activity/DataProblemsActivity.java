package org.openhds.mobile.activity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.R;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.os.AsyncTask;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Data problems in the chosen area, from the data on the tablet: houses with
 * no social group, empty houses, residents with no membership, social groups
 * whose head is missing, died or moved out, residents with no sex or date of
 * birth, and houses with no GPS. Tapping one selects its house on the field
 * worker page and says how to fix it there.
 */
public class DataProblemsActivity extends Activity {

	public static final String EXTRA_AREA = "area";
	public static final String EXTRA_AREA_NAME = "areaName";
	/** Result: the house to select, and a short note on what to fix. */
	public static final String RESULT_EXT_ID = "extId";
	public static final String RESULT_HINT = "hint";

	static final int NO_GROUP = 0, NO_MEMBERSHIP = 1, HEAD = 2, PERSON_DATA = 3, EMPTY = 4, NO_GPS = 5;
	private static final int[] TITLES = { R.string.prob_no_group, R.string.prob_no_membership, R.string.prob_head,
			R.string.prob_person_data, R.string.prob_empty, R.string.prob_no_gps };
	private static final int[] HELP = { R.string.prob_no_group_help, R.string.prob_no_membership_help,
			R.string.prob_head_help, R.string.prob_person_data_help, R.string.prob_empty_help,
			R.string.prob_no_gps_help };

	/** One row: what is wrong, and the house to open. */
	static class Item {
		String title, detail, house, houseLabel;
	}

	private String area;
	private String areaName;
	private View itemHeader;
	private final List<List<Item>> problems = new ArrayList<List<Item>>();
	private int open = -1;
	private LinearLayout listBox;
	private ScrollView scroll;
	private ListView itemList;
	private ProgressBar loading;

	public static Intent intent(Context c, String areaExtId, String areaName) {
		return new Intent(c, DataProblemsActivity.class).putExtra(EXTRA_AREA, areaExtId).putExtra(EXTRA_AREA_NAME,
				areaName);
	}

	@Override
	protected void attachBaseContext(Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		area = getIntent().getStringExtra(EXTRA_AREA);
		areaName = getIntent().getStringExtra(EXTRA_AREA_NAME);
		setTitle(getString(R.string.prob_title_area, areaName == null ? area : areaName));
		if (getActionBar() != null) {
			getActionBar().setDisplayHomeAsUpEnabled(true);
		}
		LinearLayout outer = new LinearLayout(this);
		outer.setOrientation(LinearLayout.VERTICAL);
		outer.setBackgroundResource(R.color.ohds_background);
		loading = new ProgressBar(this);
		loading.setPadding(0, dp(24), 0, dp(24));
		outer.addView(loading);
		scroll = new ScrollView(this);
		listBox = new LinearLayout(this);
		listBox.setOrientation(LinearLayout.VERTICAL);
		listBox.setPadding(dp(16), dp(12), dp(16), dp(16));
		scroll.addView(listBox);
		outer.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
		// One problem's rows: a recycling list, so thousands of rows stay fast.
		itemList = new ListView(this);
		itemList.setDivider(null);
		itemList.setPadding(dp(16), dp(12), dp(16), dp(16));
		itemList.setClipToPadding(false);
		itemList.setVisibility(View.GONE);
		outer.addView(itemList, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
		setContentView(outer);
		new LoadTask().execute();
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			onBackPressed();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	@Override
	public void onBackPressed() {
		if (open >= 0) {
			open = -1;
			show();
		} else {
			super.onBackPressed();
		}
	}

	private class LoadTask extends AsyncTask<Void, Void, List<List<Item>>> {
		@Override
		protected List<List<Item>> doInBackground(Void... v) {
			return find(DataProblemsActivity.this, area);
		}

		@Override
		protected void onPostExecute(List<List<Item>> r) {
			problems.clear();
			problems.addAll(r);
			loading.setVisibility(View.GONE);
			show();
		}
	}

	// ---------------- finding the problems ----------------

	static class Person {
		String extId, name, gender, dob, house, end;
	}

	/** SQL list of quoted values: ('a','b'). */
	static String inList(java.util.Collection<String> values) {
		StringBuilder b = new StringBuilder("(");
		for (String v : values) {
			if (v == null) {
				continue;
			}
			if (b.length() > 1) {
				b.append(',');
			}
			b.append('\'').append(v.replace("'", "''")).append('\'');
		}
		return b.length() == 1 ? "('')" : b.append(')').toString();
	}

	/**
	 * All six problem lists for the area and every area below it. Background thread. Every query is limited
	 * to the area in SQL (so only its houses, residents and groups are read, through the lookup indexes), never
	 * the whole tablet.
	 */
	static List<List<Item>> find(Context ctx, String area) {
		Set<String> areas = WorkListActivity.descendants(ctx, area);
		String areaIn = inList(areas);
		String housesSql = "SELECT " + OpenHDS.Locations.COLUMN_LOCATION_EXTID + " FROM " + OpenHDS.Locations.TABLE_NAME
				+ " WHERE " + OpenHDS.Locations.COLUMN_LOCATION_HIERARCHY + " IN " + areaIn;
		String residentsSql = "SELECT " + OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID + " FROM "
				+ OpenHDS.Individuals.TABLE_NAME + " WHERE " + OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE + " IN ("
				+ housesSql + ")";

		Map<String, String> houseName = new HashMap<String, String>();
		Set<String> noGps = new LinkedHashSet<String>();
		Cursor c = ctx.getContentResolver().query(OpenHDS.Locations.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.Locations.COLUMN_LOCATION_EXTID, OpenHDS.Locations.COLUMN_LOCATION_NAME,
						OpenHDS.Locations.COLUMN_LOCATION_LATITUDE, OpenHDS.Locations.COLUMN_LOCATION_LONGITUDE },
				OpenHDS.Locations.COLUMN_LOCATION_HIERARCHY + " IN " + areaIn, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					houseName.put(c.getString(0), c.getString(1));
					if (!hasGps(c.getString(2), c.getString(3))) {
						noGps.add(c.getString(0));
					}
				}
			} finally {
				c.close();
			}
		}

		// People whose current residence is one of these houses.
		Map<String, Person> everyone = new HashMap<String, Person>();
		List<Person> residents = new ArrayList<Person>();
		Map<String, Integer> residentCount = new HashMap<String, Integer>();
		readPeople(ctx, OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE + " IN (" + housesSql + ")", everyone);
		for (Person p : everyone.values()) {
			if (houseName.containsKey(p.house) && active(p)) {
				residents.add(p);
				Integer n = residentCount.get(p.house);
				residentCount.put(p.house, n == null ? 1 : n + 1);
			}
		}

		// Memberships of those people only.
		Map<String, Set<String>> groupsOf = new HashMap<String, Set<String>>();
		c = ctx.getContentResolver().query(OpenHDS.IndividualGroups.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID, OpenHDS.IndividualGroups.COLUMN_SOCIALGROUPUUID },
				OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID + " IN (" + residentsSql + ")", null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					Set<String> s = groupsOf.get(c.getString(0));
					if (s == null) {
						s = new LinkedHashSet<String>();
						groupsOf.put(c.getString(0), s);
					}
					s.add(c.getString(1));
				}
			} finally {
				c.close();
			}
		}

		// Houses with a social group, and the house each group is at (through its members).
		Set<String> housesWithGroup = new HashSet<String>();
		Map<String, String> groupHouse = new HashMap<String, String>();
		for (Person p : residents) {
			Set<String> g = groupsOf.get(p.extId);
			if (g != null && !g.isEmpty()) {
				housesWithGroup.add(p.house);
				for (String id : g) {
					if (!groupHouse.containsKey(id)) {
						groupHouse.put(id, p.house);
					}
				}
			}
		}

		List<List<Item>> out = new ArrayList<List<Item>>();
		for (int i = 0; i < TITLES.length; i++) {
			out.add(new ArrayList<Item>());
		}
		for (String h : houseName.keySet()) {
			Integer n = residentCount.get(h);
			if (n == null || n == 0) {
				out.get(EMPTY).add(houseItem(ctx, h, houseName.get(h), null));
			} else if (!housesWithGroup.contains(h)) {
				out.get(NO_GROUP).add(houseItem(ctx, h, houseName.get(h),
						ctx.getResources().getQuantityString(R.plurals.list_residents, n, n)));
			}
		}
		for (String h : noGps) {
			out.get(NO_GPS).add(houseItem(ctx, h, houseName.get(h), null));
		}
		for (Person p : residents) {
			Set<String> g = groupsOf.get(p.extId);
			if ((g == null || g.isEmpty()) && housesWithGroup.contains(p.house)) {
				// A house with no group at all is listed once, under "no social group".
				out.get(NO_MEMBERSHIP).add(personItem(ctx, p, houseName.get(p.house), null));
			}
			boolean noSex = p.gender == null || !(p.gender.equalsIgnoreCase("M") || p.gender.equalsIgnoreCase("F"));
			boolean noDob = p.dob == null || p.dob.trim().length() == 0;
			if (noSex || noDob) {
				String what = noSex && noDob ? ctx.getString(R.string.prob_missing_both)
						: noSex ? ctx.getString(R.string.prob_missing_sex) : ctx.getString(R.string.prob_missing_dob);
				out.get(PERSON_DATA).add(personItem(ctx, p, houseName.get(p.house), what));
			}
		}
		if (!groupHouse.isEmpty()) {
			List<String[]> groups = new ArrayList<String[]>();
			Set<String> heads = new HashSet<String>();
			c = ctx.getContentResolver().query(OpenHDS.SocialGroups.CONTENT_ID_URI_BASE,
					new String[] { OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID, OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_GROUPNAME,
							OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_GROUPHEAD },
					OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID + " IN (SELECT "
							+ OpenHDS.IndividualGroups.COLUMN_SOCIALGROUPUUID + " FROM " + OpenHDS.IndividualGroups.TABLE_NAME
							+ " WHERE " + OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID + " IN (" + residentsSql + "))",
					null, null);
			if (c != null) {
				try {
					while (c.moveToNext()) {
						if (groupHouse.containsKey(c.getString(0))) {
							groups.add(new String[] { c.getString(0), c.getString(1), c.getString(2) });
							if (c.getString(2) != null && !everyone.containsKey(c.getString(2))) {
								heads.add(c.getString(2));
							}
						}
					}
				} finally {
					c.close();
				}
			}
			// Heads who live elsewhere (or left): read just them, in batches.
			List<String> todo = new ArrayList<String>(heads);
			for (int i = 0; i < todo.size(); i += 400) {
				readPeople(ctx, OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID + " IN "
						+ inList(todo.subList(i, Math.min(todo.size(), i + 400))), everyone);
			}
			for (String[] g : groups) {
				String house = groupHouse.get(g[0]);
				Person head = g[2] == null ? null : everyone.get(g[2]);
				String why = head == null ? ctx.getString(R.string.prob_head_missing, String.valueOf(g[2]))
						: "DTH".equals(head.end) ? ctx.getString(R.string.prob_head_dead, head.name)
								: "OMG".equals(head.end) ? ctx.getString(R.string.prob_head_moved, head.name) : null;
				if (why != null) {
					Item it = new Item();
					it.title = (g[1] == null ? "" : g[1] + "  ") + "(" + g[0] + ")";
					it.detail = why + " · " + houseLabel(houseName.get(house), house);
					it.house = house;
					it.houseLabel = houseLabel(houseName.get(house), house);
					out.get(HEAD).add(it);
				}
			}
		}
		for (List<Item> l : out) {
			Collections.sort(l, BY_HOUSE);
		}
		return out;
	}

	private static void readPeople(Context ctx, String where, Map<String, Person> into) {
		Cursor c = ctx.getContentResolver().query(OpenHDS.Individuals.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID, OpenHDS.Individuals.COLUMN_INDIVIDUAL_FIRSTNAME,
						OpenHDS.Individuals.COLUMN_INDIVIDUAL_LASTNAME, OpenHDS.Individuals.COLUMN_INDIVIDUAL_GENDER,
						OpenHDS.Individuals.COLUMN_INDIVIDUAL_DOB, OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE,
						OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE },
				where, null, null);
		if (c == null) {
			return;
		}
		try {
			while (c.moveToNext()) {
				Person p = new Person();
				p.extId = c.getString(0);
				p.name = join(c.getString(1), c.getString(2));
				p.gender = c.getString(3);
				p.dob = c.getString(4);
				p.house = c.getString(5);
				p.end = c.getString(6);
				into.put(p.extId, p);
			}
		} finally {
			c.close();
		}
	}

	private static final Comparator<Item> BY_HOUSE = new Comparator<Item>() {
		public int compare(Item a, Item b) {
			int r = String.valueOf(a.house).compareTo(String.valueOf(b.house));
			return r != 0 ? r : String.valueOf(a.title).compareToIgnoreCase(String.valueOf(b.title));
		}
	};

	static boolean active(Person p) {
		return !"DTH".equals(p.end) && !"OMG".equals(p.end);
	}

	static boolean hasGps(String lat, String lng) {
		try {
			double a = Double.parseDouble(lat), b = Double.parseDouble(lng);
			return !(a == 0 && b == 0);
		} catch (Exception e) {
			return false;
		}
	}

	private static Item houseItem(Context ctx, String extId, String name, String detail) {
		Item it = new Item();
		it.title = houseLabel(name, extId);
		it.detail = detail;
		it.house = extId;
		it.houseLabel = it.title;
		return it;
	}

	private static Item personItem(Context ctx, Person p, String houseName, String what) {
		Item it = new Item();
		it.title = (p.name.length() == 0 ? "" : p.name + "  ") + "(" + p.extId + ")";
		String where = houseLabel(houseName, p.house);
		it.detail = what == null ? where : what + " · " + where;
		it.house = p.house;
		it.houseLabel = where;
		return it;
	}

	private static String houseLabel(String name, String extId) {
		return (name == null || name.length() == 0 ? "" : name + "  ") + "(" + extId + ")";
	}

	private static String join(String a, String b) {
		return ((a == null ? "" : a) + " " + (b == null ? "" : b)).trim();
	}

	// ---------------- showing them ----------------

	private void show() {
		listBox.removeAllViews();
		scroll.setVisibility(open < 0 ? View.VISIBLE : View.GONE);
		itemList.setVisibility(open < 0 ? View.GONE : View.VISIBLE);
		if (open < 0) {
			setTitle(getString(R.string.prob_title_area, areaName == null ? area : areaName));
			int total = 0;
			for (List<Item> l : problems) {
				total += l.size();
			}
			TextView intro = text(total == 0 ? getString(R.string.prob_none) : getString(R.string.prob_intro), 15, false,
					R.color.ohds_text_secondary);
			intro.setPadding(dp(4), 0, dp(4), dp(12));
			listBox.addView(intro);
			for (int i = 0; i < problems.size(); i++) {
				final int which = i;
				int n = problems.get(i).size();
				LinearLayout card = card();
				LinearLayout line = new LinearLayout(this);
				line.setOrientation(LinearLayout.HORIZONTAL);
				TextView t = text(getString(TITLES[i]), 17, true, R.color.ohds_text);
				line.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
				line.addView(text(String.valueOf(n), 20, true, n > 0 ? R.color.ohds_warning : R.color.ohds_text_secondary));
				card.addView(line);
				card.addView(text(getString(HELP[i]), 14, false, R.color.ohds_text_secondary));
				if (n > 0) {
					card.setClickable(true);
					card.setOnClickListener(new View.OnClickListener() {
						public void onClick(View v) {
							open = which;
							show();
						}
					});
				}
				listBox.addView(card, cardParams());
			}
			return;
		}
		setTitle(getString(TITLES[open]) + " (" + problems.get(open).size() + ")");
		final List<Item> items = problems.get(open);
		final int which = open;
		TextView help = text(getString(HELP[open]), 15, false, R.color.ohds_text_secondary);
		help.setPadding(dp(4), 0, dp(4), dp(12));
		if (itemList.getHeaderViewsCount() > 0) {
			itemList.removeHeaderView(itemHeader);
		}
		itemHeader = help;
		itemList.addHeaderView(help, null, false);
		itemList.setAdapter(new BaseAdapter() {
			public int getCount() {
				return items.size();
			}

			public Object getItem(int i) {
				return items.get(i);
			}

			public long getItemId(int i) {
				return i;
			}

			public View getView(int i, View convert, ViewGroup parent) {
				LinearLayout card = (LinearLayout) convert;
				TextView title, detail;
				if (card == null) {
					LinearLayout box = new LinearLayout(DataProblemsActivity.this);
					box.setPadding(0, 0, 0, dp(8));
					card = card();
					title = text("", 17, true, R.color.ohds_text);
					detail = text("", 14, false, R.color.ohds_text_secondary);
					card.addView(title);
					card.addView(detail);
					box.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
							ViewGroup.LayoutParams.WRAP_CONTENT));
					box.setTag(new TextView[] { title, detail });
					card = box;
				}
				TextView[] tv = (TextView[]) card.getTag();
				Item it = items.get(i);
				tv[0].setText(it.title);
				tv[1].setText(it.detail == null ? "" : it.detail);
				tv[1].setVisibility(it.detail == null ? View.GONE : View.VISIBLE);
				return card;
			}
		});
		itemList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
			public void onItemClick(AdapterView<?> parent, View v, int pos, long id) {
				int i = pos - itemList.getHeaderViewsCount();
				if (i < 0 || i >= items.size()) {
					return;
				}
				Item it = items.get(i);
				setResult(RESULT_OK, new Intent().putExtra(RESULT_EXT_ID, it.house).putExtra(RESULT_HINT,
						getString(R.string.prob_selected, it.title, it.houseLabel, getString(HELP[which]))));
				finish();
			}
		});
	}

	private LinearLayout card() {
		LinearLayout card = new LinearLayout(this);
		card.setOrientation(LinearLayout.VERTICAL);
		card.setBackgroundResource(R.drawable.card_bg);
		card.setPadding(dp(16), dp(12), dp(16), dp(12));
		return card;
	}

	private LinearLayout.LayoutParams cardParams() {
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.bottomMargin = dp(8);
		return lp;
	}

	private TextView text(String s, int sp, boolean bold, int color) {
		TextView t = new TextView(this);
		t.setText(s);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
		if (bold) {
			t.setTypeface(Typeface.DEFAULT_BOLD);
		}
		t.setTextColor(getResources().getColor(color));
		return t;
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
	}
}
