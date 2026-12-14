package org.openhds.mobile.model;

/**
 * Fills in the event forms with pre-filled values based on the location visit
 * and possibly other entity types
 */
public class FormFiller {

    public FilledForm fillLocationForm(LocationVisit locationVisit) {
        FilledForm form = new FilledForm(UpdateEvent.LOCATION);

        addFieldWorker(locationVisit, form);

        form.setLocationId(locationVisit.getLocation().getExtId());
        form.setHierarchyId(locationVisit.getLatestLevelExtId());
        return form;
    }

    private void addFieldWorker(LocationVisit locationVisit, FilledForm form) {
        form.setFieldWorkerId(locationVisit.getFieldWorker().getExtId());
    }

    public FilledForm fillVisitForm(LocationVisit locationVisit) {
        FilledForm form = new FilledForm(UpdateEvent.VISIT);

        addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);

        form.setLocationId(locationVisit.getLocation().getExtId());
        form.setRoundNumber(locationVisit.getRound().getRoundNumber());
        return form;
    }

    private void addVisit(LocationVisit locationVisit, FilledForm form) {
        form.setVisitDate(locationVisit.getVisit().getDate());
        form.setVisitExtId(locationVisit.getVisit().getExtId());
    }

    public FilledForm fillSocialGroupForm(LocationVisit locationVisit, SocialGroup sg) {
        FilledForm form = new FilledForm(UpdateEvent.SOCIALGROUP);

        addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);
        addHousehold(sg, form);

        form.setIndividualExtId(locationVisit.getSelectedIndividual().getExtId());

        return form;
    }

    private void addHousehold(SocialGroup sg, FilledForm form) {
        form.setHouseholdId(sg.getExtId());
        form.setHouseholdName(sg.getGroupName());
    }

    public FilledForm fillMembershipForm(LocationVisit locationVisit) {
        FilledForm form = new FilledForm(UpdateEvent.MEMBERSHIP);

        addFieldWorker(locationVisit, form);

        form.setIndividualExtId(locationVisit.getSelectedIndividual().getExtId());
        form.setIndividualFirstName(locationVisit.getSelectedIndividual().getFirstName());
        form.setIndividualFirstName(locationVisit.getSelectedIndividual().getLastName());

        return form;
    }

    public FilledForm appendSocialGroup(SocialGroup sg, FilledForm form) {
        addHousehold(sg, form);

        return form;
    }

    public FilledForm fillRelationships(LocationVisit locationVisit) {
        FilledForm form = new FilledForm(UpdateEvent.RELATIONSHIP);

        addFieldWorker(locationVisit, form);
        Individual indiv = locationVisit.getSelectedIndividual();
        form.setIndividualA(indiv.getExtId());

        return form;
    }

    public FilledForm appendIndividual(Individual individual, FilledForm form) {
        addIndividual(individual, form);

        return form;
    }

    private void addIndividual(Individual individual, FilledForm form) {
        form.setIndividualDob(individual.getDob());
        form.setIndividualExtId(individual.getExtId());
        form.setIndividualFirstName(individual.getFirstName());
        form.setIndividualGender(individual.getGender());
        form.setIndividualLastName(individual.getLastName());
    }

    public FilledForm fillOutMigrationForm(LocationVisit locationVisit) {
        FilledForm form = new FilledForm(UpdateEvent.OUTMIGRATION);

        addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);
        addIndividual(locationVisit.getSelectedIndividual(), form);

        return form;
    }

    public FilledForm fillPregnancyRegistrationForm(LocationVisit locationVisit) {
        FilledForm form = new FilledForm(UpdateEvent.PREGNANCYOBSERVATION);

        addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);
        addIndividual(locationVisit.getSelectedIndividual(), form);

        return form;
    }

    public FilledForm fillDeathForm(LocationVisit locationVisit, SocialGroup sg) {
    	FilledForm form = null;
    	//Check if selected individual is HoH. If yes, fill in DeathToHoH form, otherwise normal death form
    	if (locationVisit.getSelectedIndividual().getExtId().equalsIgnoreCase(locationVisit.getLocation().getHead())) {
    		form = new FilledForm(UpdateEvent.DEATHTOHOH);
    		//Set Successor extId to current HoH extId. 
    		//In the case where the current user is the HoH and the only member of said HH, this value won't change,
    		//otherwise this value will be overwritten if another member in the HH is selected as the new HH.
    		form.setIndividualA(locationVisit.getSelectedIndividual().getExtId());
    		if (sg !=null)
    			addHousehold(sg, form);
        } else {
        	form = new FilledForm(UpdateEvent.DEATH);
        }
        addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);
        addIndividual(locationVisit.getSelectedIndividual(), form);

        return form;
    }
    
    public FilledForm fillChangeHoHForm(LocationVisit locationVisit, SocialGroup sg){
    	FilledForm form = null;
    	if(locationVisit != null && sg != null){
    		form = new FilledForm(UpdateEvent.CHANGEHOH);
    		addHousehold(sg, form);
            addFieldWorker(locationVisit, form);
            addVisit(locationVisit, form);
    	}
    	return form;
    }
    
    public FilledForm fillDeathOfHouseholdForm(LocationVisit locationVisit, SocialGroup sg){
    	FilledForm form = null;
    	form = new FilledForm(UpdateEvent.DEATHTOHOH);
    	
    	if(sg != null){
    		addHousehold(sg, form);
    	}
    	addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);
        addIndividual(locationVisit.getSelectedIndividual(), form);
                
    	return form;
    }

    public FilledForm fillInMigrationForm(LocationVisit locationVisit, Individual individual) {
        FilledForm form = new FilledForm(UpdateEvent.INMIGRATION);
        addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);
        form.setLocationId(locationVisit.getLocation().getExtId());
        if (individual != null) {
            addIndividual(individual, form);
        }

        return form;
    }

    public FilledForm fillPregnancyOutcome(LocationVisit locationVisit, PregnancyOutcome po) {
        FilledForm form = new FilledForm(UpdateEvent.PREGNANCYOUTCOME);
        int nb=0;
        addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);
        form.setLocationId(locationVisit.getLocation().getExtId());
        form.setMotherExtId(locationVisit.getSelectedIndividual().getExtId());
        form.setIndividualExtId(locationVisit.getSelectedIndividual().getExtId());

        for(String childId : po.getChildIds()) {
            Child child = new Child();
            child.setId(childId);
            form.addChild(child);
            nb++;
        }
        form.setNboutcomes(nb);
        
        return form;
    }

    public FilledForm fillInternalInMigrationForm(LocationVisit locationVisit, Individual individual) {
        FilledForm form = new FilledForm(UpdateEvent.INMIGRATION);

        addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);

        if (individual != null) {
            addIndividual(individual, form);
            form.setOrigin(individual.getCurrentResidence());
        }

        form.setMigrationType("INTERNAL_INMIGRATION");
        form.setLocationId(locationVisit.getLocation().getExtId());
        

        return form;
    }

    public FilledForm fillExternalInmigration(LocationVisit locationVisit, String id) {
        FilledForm form = new FilledForm(UpdateEvent.INMIGRATION);

        addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);

        form.setIndividualExtId(id);
        form.setMigrationType("INTERNAL_INMIGRATION");
        form.setLocationId(locationVisit.getLocation().getExtId());
        form.setMigrationType("EXTERNAL_INMIGRATION");
        
        return form;
    }
    
    public FilledForm fillBaseline(LocationVisit locationVisit, String id) {
        FilledForm form = new FilledForm(UpdateEvent.BASELINE);

        addFieldWorker(locationVisit, form);
        addVisit(locationVisit, form);

        form.setIndividualExtId(id);
        form.setLocationId(locationVisit.getLocation().getExtId());
        form.setMigrationType("BASELINE");
        
        return form;
    }
    
    /** A study form for one participant: an extra form with the person's ID in the study's ID field. */
    public FilledForm fillStudyForm(LocationVisit locationVisit, String formId, SocialGroup sg, Individual person,
            String idField, String participantId) {
        FilledForm form = fillExtraForm(locationVisit, formId, sg);
        addIndividual(person, form);
        form.setFatherExtId(person.getFather());
        form.setMotherExtId(person.getMother());
        if (idField != null && idField.length() > 0) {
            form.putExtra(idField, person.getExtId());
        }
        if (participantId != null) {
            form.putExtra("participant_id", participantId);
            form.putExtra("participantId", participantId);
        }
        return form;
    }

    public FilledForm fillExtraForm(LocationVisit locationVisit, String formName, SocialGroup sg) {
    	  FilledForm form = new FilledForm(formName);
          
          addFieldWorker(locationVisit, form);
          addVisit(locationVisit, form);
          Individual person = locationVisit.getSelectedIndividual();
          if (person != null) {
              addIndividual(person, form);
              form.setFatherExtId(person.getFather());
              form.setMotherExtId(person.getMother());
          }
          form.setLocationId(locationVisit.getLocation().getExtId());
          form.setHouseName(locationVisit.getLocation().getName());
          form.setRoundNumber(locationVisit.getRound().getRoundNumber());
          form.setHierarchyId(locationVisit.getLatestLevelExtId());
          if (sg !=null){
  			addHousehold(sg, form);
          	form.setHouseholdName(sg.getGroupName());
          }
          return form;
    }
    
    

    public void appendFatherId(FilledForm filledForm, String fatherId) {
        filledForm.setFatherExtId(fatherId);
    }

    // ---- Corrections: the form opens with the current values, ready to change ----

    public FilledForm fillIndividualCorrection(LocationVisit locationVisit, Individual ind) {
        FilledForm form = new FilledForm(org.openhds.mobile.database.CorrectionUpdate.INDIVIDUAL);
        addFieldWorker(locationVisit, form);
        form.setIndividualExtId(ind.getExtId());
        form.putExtra("individualId", ind.getExtId());
        form.putExtra("locationId", ind.getCurrentResidence() != null ? ind.getCurrentResidence()
                : locationVisit.getLocation() == null ? null : locationVisit.getLocation().getExtId());
        if (locationVisit.getVisit() != null) {
            form.putExtra("visitId", locationVisit.getVisit().getExtId());
        }
        form.putExtra("firstName", ind.getFirstName());
        form.putExtra("middleName", ind.getMiddleName());
        form.putExtra("lastName", ind.getLastName());
        if (ind.getGender() != null) {
            form.putExtra("gender", ind.getGender().toUpperCase().startsWith("F") ? "F" : "M");
        }
        form.putExtra("dateOfBirth", org.openhds.mobile.database.CorrectionUpdate.toFormDate(ind.getDob()));
        form.putExtra("motherId", ind.getMother());
        form.putExtra("fatherId", ind.getFather());
        return form;
    }

    public FilledForm fillLocationCorrection(LocationVisit locationVisit, Location loc) {
        FilledForm form = new FilledForm(org.openhds.mobile.database.CorrectionUpdate.LOCATION);
        addFieldWorker(locationVisit, form);
        form.putExtra("locationId", loc.getExtId());
        form.putExtra("hierarchyId", loc.getHierarchy());
        form.putExtra("locationName", loc.getName());
        if (isNumber(loc.getLatitude()) && isNumber(loc.getLongitude())) {
            form.putExtra("gps", loc.getLatitude().trim() + " " + loc.getLongitude().trim() + " 0 0");
        }
        return form;
    }

    public FilledForm fillSocialGroupCorrection(LocationVisit locationVisit, SocialGroup sg) {
        FilledForm form = new FilledForm(org.openhds.mobile.database.CorrectionUpdate.SOCIAL_GROUP);
        addFieldWorker(locationVisit, form);
        form.putExtra("socialGroupId", sg.getExtId());
        if (locationVisit.getLocation() != null) {
            form.putExtra("locationId", locationVisit.getLocation().getExtId());
        }
        form.putExtra("groupName", sg.getGroupName());
        form.putExtra("groupHeadId", sg.getGroupHead());
        return form;
    }

    private static boolean isNumber(String s) {
        if (s == null || s.trim().length() == 0) {
            return false;
        }
        try {
            Double.parseDouble(s.trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
