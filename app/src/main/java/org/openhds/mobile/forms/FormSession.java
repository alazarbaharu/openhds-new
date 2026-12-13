package org.openhds.mobile.forms;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.javarosa.core.model.FormDef;
import org.javarosa.core.model.FormIndex;
import org.javarosa.core.model.GroupDef;
import org.javarosa.core.model.IFormElement;
import org.javarosa.core.model.ValidateOutcome;
import org.javarosa.core.model.instance.TreeElement;
import org.javarosa.core.model.instance.TreeReference;
import org.javarosa.core.services.IPropertyManager;
import org.javarosa.core.services.PropertyManager;
import org.javarosa.core.services.properties.IPropertyRules;
import org.javarosa.form.api.FormEntryController;
import org.javarosa.form.api.FormEntryModel;
import org.javarosa.form.api.FormEntryPrompt;
import org.javarosa.model.xform.XFormSerializingVisitor;
import org.javarosa.xform.parse.XFormParser;

/**
 * Android-free wrapper around JavaRosa for one form being filled in: loads the
 * blank form plus OpenHDS's pre-filled values, steps through screens, and
 * serialises the answers back to XML.
 */
public class FormSession {

	private final FormDef formDef;
	private final FormEntryController controller;

	private FormSession(FormDef formDef) {
		this.formDef = formDef;
		this.controller = new FormEntryController(new FormEntryModel(formDef));
	}

	/**
	 * @param formXml     blank XForm definition
	 * @param instanceXml existing answers (OpenHDS pre-fill or a saved draft), or null
	 * @param isNew       true the first time the instance is opened, so preloads (start time, device ID) run
	 * @param deviceId    value for the "deviceid" preload
	 */
	public static FormSession open(InputStream formXml, byte[] instanceXml, boolean isNew,
			final String deviceId) throws IOException {
		FormEngine.init();
		PropertyManager.setPropertyManager(new SimplePropertyManager(deviceId));
		FormDef def = FormEngine.loadForm(formXml);
		if (instanceXml != null && instanceXml.length > 0) {
			importData(def, instanceXml);
		}
		def.initialize(isNew, null);
		return new FormSession(def);
	}

	/** Same approach as ODK Collect: merge saved values into a copy of the form's template. */
	private static void importData(FormDef def, byte[] instanceXml) {
		TreeElement savedRoot = XFormParser.restoreDataModel(instanceXml, null).getRoot();
		TreeElement templateRoot = def.getMainInstance().getRoot().deepCopy(true);
		if (!savedRoot.getName().equals(templateRoot.getName()) || savedRoot.getMult() != 0) {
			throw new IllegalArgumentException("Saved data (" + savedRoot.getName()
					+ ") does not belong to this form (" + templateRoot.getName() + ")");
		}
		TreeReference tr = TreeReference.rootRef();
		tr.add(templateRoot.getName(), TreeReference.INDEX_UNBOUND);
		templateRoot.populate(savedRoot, def);
		def.getMainInstance().setName(null);
		def.getMainInstance().setRoot(templateRoot);
	}

	public FormDef getFormDef() {
		return formDef;
	}

	public FormEntryController getController() {
		return controller;
	}

	/** The form's id (the id attribute of the instance root). */
	public String getFormId() {
		String id = formDef.getMainInstance().getRoot().getAttributeValue(null, "id");
		return id != null ? id : formDef.getMainInstance().getRoot().getName();
	}

	public String getTitle() {
		return formDef.getTitle();
	}

	/** The translations this form has (e.g. "English", "Amharic"); empty if none. */
	public String[] getLanguages() {
		if (formDef.getLocalizer() == null || formDef.getLocalizer().getAvailableLocales() == null) {
			return new String[0];
		}
		return formDef.getLocalizer().getAvailableLocales();
	}

	/** The translation in use, or null. */
	public String getLanguage() {
		return formDef.getLocalizer() == null ? null : formDef.getLocalizer().getLocale();
	}

	/** Switches to one of {@link #getLanguages()}. */
	public void setLanguage(String language) {
		for (String l : getLanguages()) {
			if (l.equals(language)) {
				controller.setLanguage(l);
				return;
			}
		}
	}

	public static final String PREF_FORM_LANGUAGE = "form_language";

	/**
	 * Uses the language the data collector last chose (if this form has it),
	 * otherwise the translation that matches the tablet's language.
	 */
	public void applyPreferredLanguage(android.content.Context context) {
		String chosen = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
				.getString(PREF_FORM_LANGUAGE, null);
		if (chosen != null) {
			for (String l : getLanguages()) {
				if (l.equalsIgnoreCase(chosen)) {
					controller.setLanguage(l);
					return;
				}
			}
			// Same language under another name, e.g. "am" vs "Amharic".
			setLanguageFor(chosen.length() >= 2 ? chosen.substring(0, 2) : chosen);
			return;
		}
		setLanguageFor(java.util.Locale.getDefault().getLanguage());
	}

	/** Picks the form translation that best matches an app language code (e.g. "en", "sw"). */
	public void setLanguageFor(String langCode) {
		if (formDef.getLocalizer() == null) {
			return;
		}
		String[] langs = formDef.getLocalizer().getAvailableLocales();
		if (langs == null || langs.length == 0) {
			return;
		}
		String wanted = langCode == null ? "en" : langCode.toLowerCase();
		String pick = null;
		for (String l : langs) {
			String lower = l.toLowerCase();
			if (lower.equals(wanted) || lower.startsWith(wanted) || lower.endsWith("(" + wanted + ")")
					|| ("om".equals(wanted) && (lower.startsWith("oromo") || lower.startsWith("afaan")))
					|| ("ti".equals(wanted) && lower.startsWith("tigr"))
					|| ("sw".equals(wanted) && lower.startsWith("swahili"))
					|| ("en".equals(wanted) && lower.startsWith("english"))
					|| ("fr".equals(wanted) && lower.startsWith("fran"))
					|| ("pt".equals(wanted) && lower.startsWith("portug"))
					|| ("es".equals(wanted) && lower.startsWith("span"))
					|| ("am".equals(wanted) && lower.startsWith("amhar"))) {
				pick = l;
				break;
			}
		}
		if (pick == null) {
			for (String l : langs) {
				if (l.toLowerCase().startsWith("english") || l.equalsIgnoreCase("en")) {
					pick = l;
				}
			}
		}
		if (pick != null) {
			controller.setLanguage(pick);
		}
	}

	/** True when the current index is a field-list group: show all its questions on one screen. */
	public boolean isFieldListGroup(FormIndex index) {
		IFormElement e = formDef.getChild(index);
		return e instanceof GroupDef && "field-list".equalsIgnoreCase(((GroupDef) e).getAppearanceAttr());
	}

	/**
	 * Moves forward (or back) to the next thing worth showing: a question, a
	 * field-list group, a "add repeat?" prompt or the end of the form.
	 */
	public int step(boolean forward) {
		FormEntryModel model = controller.getModel();
		if (forward && model.getEvent() == FormEntryController.EVENT_GROUP
				&& isFieldListGroup(model.getFormIndex())) {
			// Skip over the questions already shown on the field-list screen.
			jumpToLastChild(model.getFormIndex());
		}
		int event;
		while (true) {
			event = forward ? controller.stepToNextEvent() : controller.stepToPreviousEvent();
			if (event == FormEntryController.EVENT_QUESTION) {
				// A question inside a field-list group is shown as part of that group's screen.
				FormIndex group = enclosingFieldList(model.getFormIndex());
				if (group != null) {
					controller.jumpToIndex(group);
					return FormEntryController.EVENT_GROUP;
				}
				return event;
			}
			if (event == FormEntryController.EVENT_PROMPT_NEW_REPEAT
					|| event == FormEntryController.EVENT_END_OF_FORM
					|| event == FormEntryController.EVENT_BEGINNING_OF_FORM) {
				return event;
			}
			if (event == FormEntryController.EVENT_GROUP && isFieldListGroup(model.getFormIndex())) {
				return event;
			}
		}
	}

	private void jumpToLastChild(FormIndex groupIndex) {
		FormEntryModel model = controller.getModel();
		IFormElement element = formDef.getChild(groupIndex);
		if (!(element instanceof GroupDef)) {
			return;
		}
		int count = ((GroupDef) element).getChildren().size();
		FormIndex child = model.incrementIndex(groupIndex, true);
		FormIndex last = null;
		for (int i = 0; i < count && child != null && !child.isEndOfFormIndex(); i++) {
			last = child;
			child = model.incrementIndex(child, false);
		}
		if (last != null) {
			controller.jumpToIndex(last);
		}
	}

	/** The outermost field-list group containing this index, or null. */
	private FormIndex enclosingFieldList(FormIndex index) {
		org.javarosa.form.api.FormEntryCaption[] levels = controller.getModel().getCaptionHierarchy(index);
		if (levels == null) {
			return null;
		}
		for (int i = 0; i < levels.length - 1; i++) {
			FormIndex li = levels[i].getIndex();
			if (isFieldListGroup(li)) {
				return li;
			}
		}
		return null;
	}

	/** Prompts for the current screen: one question, or all questions in a field-list group. */
	public List<FormEntryPrompt> currentPrompts() {
		int event = controller.getModel().getEvent();
		List<FormEntryPrompt> list = new ArrayList<FormEntryPrompt>();
		if (event == FormEntryController.EVENT_QUESTION) {
			list.add(controller.getModel().getQuestionPrompt());
		} else if (event == FormEntryController.EVENT_GROUP) {
			FormEntryModel model = controller.getModel();
			FormIndex groupIndex = model.getFormIndex();
			IFormElement element = formDef.getChild(groupIndex);
			if (element instanceof GroupDef) {
				int count = ((GroupDef) element).getChildren().size();
				FormIndex child = model.incrementIndex(groupIndex, true);
				for (int i = 0; i < count && child != null && !child.isEndOfFormIndex(); i++) {
					if (formDef.getChild(child) instanceof org.javarosa.core.model.QuestionDef
							&& model.isIndexRelevant(child)) {
						list.add(model.getQuestionPrompt(child));
					}
					child = model.incrementIndex(child, false);
				}
			}
		}
		return list;
	}

	/** One row in the "go to question" list. */
	public static class JumpItem {
		public final FormIndex index;
		public final String label;
		public final String answer;
		public final String path;

		JumpItem(FormIndex index, String label, String answer, String path) {
			this.index = index;
			this.label = label;
			this.answer = answer;
			this.path = path;
		}
	}

	/** Every relevant question in the form, in order, with its current answer. */
	public List<JumpItem> questionList() {
		return questionList(null);
	}

	/** As above; with a context, dates are shown in the calendar chosen for the site. */
	public List<JumpItem> questionList(android.content.Context context) {
		FormEntryModel model = controller.getModel();
		List<JumpItem> out = new ArrayList<JumpItem>();
		FormIndex i = model.incrementIndex(FormIndex.createBeginningOfFormIndex(), true);
		while (i != null && !i.isEndOfFormIndex()) {
			if (model.getEvent(i) == FormEntryController.EVENT_QUESTION && model.isIndexRelevant(i)) {
				FormEntryPrompt p = model.getQuestionPrompt(i);
				String label = p.getLongText();
				if (label == null || label.length() == 0) {
					label = p.getQuestion().getBind() != null
							? String.valueOf(((TreeReference) p.getQuestion().getBind().getReference()).getNameLast()) : "?";
				}
				out.add(new JumpItem(i, label, context == null ? p.getAnswerText() : QuestionWidget.answerText(context, p), pathOf(i)));
			}
			i = model.incrementIndex(i, true);
		}
		return out;
	}

	/** "Group › Repeat 2" for the groups around an index ("" at the top level). */
	public String pathOf(FormIndex index) {
		StringBuilder b = new StringBuilder();
		org.javarosa.form.api.FormEntryCaption[] levels = controller.getModel().getCaptionHierarchy(index);
		if (levels != null) {
			for (int k = 0; k < levels.length - 1; k++) {
				String t = levels[k].getLongText();
				if (t != null && t.length() > 0 && !"-".equals(t)) {
					if (b.length() > 0) {
						b.append("  ›  ");
					}
					b.append(t);
					if (levels[k].getMultiplicity() >= 0 && levels[k].repeats()) {
						b.append(" ").append(levels[k].getMultiplicity() + 1);
					}
				}
			}
		}
		return b.toString();
	}

	/** Moves to a question (or the field-list screen that holds it). */
	public void jumpTo(FormIndex index) {
		controller.jumpToIndex(index);
		FormIndex group = enclosingFieldList(index);
		if (group != null) {
			controller.jumpToIndex(group);
		}
	}

	/** Moves to the end-of-form screen. */
	public void jumpToEnd() {
		controller.jumpToIndex(FormIndex.createEndOfFormIndex());
	}

	/** Runs all constraints and required checks. Returns null when the form is valid. */
	public ValidateOutcome validate() {
		return formDef.validate(true);
	}

	/** Sets end-of-form values (e.g. the "end" timestamp) before saving as complete. */
	public void finalizeInstance() {
		formDef.postProcessInstance();
	}

	/** The form's meta/instanceName value (e.g. "LOC0010_VISIT_..."), or null. */
	public String instanceName() {
		TreeElement meta = formDef.getMainInstance().getRoot().getChild("meta", 0);
		if (meta == null) {
			return null;
		}
		TreeElement name = meta.getChild("instanceName", 0);
		if (name == null || name.getValue() == null) {
			return null;
		}
		String v = name.getValue().uncast().getString();
		return v == null || v.trim().length() == 0 ? null : v.trim();
	}

	/**
	 * For a form that was already sent: gives it a new meta/instanceID and keeps the old one in
	 * meta/deprecatedID, the OpenRosa way to send an edited submission (the server then knows it
	 * replaces the earlier one instead of rejecting it as a duplicate).
	 */
	public void renewInstanceId(String sentId) {
		TreeElement meta = formDef.getMainInstance().getRoot().getChild("meta", 0);
		if (meta == null) {
			return;
		}
		TreeElement id = meta.getChild("instanceID", 0);
		if (id == null || (sentId == null && id.getValue() == null)) {
			return;
		}
		String old = sentId != null ? sentId : id.getValue().uncast().getString();
		if (old == null || old.trim().length() == 0) {
			return;
		}
		TreeElement dep = meta.getChild("deprecatedID", 0);
		if (dep == null) {
			dep = new TreeElement("deprecatedID");
			meta.addChild(dep);
		}
		dep.setValue(new org.javarosa.core.model.data.StringData(old.trim()));
		id.setValue(new org.javarosa.core.model.data.StringData("uuid:" + java.util.UUID.randomUUID()));
	}

	/** The answer stored under the first field with this name (any depth), or null. */
	public String valueOf(String name) {
		TreeElement e = find(formDef.getMainInstance().getRoot(), name);
		if (e == null || e.getValue() == null) {
			return null;
		}
		String v = e.getValue().uncast().getString();
		return v == null || v.trim().length() == 0 ? null : v.trim();
	}

	private static TreeElement find(TreeElement parent, String name) {
		for (int i = 0; i < parent.getNumChildren(); i++) {
			TreeElement c = parent.getChildAt(i);
			if (name.equals(c.getName())) {
				return c;
			}
			TreeElement f = find(c, name);
			if (f != null) {
				return f;
			}
		}
		return null;
	}

	/** The label of the question whose field name is this, in the current language, or the name itself. */
	public String questionLabel(String name) {
		String l = findLabel(formDef, name.substring(name.lastIndexOf('/') + 1)); // "outcomes/childId" too
		return l == null ? name : l;
	}

	private String findLabel(IFormElement parent, String name) {
		if (parent.getChildren() == null) {
			return null;
		}
		for (IFormElement e : parent.getChildren()) {
			if (e instanceof org.javarosa.core.model.QuestionDef) {
				Object bind = e.getBind() == null ? null : e.getBind().getReference();
				if (bind instanceof TreeReference && name.equals(((TreeReference) bind).getNameLast())) {
					String text = null;
					try {
						if (e.getTextID() != null && formDef.getLocalizer() != null) {
							text = formDef.getLocalizer().getText(e.getTextID());
						}
					} catch (Exception ignored) {
						// no translation for this id
					}
					if (text == null) {
						text = e.getLabelInnerText();
					}
					return text == null ? name : text;
				}
			}
			String found = findLabel(e, name);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	public byte[] serialize() throws IOException {
		return new XFormSerializingVisitor().serializeInstance(formDef.getMainInstance());
	}

	/** Minimal property manager so the "deviceid" preload has a value. */
	private static class SimplePropertyManager implements IPropertyManager {
		private final String deviceId;

		SimplePropertyManager(String deviceId) {
			this.deviceId = deviceId;
		}

		public List<String> getProperty(String name) {
			List<String> l = new ArrayList<String>();
			String v = getSingularProperty(name);
			if (v != null) {
				l.add(v);
			}
			return l;
		}

		public String getSingularProperty(String name) {
			if ("deviceid".equalsIgnoreCase(name) || "deviceId".equals(name)) {
				return deviceId;
			}
			return null;
		}

		public void setProperty(String name, String value) {
		}

		public void setProperty(String name, List<String> values) {
		}

		public void addRules(IPropertyRules rules) {
		}

		public List<IPropertyRules> getRules() {
			return new ArrayList<IPropertyRules>();
		}
	}
}
