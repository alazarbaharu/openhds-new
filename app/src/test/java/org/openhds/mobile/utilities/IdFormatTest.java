package org.openhds.mobile.utilities;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class IdFormatTest {

	@Test
	public void numbersOnlyCountIdsOfTheRightShape() {
		assertEquals(72, IdFormat.number("TEB000072", "TEB", 6));
		assertEquals(-1, IdFormat.number("TEBABE001", "TEB", 6)); // old field-worker style
		assertEquals(-1, IdFormat.number("TEB00007201", "TEB", 6)); // a social group, not a location
		assertEquals(1, IdFormat.number("TEB00007201", "TEB000072", 2));
	}

	@Test
	public void padsToTheDigitCount() {
		assertEquals("000073", IdFormat.pad(73, 6));
		assertEquals("002", IdFormat.pad(2, 3));
	}

	@Test
	public void visitIdIsLocationPlusRound() {
		IdFormat f = new IdFormat();
		f.visitDigits = 3;
		assertEquals("TEB000072003", f.visit("TEB000072", "3"));
	}
}
