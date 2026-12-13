package org.openhds.mobile.utilities;

/**
 * Sound-alike keys for Ethiopian names, written in Ethiopic (Fidel) or in Latin letters with the
 * usual spelling differences (Abebe/Abebie, Tsegaye/Segaye, Haile/Hayle, Kebede/Kebbede).
 * The key keeps the first letter and the consonant skeleton; vowels, doubled letters and
 * common spelling pairs are merged.
 */
public final class NameMatcher {

	private NameMatcher() {
	}

	/** Latin consonant for each Ethiopic row (8 letters per row from U+1200); "" = vowel row. */
	private static final String[] ROWS = { "h", "l", "h", "m", "s", "r", "s", "sh", "q", "q", "q", "q", "b", "v",
			"t", "ch", "h", "h", "n", "ny", "", "k", "k", "kh", "kh", "w", "", "z", "zh", "y", "d", "dd", "j", "g",
			"g", "g", "t", "ch", "p", "ts", "ts", "f", "p" };
	private static final String[] VOWELS = { "e", "u", "i", "a", "e", "", "o", "wa" };

	/** Ethiopic to Latin; other letters are kept. */
	public static String latin(String s) {
		if (s == null) {
			return "";
		}
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= 0x1200 && c < 0x1200 + ROWS.length * 8) {
				int row = (c - 0x1200) / 8, col = (c - 0x1200) % 8;
				String cons = ROWS[row];
				b.append(cons).append(cons.length() == 0 && col == 5 ? "e" : VOWELS[col]);
			} else {
				b.append(c);
			}
		}
		return b.toString();
	}

	/** Sound-alike key, e.g. "Tsegaye", "Segaye" and "ፀጋዬ" all give "sg". */
	public static String key(String name) {
		String s = latin(name).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
		if (s.length() == 0) {
			return "";
		}
		s = s.replace("ts", "s").replace("tz", "s").replace("ph", "f").replace("sh", "s").replace("ch", "c")
				.replace("kh", "k").replace("gh", "g").replace("q", "k").replace("x", "k").replace("v", "b")
				.replace("ny", "n").replace("zh", "z").replace("dj", "j").replace("th", "t");
		char first = s.charAt(0);
		if ("aeiouhwy".indexOf(first) >= 0) {
			first = 'a'; // Alemu/Elemu/Halemu, Woldé/Oldé
		}
		StringBuilder b = new StringBuilder().append(first);
		char last = first;
		for (int i = 1; i < s.length(); i++) {
			char c = s.charAt(i);
			if ("aeiouhwy".indexOf(c) >= 0) {
				continue;
			}
			if (c != last) {
				b.append(c);
			}
			last = c;
		}
		return b.toString();
	}

	/** True when the two names sound alike: same key, or keys one letter apart. */
	public static boolean similar(String a, String b) {
		String ka = key(a), kb = key(b);
		if (ka.length() == 0 || kb.length() == 0) {
			return false;
		}
		return ka.equals(kb) || (ka.length() > 2 && kb.length() > 2 && distance(ka, kb) <= 1);
	}

	private static int distance(String a, String b) {
		int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) {
			prev[j] = j;
		}
		for (int i = 1; i <= a.length(); i++) {
			cur[0] = i;
			for (int j = 1; j <= b.length(); j++) {
				int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
				cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
			}
			int[] t = prev;
			prev = cur;
			cur = t;
		}
		return prev[b.length()];
	}
}
