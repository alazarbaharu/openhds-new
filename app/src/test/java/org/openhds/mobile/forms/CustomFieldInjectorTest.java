package org.openhds.mobile.forms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.junit.Test;

public class CustomFieldInjectorTest {

    private static final String DEFS = "<customfields>"
            + "<field entity=\"Location\" name=\"roof\" label=\"Roof material\" type=\"choice\" required=\"true\" position=\"1\">"
            + "<choice code=\"1\" label=\"Iron sheet\"/><choice code=\"2\" label=\"Thatch\"/></field>"
            + "<field entity=\"Location\" name=\"rooms\" label=\"Number of rooms\" type=\"integer\" required=\"false\" position=\"2\"/>"
            + "<field entity=\"Individual\" name=\"phone\" label=\"Phone\" type=\"text\" required=\"false\" position=\"1\"/>"
            + "</customfields>";

    private static byte[] form(String name) throws Exception {
        return Files.readAllBytes(new File("src/main/assets/forms/" + name).toPath());
    }

    @Test
    public void addsLocationFieldsToLocationForm() throws Exception {
        List<CustomFieldInjector.Field> fields = CustomFieldInjector.parseFields(
                new ByteArrayInputStream(DEFS.getBytes(StandardCharsets.UTF_8)));
        assertEquals(3, fields.size());
        String out = new String(CustomFieldInjector.inject(form("location_registration.xml"), fields), StandardCharsets.UTF_8);
        assertTrue(out, out.contains("cf_roof"));
        assertTrue(out.contains("nodeset=\"/location_registration/cf_roof\""));
        assertTrue(out.contains("required=\"true()\""));
        assertTrue(out.contains("Iron sheet"));
        assertTrue(out.contains("nodeset=\"/location_registration/cf_rooms\" type=\"int\""));
        assertTrue(!out.contains("cf_phone"));
    }

    @Test
    public void correctionFormsNeverRequireCustomFields() throws Exception {
        List<CustomFieldInjector.Field> fields = CustomFieldInjector.parseFields(
                new ByteArrayInputStream(DEFS.getBytes(StandardCharsets.UTF_8)));
        String out = new String(CustomFieldInjector.inject(form("location_correction.xml"), fields), StandardCharsets.UTF_8);
        assertTrue(out.contains("cf_roof"));
        assertTrue(!out.contains("/location_correction/cf_roof\" type=\"select1\" required"));
    }

    @Test
    public void leavesOtherFormsAlone() throws Exception {
        List<CustomFieldInjector.Field> fields = CustomFieldInjector.parseFields(
                new ByteArrayInputStream(DEFS.getBytes(StandardCharsets.UTF_8)));
        assertNull(CustomFieldInjector.inject(form("death_registration.xml"), fields));
    }

    @Test
    public void injectedQuestionsAreAskedAndSubmitted() throws Exception {
        List<CustomFieldInjector.Field> fields = CustomFieldInjector.parseFields(
                new ByteArrayInputStream(DEFS.getBytes(StandardCharsets.UTF_8)));
        byte[] injected = CustomFieldInjector.inject(form("location_registration.xml"), fields);
        FormSession s = FormSession.open(new ByteArrayInputStream(injected), null, true, "d");
        s.setLanguageFor("en");
        FormSessionTest.fillAll(s);
        assertNull("form should validate", s.validate());
        s.finalizeInstance();
        String xml = new String(s.serialize(), StandardCharsets.UTF_8);
        assertTrue(xml, xml.matches("(?s).*<cf_roof>[12]</cf_roof>.*"));
        assertTrue(xml, xml.matches("(?s).*<cf_rooms>\\d+</cf_rooms>.*"));
    }
}
