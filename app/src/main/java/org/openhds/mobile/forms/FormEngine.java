package org.openhds.mobile.forms;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

import org.javarosa.core.model.CoreModelModule;
import org.javarosa.core.model.FormDef;
import org.javarosa.core.services.storage.IStorageFactory;
import org.javarosa.core.services.storage.IStorageUtility;
import org.javarosa.core.services.storage.StorageManager;
import org.javarosa.core.services.storage.util.DummyIndexedStorageUtility;
import org.javarosa.model.xform.XFormsModule;
import org.javarosa.xform.util.XFormUtils;

/** One-time JavaRosa setup plus helpers to load form definitions. */
public final class FormEngine {

	private static boolean initialized;

	private FormEngine() {
	}

	public static synchronized void init() {
		if (initialized) {
			return;
		}
		StorageManager.setStorageFactory(new IStorageFactory() {
			@SuppressWarnings({ "rawtypes", "unchecked" })
			public IStorageUtility newStorage(String name, Class type) {
				return new DummyIndexedStorageUtility();
			}
		});
		new XFormsModule().registerModule();
		new CoreModelModule().registerModule();
		initialized = true;
	}

	/** Parses a blank form definition (XForm XML), with the server's custom fields added. */
	public static FormDef loadForm(InputStream xml) throws IOException {
		init();
		try {
			return XFormUtils.getFormFromInputStream(CustomFieldInjector.inject(xml));
		} catch (org.javarosa.xform.parse.XFormParser.ParseException e) {
			throw new IOException("Invalid form: " + e.getMessage(), e);
		}
	}

	public static FormDef loadForm(File xml) throws IOException {
		FileInputStream in = new FileInputStream(xml);
		try {
			return loadForm(in);
		} finally {
			in.close();
		}
	}
}
