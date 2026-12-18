package org.openhds.mobile.model;

import java.io.Serializable;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.database.queries.Converter;
import org.openhds.mobile.database.queries.Queries;

import android.content.ContentResolver;
import android.database.Cursor;

/**
 * A LocationVisit represents a single visit to a specific location. This class
 * is built incrementally, meaning first the user constructs the location
 * hierarchy selection (region, sub-region, village, and round), one item at a
 * time. Then they must either set or create a location. After a location is
 * set, they can proceed to create a visit. Once a visit is created, the
 * LocationVisit cannot be changed, that is, a visit is considered started. Only
 * new events can be added to the location visit at this point. Once the user
 * completes a visit, a new LocationVisit is returned that contains pre-filled
 * location hierarchy selection (region, sub-region, village and round) assuming
 * the field worker will work in the same area.
 */
public class LocationVisit implements Serializable {

    private static final long serialVersionUID = -36602612353821830L;

    private FieldWorker fieldWorker;
    private LocationHierarchy hierarchy1;
    private LocationHierarchy hierarchy2;
    private LocationHierarchy hierarchy3;
    private LocationHierarchy hierarchy4;
    private LocationHierarchy hierarchy5;
    private LocationHierarchy hierarchy6;
    private LocationHierarchy hierarchy7;
    private LocationHierarchy hierarchy8;
    
    private SocialGroup socialgroup;

    private String lowestLevelExtId;
    private String visitLevel;
    private Round round;

    private Location location;
    private Visit visit;

    private Individual selectedIndividual;

    public LocationVisit completeVisit() {
        LocationVisit visit = new LocationVisit();
        visit.fieldWorker = fieldWorker;
        visit.hierarchy1 = hierarchy1;
        visit.hierarchy2 = hierarchy2;
        visit.hierarchy3 = hierarchy3;
        visit.hierarchy4 = hierarchy4;
        visit.hierarchy5 = hierarchy5;
        visit.hierarchy6 = hierarchy6;
        visit.hierarchy7 = hierarchy7;
        visit.hierarchy8 = hierarchy8;
        visit.round = round;
        visit.lowestLevelExtId = lowestLevelExtId;

        return visit;
    }

    public FieldWorker getFieldWorker() {
        return fieldWorker;
    }

    public void setFieldWorker(FieldWorker fieldWorker) {
        this.fieldWorker = fieldWorker;
    }

    public LocationHierarchy getHierarchy1() {
        return hierarchy1;
    }

    public LocationHierarchy getHierarchy2() {
        return hierarchy2;
    }
    
    public LocationHierarchy getHierarchy3() {
        return hierarchy3;
    }

    public LocationHierarchy getHierarchy4() {
        return hierarchy4;
    }

    public LocationHierarchy getHierarchy5() {
		return hierarchy5;
	}

	public LocationHierarchy getHierarchy6() {
		return hierarchy6;
	}

	public LocationHierarchy getHierarchy7() {
		return hierarchy7;
	}

	public LocationHierarchy getHierarchy8() {
		return hierarchy8;
	}

	public Round getRound() {
        return round;
    }

    public Individual getSelectedIndividual() {
        return selectedIndividual;
    }

    public void setSelectedIndividual(Individual selectedIndividual) {
        this.selectedIndividual = selectedIndividual;
    }

    public void setHierarchy1(LocationHierarchy region) {
        this.hierarchy1 = region;
    	this.lowestLevelExtId = hierarchy1.getExtId();
        clearLevelsBelow(1);
    }
    
    public void setHierarchy2(LocationHierarchy subRegion) {
        this.hierarchy2 = subRegion;
    	this.lowestLevelExtId = hierarchy2.getExtId();
        clearLevelsBelow(2);
    }
    
    public void setHierarchy3(LocationHierarchy hierarchy3) {
        this.hierarchy3 = hierarchy3;
    	this.lowestLevelExtId = hierarchy3.getExtId();
        clearLevelsBelow(3);
    }

    public void setHierarchy4(LocationHierarchy village) {
        this.hierarchy4 = village;
    	this.lowestLevelExtId = hierarchy4.getExtId();
        clearLevelsBelow(4);
    }
    
    public void setHierarchy5(LocationHierarchy hierarchy5) {
        this.hierarchy5 = hierarchy5;
    	this.lowestLevelExtId = hierarchy5.getExtId();
        clearLevelsBelow(5);
    }
    
    public void setHierarchy6(LocationHierarchy hierarchy6) {
        this.hierarchy6 = hierarchy6;
    	this.lowestLevelExtId = hierarchy6.getExtId();
        clearLevelsBelow(6);
    }
    
    public void setHierarchy7(LocationHierarchy hierarchy7) {
        this.hierarchy7 = hierarchy7;
    	this.lowestLevelExtId = hierarchy7.getExtId();
        clearLevelsBelow(7);
    }

    public void setHierarchy8(LocationHierarchy hierarchy8) {
        this.hierarchy8 = hierarchy8;
    	this.lowestLevelExtId = hierarchy8.getExtId();
        clearLevelsBelow(8);
    }
    
    public void clearLevelsBelow(int i) {
        switch (i) {
        case 0:
            hierarchy1 = null;
        case 1:
            hierarchy2 = null;
        case 2:
            hierarchy3 = null;
        case 3:
            hierarchy4 = null;
        case 4:
        	hierarchy5 = null;
        case 5:
        	hierarchy6 = null;
        case 6:
        	hierarchy7 = null;
        case 7:
        	hierarchy8 = null;
        case 8:
        	round = null;
        case 9:
        	location = null;
        case 10:
        	selectedIndividual = null;
        }
    }

   

    public void setRound(Round round) {
        this.round = round;
        clearLevelsBelow(9);
    }
    
    public void setLocation(Location location) {
        this.location = location;
        clearLevelsBelow(10);
    }    

    public Location getLocation() {
        return location;
    }

    public int getLevelOfHierarchySelected() {
        if (hierarchy1 == null) {
            return 0;
        }

        if (hierarchy2 == null) {
            return 1;
        }
        
        if (hierarchy3 == null) {
            return 2;
        }

        if (hierarchy4 == null) {
            return 3;
        }

        if (hierarchy5 == null) {
            return 4;
        }

        if (hierarchy6 == null) {
            return 5;
        }
        
        if (hierarchy7 == null) {
            return 6;
        }

        if (hierarchy8 == null) {
            return 7;
        }
        
        if (round == null) {
            return 8;
        }

        return 9;
    }

    public void createLocation(ContentResolver resolver) {
        location = new Location();
        
    	if (lowestLevelExtId==null) {
    		setLatestLevelExtId(resolver);
    	}
        String locationId = generateLocationId(resolver);

        location.setExtId(locationId);
        location.setHierarchy(lowestLevelExtId);
      
    }

    private void setLatestLevelExtId (ContentResolver resolver) {
        Cursor curs = Queries.getAllHierarchyLevels(resolver);
        List<LocationHierarchyLevel> lhll = Converter.toLocationHierarchyLevelList(curs); 
        curs.close();
        
        int levelNumbers = lhll.size() -1;
        
        if (levelNumbers==1) {
        	this.lowestLevelExtId = hierarchy1.getExtId();
        }  else if (levelNumbers==2) {
        	this.lowestLevelExtId = hierarchy2.getExtId();
        }  else if (levelNumbers==3) {
        	this.lowestLevelExtId = hierarchy3.getExtId();
        }  else if (levelNumbers==4) {
        	this.lowestLevelExtId = hierarchy4.getExtId();
        }  else if (levelNumbers==5) {
        	this.lowestLevelExtId = hierarchy5.getExtId();
        }  else if (levelNumbers==6) {
        	this.lowestLevelExtId = hierarchy6.getExtId();
        }  else if (levelNumbers==8) {
        	this.lowestLevelExtId = hierarchy7.getExtId();
        }  else if (levelNumbers==9) {
        	this.lowestLevelExtId = hierarchy8.getExtId();
        }
        location.setHierarchy(lowestLevelExtId);
    }
    
    public String getLatestLevelExtId () {
    	return lowestLevelExtId;
    }
   
    
    private String generateLocationId(ContentResolver resolver) {
        org.openhds.mobile.utilities.IdFormat format = org.openhds.mobile.utilities.IdFormat.get();
        if (format.enabled) {
            // Area ID + the next number after the area's highest location (set on the web app).
            return format.nextLocation(resolver, getLatestLevelExtId(),
                    fieldWorker == null ? null : fieldWorker.getExtId());
        }
        Cursor cursor = resolver.query(OpenHDS.Locations.CONTENT_ID_URI_BASE,
                new String[] { OpenHDS.Locations.COLUMN_LOCATION_EXTID }, OpenHDS.Locations.COLUMN_LOCATION_EXTID
                        + " LIKE ?", new String[] { getLatestLevelExtId() + "%" }, OpenHDS.Locations.COLUMN_LOCATION_EXTID
                        + " DESC");

        String generatedId = null;
        if (cursor.moveToFirst()) {
            generatedId = generateLocationIdFrom(cursor.getString(0), resolver);
        } else {
            generatedId = getLatestLevelExtId() + fieldWorker.getExtId().substring(2,5) + "001";
        }

        cursor.close();
        return generatedId;
    }

    private String generateLocationIdFrom(String lastGeneratedId, ContentResolver resolver) {
        try {
            int increment = Integer.parseInt(lastGeneratedId.substring(6, 9));
            int nextIncrement = increment + 1;
            return String.format(getLatestLevelExtId() +  fieldWorker.getExtId().substring(2,5) + "%03d", nextIncrement);
        } catch (NumberFormatException e) {
            return getLatestLevelExtId() +  fieldWorker.getExtId().substring(2,5) + "001";
        }
    }

    public void createVisit(ContentResolver resolver) {
        org.openhds.mobile.utilities.IdFormat format = org.openhds.mobile.utilities.IdFormat.get();
        String suffix= round.getRoundNumber();
        if (format.enabled) {
            suffix = org.openhds.mobile.utilities.IdFormat.pad(Long.parseLong("0" + suffix.replaceAll("[^0-9]", "")), format.visitDigits);
        }
    	while(suffix.length() < 3){
    		suffix="0"+suffix;
    	}
    	String generatedId;
    	if ("location".equalsIgnoreCase(visitLevel)) {
    		generatedId = location.getExtId() + suffix ;
    	} else {
    		if (socialgroup!=null) {
    			generatedId = socialgroup.getExtId() + suffix ;
    		} else {
    			generatedId = location.getExtId() +"00" + suffix ;
    		}
    	}


        DateFormat df = new SimpleDateFormat("yyyy-MM-dd");
        String date = df.format(new Date());

        visit = new Visit();
        visit.setExtId(generatedId);
        visit.setDate(date);
    }

    public PregnancyOutcome createPregnancyOutcome(ContentResolver resolver, int liveBirthCount) {
        PregnancyOutcome outcome = new PregnancyOutcome();
        outcome.setMother(selectedIndividual);

        if (liveBirthCount > 0) {
            String[] ids = generateIndividualIds(resolver, liveBirthCount);
            for (String id : ids) {
                outcome.addChildId(id);
            }
        }

        return outcome;
    }

    private String[] generateIndividualIds(ContentResolver resolver, int liveBirthCount) {
    	
        org.openhds.mobile.utilities.IdFormat format = org.openhds.mobile.utilities.IdFormat.get();
        if (format.enabled) {
            String[] ids = new String[liveBirthCount];
            String first = format.nextIndividual(resolver, location.getExtId());
            long n = org.openhds.mobile.utilities.IdFormat.number(first, location.getExtId(), format.individualDigits);
            for (int i = 0; i < liveBirthCount; i++) {
                ids[i] = location.getExtId() + org.openhds.mobile.utilities.IdFormat.pad(n + i, format.individualDigits);
            }
            return ids;
        }
        Cursor cursor = getCursor(resolver);
        int lastIndividualCount = 0;
        if (cursor.moveToFirst()) {
            try {
                lastIndividualCount = Integer.parseInt(cursor.getString(0).substring(9, 12));
            } catch (NumberFormatException e) {
            }
        }

        int nextIndividualCount = lastIndividualCount + 1;
        String[] ids = new String[liveBirthCount];
        for (int i = 0; i < liveBirthCount; i++) {
            ids[i] = location.getExtId() + String.format("%03d", nextIndividualCount);
            nextIndividualCount += 1;
        }

        cursor.close();

        return ids;
    }

    // an option to create a new social group rather than to reference an
    // existing one
    /**
     * Makes the ID for a new social group at this location: the location ID
     * followed by digits ("00" for the house's own group when visits are by
     * location, else the next free number). Returns null when visits are by
     * location and the house's own group already exists.
     *
     * The ID is always built from the full location ID. Before, the old
     * format took characters 3-9 of the location ID after the area ID, which
     * only works when the area ID has 3 characters and the location ID 9; with
     * longer IDs several houses got the same prefix, so a new house was told
     * its social group "already exists".
     */
    public SocialGroup createSocialGroup(ContentResolver resolver) {
        String prefix = location.getExtId();
        int digits = groupDigits();
        long max = -1;
        boolean own = false;
        Cursor existing = resolver.query(OpenHDS.SocialGroups.CONTENT_ID_URI_BASE,
                new String[] { OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID },
                OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID + " LIKE ?", new String[] { prefix + "%" }, null);
        if (existing != null) {
            while (existing.moveToNext()) {
                long n = org.openhds.mobile.utilities.IdFormat.number(existing.getString(0), prefix, digits);
                if (n == 0) {
                    own = true;
                }
                max = Math.max(max, n);
            }
            existing.close();
        }
        boolean byLocation = visitLevel.equalsIgnoreCase("location");
        if (byLocation && own) {
            return null;
        }
        SocialGroup sg = new SocialGroup();
        sg.setExtId(prefix + org.openhds.mobile.utilities.IdFormat.pad(byLocation ? 0 : Math.max(1, max + 1), digits));
        return sg;
    }

    /** The house's own social group (location ID + "00"), if the tablet has it. */
    public SocialGroup existingHouseGroup(ContentResolver resolver) {
        String id = location.getExtId() + org.openhds.mobile.utilities.IdFormat.pad(0, groupDigits());
        Cursor c = resolver.query(OpenHDS.SocialGroups.CONTENT_ID_URI_BASE, null,
                OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID + " = ?", new String[] { id }, null);
        if (c == null) {
            return null;
        }
        if (c.getCount() == 0) {
            c.close();
            return null;
        }
        return Converter.toSocialGroup(c);
    }

    private static int groupDigits() {
        org.openhds.mobile.utilities.IdFormat format = org.openhds.mobile.utilities.IdFormat.get();
        return format.enabled ? format.socialGroupDigits : 2;
    }

    public Individual determinePregnancyOutcomeFather(ContentResolver resolver) {
        Cursor cursor = Queries.getRelationshipByIndividualA(resolver, selectedIndividual.getExtId());
        List<Relationship> rels = Converter.toRelationshipList(cursor);
        // the selected individual will always be the 'individualA' in the
        // relationship
        cursor = Queries.getRelationshipByIndividualB(resolver, selectedIndividual.getExtId());
        rels.addAll(Converter.toRelationshipListSwapped(cursor));

        DateFormat formatter = new SimpleDateFormat("dd-MM-yyyy");

        Relationship currentHusband = null;
        // must find the most current relationship
        for (Relationship rel : rels) {

            if (currentHusband == null) {
                currentHusband = rel;
            } else {
                try {
                    Date currentDate = formatter.parse(currentHusband.getStartDate());
                    Date relDate = formatter.parse(rel.getStartDate());
                    if (currentDate.before(relDate))
                        currentHusband = rel;

                } catch (ParseException e) {
                    return null;
                }
            }
        }

        if (currentHusband == null) {
            return null;
        } else {
            String fatherId = currentHusband.getIndividualB();
            cursor = Queries.getIndividualByExtId(resolver, fatherId);
            return Converter.toIndividual(cursor);
        }
    }

    public Visit getVisit() {
        return visit;
    }

    /** Used to reopen a visit that was already done at this location in this round. */
    public void setVisit(Visit visit) {
        this.visit = visit;
    }

    public boolean isVisitStarted() {
        return visit != null;
    }
    
    private Cursor getCursor(ContentResolver resolver){
    	Cursor cursor = resolver.query(OpenHDS.Individuals.CONTENT_ID_URI_BASE,
                new String[] { OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID },
                OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID + " LIKE ?", new String[] { location.getExtId() + "%" },
                OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID + " DESC");
    	return cursor;
    }

    public String generateIndividualId(ContentResolver resolver) {   	
        org.openhds.mobile.utilities.IdFormat format = org.openhds.mobile.utilities.IdFormat.get();
        if (format.enabled) {
            return format.nextIndividual(resolver, location.getExtId());
        }
    	
    	Cursor cursor=getCursor(resolver);
    	
        String id = null;
        if (cursor.moveToNext()) {
        	
            int lastIncrement = Integer.parseInt(cursor.getString(0).substring(9, 12));
            int nextIncrement = lastIncrement + 1;
            id = location.getExtId() + String.format("%03d", nextIncrement);
        } else {
            id = location.getExtId() + "001";
        }

        cursor.close();

        return id;
    }

	public SocialGroup getSocialgroup() {
		return socialgroup;
	}

	public void setSocialgroup(SocialGroup socialgroup) {
		this.socialgroup = socialgroup;
	}

	public String getVisitLevel() {
		return visitLevel;
	}

	public void setVisitLevel(String visitLevel) {
		this.visitLevel = visitLevel;
	}
}
