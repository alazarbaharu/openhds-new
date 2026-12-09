package org.openhds.mobile.forms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileInputStream;
import java.util.Date;
import java.util.List;

import org.javarosa.core.model.Constants;
import org.javarosa.core.model.SelectChoice;
import org.javarosa.core.model.data.DateData;
import org.javarosa.core.model.data.DateTimeData;
import org.javarosa.core.model.data.DecimalData;
import org.javarosa.core.model.data.GeoPointData;
import org.javarosa.core.model.data.IAnswerData;
import org.javarosa.core.model.data.IntegerData;
import org.javarosa.core.model.data.SelectOneData;
import org.javarosa.core.model.data.StringData;
import org.javarosa.form.api.FormEntryController;
import org.javarosa.form.api.FormEntryPrompt;
import org.junit.Test;

/** Fills every bundled form end to end the way the in-app form screen does. */
public class FormSessionTest {

	@Test
	public void prefilledValuesSurviveAndFormSerializes() throws Exception {
		String form = "src/main/assets/forms/visit_registration.xml";
		// Build a pre-fill the way OpenHDS does: the form's full instance with some values set.
		String blank = new String(FormSession.open(new FileInputStream(form), null, true, "d").serialize(), "UTF-8");
		String prefill = blank.replace("<visitId />", "<visitId>VIS000123</visitId>")
				.replace("<locationId />", "<locationId>LOC001</locationId>");
		assertTrue(prefill, prefill.contains("VIS000123"));
		FormSession s = FormSession.open(new FileInputStream(form), prefill.getBytes("UTF-8"), true, "test-device");
		s.setLanguageFor("en");
		fillAll(s);
		assertNull("form should validate", s.validate());
		s.finalizeInstance();
		String xml = new String(s.serialize(), "UTF-8");
		assertTrue(xml, xml.contains("<visitId>VIS000123</visitId>"));
		assertTrue(xml, xml.contains("<locationId>LOC001</locationId>"));
	}

	@Test
	public void fieldListGroupIsOneScreenBothWays() throws Exception {
		FormSession s = FormSession.open(new FileInputStream("src/main/assets/forms/visit_registration.xml"),
				null, true, "d");
		assertEquals(FormEntryController.EVENT_GROUP, s.step(true)); // "openhds" field-list
		org.javarosa.core.model.FormIndex group = s.getController().getModel().getFormIndex();
		assertEquals(4, s.currentPrompts().size());
		int next = s.step(true);
		assertEquals(FormEntryController.EVENT_QUESTION, next);
		assertTrue("must not land inside the field-list group",
				!s.getController().getModel().getFormIndex().toString().startsWith(group.toString()));
		assertEquals(FormEntryController.EVENT_GROUP, s.step(false));
		assertEquals(group, s.getController().getModel().getFormIndex());
	}

	@Test
	public void questionListAndJump() throws Exception {
		FormSession s = FormSession.open(new FileInputStream("src/main/assets/forms/visit_registration.xml"),
				null, true, "d");
		s.setLanguageFor("en");
		List<FormSession.JumpItem> items = s.questionList();
		assertTrue("expected questions, got " + items.size(), items.size() > 5);
		// A question inside the "openhds" field-list jumps to that group's screen.
		s.jumpTo(items.get(0).index);
		assertEquals(FormEntryController.EVENT_GROUP, s.getController().getModel().getEvent());
		// A later top-level question is shown on its own.
		FormSession.JumpItem last = items.get(items.size() - 1);
		s.jumpTo(last.index);
		assertEquals(last.index, s.getController().getModel().getFormIndex());
		s.jumpToEnd();
		assertEquals(FormEntryController.EVENT_END_OF_FORM, s.getController().getModel().getEvent());
		for (FormSession.JumpItem it : items) {
			System.out.println(it.path + " | " + it.label + " = " + it.answer);
		}
	}

	@Test
	public void everyBundledFormCanBeCompleted() throws Exception {
		for (File f : new File("src/main/assets/forms").listFiles()) {
			FormSession s = FormSession.open(new FileInputStream(f), null, true, "test-device");
			s.setLanguageFor("en");
			int screens = fillAll(s);
			org.javarosa.core.model.ValidateOutcome vo = s.validate();
			assertNull(f.getName() + " should validate: " + (vo == null ? "" : vo.failedPrompt + " outcome=" + vo.outcome + " ref=" + s.getFormDef().getChild(vo.failedPrompt).getBind().getReference() + " ctl=" + s.getFormDef().getChild(vo.failedPrompt).getClass().getSimpleName()), vo);
			s.finalizeInstance();
			assertTrue(f.getName(), s.serialize().length > 0);
			System.out.println(f.getName() + ": " + screens + " screens filled");
		}
	}

	/** Answers every editable question with a valid-looking value. Returns screens visited. */
	private static int fillAll(FormSession s) {
		int screens = 0;
		int event = s.step(true);
		while (event != FormEntryController.EVENT_END_OF_FORM && screens < 300) {
			if (event == FormEntryController.EVENT_PROMPT_NEW_REPEAT) {
				event = s.step(true);
				continue;
			}
			List<FormEntryPrompt> prompts = s.currentPrompts();
			for (FormEntryPrompt p : prompts) {
				if (p.getAnswerValue() != null) {
					continue;
				}
				IAnswerData a = sample(p);
				if (p.isReadOnly() && p.getDataType() == Constants.DATATYPE_DATE) {
					a = new DateData(new Date(946684800000L)); // pre-filled "earliest" dates: 2000-01-01
				}
				if (p.isReadOnly()) {
					// Read-only fields are pre-filled by OpenHDS; simulate that.
					if (a != null && p.getControlType() != Constants.CONTROL_TRIGGER) {
						s.getFormDef().setValue(a, p.getIndex().getReference(), true);
					}
					continue;
				}
				if (a != null) {
					int r = s.getController().answerQuestion(p.getIndex(), a, true);
					if (r != FormEntryController.ANSWER_OK) {
						// Retry with other values for constrained ints/choices
						r = retry(s, p);
					}
				}
			}
			screens++;
			event = s.step(true);
		}
		assertEquals(FormEntryController.EVENT_END_OF_FORM, event);
		return screens;
	}

	private static int retry(FormSession s, FormEntryPrompt p) {
		if (p.getControlType() == Constants.CONTROL_SELECT_ONE) {
			for (SelectChoice c : p.getSelectChoices()) {
				int r = s.getController().answerQuestion(p.getIndex(), new SelectOneData(c.selection()), true);
				if (r == FormEntryController.ANSWER_OK) {
					return r;
				}
			}
		}
		if (p.getDataType() == Constants.DATATYPE_DATE) {
			return s.getController().answerQuestion(p.getIndex(),
					new DateData(new Date(System.currentTimeMillis() + 60L * 24 * 3600 * 1000)), true);
		}
		for (int v : new int[] { 0, 2, 5, 10, 20, 30, 100, 1900, 2000 }) {
			IAnswerData a = p.getDataType() == Constants.DATATYPE_INTEGER ? new IntegerData(v) : new StringData(String.valueOf(v));
			int r = s.getController().answerQuestion(p.getIndex(), a, true);
			if (r == FormEntryController.ANSWER_OK) {
				return r;
			}
		}
		return -1;
	}

	private static IAnswerData sample(FormEntryPrompt p) {
		if (p.getControlType() == Constants.CONTROL_SELECT_ONE) {
			List<SelectChoice> choices = p.getSelectChoices();
			return choices.isEmpty() ? null : new SelectOneData(choices.get(0).selection());
		}
		if (p.getControlType() == Constants.CONTROL_TRIGGER) {
			return new StringData("OK");
		}
		switch (p.getDataType()) {
		case Constants.DATATYPE_INTEGER:
			return new IntegerData(1);
		case Constants.DATATYPE_DECIMAL:
			return new DecimalData(1.0);
		case Constants.DATATYPE_DATE:
			return new DateData(new Date(System.currentTimeMillis() - 3L * 24 * 3600 * 1000));
		case Constants.DATATYPE_DATE_TIME:
			return new DateTimeData(new Date());
		case Constants.DATATYPE_GEOPOINT:
			return new GeoPointData(new double[] { 7.0, 38.0, 0, 5 });
		default:
			return new StringData("TEST1");
		}
	}
}
