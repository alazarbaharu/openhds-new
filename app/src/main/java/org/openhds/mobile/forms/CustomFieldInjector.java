package org.openhds.mobile.forms;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import android.content.Context;
import android.util.Log;

/**
 * Adds the custom fields defined on the OpenHDS server (Configuration > Custom
 * fields) to the matching built-in forms as extra questions at the end of the
 * form. The answers are submitted with the form as &lt;cf_name&gt; elements.
 *
 * The definitions are downloaded at sync into {@link #FILE_NAME}.
 */
public final class CustomFieldInjector {

	public static final String FILE_NAME = "customfields.xml";

	private static final String XF = "http://www.w3.org/2002/xforms";
	private static final String XHTML = "http://www.w3.org/1999/xhtml";

	/** Form instance root element -> server record type. */
	static final Map<String, String> FORM_ENTITY = new HashMap<String, String>();
	/** Forms that correct earlier data: custom fields are added but never required there. */
	static final List<String> CORRECTIONS = new ArrayList<String>();
	static {
		FORM_ENTITY.put("location_registration", "Location");
		FORM_ENTITY.put("location_correction", "Location");
		FORM_ENTITY.put("baseline", "Individual");
		FORM_ENTITY.put("individual_correction", "Individual");
		FORM_ENTITY.put("social_group_registration", "SocialGroup");
		FORM_ENTITY.put("socialgroup_correction", "SocialGroup");
		FORM_ENTITY.put("membership", "Membership");
		FORM_ENTITY.put("relationship", "Relationship");
		FORM_ENTITY.put("visit_registration", "Visit");
		FORM_ENTITY.put("in_migration", "InMigration");
		FORM_ENTITY.put("out_migration_registration", "OutMigration");
		FORM_ENTITY.put("death_registration", "Death");
		FORM_ENTITY.put("pregnancy_observation", "PregnancyObservation");
		FORM_ENTITY.put("pregnancy_outcome", "PregnancyOutcome");
		CORRECTIONS.add("location_correction");
		CORRECTIONS.add("individual_correction");
		CORRECTIONS.add("socialgroup_correction");
	}

	/** One field from the server. */
	public static final class Field {
		public String entity;
		public String name;
		public String label;
		public String type;
		public boolean required;
		public int position;
		public final List<String[]> choices = new ArrayList<String[]>();
	}

	private static Context appContext;

	private CustomFieldInjector() {
	}

	public static void init(Context context) {
		appContext = context.getApplicationContext();
	}

	public static File definitionsFile(Context context) {
		return new File(context.getFilesDir(), FILE_NAME);
	}

	/** The downloaded fields, or none when they were never downloaded. */
	public static List<Field> loadFields() {
		if (appContext == null) {
			return Collections.emptyList();
		}
		File f = definitionsFile(appContext);
		if (!f.exists()) {
			return Collections.emptyList();
		}
		try {
			FileInputStream in = new FileInputStream(f);
			try {
				return parseFields(in);
			} finally {
				in.close();
			}
		} catch (Exception e) {
			Log.w("CustomFieldInjector", "Could not read custom fields", e);
			return Collections.emptyList();
		}
	}

	static List<Field> parseFields(InputStream in) throws Exception {
		Document doc = builder().parse(in);
		List<Field> out = new ArrayList<Field>();
		NodeList nodes = doc.getElementsByTagName("field");
		for (int i = 0; i < nodes.getLength(); i++) {
			Element e = (Element) nodes.item(i);
			Field f = new Field();
			f.entity = e.getAttribute("entity");
			f.name = e.getAttribute("name");
			f.label = e.getAttribute("label");
			f.type = e.getAttribute("type");
			f.required = "true".equals(e.getAttribute("required"));
			try {
				f.position = Integer.parseInt(e.getAttribute("position"));
			} catch (NumberFormatException ex) {
				f.position = i;
			}
			NodeList cs = e.getElementsByTagName("choice");
			for (int j = 0; j < cs.getLength(); j++) {
				Element c = (Element) cs.item(j);
				f.choices.add(new String[] { c.getAttribute("code"), c.getAttribute("label") });
			}
			if (f.name.matches("[a-z][a-z0-9_]*")) {
				out.add(f);
			}
		}
		return out;
	}

	/** The form XML with the custom questions added, or unchanged when none apply. */
	public static InputStream inject(InputStream formXml) throws IOException {
		List<Field> fields = loadFields();
		byte[] original = readAll(formXml);
		if (fields.isEmpty()) {
			return new ByteArrayInputStream(original);
		}
		try {
			byte[] changed = inject(original, fields);
			return new ByteArrayInputStream(changed == null ? original : changed);
		} catch (Exception e) {
			Log.w("CustomFieldInjector", "Could not add custom fields; using the form as it is", e);
			return new ByteArrayInputStream(original);
		}
	}

	/** Returns the changed form, or null when no field belongs to it. */
	static byte[] inject(byte[] form, List<Field> allFields) throws Exception {
		Document doc = builder().parse(new ByteArrayInputStream(form));
		Element head = first(doc.getDocumentElement(), XHTML, "head");
		Element model = head == null ? null : first(head, XF, "model");
		Element instance = model == null ? null : first(model, XF, "instance");
		Element root = instance == null ? null : firstElement(instance);
		Element body = first(doc.getDocumentElement(), XHTML, "body");
		if (root == null || body == null) {
			return null;
		}
		String formName = root.getLocalName() != null ? root.getLocalName() : root.getNodeName();
		String entity = FORM_ENTITY.get(formName);
		if (entity == null) {
			return null;
		}
		boolean correction = CORRECTIONS.contains(formName);
		List<Field> fields = new ArrayList<Field>();
		for (Field f : allFields) {
			if (entity.equals(f.entity)) {
				fields.add(f);
			}
		}
		if (fields.isEmpty()) {
			return null;
		}
		Collections.sort(fields, (a, b) -> a.position - b.position);

		// the questions go at the end of the form
		String rootNs = root.getNamespaceURI();
		for (Field f : fields) {
			String element = "cf_" + f.name;
			if (first(root, rootNs, element) != null) {
				continue; // the form already asks it
			}
			String ref = "/" + formName + "/" + element;
			Element data = rootNs == null ? doc.createElement(element) : doc.createElementNS(rootNs, element);
			root.appendChild(data);

			Element bind = doc.createElementNS(XF, "bind");
			bind.setAttribute("nodeset", ref);
			bind.setAttribute("type", xformType(f.type));
			if (f.required && !correction) {
				bind.setAttribute("required", "true()");
			}
			model.appendChild(bind);

			boolean choice = "choice".equals(f.type);
			Element control = doc.createElementNS(XF, choice ? "select1" : "input");
			control.setAttribute("ref", ref);
			Element label = doc.createElementNS(XF, "label");
			label.setTextContent(f.label);
			control.appendChild(label);
			if (choice) {
				for (String[] c : f.choices) {
					Element item = doc.createElementNS(XF, "item");
					Element il = doc.createElementNS(XF, "label");
					il.setTextContent(c[1]);
					Element iv = doc.createElementNS(XF, "value");
					iv.setTextContent(c[0]);
					item.appendChild(il);
					item.appendChild(iv);
					control.appendChild(item);
				}
			}
			body.appendChild(control);
		}

		Transformer t = TransformerFactory.newInstance().newTransformer();
		t.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		t.transform(new DOMSource(doc), new StreamResult(out));
		return out.toByteArray();
	}

	static String xformType(String type) {
		if ("integer".equals(type)) {
			return "int";
		}
		if ("decimal".equals(type)) {
			return "decimal";
		}
		if ("date".equals(type)) {
			return "date";
		}
		if ("choice".equals(type)) {
			return "select1";
		}
		return "string";
	}

	private static DocumentBuilder builder() throws Exception {
		DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
		f.setNamespaceAware(true);
		f.setExpandEntityReferences(false);
		return f.newDocumentBuilder();
	}

	/** The first child element with this name (and namespace, when given). */
	private static Element first(Element parent, String ns, String local) {
		for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
			if (n instanceof Element) {
				Element e = (Element) n;
				String name = e.getLocalName() != null ? e.getLocalName() : e.getNodeName();
				if (local.equals(name) && (ns == null || ns.equals(e.getNamespaceURI()))) {
					return e;
				}
			}
		}
		return null;
	}

	private static Element firstElement(Element parent) {
		for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
			if (n instanceof Element) {
				return (Element) n;
			}
		}
		return null;
	}

	private static byte[] readAll(InputStream in) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		int n;
		while ((n = in.read(buf)) != -1) {
			out.write(buf, 0, n);
		}
		return out.toByteArray();
	}
}
