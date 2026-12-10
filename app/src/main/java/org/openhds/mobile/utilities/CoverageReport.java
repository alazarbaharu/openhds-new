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

	/** One hierarchy item (region, kebele, village...) with its children. */
	public static class Node {
		public String extId, name, level, parent;
		public final List<Node> children = new ArrayList<Node>();

		public boolean isLeaf() {
			return children.isEmpty();
		}

		@Override
		public String toString() {
			return name == null ? String.valueOf(extId) : name;
		}
	}

	/** The location hierarchy on this tablet. Small, so it is read whole. */
	public static class Hierarchy {
		public final Map<String, Node> byId = new HashMap<String, Node>();
		public final List<Node> roots = new ArrayList<Node>();
	}

	public static Hierarchy loadHierarchy(ContentResolver r) {
		Hierarchy h = new Hierarchy();
		Cursor c = r.query(OpenHDS.HierarchyItems.CONTENT_ID_URI_BASE, null, null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					Node n = new Node();
					n.extId = str(c, OpenHDS.HierarchyItems.COLUMN_HIERARCHY_EXTID);
					n.name = str(c, OpenHDS.HierarchyItems.COLUMN_HIERARCHY_NAME);
					n.parent = str(c, OpenHDS.HierarchyItems.COLUMN_HIERARCHY_PARENT);
					n.level = str(c, OpenHDS.HierarchyItems.COLUMN_HIERARCHY_LEVEL);
					if (n.extId != null) {
						h.byId.put(n.extId, n);
					}
				}
			} finally {
				c.close();
			}
		}
		for (Node n : h.byId.values()) {
			Node p = n.parent == null || n.parent.equals(n.extId) ? null : h.byId.get(n.parent);
			if (p == null) {
				h.roots.add(n);
			} else {
				p.children.add(n);
			}
		}
		Comparator<Node> byName = new Comparator<Node>() {
			public int compare(Node a, Node b) {
				return a.toString().compareToIgnoreCase(b.toString());
			}
		};
		Collections.sort(h.roots, byName);
		for (Node n : h.byId.values()) {
			Collections.sort(n.children, byName);
		}
		return h;
	}

	private static void leaves(Node n, List<Node> out) {
		if (n.isLeaf()) {
			out.add(n);
		} else {
			for (Node c : n.children) {
				leaves(c, out);
			}
		}
	}

	/** SQLite allows at most 999 arguments; stay well below that. */
	private static final int CHUNK = 400;

	private static String in(String column, int n) {
		StringBuilder b = new StringBuilder(column).append(" IN (");
		for (int i = 0; i < n; i++) {
			b.append(i == 0 ? "?" : ",?");
		}
		return b.append(')').toString();
	}

	/**
	 * Coverage for the villages under {@code scope} only (the village itself
	 * when it is one), so only the houses, residents and visits of those
	 * villages are read from the database.
	 */
	public static CoverageReport build(ContentResolver r, Round round, Hierarchy hierarchy, Node scope) {
		CoverageReport rep = new CoverageReport();
		rep.round = round;
		String roundNumber = round == null ? null : round.getRoundNumber();

		List<Node> villageNodes = new ArrayList<Node>();
		leaves(scope, villageNodes);
		List<String> villageIds = new ArrayList<String>();
		for (Node v : villageNodes) {
			villageIds.add(v.extId);
		}

		// Houses in those villages.
		List<House> houses = new ArrayList<House>();
		Map<String, String> houseVillage = new HashMap<String, String>();
		for (int i = 0; i < villageIds.size(); i += CHUNK) {
			List<String> part = villageIds.subList(i, Math.min(villageIds.size(), i + CHUNK));
			Cursor c = r.query(OpenHDS.Locations.CONTENT_ID_URI_BASE, new String[] {
					OpenHDS.Locations.COLUMN_LOCATION_EXTID, OpenHDS.Locations.COLUMN_LOCATION_NAME,
					OpenHDS.Locations.COLUMN_LOCATION_HIERARCHY, OpenHDS.Locations.COLUMN_LOCATION_LATITUDE,
					OpenHDS.Locations.COLUMN_LOCATION_LONGITUDE }, in(OpenHDS.Locations.COLUMN_LOCATION_HIERARCHY,
					part.size()), part.toArray(new String[0]), null);
			if (c == null) {
				continue;
			}
			try {
				while (c.moveToNext()) {
					House h = new House();
					h.extId = c.getString(0);
					h.name = c.getString(1);
					houseVillage.put(h.extId, c.getString(2));
					h.lat = num(c.getString(3));
					h.lon = num(c.getString(4));
					houses.add(h);
				}
			} finally {
				c.close();
			}
		}
		List<String> houseIds = new ArrayList<String>(houseVillage.keySet());

		// Residents per house: people whose residency has not ended.
		Map<String, Integer> residents = new HashMap<String, Integer>();
		Set<String> visited = new HashSet<String>();
		for (int i = 0; i < houseIds.size(); i += CHUNK) {
			String[] part = houseIds.subList(i, Math.min(houseIds.size(), i + CHUNK)).toArray(new String[0]);
			Cursor c = r.query(OpenHDS.Individuals.CONTENT_ID_URI_BASE, new String[] {
					OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE, OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE },
					in(OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE, part.length), part, null);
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
			c = r.query(OpenHDS.Visits.CONTENT_ID_URI_BASE, new String[] { OpenHDS.Visits.COLUMN_VISIT_LOCATION,
					OpenHDS.Visits.COLUMN_VISIT_ROUND }, in(OpenHDS.Visits.COLUMN_VISIT_LOCATION, part.length), part,
					null);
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
		}

		// Group villages under their parent (kebele), in hierarchy order.
		Map<String, Area> villages = new LinkedHashMap<String, Area>();
		Map<String, Area> kebeles = new LinkedHashMap<String, Area>();
		for (Node v : villageNodes) {
			Area village = area(v);
			villages.put(v.extId, village);
			Node k = v.parent == null ? null : hierarchy.byId.get(v.parent);
			String kid = k == null ? null : k.extId;
			Area kebele = kebeles.get(kid);
			if (kebele == null) {
				kebele = k == null ? new Area() : area(k);
				if (k == null) {
					kebele.name = "?";
				}
				kebeles.put(kid, kebele);
			}
			kebele.children.add(village);
			if (rep.villageLevel == null) {
				rep.villageLevel = v.level;
			}
			if (rep.kebeleLevel == null && k != null) {
				rep.kebeleLevel = k.level;
			}
		}

		for (House h : houses) {
			Area village = villages.get(houseVillage.get(h.extId));
			Integer n = residents.get(h.extId);
			h.residents = n == null ? 0 : n;
			h.visited = visited.contains(h.extId);
			h.village = village == null ? null : village.name;
			if (village == null) {
				continue;
			}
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

		for (Area k : kebeles.values()) {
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

	private static Area area(Node n) {
		Area a = new Area();
		a.extId = n.extId;
		a.name = n.toString();
		a.level = n.level;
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
