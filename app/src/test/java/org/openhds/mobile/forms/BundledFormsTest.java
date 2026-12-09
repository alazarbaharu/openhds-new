package org.openhds.mobile.forms;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileInputStream;

import org.javarosa.core.model.FormDef;
import org.javarosa.form.api.FormEntryController;
import org.javarosa.form.api.FormEntryModel;
import org.junit.Test;

/** Every bundled XForm must parse and be walkable by the in-app form engine. */
public class BundledFormsTest {

	@Test
	public void allBundledFormsLoadAndCanBeStepped() throws Exception {
		File dir = new File("src/main/assets/forms");
		File[] files = dir.listFiles();
		assertNotNull(files);
		assertTrue(files.length > 0);
		for (File f : files) {
			FileInputStream in = new FileInputStream(f);
			FormDef def = FormEngine.loadForm(in);
			in.close();
			assertNotNull(f.getName(), def);
			def.initialize(true, null);
			FormEntryController fec = new FormEntryController(new FormEntryModel(def));
			int steps = 0;
			int event;
			while ((event = fec.stepToNextEvent()) != FormEntryController.EVENT_END_OF_FORM && steps < 500) {
				steps++;
			}
			System.out.println(f.getName() + ": " + def.getTitle() + " (" + steps + " events)");
		}
	}
}
