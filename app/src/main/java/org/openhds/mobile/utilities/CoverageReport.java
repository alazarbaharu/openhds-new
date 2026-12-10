package org.openhds.mobile.utilities;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openhds.mobile.FormsProviderAPI.FormsColumns;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.model.Round;

import android.content.ContentResolver;
import android.database.Cursor;

/**
 * Round coverage on this tablet: for every village (the level locations belong
 * to) and its parent (kebele), how many houses with at least one resident were
 * visited in the round, how many were not, and the coverage. Also the houses not
 * yet visited and how many of each form were collected during the round.
 */
public class CoverageReport {

	public static class House {
		public String extId, name, village;
		public Double lat, lon;
		public int residents;
		public boolean visited;
	}

	public static class Area {
		public String extId, name, level;
		public int withResidents, visited, empty;
		public final List<Area> children = new ArrayList<Area>();

		public int notVisited() {
			return withResidents - visited;
		}

		/** Coverage in percent, or -1 when there is nothing to visit. */
		public float coverage() {
			return withResidents == 0 ? -1f : visited * 100f / withResidents;
		}
	}

	public static class FormCount {
		public String formId, name;
		public int finished, drafts;
	}

	public Round round;
	public final Area total = new Area();
	public final List<Area> kebeles = new ArrayList<Area>();
	public final List<House> notVisited = new ArrayList<House>();
	public final List<FormCount> forms = new ArrayList<FormCount>();
	public int visitsInRound;
	public String villageLevel, kebeleLevel;

	private static class Item {
		String name, parent, level;
	}

	public static CoverageReport build(ContentResolver r, Round round) {
		CoverageReport rep = new CoverageReport();
		rep.round = round;
		String roundNumber = round == null ? null : round.getRoundNumber();

		Map<String, Item> items = new HashMap<String, Item>();
		Cursor c = r.query(OpenHDS.HierarchyItems.CONTENT_ID_URI_BASE, null, null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					Item it = new Item();
					it.name = str(c, OpenHDS.HierarchyItems.COLUMN_HIERARCHY_NAME);
					it.parent = str(c, OpenHDS.HierarchyItems.COLUMN_HIERARCHY_PARENT);
					it.level = str(c, OpenHDS.HierarchyItems.COLUMN_HIERARCHY_LEVEL);
					items.put(str(c, OpenHDS.HierarchyItems.COLUMN_HIERARCHY_EXTID), it);
				}
			} finally {
				c.close();
			}
		}

		// Residents per house: people whose residency has not ended.
		Map<String, Integer> residents = new HashMap<String, Integer>();
		c = r.query(OpenHDS.Individuals.CONTENT_ID_URI_BASE, new String[] {
				OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE, OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE }, null,
				null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					String loc = c.getString(0);
					String end = c.getString(1);
					if (loc == null || !(end == null || end.length() == 0 || "NA".equals(end))) {
						continue;
					}
					Integer n = residents.get(loc);
					residents.put(loc, n == null ? 1 : n + 1);
				}
			} finally {
				c.close();
			}
		}

		Set<String> visited = new HashSet<String>();
		c = r.query(OpenHDS.Visits.CONTENT_ID_URI_BASE, new String[] { OpenHDS.Visits.COLUMN_VISIT_LOCATION,
				OpenHDS.Visits.COLUMN_VISIT_ROUND }, null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					if (roundNumber == null || roundNumber.equals(c.getString(1))) {
						visited.add(c.getString(0));
						rep.visitsInRound++;
					}
				}
			} finally {
				c.close();
			}
		}

		Map<String, Area> villages = new LinkedHashMap<String, Area>();
		Map<String, Area> kebeles = new LinkedHashMap<String, Area>();
		c = r.query(OpenHDS.Locations.CONTENT_ID_URI_BASE, null, null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					House h = new House();
					h.extId = str(c, OpenHDS.Locations.COLUMN_LOCATION_EXTID);
					h.name = str(c, OpenHDS.Locations.COLUMN_LOCATION_NAME);
					String villageId = str(c, OpenHDS.Locations.COLUMN_LOCATION_HIERARCHY);
					h.lat = num(str(c, OpenHDS.Locations.COLUMN_LOCATION_LATITUDE));
					h.lon = num(str(c, OpenHDS.Locations.COLUMN_LOCATION_LONGITUDE));
					Integer n = residents.get(h.extId);
					h.residents = n == null ? 0 : n;
					h.visited = visited.contains(h.extId);

					Area village = villages.get(villageId);
					if (village == null) {
						village = area(villageId, items.get(villageId));
						villages.put(villageId, village);
						Item vi = items.get(villageId);
						String kebeleId = vi == null ? null : vi.parent;
						Area kebele = kebeles.get(kebeleId);
						if (kebele == null) {
							kebele = area(kebeleId, kebeleId == null ? null : items.get(kebeleId));
							kebeles.put(kebeleId, kebele);
						}
						kebele.children.add(village);
						if (rep.villageLevel == null && vi != null) {
							rep.villageLevel = vi.level;
						}
						if (rep.kebeleLevel == null && kebele.level != null) {
							rep.kebeleLevel = kebele.level;
						}
					}
					h.village = village.name;
					if (h.residents == 0) {
						village.empty++;
						continue;
					}
					village.withResidents++;
					if (h.visited) {
						village.visited++;
					} else {
						rep.notVisited.add(h);
					}
				}
			} finally {
				c.close();
			}
		}

		Comparator<Area> byName = new Comparator<Area>() {
			public int compare(Area a, Area b) {
				return String.valueOf(a.name).compareToIgnoreCase(String.valueOf(b.name));
			}
		};
		for (Area k : kebeles.values()) {
			Collections.sort(k.children, byName);
			for (Area v : k.children) {
				k.withResidents += v.withResidents;
				k.visited += v.visited;
				k.empty += v.empty;
			}
			rep.total.withResidents += k.withResidents;
			rep.total.visited += k.visited;
			rep.total.empty += k.empty;
			rep.kebeles.add(k);
		}
		Collections.sort(rep.kebeles, byName);
		Collections.sort(rep.notVisited, new Comparator<House>() {
			public int compare(House a, House b) {
				int v = String.valueOf(a.village).compareToIgnoreCase(String.valueOf(b.village));
				return v != 0 ? v : String.valueOf(a.extId).compareTo(String.valueOf(b.extId));
			}
		});

		countForms(r, rep);
		return rep;
	}

	private static void countForms(ContentResolver r, CoverageReport rep) {
		long from = Long.MIN_VALUE, to = Long.MAX_VALUE;
		if (rep.round != null) {
			java.util.Date s = DeviceTimeCheck.parseDay(rep.round.getStartDate());
			java.util.Date e = DeviceTimeCheck.parseDay(rep.round.getEndDate());
			if (s != null && e != null) {
				from = s.getTime();
				to = e.getTime() + 24L * 60 * 60 * 1000 - 1;
			}
		}
		Map<String, String> names = new HashMap<String, String>();
		Cursor c = r.query(FormsColumns.CONTENT_URI, new String[] { FormsColumns.JR_FORM_ID, FormsColumns.DISPLAY_NAME },
				null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					names.put(c.getString(0), c.getString(1));
				}
			} finally {
				c.close();
			}
		}
		Map<String, FormCount> counts = new HashMap<String, FormCount>();
		c = r.query(InstanceColumns.CONTENT_URI, new String[] { InstanceColumns.JR_FORM_ID, InstanceColumns.STATUS,
				InstanceColumns.LAST_STATUS_CHANGE_DATE }, null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					long when = c.getLong(2);
					if (when < from || when > to) {
						continue;
					}
					String id = c.getString(0);
					FormCount fc = counts.get(id);
					if (fc == null) {
						fc = new FormCount();
						fc.formId = id;
						fc.name = names.containsKey(id) ? names.get(id) : id;
						counts.put(id, fc);
					}
					if (InstanceProviderAPI.STATUS_INCOMPLETE.equals(c.getString(1))) {
						fc.drafts++;
					} else {
						fc.finished++;
					}
				}
			} finally {
				c.close();
			}
		}
		rep.forms.addAll(counts.values());
		Collections.sort(rep.forms, new Comparator<FormCount>() {
			public int compare(FormCount a, FormCount b) {
				return b.finished != a.finished ? b.finished - a.finished
						: String.valueOf(a.name).compareToIgnoreCase(String.valueOf(b.name));
			}
		});
	}

	private static Area area(String id, Item it) {
		Area a = new Area();
		a.extId = id;
		a.name = it == null ? (id == null ? "?" : id) : it.name;
		a.level = it == null ? null : it.level;
		return a;
	}

	private static String str(Cursor c, String col) {
		int i = c.getColumnIndex(col);
		return i < 0 ? null : c.getString(i);
	}

	private static Double num(String s) {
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
}
