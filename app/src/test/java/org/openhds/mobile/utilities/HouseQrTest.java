package org.openhds.mobile.utilities;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HouseQrTest {

	@Test
	public void plainIdIsUsedAsIs() {
		assertEquals("TEB000071", HouseQr.extIdFrom("TEB000071"));
		assertEquals("TEB000071", HouseQr.extIdFrom("  TEB000071\n"));
	}

	@Test
	public void linksAndKeyValues() {
		assertEquals("TEB000071", HouseQr.extIdFrom("https://example.org/house/TEB000071"));
		assertEquals("TEB000071", HouseQr.extIdFrom("https://example.org/house/TEB000071/"));
		assertEquals("TEB000071", HouseQr.extIdFrom("https://example.org/h?extId=TEB000071&x=1"));
		assertEquals("TEB000071", HouseQr.extIdFrom("location=TEB000071"));
	}
}
