package org.openhds.mobile.utilities;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StudyFormsTest {

	private static final String XML = "<data id=\"mch_followup\"><individual_id> zm0000000361 </individual_id>"
			+ "<participant_id>MCH2026-00023</participant_id><other/></data>";

	@Test
	public void findsIdInTheIdFieldIgnoringCase() {
		assertTrue(StudyForms.holds(XML, "individual_id", "ZM0000000361"));
	}

	@Test
	public void otherFieldDoesNotCount() {
		assertFalse(StudyForms.holds(XML, "mother_id", "ZM0000000361"));
		assertFalse(StudyForms.holds(XML, "individual_id", "ZM0000000362"));
	}

	@Test
	public void participantIdInAnyField() {
		assertTrue(StudyForms.holds(XML, null, "mch2026-00023"));
		assertFalse(StudyForms.holds(XML, null, "MCH2026-0002"));
	}
}
