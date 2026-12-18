package org.openhds.mobile.database;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;

import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.model.ChangeHeadOfHousehold;
import org.openhds.mobile.model.FormXmlReader;
import org.openhds.mobile.model.Individual;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

public class HeadOfHouseholdUpdate implements Updatable {

	public void updateDatabase(ContentResolver resolver, String filepath,String jrFormId) {
        FormXmlReader xmlReader = new FormXmlReader();
        try {
        	ChangeHeadOfHousehold cHoh = xmlReader.readChangeHeadOfHousehold(new FileInputStream(new File(filepath)), jrFormId );
            Individual individual = cHoh.getOldHoh();

            if (individual == null) {
                return;
            }
                        
            //Change HoH
            ContentValues contentValues = new ContentValues();
            Cursor hhToRem = resolver.query(OpenHDS.SocialGroups.CONTENT_ID_URI_BASE, 
            		new String[] { OpenHDS.SocialGroups._ID }, 
            		OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID + " = ?",
            		new String[] { cHoh.getHouseHoldExtId() }, null);
            
            if(hhToRem.moveToNext()){
            	contentValues.put(OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_GROUPHEAD, cHoh.getNewHoh().getExtId());
            	Uri uri = ContentUris.withAppendedId(OpenHDS.SocialGroups.CONTENT_ID_URI_BASE, hhToRem.getLong(0));
            	resolver.update(uri, contentValues, null, null);
            }           
            hhToRem.close();

            // The new head and every member listed in the form now belong to this
            // household on the tablet too, so the household check sees them.
            String group = cHoh.getHouseHoldExtId();
            if (group != null && group.length() > 0) {
                addMembership(resolver, cHoh.getNewHoh().getExtId(), group);
                if (cHoh.getNewRelationships() != null) {
                    for (org.openhds.mobile.model.Relationship rel : cHoh.getNewRelationships()) {
                        addMembership(resolver, rel.getIndividualB(), group);
                    }
                }
            }
            
        } catch (FileNotFoundException e) {
            Log.e(HeadOfHouseholdUpdate.class.getName(), "Could not read Change HoH XML file");
        }
    }

	private static void addMembership(ContentResolver resolver, String person, String group) {
		if (person == null || person.length() == 0) {
			return;
		}
		Cursor c = resolver.query(OpenHDS.IndividualGroups.CONTENT_ID_URI_BASE,
				new String[] { OpenHDS.IndividualGroups._ID },
				OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID + " = ? AND "
						+ OpenHDS.IndividualGroups.COLUMN_SOCIALGROUPUUID + " = ?",
				new String[] { person, group }, null);
		boolean exists = c != null && c.moveToNext();
		if (c != null) {
			c.close();
		}
		if (!exists) {
			ContentValues cv = new ContentValues();
			cv.put(OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID, person);
			cv.put(OpenHDS.IndividualGroups.COLUMN_SOCIALGROUPUUID, group);
			resolver.insert(OpenHDS.IndividualGroups.CONTENT_ID_URI_BASE, cv);
		}
	}
}
