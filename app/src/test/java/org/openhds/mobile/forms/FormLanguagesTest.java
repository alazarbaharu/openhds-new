package org.openhds.mobile.forms;

import static org.junit.Assert.assertArrayEquals;

import java.io.ByteArrayInputStream;

import org.junit.Test;

/** Forms translated into several languages (XLSForm label::Language (code)) offer all of them. */
public class FormLanguagesTest {

	private static String form() {
		String[][] langs = { { "English (en)", "Name" }, { "Amharic (am)", "ስም" }, { "Afaan Oromo (om)", "Maqaa" },
				{ "Tigrinya (ti)", "ስም" }, { "Somali (so)", "Magaca" } };
		StringBuilder itext = new StringBuilder("<itext>");
		for (int i = 0; i < langs.length; i++) {
			itext.append("<translation lang=\"").append(langs[i][0]).append("\"")
					.append(i == 0 ? " default=\"true()\"" : "").append(">")
					.append("<text id=\"/data/name:label\"><value>").append(langs[i][1]).append("</value></text>")
					.append("</translation>");
		}
		itext.append("</itext>");
		return "<?xml version=\"1.0\"?><h:html xmlns=\"http://www.w3.org/2002/xforms\" xmlns:h=\"http://www.w3.org/1999/xhtml\" xmlns:jr=\"http://openrosa.org/javarosa\">"
				+ "<h:head><h:title>Languages</h:title><model>" + itext
				+ "<instance><data id=\"langs\"><name/><meta><instanceID/></meta></data></instance>"
				+ "<bind nodeset=\"/data/name\" type=\"string\"/></model></h:head>"
				+ "<h:body><input ref=\"/data/name\"><label ref=\"jr:itext('/data/name:label')\"/></input></h:body></h:html>";
	}

	@Test
	public void offersEveryTranslation() throws Exception {
		FormSession s = FormSession.open(new ByteArrayInputStream(form().getBytes("UTF-8")), null, true, "d");
		assertArrayEquals(new String[] { "English (en)", "Amharic (am)", "Afaan Oromo (om)", "Tigrinya (ti)",
				"Somali (so)" }, s.getLanguages());
	}

	@Test
	public void correctionFormsOpenInFourLanguages() throws Exception {
		for (String f : new String[] { "individual_correction", "location_correction", "socialgroup_correction" }) {
			java.io.InputStream in = new java.io.FileInputStream("src/main/assets/forms/" + f + ".xml");
			FormSession s = FormSession.open(in, null, true, "d");
			assertArrayEquals(f, new String[] { "English (en)", "Amharic (am)", "Afaan Oromoo (om)", "Tigrinya (ti)" },
					s.getLanguages());
		}
	}
}
