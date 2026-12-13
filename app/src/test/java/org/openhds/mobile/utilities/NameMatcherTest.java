package org.openhds.mobile.utilities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NameMatcherTest {

	@Test
	public void spellingVariantsMatch() {
		assertTrue(NameMatcher.similar("Abebe", "Abebie"));
		assertTrue(NameMatcher.similar("Tsegaye", "Segaye"));
		assertTrue(NameMatcher.similar("Haile", "Hayle"));
		assertTrue(NameMatcher.similar("Kebede", "Kebbede"));
		assertTrue(NameMatcher.similar("Mohammed", "Mohamed"));
		assertTrue(NameMatcher.similar("Alemayehu", "Alemayhu"));
	}

	@Test
	public void ethiopicMatchesLatin() {
		assertTrue(NameMatcher.similar("አበበ", "Abebe"));
		assertTrue(NameMatcher.similar("ከበደ", "Kebede"));
		assertTrue(NameMatcher.similar("ፀጋዬ", "Tsegaye"));
		assertEquals("kbd", NameMatcher.key("ከበደ"));
	}

	@Test
	public void differentNamesDoNotMatch() {
		assertFalse(NameMatcher.similar("Abebe", "Kebede"));
		assertFalse(NameMatcher.similar("Almaz", "Tigist"));
		assertFalse(NameMatcher.similar("Sara", "Mulu"));
	}
}
