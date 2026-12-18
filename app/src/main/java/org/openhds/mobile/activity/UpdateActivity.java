package org.openhds.mobile.activity;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.LinkedHashSet;
import java.util.List;

import org.openhds.mobile.FormsProviderAPI;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.R;
import org.openhds.mobile.database.DeathOfHoHUpdate;
import org.openhds.mobile.database.DeathUpdate;
import org.openhds.mobile.database.ExternalInMigrationUpdate;
import org.openhds.mobile.database.ExtraFormUpdate;
import org.openhds.mobile.database.HeadOfHouseholdUpdate;
import org.openhds.mobile.database.HouseholdUpdate;
import org.openhds.mobile.database.IndividualVisitedUpdate;
import org.openhds.mobile.database.InternalInMigrationUpdate;
import org.openhds.mobile.database.LocationUpdate;
import org.openhds.mobile.database.MembershipUpdate;
import org.openhds.mobile.database.OutMigrationUpdate;
import org.openhds.mobile.database.PregnancyObservationUpdate;
import org.openhds.mobile.database.PregnancyOutcomeUpdate;
import org.openhds.mobile.database.RelationshipUpdate;
import org.openhds.mobile.database.Updatable;
import org.openhds.mobile.database.VisitUpdate;
import org.openhds.mobile.database.queries.Converter;
import org.openhds.mobile.database.queries.Queries;
import org.openhds.mobile.fragment.EventFragment;
import org.openhds.mobile.fragment.ProgressFragment;
import org.openhds.mobile.fragment.SelectionFragment;
import org.openhds.mobile.fragment.ValueFragment;
import org.openhds.mobile.fragment.ValueFragment.Displayed;
import org.openhds.mobile.listener.OdkFormLoadListener;
import org.openhds.mobile.model.FieldWorker;
import org.openhds.mobile.model.FilledForm;
import org.openhds.mobile.model.Form;
import org.openhds.mobile.model.FormFiller;
import org.openhds.mobile.model.Individual;
import org.openhds.mobile.model.Location;
import org.openhds.mobile.model.LocationHierarchy;
import org.openhds.mobile.model.LocationHierarchyLevel;
import org.openhds.mobile.model.LocationVisit;
import org.openhds.mobile.model.PregnancyOutcome;
import org.openhds.mobile.model.Round;
import org.openhds.mobile.model.Settings;
import org.openhds.mobile.model.SocialGroup;
import org.openhds.mobile.model.StateMachine;
import org.openhds.mobile.model.UpdateEvent;
import org.openhds.mobile.model.Visit;
import org.openhds.mobile.task.OdkGeneratedFormLoadTask;

import android.app.ActionBar;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Fragment;
import android.app.FragmentManager;
import android.app.FragmentTransaction;
import android.app.LoaderManager.LoaderCallbacks;
import android.app.ProgressDialog;
import android.content.ContentResolver;
import android.content.CursorLoader;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.Loader;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.SimpleCursorAdapter;
import android.widget.TextView;
import android.widget.Toast;

/**
 * UpdateActivity mediates the interaction between the 3 column fragments. The
 * buttons in the left most column drive a state machine while the user
 * interacts with the application.
 */
public class UpdateActivity extends Activity implements ValueFragment.ValueListener, LoaderCallbacks<Cursor>,
        EventFragment.Listener, SelectionFragment.Listener, ValueFragment.OnlyOneEntryListener, DialogInterface.OnCancelListener {

	@Override
	protected void attachBaseContext(android.content.Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}


    private SelectionFragment sf;
    private ValueFragment vf;
    private EventFragment ef;
    private ProgressFragment progressFragment;
    private MenuItem menuItemForm;

    // loader ids
    private static final int SOCIAL_GROUP_AT_LOCATION = 5;
    private static final int SOCIAL_GROUP_FOR_INDIVIDUAL = 10;
    private static final int SOCIAL_GROUP_FOR_EXT_INMIGRATION = 20;
    private static final int INDIVIDUALS_IN_SOCIAL_GROUP = 30;
    private static final int INDIVIDUALS_IN_SOCIAL_GROUP_ACTIVE = 40;
    
    // activity request codes for onActivityResult
    private static final int SELECTED_XFORM = 1;
    private static final int CREATE_LOCATION = 10;
    private static final int FILTER_RELATIONSHIP = 20;
    private static final int FILTER_LOCATION = 30;
    private static final int FILTER_FORM = 35;
    private static final int FILTER_INMIGRATION = 40;
    private static final int FILTER_BIRTH_FATHER = 45;
    private static final int LOCATION_GEOPOINT = 50;
    protected static final int FILTER_INMIGRATION_MOTHER = 60;
    protected static final int FILTER_INMIGRATION_FATHER = 70;
    protected static final int FILTER_INDIV_VISIT = 75;
    protected static final int FILTER_SOCIALGROUP = 80;
    
    private static int MINIMUM_HOUSEHOLD_AGE;
    private static final int DEFAULT_MINIMUM_HOUSEHOLD_AGE = 14;
    
    private static int MINIMUM_PARENTHOOD_AGE;
    private static final int DEFAULT_MINIMUM_PARENTHOOD_AGE = 12;
    
    private static String VISIT_LEVEL;
    private static final String DEFAULT_VISIT_LEVEL = "location";

    // the uri of the last viewed xform
    private Uri contentUri;

    // status flags indicating a dialog, used for restoring the activity
    private boolean formUnFinished = false;
    private boolean xFormNotFound = false;

    private AlertDialog householdDialog;

    private final FormFiller formFiller = new FormFiller();
    private StateMachine stateMachine;
    
    private LocationVisit locationVisit = new LocationVisit();
    private FilledForm filledForm;
    private AlertDialog xformUnfinishedDialog;
    private boolean showingProgress;
    private Updatable updatable;
    private boolean extInm;
    private int levelNumbers;
    private String parentExtId;
    private boolean hhCreation;
    /** A correction form is open: after it, stay where the data collector was. */
    private boolean correctionInProgress;
    private boolean deathCreation;
    private boolean inChangeHoH;
    private boolean outMigration;
    private String jrFormId;
    
	private ProgressDialog progress;
    
    //State machine stuff
	public static final String SELECT_HIERARCHY_1 = "Select Hierarchy 1";
	public static final String SELECT_HIERARCHY_2 = "Select Hierarchy 2";
	public static final String SELECT_HIERARCHY_3 = "Select Hierarchy 3";
	public static final String SELECT_HIERARCHY_4 = "Select Hierarchy 4";
	public static final String SELECT_HIERARCHY_5 = "Select Hierarchy 5";
	public static final String SELECT_HIERARCHY_6 = "Select Hierarchy 6";
	public static final String SELECT_HIERARCHY_7 = "Select Hierarchy 7";
	public static final String SELECT_HIERARCHY_8 = "Select Hierarchy 8";
	public static final String SELECT_ROUND = "Select Round";
	public static final String SELECT_LOCATION = "Select Location";
	public static final String CREATE_VISIT = "Create Visit";
	public static final String SELECT_INDIVIDUAL = "Select Individual";
	public static final String SELECT_EVENT = "Select Event";
	public static final String FINISH_VISIT = "Finish Visit";
	public static final String INMIGRATION = "Inmigration";
	private int CREATING_NEW_LOCATION = 0;
	private int RETURNING_TO_DSS = 0;
	
	private static final List<String> stateSequence = new ArrayList<String>();

	static {
		stateSequence.add(SELECT_HIERARCHY_1);
		stateSequence.add(SELECT_HIERARCHY_2);
		stateSequence.add(SELECT_HIERARCHY_3);
		stateSequence.add(SELECT_HIERARCHY_4);
		stateSequence.add(SELECT_HIERARCHY_5);
		stateSequence.add(SELECT_HIERARCHY_6);
		stateSequence.add(SELECT_HIERARCHY_7);
		stateSequence.add(SELECT_HIERARCHY_8);
		stateSequence.add(SELECT_ROUND);
		stateSequence.add(SELECT_LOCATION);
		stateSequence.add(CREATE_VISIT);
		stateSequence.add(SELECT_INDIVIDUAL);
		stateSequence.add(SELECT_EVENT);
		stateSequence.add(FINISH_VISIT);
		stateSequence.add(INMIGRATION);
	}    

    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Cursor curs = Queries.getAllHierarchyLevels(getContentResolver());
        List<LocationHierarchyLevel> lhll = Converter.toLocationHierarchyLevelList(curs); 
        curs.close();
        
        levelNumbers = lhll.size()-1;
        
        setContentView(R.layout.main);
        
        FieldWorker fw = (FieldWorker) getIntent().getExtras().getSerializable("fieldWorker");
        locationVisit.setFieldWorker(fw);
        if (fw != null) {
            org.openhds.mobile.utilities.Backup.setCollector(this, fw.getExtId());
        }
        if (savedInstanceState == null) {
            // First the app PIN (set once per tablet), then the backup password.
            org.openhds.mobile.utilities.AppLock.afterLogin(this, new Runnable() {
                public void run() {
                    if (org.openhds.mobile.utilities.Backup.password(UpdateActivity.this) == null) {
                        // Automatic backups need a password; ask once per session until one is set.
                        BackupsActivity.askPassword(UpdateActivity.this, null);
                    }
                }
            });
        }

        vf = new ValueFragment();
        vf.addOnlyOneEntryListener(this);
        
        Cursor startCursor = Queries.getStartHierarchyLevel(getContentResolver(), "2");
        if (startCursor.moveToNext()) {
        	vf.setSTART_HIERARCHY_LEVEL_NAME(startCursor.getString(startCursor.getColumnIndex(OpenHDS.HierarchyLevels.COLUMN_LEVEL_NAME)));
        }
        startCursor.close();

        FragmentTransaction txn = getFragmentManager().beginTransaction();
        txn.add(R.id.middle_col, vf).commit();

        sf = (SelectionFragment) getFragmentManager().findFragmentById(R.id.selectionFragment);
        ef = (EventFragment) getFragmentManager().findFragmentById(R.id.eventFragment);
        
        ActionBar actionBar = getActionBar();
        actionBar.show();        
        
        if(savedInstanceState == null){
            //Create state machine
            stateMachine = new StateMachine(new LinkedHashSet<String>(stateSequence), stateSequence.get(0));
            
            registerTransitions();
	        sf.setLocationVisit(locationVisit);
	        ef.setLocationVisit(locationVisit);   
	        
	        String state = "Select Hierarchy 1";
	        stateMachine.transitionInSequence(state);
        }
        else{
        	String state = (String)savedInstanceState.getSerializable("currentState");
        	stateMachine = new StateMachine(new LinkedHashSet<String>(stateSequence), state);
        	
            locationVisit = (LocationVisit) savedInstanceState.getSerializable("locationvisit");

            String uri = savedInstanceState.getString("uri");
            if (uri != null)
                contentUri = Uri.parse(uri);

            if (savedInstanceState.getBoolean("xFormNotFound"))
                createXFormNotFoundDialog();
            if (savedInstanceState.getBoolean("unfinishedFormDialog"))
                createUnfinishedFormDialog();

            registerTransitions();
            sf.setLocationVisit(locationVisit);
            ef.setLocationVisit(locationVisit);
            
            //Restore last state
            stateMachine.transitionInSequence(state);        	
        }
        
        // SET MINIMUM HOH AGE
		android.database.Cursor c = Queries.getAllSettings(getContentResolver());
		Settings settings = Converter.convertToSettings(c); 
		c.close();
		MINIMUM_HOUSEHOLD_AGE = settings.getMinimumAgeOfHouseholdHead() == 0 ? DEFAULT_MINIMUM_HOUSEHOLD_AGE : settings.getMinimumAgeOfHouseholdHead();
		MINIMUM_PARENTHOOD_AGE = settings.getMinimumAgeOfParents() == 0 ? DEFAULT_MINIMUM_PARENTHOOD_AGE : settings.getMinimumAgeOfParents();
		VISIT_LEVEL = settings.getVisitLevel()==null ? DEFAULT_VISIT_LEVEL : settings.getVisitLevel();
		locationVisit.setVisitLevel(VISIT_LEVEL);
    }
    
    /**
     * At any given point in time, the screen can be rotated. This method is
     * responsible for saving the screen state.
     */
    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putSerializable("locationvisit", locationVisit);
        outState.putString("currentState", stateMachine.getState().toString());
        outState.putBoolean("unfinishedFormDialog", formUnFinished);
        outState.putBoolean("xFormNotFound", xFormNotFound);

        if (contentUri != null)
            outState.putString("uri", contentUri.toString());
    }
    
    private void restoreState(){
	    if(stateMachine != null && stateMachine.getState() != ""){
	    	String currentState = stateMachine.getState();
	    	stateMachine.transitionTo(currentState);
	    }
    }
    
    @Override
    protected void onStart() {
    	super.onStart();
    }

    /**
     * The main menu, showing multiple options
     */
    
    @Override
	public boolean onCreateOptionsMenu(Menu menu) {
        // Only the QR scan stays on the top bar (icon only); everything else is grouped
        // under the menu button so the screen stays clear (Alazar asked).
        menu.add(0, MENU_SCAN_HOUSE, 0, R.string.house_qr_menu).setIcon(R.drawable.ic_qr)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);

        android.view.SubMenu forms = menu.addSubMenu(0, MENU_GROUP_FORMS, 1, R.string.menu_group_forms);
        this.menuItemForm = forms.add(0, R.id.extra_forms, 0, R.string.formmenu_extraforms);
        forms.add(0, MENU_DEATHS, 1, R.string.deaths_menu);
        forms.add(0, MENU_CONSENT, 2, R.string.consent_menu);
        forms.add(0, MENU_STUDY_FORMS, 2, R.string.studyforms_menu);
        forms.add(0, MENU_CORRECT, 3, R.string.correct_menu);
        forms.add(0, MENU_RETURNED, 4, R.string.returned_title);
        forms.add(0, MENU_COLLECTED_FORMS, 5, R.string.review_title);
        forms.add(0, MENU_BLANK_FORMS, 6, R.string.blank_forms_title);

        android.view.SubMenu houses = menu.addSubMenu(0, MENU_GROUP_HOUSES, 2, R.string.menu_group_houses);
        houses.add(0, MENU_WORK_LIST, 0, R.string.work_menu);
        houses.add(0, MENU_DATA_PROBLEMS, 0, R.string.prob_menu);
        houses.add(0, MENU_VILLAGE_MAP, 1, R.string.vmap_menu);
        houses.add(0, MENU_NEARBY, 2, R.string.findLocationGeoPointBtn_lbl);
        houses.add(0, MENU_NAVIGATE, 3, R.string.navigate_to_location);

        menu.add(0, MENU_MY_WORK, 3, R.string.mywork_title);
        menu.add(0, MENU_DASHBOARD, 4, R.string.dashboard_title);

        android.view.SubMenu share = menu.addSubMenu(0, MENU_GROUP_SHARE, 5, R.string.menu_group_share);
        share.add(0, MENU_TRANSFER, 0, R.string.transfer_title);
        share.add(0, MENU_BACKUP, 1, R.string.backup_title);
        super.onCreateOptionsMenu(menu);
        return true;
	}
    
    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem nav = menu.findItem(MENU_NAVIGATE);
        if (nav != null) {
            nav.setVisible(selectedLocationCoords() != null);
        }
        // Extra forms: during a visit, for the house (no person selected) or for the selected person.
        MenuItem extra = menu.findItem(R.id.extra_forms);
        if (extra != null) {
            extra.setVisible(locationVisit != null && locationVisit.getVisit() != null
                    && locationVisit.getLocation() != null);
        }
        MenuItem work = menu.findItem(MENU_WORK_LIST);
        if (work != null) {
            work.setVisible(locationVisit != null && locationVisit.getRound() != null
                    && locationVisit.getLatestLevelExtId() != null);
        }
        MenuItem problems = menu.findItem(MENU_DATA_PROBLEMS);
        if (problems != null) {
            problems.setVisible(locationVisit != null && locationVisit.getLatestLevelExtId() != null);
        }
        MenuItem vmap = menu.findItem(MENU_VILLAGE_MAP);
        if (vmap != null) {
            vmap.setVisible(locationVisit != null && locationVisit.getRound() != null
                    && locationVisit.getLatestLevelExtId() != null);
        }
        MenuItem returned = menu.findItem(MENU_RETURNED);
        if (returned != null) {
            int n = org.openhds.mobile.forms.ReturnedForms.countToCorrect(this);
            returned.setTitle(n > 0 ? getString(R.string.returned_title) + " (" + n + ")"
                    : getString(R.string.returned_title));
            MenuItem group = menu.findItem(MENU_GROUP_FORMS);
            if (group != null) {
                group.setTitle(n > 0 ? getString(R.string.menu_group_forms) + " (" + n + ")"
                        : getString(R.string.menu_group_forms));
            }
        }
        MenuItem studyForms = menu.findItem(MENU_STUDY_FORMS);
        if (studyForms != null) {
            studyForms.setVisible(locationVisit != null && locationVisit.getVisit() != null
                    && locationVisit.getLocation() != null && !studyTasks(false).isEmpty());
        }
        MenuItem consent = menu.findItem(MENU_CONSENT);
        if (consent != null) {
            consent.setVisible(locationVisit != null && locationVisit.getFieldWorker() != null
                    && locationVisit.getLocation() != null && !consentEntries().isEmpty());
        }
        MenuItem correct = menu.findItem(MENU_CORRECT);
        if (correct != null) {
            correct.setVisible(locationVisit != null && locationVisit.getFieldWorker() != null
                    && (locationVisit.getLocation() != null || locationVisit.getSelectedIndividual() != null));
        }
        return super.onPrepareOptionsMenu(menu);
    }

    /** Latitude and longitude of the location chosen in this visit, or null. */
    private double[] selectedLocationCoords() {
        Location loc = locationVisit == null ? null : locationVisit.getLocation();
        if (loc == null) {
            return null;
        }
        try {
            double lat = Double.parseDouble(loc.getLatitude().trim());
            double lon = Double.parseDouble(loc.getLongitude().trim());
            if (lat == 0 && lon == 0) {
                return null;
            }
            return new double[] { lat, lon };
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
	public void onResume()
	{
	    super.onResume();
	    hideProgressFragment();
	    dismissLoadingDialog();
	    restoreState();
	    invalidateOptionsMenu(); // returned-forms count
	}    

    /**
     * Defining what happens when a main menu item is selected
     */
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
		if (itemId == MENU_DEATHS) {
			showDeathsAtLocation();
			return true;
		}
		if (itemId == MENU_COLLECTED_FORMS) {
			startActivity(org.openhds.mobile.forms.FormReviewActivity.intent(this, null, null));
			return true;
		}
		if (itemId == MENU_NAVIGATE) {
			double[] ll = selectedLocationCoords();
			if (ll == null) {
				Toast.makeText(this, R.string.location_has_no_gps, Toast.LENGTH_LONG).show();
			} else {
				org.openhds.mobile.utilities.MapNavigation.navigate(this, ll[0], ll[1],
						locationVisit.getLocation().getName());
			}
			return true;
		}
		if (itemId == MENU_DASHBOARD) {
			Intent dash = new Intent(this, DashboardActivity.class);
			dash.putExtra(DashboardActivity.EXTRA_CAN_SELECT, true);
			if (locationVisit != null && locationVisit.getLatestLevelExtId() != null) {
				dash.putExtra(DashboardActivity.EXTRA_AREA, locationVisit.getLatestLevelExtId());
			}
			startActivityForResult(dash, LOCATION_GEOPOINT);
			return true;
		}
		if (itemId == MENU_STUDY_FORMS) {
			chooseStudyForm();
			return true;
		}
		if (itemId == MENU_CONSENT) {
			chooseConsentPerson();
			return true;
		}
		if (itemId == MENU_CORRECT) {
			showCorrectionChooser();
			return true;
		}
		if (itemId == MENU_MY_WORK) {
			startActivity(MyWorkActivity.intent(this, locationVisit != null && locationVisit.getFieldWorker() != null
					? locationVisit.getFieldWorker().getExtId() : null));
			return true;
		}
		if (itemId == MENU_SCAN_HOUSE) {
			org.openhds.mobile.utilities.HouseQr.scan(this);
			return true;
		}
		if (itemId == MENU_DATA_PROBLEMS) {
			String area = locationVisit.getLatestLevelExtId();
			String name = null;
			Cursor hc = Queries.getHierarchyByExtId(getContentResolver(), area);
			if (hc != null) {
				name = Converter.toHierarhcy(hc, true).getName();
			}
			startActivityForResult(DataProblemsActivity.intent(this, area, name), LOCATION_GEOPOINT);
			return true;
		}
		if (itemId == MENU_WORK_LIST || itemId == MENU_VILLAGE_MAP) {
			String area = locationVisit.getLatestLevelExtId();
			String name = null;
			Cursor hc = Queries.getHierarchyByExtId(getContentResolver(), area);
			if (hc != null) {
				name = Converter.toHierarhcy(hc, true).getName();
			}
			String roundNo = locationVisit.getRound().getRoundNumber();
			startActivityForResult(itemId == MENU_VILLAGE_MAP ? VillageMapActivity.intent(this, area, name, roundNo)
					: WorkListActivity.intent(this, area, name, roundNo), LOCATION_GEOPOINT);
			return true;
		}
		if (itemId == MENU_RETURNED) {
			String fw = locationVisit != null && locationVisit.getFieldWorker() != null
					? locationVisit.getFieldWorker().getExtId() : null;
			startActivity(ReturnedFormsActivity.intent(this, fw));
			return true;
		}
		if (itemId == MENU_BACKUP) {
			startActivity(new Intent(this, BackupsActivity.class));
			return true;
		}
		if (itemId == MENU_TRANSFER) {
			startActivity(new Intent(this, DataTransferActivity.class));
			return true;
		}
		if (itemId == MENU_NEARBY) {
			onLocationGeoPoint();
			return true;
		}
		if (itemId == MENU_BLANK_FORMS) {
			startActivity(org.openhds.mobile.forms.BlankFormsActivity.intent(this, null, null));
			return true;
		}
		if (itemId == R.id.extra_forms) {
			createFormMenu();
			return true;
		} else if (itemId == R.id.sync_database) {
			createSyncDatabaseMenu();
			return true;
		}
        return super.onOptionsItemSelected(item);
    }
    
    /**
     * Display dialog when user clicks on back button
     */    
	@Override
	public void onBackPressed() {
	    new AlertDialog.Builder(this)
	    		.setTitle(getString(R.string.exit_confirmation_title))
	           .setMessage(getString(R.string.exiting_lbl))
	           .setCancelable(false)
	           .setPositiveButton(getString(R.string.yes_lbl), new DialogInterface.OnClickListener() {
	               public void onClick(DialogInterface dialog, int id) {
	            	   try{
	                    UpdateActivity.this.finish();
	            	   }
	            	   catch(Exception e){}
	               }
	           })
	           .setNegativeButton(getString(R.string.no_lbl), null)
	           .show();
	}    

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    	ContentResolver resolver = getContentResolver();
    	Cursor cursor = null;
    	if (requestCode == org.openhds.mobile.utilities.HouseQr.REQUEST_CODE) {
    		handleHouseQr(resultCode, data);
    		return;
    	}
        switch (requestCode) {
        case SELECTED_XFORM:
        	handleXformResult(resultCode, data);
            break;
        case FILTER_FORM:
        	 if (resultCode != RESULT_OK) {
                 return;
             }
        	Form form =(Form) data.getExtras().getSerializable("form");
        	SocialGroup sg = null;
        	if (locationVisit.getSelectedIndividual() != null) {
        		cursor = Queries.getSocialGroupsByIndividualExtId(resolver,locationVisit.getSelectedIndividual().getExtId());
        	} else {
        		// Extra form for the house: use the house's social group.
        		cursor = resolver.query(OpenHDS.SocialGroups.CONTENT_LOCATION_ID_URI_BASE.buildUpon()
        				.appendPath(locationVisit.getLocation().getExtId()).build(), null, null, null, null);
        	}
        	if (cursor != null && cursor.moveToFirst()) {
        		sg = Converter.convertToSocialGroup(cursor);
        		locationVisit.getLocation().setHead(sg.getGroupHead());
        	}
        	filledForm = formFiller.fillExtraForm(locationVisit, form.getName(), sg);
        	addDeceasedId(filledForm, locationVisit.getSelectedIndividual());
            updatable = new ExtraFormUpdate();
        	if (cursor != null) cursor.close();
        	loadForm(SELECTED_XFORM);
        	break;
        case FILTER_BIRTH_FATHER:
            handleFatherBirthResult(resultCode, data);
            break;
        case CREATE_LOCATION:
            handleLocationCreateResult(resultCode, data);
            break;
        case FILTER_RELATIONSHIP:
            handleFilterRelationshipResult(resultCode, data);
            break;
        case FILTER_LOCATION:
            if (resultCode != RESULT_OK) {
                return;
            }
        	Location location1 = (Location) data.getExtras().getSerializable("location");
        	locationVisit.setLocation(location1);
        	vf.onLoaderReset(null);
            stateMachine.transitionTo("Create Visit");
            break;
        case FILTER_SOCIALGROUP:
            if (resultCode != RESULT_OK) {
                return;
            }
        	SocialGroup socialGroup = (SocialGroup) data.getExtras().getSerializable("socialGroup");
        	vf.onLoaderReset(null);
            filledForm = formFiller.appendSocialGroup(socialGroup, filledForm);
            loadForm(SELECTED_XFORM);
            break;            
        case FILTER_INMIGRATION:
            handleFilterInMigrationResult(resultCode, data);
            vf.onLoaderReset(null);
            break;
        case FILTER_INMIGRATION_MOTHER:
            handleFilterMother(resultCode, data);
            break;
        case FILTER_INDIV_VISIT:
            handleFilterIndivVisit(resultCode, data);
            break;
        case FILTER_INMIGRATION_FATHER:
            handleFilterFather(resultCode, data);
            break;
        case LOCATION_GEOPOINT:
            if (resultCode == RESULT_OK) {
                openLocation(data.getExtras().getString("extId"));
                String hint = data.getStringExtra(DataProblemsActivity.RESULT_HINT);
                if (hint != null) {
                    new AlertDialog.Builder(this).setTitle(R.string.prob_menu).setMessage(hint)
                            .setPositiveButton(android.R.string.ok, null).show();
                }
            }
        }
    }

    /** A house QR code was scanned: open that house, as the work list does. */
    private void handleHouseQr(int resultCode, Intent data) {
        final String extId = org.openhds.mobile.utilities.HouseQr.result(resultCode, data);
        if (extId == null) {
            return; // cancelled
        }
        final Location found = org.openhds.mobile.utilities.HouseQr.find(getContentResolver(), extId);
        if (found == null) {
            new AlertDialog.Builder(this).setTitle(R.string.house_qr_menu)
                    .setMessage(getString(R.string.house_qr_not_found, extId))
                    .setPositiveButton(android.R.string.ok, null)
                    .setNeutralButton(R.string.house_qr_again, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            org.openhds.mobile.utilities.HouseQr.scan(UpdateActivity.this);
                        }
                    }).show();
            return;
        }
        Location current = locationVisit.getLocation();
        if (locationVisit.getVisit() != null && current != null && !found.getExtId().equals(current.getExtId())) {
            // Don't drop an open visit without asking.
            new AlertDialog.Builder(this).setTitle(R.string.house_qr_menu)
                    .setMessage(getString(R.string.house_qr_leave_visit, label(current), label(found)))
                    .setPositiveButton(R.string.house_qr_open, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            openLocation(found.getExtId());
                        }
                    }).setNegativeButton(android.R.string.cancel, null).show();
            return;
        }
        openLocation(found.getExtId());
        Toast.makeText(this, getString(R.string.house_qr_opened, label(found)), Toast.LENGTH_SHORT).show();
    }

    private static String label(Location l) {
        return (l.getName() == null || l.getName().length() == 0 ? "" : l.getName() + " ") + "(" + l.getExtId() + ")";
    }

    /** Selects the house with this extId: its area levels, the round, then Create Visit. */
    private void openLocation(String extId) {
        ContentResolver resolver = getContentResolver();
        Cursor cursor;
                // a few things need to happen here:
                // * get the location by extId
                cursor = Queries.getLocationByExtId(resolver, extId);
                Location location = Converter.toLocation(cursor);
               
                Round keepRound = locationVisit.getRound(); // the work list keeps the chosen round
                // * walk up the hierarchy from the location's level to the top
                java.util.List<LocationHierarchy> chain = new java.util.ArrayList<LocationHierarchy>();
                String parentId = location.getHierarchy();
                while (parentId != null && parentId.length() > 0 && chain.size() < 8) {
                    LocationHierarchy h = Converter.toHierarhcy(Queries.getHierarchyByExtId(resolver, parentId), true);
                    if (h.getExtId() == null) {
                        break;
                    }
                    chain.add(0, h);
                    parentId = h.getParent();
                }
                // A root item above the first level is not one of the selectable levels.
                while (levelNumbers > 0 && chain.size() > levelNumbers) {
                    chain.remove(0);
                }
                for (int level = 0; level < chain.size(); level++) {
                    setHierarchyLevel(level + 1, chain.get(level));
                }

                if (keepRound != null) {
                    locationVisit.setRound(keepRound);
                } else {
                    cursor = Queries.allRounds(resolver);
                    Round round = Converter.convertToRound(cursor);
                    locationVisit.setRound(round);
                    cursor.close();
                }
                locationVisit.setLocation(location);

                sf.setLocationVisit(locationVisit);
                sf.setAll();
            	vf.onLoaderReset(null);
                stateMachine.transitionTo("Create Visit");
                invalidateOptionsMenu();
                remindForHouse();
    }

    private void setHierarchyLevel(int level, LocationHierarchy h) {
        switch (level) {
        case 1: locationVisit.setHierarchy1(h); break;
        case 2: locationVisit.setHierarchy2(h); break;
        case 3: locationVisit.setHierarchy3(h); break;
        case 4: locationVisit.setHierarchy4(h); break;
        case 5: locationVisit.setHierarchy5(h); break;
        case 6: locationVisit.setHierarchy6(h); break;
        case 7: locationVisit.setHierarchy7(h); break;
        case 8: locationVisit.setHierarchy8(h); break;
        default: break;
        }
    }
    
	public void showLoadingDialog() {

	    if (progress == null) {
	        progress = new ProgressDialog(this);
	        progress.setTitle(getString(R.string.loading_lbl));
	        progress.setMessage(getString(R.string.please_wait_lbl));
	    }
	    progress.show();
	}

	public void dismissLoadingDialog() {

	    if (progress != null && progress.isShowing()) {
	        progress.dismiss();
	    }
	}    

    private void handleFilterIndivVisit(int resultCode, Intent data) { 	
    		SocialGroup sg;
    		if (resultCode != RESULT_OK) {
                return;
            }

            Individual individual = (Individual) data.getExtras().getSerializable("individual");
            if(individual != null){
            	ContentResolver resolver = getContentResolver();
            	Cursor cursor = Queries.getSocialGroupsByIndividualExtId(resolver,individual.getExtId());
            	if (cursor.moveToFirst()) {
            		SocialGroup socialGroup = Converter.convertToSocialGroup(cursor);
            		sg = socialGroup;
            		locationVisit.setSocialgroup(sg);
            	}
            	cursor.close();
            }

            if (locationVisit.getVisitLevel()==null) {
            	locationVisit.setVisitLevel(VISIT_LEVEL);
            }
            locationVisit.createVisit(getContentResolver());
            filledForm = formFiller.fillVisitForm(locationVisit);

            if (individual!=null){
            	filledForm.setIntervieweeId(individual.getExtId());
            }else{
            	filledForm.setIntervieweeId("UNK");
            }

            loadForm(SELECTED_XFORM);
	}

	private void handleFatherBirthResult(int resultCode, Intent data) {
        if (resultCode != RESULT_OK) {
            return;
        }

        Individual individual = (Individual) data.getExtras().getSerializable("individual");
        new CreatePregnancyOutcomeTask(individual).execute();
    }

    private void handleLocationCreateResult(int resultCode, Intent data) {
        if (resultCode == RESULT_OK) {
            showProgressFragment();
            new CheckLocationFormStatus(getContentResolver(), contentUri).execute();
        } else {
            Toast.makeText(this, getString(R.string.odk_problem_lbl), Toast.LENGTH_LONG).show();
        }
    }

    /**
     * This differs from {@link UpdateActivity.CheckFormStatus} in that, upon
     * creating a new location, the user is automatically forwarded to creating
     * a visit. This happens because the user could in theory create a location,
     * and then skip the visit.
     */
    class CheckLocationFormStatus extends AsyncTask<Void, Void, Boolean> {

        private ContentResolver resolver;
        private Uri contentUri;

        public CheckLocationFormStatus(ContentResolver resolver, Uri contentUri) {
            this.resolver = resolver;
            this.contentUri = contentUri;
        }

        @Override
        protected Boolean doInBackground(Void... arg0) {
            Cursor cursor = resolver.query(contentUri, new String[] { InstanceProviderAPI.InstanceColumns.STATUS,
                    InstanceProviderAPI.InstanceColumns.INSTANCE_FILE_PATH },
                    InstanceProviderAPI.InstanceColumns.STATUS + "=?",
                    new String[] { InstanceProviderAPI.STATUS_COMPLETE }, null);
            if (cursor.moveToNext()) {
                String filepath = cursor.getString(cursor
                        .getColumnIndex(InstanceProviderAPI.InstanceColumns.INSTANCE_FILE_PATH));
                LocationUpdate update = new LocationUpdate();
                update.updateDatabase(resolver, filepath, jrFormId);
                cursor.close();
                return true;
            } else {
                cursor.close();
                return false;
            }
        }

        @Override
        protected void onPostExecute(Boolean result) {
            hideProgressFragment();
            if (result) {
            	//Handle new Location, load list and select first entry
            	String locationExtId = locationVisit.getLocation().getExtId();
            	if(locationExtId.length() > 0){
            		vf.loadFilteredLocationById(locationExtId);
            		vf.selectItemNoInList(0);
            		buildNewLocDialog();
            	}
            } else {
                createUnfinishedFormDialog();
                
                //Reset location and display text after cancellation
                locationVisit.setLocation(null);
                sf.setAll();
            }            
        }


    }
	private void buildNewLocDialog() {
		// check if new location and new people
        AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
        alertDialogBuilder.setOnCancelListener(this);
        alertDialogBuilder.setTitle(getString(R.string.dialog_new_loc));
        alertDialogBuilder.setMessage(getString(R.string.select_any_sg_hdss));
        alertDialogBuilder.setCancelable(true);
        alertDialogBuilder.setPositiveButton(getString(R.string.yes_lbl), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
            	CREATING_NEW_LOCATION = 0;
        		onCreateVisit();	
            }
        });
        alertDialogBuilder.setNegativeButton(getString(R.string.no_lbl), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
            	CREATING_NEW_LOCATION = 1;
        		onCreateVisit();	
            }
        });
        AlertDialog alertDialog = alertDialogBuilder.create();
        alertDialog.show();			
	}
    private void handleFilterInMigrationResult(int resultCode, Intent data) {
        if (resultCode != RESULT_OK) {
            return;
        }

        showProgressFragment();
        Individual individual = (Individual) data.getExtras().getSerializable("individual");

        new CreateInternalInMigrationTask(individual).execute();
        locationVisit.setSelectedIndividual(individual);

        stateMachine.transitionTo("Inmigration");
    }

    private class CreateInternalInMigrationTask extends AsyncTask<Void, Void, Void> {

        private Individual individual;
        
        public CreateInternalInMigrationTask(Individual individual) {
            this.individual = individual;
        }

        @Override
        protected Void doInBackground(Void... params) {
            filledForm = formFiller.fillInternalInMigrationForm(locationVisit, individual);
            updatable = new InternalInMigrationUpdate();
            return null;
        }

        @Override
        protected void onPostExecute(Void result) {
            hideProgressFragment();
            loadForm(SELECTED_XFORM);
        }
    }

    
    private void handleFilterRelationshipResult(int resultCode, Intent data) {
        if (resultCode != RESULT_OK) {
            return;
        }

        Individual individualB = (Individual) data.getExtras().getSerializable("individual");
        filledForm.setIndividualB(individualB.getExtId());

        if (individualB.getExtId().equalsIgnoreCase(filledForm.getIndividualA())){
        	//Cant create an relationship between an individual and it self
        	Toast.makeText(UpdateActivity.this, getString(R.string.cant_create_relationship_lbl) , Toast.LENGTH_LONG).show();
        	return;
        }
        
        if(individualB.getGender().equalsIgnoreCase(locationVisit.getSelectedIndividual().getGender())){
        	Toast.makeText(UpdateActivity.this, getString(R.string.cant_create_relsamesex_lbl) , Toast.LENGTH_LONG).show();
        	return;        	
        }
        
        loadForm(SELECTED_XFORM);
    } 

    private void handleXformResult(int resultCode, Intent data) {		
        if (resultCode == RESULT_OK) {
            showProgressFragment();
            new CheckFormStatus(getContentResolver(), contentUri).execute();
        } else {
            Toast.makeText(this, getString(R.string.odk_problem_lbl), Toast.LENGTH_LONG).show();
            correctionInProgress = false;
            if (hhCreation) {
                // A social group is required here: ask again.
                hhCreation = false;
                checkHousehold(null);
            }
    		deathCreation = false;
    		extInm= false;
    		updatable = null;
        }
    }

    private void handleFilterFather(int resultCode, Intent data) {
        if (resultCode != RESULT_OK) {
            return;
        }

        Individual individual = (Individual) data.getExtras().getSerializable("individual");
        filledForm.setFatherExtId(individual.getExtId());
        filledForm.setIndividualLastName(individual.getLastName());
        filledForm.setIndividualMiddleName(individual.getFirstName());
        loadForm(SELECTED_XFORM);
    }

    private void handleFilterMother(int resultCode, Intent data) {
        if (resultCode != RESULT_OK) {
            return;
        }

        Individual individual = (Individual) data.getExtras().getSerializable("individual");
        filledForm.setMotherExtId(individual.getExtId());

        buildFatherDialog();
    }

    private void showProgressFragment() {
        if (showingProgress) {
            return;
        }

        if (progressFragment == null) {
            progressFragment = ProgressFragment.newInstance();
        }

        showingProgress = true;
        FragmentTransaction txn = getFragmentManager().beginTransaction();
        txn.remove(progressFragment);
        txn.add(R.id.middle_col, progressFragment, "progressFragment").commit();
    }

    void hideProgressFragment() {
        if (!showingProgress) {
            return;
        }

        showingProgress = false;
        FragmentManager fm = getFragmentManager();
        Fragment frag = fm.findFragmentByTag("progressFragment");
        
        if (frag!=null && frag instanceof ProgressFragment)
        {
        	FragmentTransaction tr = fm.beginTransaction();
        	tr.remove(frag).commitAllowingStateLoss();
        }
        
        FragmentTransaction txn = getFragmentManager().beginTransaction();
        if (!vf.isAdded()) {
        	txn.add(R.id.middle_col, vf).commitAllowingStateLoss();
        } else {
        	txn.show(vf);
        }
        
    }

    /**
     * AsyncTask that attempts to get the status of the form that the user just
     * filled out. In ODK, when a form is saved and marked as complete, its
     * status is set to {@link InstanceProviderAPI.STATUS_COMPLETE}. If the user
     * leaves the form in ODK before saving it, the status will not be set to
     * complete. Alternatively, the user could save the form, but not mark it as
     * complete. Since there is no way to tell the difference between the user
     * leaving the form without completing, or saving without marking as
     * complete, we enforce that the form be marked as complete before the user
     * can continue with update events. They have 2 options: go back to the form
     * and save it as complete, or delete the previously filled form.
     */
    class CheckFormStatus extends AsyncTask<Void, Void, Boolean> {

        private ContentResolver resolver;
        private Uri contentUri;

        public CheckFormStatus(ContentResolver resolver, Uri contentUri) {
            this.resolver = resolver;
            this.contentUri = contentUri;
        }

        @Override
        protected Boolean doInBackground(Void... arg0) {
            Cursor cursor = resolver.query(contentUri, new String[] { InstanceProviderAPI.InstanceColumns.STATUS,
                    InstanceProviderAPI.InstanceColumns.INSTANCE_FILE_PATH },
                    InstanceProviderAPI.InstanceColumns.STATUS + "=?",
                    new String[] { InstanceProviderAPI.STATUS_COMPLETE }, null);
            if (cursor.moveToNext()) {
                String filepath = cursor.getString(cursor
                        .getColumnIndex(InstanceProviderAPI.InstanceColumns.INSTANCE_FILE_PATH));
                try{
	                if(updatable != null){
	                	updatable.updateDatabase(getContentResolver(), filepath, jrFormId);
	                	
	                	/*Set value of real visit read out from from*/
	                	if(updatable instanceof VisitUpdate){
	                		Visit visit = ((VisitUpdate)updatable).getVisit();
	                		locationVisit.getVisit().setRealVisit(visit.getRealVisit());
	                	}
	                	updatable = null;
	                }
                }finally{
                	try{
                		cursor.close();
                	}catch(Exception e){
                		e.printStackTrace();
                	}
                }
                return true;
            } else {
            	try{
            		cursor.close();
            	}catch(Exception e){
            		e.printStackTrace();
            	}            	
                return false;
            }
        }

        @Override
        protected void onPostExecute(Boolean result) {
            hideProgressFragment();
            if (correctionInProgress) {
                correctionInProgress = false;
                afterCorrection(result);
                return;
            }
            
            if (result) {
            	if (stateMachine.getState()=="Inmigration") {
            		stateMachine.transitionTo("Select Event");
            		if (extInm)
                		onFinishExternalInmigration();
            		selectIndividual();
            	} else if (stateMachine.getState() == UpdateActivity.SELECT_INDIVIDUAL && inChangeHoH) {
            		//Stay in same state
            	} else if (stateMachine.getState()=="Select Individual") {
            		if (extInm)
                		onFinishExternalInmigration();
            		selectIndividual();
            	}else if (stateMachine.getState()=="Select Event") {
            		if (hhCreation) {
            			onFinishedHouseHoldCreation();
            		} else if (membershipCreation) {
            			runVisitStartChecks();
            		}
            		else if(deathCreation){            			
            			onClearIndividual();
            		}
            		else if(outMigration){
            			onClearIndividual();
            		}
            	}
            	else if(stateMachine.getState() == CREATE_VISIT){
            		Visit visit = locationVisit.getVisit();
            		if(visit != null && visit.getRealVisit()){
            			stateMachine.transitionTo(SELECT_INDIVIDUAL);
            			runVisitStartChecks(); // pending pregnancies, then the household check
            		}
            		else{
            			onFinishVisit();
            		}
            	}
            	else {
            		stateMachine.transitionTo("Select Individual");
            	}
            } else {
            	if (stateMachine.getState()=="Inmigration") {
            		locationVisit.setSelectedIndividual(null);
            		stateMachine.transitionTo("Select Individual");
            	}
                createUnfinishedFormDialog();
            }  
    		deathCreation = false;
    		extInm = false;
    		inChangeHoH = false;
    		outMigration = false;
    		membershipCreation = false;
        }
    }
    
	private void onFinishedHouseHoldCreation() {
        AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
        alertDialogBuilder.setTitle(getString(R.string.householdBtn_lbl));
        alertDialogBuilder.setMessage(getString(R.string.finish_household_creation_msg));
        alertDialogBuilder.setCancelable(false);
        alertDialogBuilder.setPositiveButton("Ok", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                // Next, make sure every resident is a member of a social group.
                checkHousehold(null);
            }
        });
        AlertDialog alertDialog = alertDialogBuilder.create();
        alertDialog.show();		
                
        hhCreation = false;
	}       

    /**
     * Creates the 'Configure Server' option in the action menu.
     */
    private void createFormMenu() {
        Intent i = new Intent(this, FilterFormActivity.class);
        i.putExtra("location", locationVisit);
        startActivityForResult(i, FILTER_FORM);
    }

    /**
     * Creates the 'Sync Database' option in the action menu.
     */
    private void createSyncDatabaseMenu() {
    }

    /**
     * Method used for starting the activity for filtering for individuals
     */
    private void startFilterActivity(int requestCode) {
    	Intent i =null;
    	if (requestCode==FILTER_INDIV_VISIT) {
            i = new Intent(this, FilterVisitActivity.class);
    	} 
    	else if(requestCode == FILTER_SOCIALGROUP){
    		i = new Intent(this, FilterSocialGroupActivity.class);
    	}
    	else {
    		i = new Intent(this, FilterActivity.class);
    	}
    	

        i.putExtra("hierarchy1", locationVisit.getHierarchy1());
        i.putExtra("hierarchy2", locationVisit.getHierarchy2());
        i.putExtra("hierarchy3", locationVisit.getHierarchy3());
        i.putExtra("hierarchy4", locationVisit.getHierarchy4());
        i.putExtra("hierarchy5", locationVisit.getHierarchy5());
        i.putExtra("hierarchy6", locationVisit.getHierarchy6());
        i.putExtra("hierarchy7", locationVisit.getHierarchy7());
        i.putExtra("hierarchy8", locationVisit.getHierarchy8());

        Location loc = locationVisit.getLocation();
        if (loc == null) {
            loc = Location.emptyLocation();
        }
        i.putExtra("location", loc);

        switch (requestCode) {
        case FILTER_INMIGRATION_MOTHER:
            i.putExtra("requireGender", "F");
            break;
        case FILTER_INMIGRATION_FATHER:
            i.putExtra("requireGender", "M");
            break;
        case FILTER_BIRTH_FATHER:
            i.putExtra("requireGender", "M");
            i.putExtra("minimumAge", MINIMUM_PARENTHOOD_AGE);
        case FILTER_INMIGRATION:
            i.putExtra("img", "IMG");
        }
        if (requestCode == FILTER_INMIGRATION) {
            // The person comes from another location: search the whole study area, not this location.
            i.putExtra("location", Location.emptyLocation());
        }

         if (CREATING_NEW_LOCATION == 1) {
        	handleFilterIndivVisit(RESULT_OK, i);
        	return;
         }
         
         if (RETURNING_TO_DSS == 1) {
        	  i.putExtra("img", "IMG_RETURN");
         }
         
        startActivityForResult(i, requestCode);
    }
    
    
    /**
     * Method used for starting the activity for filtering for Locations
     */
    private void startFilterLocActivity(int requestCode) {
        Intent i = new Intent(this, FilterLocationActivity.class);
        i.putExtra("hierarchy1", locationVisit.getHierarchy1());
        i.putExtra("hierarchy2", locationVisit.getHierarchy2());
        i.putExtra("hierarchy3", locationVisit.getHierarchy3());
        i.putExtra("hierarchy4", locationVisit.getHierarchy4());

        Location loc = locationVisit.getLocation();
        if (loc == null) {
            loc = Location.emptyLocation();
        }
        i.putExtra("location", loc);


        startActivityForResult(i, requestCode);
    }    
    
    private void loadHierarchy1ValueData() {
        vf.loadLocationHierarchy();
    }

    private void loadHierarchy2ValueData() {
        vf.loadHierarchy2(locationVisit.getHierarchy1().getExtId());
    }
    
    private void loadHierarchy3ValueData() {
        vf.loadHierarchy3(locationVisit.getHierarchy2().getExtId());
    }

    private void loadHierarchy4ValueData() {
        vf.loadHierarchy4(locationVisit.getHierarchy3().getExtId());
    }

    private void loadHierarchy5ValueData() {
        vf.loadHierarchy5(locationVisit.getHierarchy4().getExtId());
    }
    
    private void loadHierarchy6ValueData() {
        vf.loadHierarchy6(locationVisit.getHierarchy5().getExtId());
    }
    
    private void loadHierarchy7ValueData() {
        vf.loadHierarchy7(locationVisit.getHierarchy6().getExtId());
    }
    
    private void loadHierarchy8ValueData() {
        vf.loadHierarchy8(locationVisit.getHierarchy7().getExtId());
    }
    private void loadLocationValueData() {
        vf.loadLocations(parentExtId);
    }

    private void loadIndividualValueData() {
        vf.loadIndividuals(locationVisit, VISIT_LEVEL);
    }

    private void createUnfinishedFormDialog() {
        formUnFinished = true;
        if (xformUnfinishedDialog == null) {
            AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
            alertDialogBuilder.setTitle(getString(R.string.warning_lbl));
            alertDialogBuilder.setMessage(getString(R.string.update_unfinish_msg1));
            alertDialogBuilder.setCancelable(true);
            alertDialogBuilder.setPositiveButton(getString(R.string.update_unfinish_pos_button), new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    formUnFinished = false;
                    xformUnfinishedDialog.hide();
                    getContentResolver().delete(contentUri, InstanceProviderAPI.InstanceColumns.STATUS + "=?",
                            new String[] { InstanceProviderAPI.STATUS_INCOMPLETE });
                }
            });
            alertDialogBuilder.setNegativeButton(getString(R.string.update_unfinish_neg_button), new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    formUnFinished = false;
                    xformUnfinishedDialog.hide();
                    startActivityForResult(org.openhds.mobile.forms.FormEntryActivity.editIntent(UpdateActivity.this, contentUri), SELECTED_XFORM);
                }
            });
            xformUnfinishedDialog = alertDialogBuilder.create();
        }

        xformUnfinishedDialog.show();
    }

    private void createXFormNotFoundDialog() {
        xFormNotFound = true;
        AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
          alertDialogBuilder.setTitle(getString(R.string.warning_lbl));
          alertDialogBuilder.setMessage(getString(R.string.update_xform_not_found_msg));
          alertDialogBuilder.setPositiveButton(R.string.blank_forms_title, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                xFormNotFound = false;
                startActivity(org.openhds.mobile.forms.BlankFormsActivity.intent(UpdateActivity.this, null, null));
            }
          });
          alertDialogBuilder.setNegativeButton(android.R.string.cancel, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                xFormNotFound = false;
            }
        });
        AlertDialog alertDialog = alertDialogBuilder.create();
        alertDialog.show();
    }

    public void onLocationGeoPoint() {
        Intent intent = new Intent(getApplicationContext(), ShowMapActivity.class);
        startActivityForResult(intent, LOCATION_GEOPOINT);
    }

    public void onCreateLocation() {
        showProgressFragment();
        new GenerateLocationTask().execute();
    }

    private class GenerateLocationTask extends AsyncTask<Void, Void, Void> {

        @Override
        protected Void doInBackground(Void... params) {
            locationVisit.createLocation(getContentResolver());
            filledForm = formFiller.fillLocationForm(locationVisit);
            updatable = new LocationUpdate();
            return null;
        }

        @Override
        protected void onPostExecute(Void result) {
            hideProgressFragment();
            loadForm(CREATE_LOCATION);
        }

    }

    public void onCreateVisit() {
        Visit existing = findVisitThisRound();
        if (existing != null) {
            showReopenVisitDialog(existing);
            return;
        }
        new CreateVisitTask().execute();
    }

    /** The visit already recorded at the selected location in the selected round, or null. */
    private Visit findVisitThisRound() {
        if (locationVisit.getLocation() == null || locationVisit.getRound() == null) {
            return null;
        }
        Cursor c = getContentResolver().query(OpenHDS.Visits.CONTENT_ID_URI_BASE,
                new String[] { OpenHDS.Visits.COLUMN_VISIT_EXTID, OpenHDS.Visits.COLUMN_VISIT_DATE },
                OpenHDS.Visits.COLUMN_VISIT_LOCATION + "=? AND " + OpenHDS.Visits.COLUMN_VISIT_ROUND + "=?",
                new String[] { locationVisit.getLocation().getExtId(), locationVisit.getRound().getRoundNumber() },
                OpenHDS.Visits._ID + " DESC");
        if (c == null) {
            return null;
        }
        try {
            if (!c.moveToFirst()) {
                return null;
            }
            Visit v = new Visit();
            v.setExtId(c.getString(0));
            v.setDate(c.getString(1));
            v.setLocation(locationVisit.getLocation().getExtId());
            v.setRound(locationVisit.getRound().getRoundNumber());
            v.setRealVisit(true);
            return v;
        } finally {
            c.close();
        }
    }

    /** The saved visit form for this visit ID, if it is still on the tablet: {row id, status}. */
    private String[] findVisitFormInstance(String visitExtId) {
        Cursor c = getContentResolver().query(InstanceProviderAPI.InstanceColumns.CONTENT_URI,
                new String[] { InstanceProviderAPI.InstanceColumns._ID, InstanceProviderAPI.InstanceColumns.STATUS,
                        InstanceProviderAPI.InstanceColumns.JR_FORM_ID },
                org.openhds.mobile.forms.FormsDatabaseHelper.INSTANCE_XML + " LIKE ? AND "
                        + InstanceProviderAPI.InstanceColumns.JR_FORM_ID + " LIKE ? AND "
                        + InstanceProviderAPI.InstanceColumns.DELETED_DATE + " IS NULL",
                new String[] { "%<visitId>" + visitExtId + "</visitId>%", UpdateEvent.VISIT + "%" },
                InstanceProviderAPI.InstanceColumns._ID + " DESC");
        if (c == null) {
            return null;
        }
        try {
            return c.moveToFirst() ? new String[] { c.getString(0), c.getString(1), c.getString(2) } : null;
        } finally {
            c.close();
        }
    }

    private void showReopenVisitDialog(final Visit existing) {
        final String[] instance = findVisitFormInstance(existing.getExtId());
        final boolean canEdit = instance != null;
        List<CharSequence> options = new ArrayList<CharSequence>();
        options.add(getString(R.string.reopen_visit_continue));
        if (canEdit) {
            options.add(getString(R.string.reopen_visit_edit_form));
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.reopen_visit_title, existing.getExtId(),
                        existing.getDate() == null ? "" : org.openhds.mobile.utilities.EthiopianCalendar.display(this, existing.getDate())))
                .setItems(options.toArray(new CharSequence[options.size()]), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (locationVisit.getVisitLevel() == null) {
                            locationVisit.setVisitLevel(VISIT_LEVEL);
                        }
                        locationVisit.setVisit(existing);
                        if (which == 0) {
                            stateMachine.transitionTo(SELECT_INDIVIDUAL);
                            runVisitStartChecks();
                        } else {
                            // Edit the visit form itself; on finishing, VisitUpdate replaces the visit row.
                            updatable = new VisitUpdate();
                            jrFormId = instance[2];
                            contentUri = android.content.ContentUris.withAppendedId(
                                    InstanceProviderAPI.InstanceColumns.CONTENT_URI, Long.parseLong(instance[0]));
                            startActivityForResult(org.openhds.mobile.forms.FormEntryActivity
                                    .editIntent(UpdateActivity.this, contentUri), SELECTED_XFORM);
                        }
                    }
                }).setNegativeButton(R.string.cancel_lbl, null).show();
    }

    // ---------------- deaths at the location (e.g. for verbal autopsy) ----------------

    private static final int MENU_DEATHS = 9101;
    private static final int MENU_COLLECTED_FORMS = 9102;
    private static final int MENU_BLANK_FORMS = 9103;
    private static final int MENU_NAVIGATE = 9104;
    private static final int MENU_NEARBY = 9105;
    private static final int MENU_DASHBOARD = 9106;
    private static final int MENU_TRANSFER = 9107;
    private static final int MENU_BACKUP = 9120;
    private static final int MENU_RETURNED = 9121;
    private static final int MENU_WORK_LIST = 9122;
    private static final int MENU_DATA_PROBLEMS = 9130;
    private static final int MENU_VILLAGE_MAP = 9125;
    private static final int MENU_CONSENT = 9126;
    private static final int MENU_STUDY_FORMS = 9131;
    private static final int MENU_GROUP_FORMS = 9127;
    private static final int MENU_GROUP_HOUSES = 9128;
    private static final int MENU_GROUP_SHARE = 9129;
    private static final int MENU_MY_WORK = 9123;
    private static final int MENU_SCAN_HOUSE = 9124;
    private static final int MENU_CORRECT = 9108;

    // ---------------- corrections ----------------

    /** What can be corrected here: the house, its social groups, the selected person or another resident. */
    private void showCorrectionChooser() {
        final List<CharSequence> labels = new ArrayList<CharSequence>();
        final List<Runnable> actions = new ArrayList<Runnable>();
        final Location loc = locationVisit.getLocation() == null ? null
                : fresh(locationVisit.getLocation());
        if (loc != null) {
            labels.add(getString(R.string.correct_location, loc.getName() == null ? "" : loc.getName(), loc.getExtId()));
            actions.add(new Runnable() {
                public void run() {
                    startCorrection(formFiller.fillLocationCorrection(locationVisit, loc));
                }
            });
            Cursor sgc = getContentResolver().query(OpenHDS.SocialGroups.CONTENT_LOCATION_ID_URI_BASE.buildUpon()
                    .appendPath(loc.getExtId()).build(), null, null, null, null);
            if (sgc != null) {
                for (final SocialGroup sg : Converter.toSocialGroupList(sgc)) {
                    labels.add(getString(R.string.correct_social_group, sg.getGroupName(), sg.getExtId()));
                    actions.add(new Runnable() {
                        public void run() {
                            startCorrection(formFiller.fillSocialGroupCorrection(locationVisit, sg));
                        }
                    });
                }
            }
        }
        final Individual selected = locationVisit.getSelectedIndividual();
        if (selected != null) {
            labels.add(getString(R.string.correct_person, personLabel(selected)));
            actions.add(new Runnable() {
                public void run() {
                    startCorrection(formFiller.fillIndividualCorrection(locationVisit, freshIndividual(selected.getExtId())));
                }
            });
        }
        if (loc != null) {
            labels.add(getString(R.string.correct_other_person));
            actions.add(new Runnable() {
                public void run() {
                    pickResidentToCorrect(loc.getExtId());
                }
            });
        }
        new AlertDialog.Builder(this).setTitle(R.string.correct_menu)
                .setItems(labels.toArray(new CharSequence[labels.size()]), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        actions.get(which).run();
                    }
                }).setNegativeButton(R.string.cancel_lbl, null).show();
    }

    // ---------------- consent (rules from the web app, per village) ----------------

    private org.openhds.mobile.utilities.ConsentRules consentRules;
    private String consentRulesVillage;
    private String consentPromptedFor;

    private org.openhds.mobile.utilities.ConsentRules consentRules() {
        String village = locationVisit == null || locationVisit.getLocation() == null ? null
                : locationVisit.getLocation().getHierarchy();
        if (consentRules == null || village == null || !village.equals(consentRulesVillage)) {
            consentRules = org.openhds.mobile.utilities.ConsentRules.forVillage(this, village);
            consentRulesVillage = village;
        }
        return consentRules;
    }

    private java.util.LinkedHashMap<String, Individual> housePeople() {
        java.util.LinkedHashMap<String, Individual> unique = new java.util.LinkedHashMap<String, Individual>();
        if (locationVisit.getLocation() == null) {
            return unique;
        }
        for (Individual i : Converter.toIndividualList(
                Queries.getActiveIndividualsByResidency(getContentResolver(), locationVisit.getLocation().getExtId()))) {
            unique.put(i.getExtId(), i);
        }
        return unique;
    }

    /** People of this house that consent can be recorded for: study members, plus everyone when HDSS consent is on. */
    private List<org.openhds.mobile.utilities.ConsentRules.Entry> consentEntries() {
        if (locationVisit == null || locationVisit.getLocation() == null) {
            return new ArrayList<org.openhds.mobile.utilities.ConsentRules.Entry>();
        }
        return consentRules().entriesFor(this, new ArrayList<String>(housePeople().keySet()));
    }

    private String consentLine(org.openhds.mobile.utilities.ConsentRules.Entry e, Individual p) {
        String who = p == null ? e.extId : personLabel(p);
        String study = e.isStudy ? getString(R.string.consent_study_label, e.studyName,
                e.participantId == null ? e.study : e.participantId) : getString(R.string.consent_hdss_label);
        String state;
        if (e.consent == null) {
            state = getString(R.string.consent_state_needed);
        } else if ("GIVEN".equals(e.consent)) {
            state = getString(R.string.consent_state_given);
        } else if ("REFUSED".equals(e.consent)) {
            state = getString(R.string.consent_state_refused);
        } else {
            state = getString(R.string.consent_state_withdrawn);
        }
        return who + "\n" + study + ": " + state;
    }

    /** Record consent: pick a study member (or, with HDSS consent on, any resident). */
    private void chooseConsentPerson() {
        final String fw = locationVisit.getFieldWorker().getExtId();
        final java.util.LinkedHashMap<String, Individual> people = housePeople();
        final List<org.openhds.mobile.utilities.ConsentRules.Entry> entries = consentEntries();
        if (entries.isEmpty()) {
            Toast.makeText(this, R.string.consent_nobody, Toast.LENGTH_LONG).show();
            return;
        }
        CharSequence[] names = new CharSequence[entries.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = consentLine(entries.get(i), people.get(entries.get(i).extId));
        }
        new AlertDialog.Builder(this).setTitle(R.string.consent_pick_person)
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        org.openhds.mobile.utilities.ConsentRules.Entry e = entries.get(which);
                        Individual p = freshIndividual(e.extId);
                        if (p.getExtId() == null) {
                            p = people.get(e.extId);
                        }
                        org.openhds.mobile.utilities.ConsentCapture.open(UpdateActivity.this, p, fw, e.study);
                    }
                }).setNeutralButton(R.string.consent_refresh, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        refreshConsentRules(true);
                    }
                }).setNegativeButton(R.string.cancel_lbl, null).show();
    }

    /** Downloads this village's consent rules again (needs the server). */
    private void refreshConsentRules(final boolean reopen) {
        final String village = locationVisit.getLocation() == null ? null : locationVisit.getLocation().getHierarchy();
        if (village == null) {
            return;
        }
        new android.os.AsyncTask<Void, Void, Boolean>() {
            @Override
            protected Boolean doInBackground(Void... v) {
                return org.openhds.mobile.utilities.ConsentRules.download(UpdateActivity.this,
                        org.openhds.mobile.utilities.ConsentRules.serverUrl(UpdateActivity.this),
                        java.util.Collections.singletonList(village));
            }

            @Override
            protected void onPostExecute(Boolean ok) {
                consentRules = null;
                Toast.makeText(UpdateActivity.this, ok ? R.string.consent_refreshed : R.string.consent_refresh_failed,
                        Toast.LENGTH_LONG).show();
                invalidateOptionsMenu();
                if (reopen && locationVisit.getLocation() != null) {
                    chooseConsentPerson();
                }
            }
        }.execute();
    }

    /**
     * On opening a house: study members whose consent is missing (consent comes before any study
     * data), refusals and withdrawals (no study data), and residents without HDSS consent when the
     * web app requires it.
     */
    private AlertDialog remindConsentForHouse() {
        if (locationVisit.getLocation() == null || locationVisit.getFieldWorker() == null) {
            return null;
        }
        String key = locationVisit.getLocation().getExtId();
        if (key.equals(consentPromptedFor)) {
            return null;
        }
        java.util.LinkedHashMap<String, Individual> people = housePeople();
        StringBuilder needed = new StringBuilder();
        StringBuilder refused = new StringBuilder();
        for (org.openhds.mobile.utilities.ConsentRules.Entry e : consentEntries()) {
            if (e.consent == null && (e.isStudy
                    || org.openhds.mobile.utilities.ConsentRules.REQUIRED.equals(consentRules().hdssMode))) {
                needed.append("\n• ").append(consentLine(e, people.get(e.extId)).replace("\n", " · "));
            } else if (e.isStudy && ("REFUSED".equals(e.consent) || "WITHDRAWN".equals(e.consent))) {
                refused.append("\n• ").append(consentLine(e, people.get(e.extId)).replace("\n", " · "));
            }
        }
        if (needed.length() == 0 && refused.length() == 0) {
            return null;
        }
        consentPromptedFor = key;
        StringBuilder msg = new StringBuilder();
        if (needed.length() > 0) {
            msg.append(getString(R.string.consent_reminder_needed)).append(needed);
        }
        if (refused.length() > 0) {
            if (msg.length() > 0) {
                msg.append("\n\n");
            }
            msg.append(getString(R.string.consent_reminder_refused)).append(refused);
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(R.string.consent_reminder_title)
                .setMessage(msg.toString());
        if (needed.length() > 0) {
            b.setPositiveButton(R.string.consent_menu, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    chooseConsentPerson();
                }
            }).setNegativeButton(R.string.consent_later, null);
        } else {
            b.setPositiveButton(android.R.string.ok, null);
        }
        return b.show();
    }

    /** On opening a house: consent first, then the study forms still to collect. */
    private void remindForHouse() {
        AlertDialog consent = remindConsentForHouse();
        if (consent == null) {
            remindStudyFormsForHouse();
        } else {
            consent.setOnDismissListener(new DialogInterface.OnDismissListener() {
                public void onDismiss(DialogInterface d) {
                    remindStudyFormsForHouse();
                }
            });
        }
    }

    // ---------------- study forms (ODK forms linked to nested studies on the web app) ----------------

    private org.openhds.mobile.utilities.StudyForms studyForms;
    private String studyFormsVillage;
    private String studyFormsPromptedFor;

    private org.openhds.mobile.utilities.StudyForms studyForms() {
        String village = locationVisit == null || locationVisit.getLocation() == null ? null
                : locationVisit.getLocation().getHierarchy();
        if (studyForms == null || village == null || !village.equals(studyFormsVillage)) {
            studyForms = org.openhds.mobile.utilities.StudyForms.forVillage(this, village);
            studyFormsVillage = village;
        }
        return studyForms;
    }

    /** Study forms of this house's residents; with onlyMissing, those not collected on this tablet either. */
    private List<org.openhds.mobile.utilities.StudyForms.Task> studyTasks(boolean onlyMissing) {
        if (locationVisit == null || locationVisit.getLocation() == null) {
            return new ArrayList<org.openhds.mobile.utilities.StudyForms.Task>();
        }
        List<String> ids = new ArrayList<String>(housePeople().keySet());
        return onlyMissing ? studyForms().missingFor(this, ids) : studyForms().tasksFor(this, ids);
    }

    private String studyTaskLine(org.openhds.mobile.utilities.StudyForms.Task t, Individual p) {
        String who = p == null ? t.extId : personLabel(p);
        return who + " · " + t.form.title + " (" + (t.participantId == null ? t.study : t.participantId) + ")";
    }

    private void remindStudyFormsForHouse() {
        if (locationVisit.getLocation() == null || locationVisit.getFieldWorker() == null) {
            return;
        }
        String key = locationVisit.getLocation().getExtId();
        if (key.equals(studyFormsPromptedFor)) {
            return;
        }
        List<org.openhds.mobile.utilities.StudyForms.Task> missing = studyTasks(true);
        if (missing.isEmpty()) {
            return;
        }
        studyFormsPromptedFor = key;
        java.util.LinkedHashMap<String, Individual> people = housePeople();
        StringBuilder msg = new StringBuilder(getString(R.string.studyforms_reminder));
        for (org.openhds.mobile.utilities.StudyForms.Task t : missing) {
            msg.append("\n• ").append(studyTaskLine(t, people.get(t.extId)));
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(R.string.studyforms_title);
        if (locationVisit.getVisit() != null) {
            b.setMessage(msg.toString()).setPositiveButton(R.string.studyforms_collect, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    chooseStudyForm();
                }
            }).setNegativeButton(R.string.consent_later, null);
        } else {
            msg.append("\n\n").append(getString(R.string.studyforms_after_visit));
            b.setMessage(msg.toString()).setPositiveButton(android.R.string.ok, null);
        }
        b.show();
    }

    /** Pick a participant's study form and open it, filled with the person's IDs. */
    private void chooseStudyForm() {
        final java.util.LinkedHashMap<String, Individual> people = housePeople();
        final List<org.openhds.mobile.utilities.StudyForms.Task> tasks = studyTasks(false);
        if (tasks.isEmpty()) {
            Toast.makeText(this, R.string.studyforms_none, Toast.LENGTH_LONG).show();
            return;
        }
        CharSequence[] names = new CharSequence[tasks.size()];
        for (int i = 0; i < names.length; i++) {
            org.openhds.mobile.utilities.StudyForms.Task t = tasks.get(i);
            names[i] = studyTaskLine(t, people.get(t.extId)) + "\n"
                    + getString(t.doneOnTablet ? R.string.studyforms_done : R.string.studyforms_to_collect);
        }
        new AlertDialog.Builder(this).setTitle(R.string.studyforms_menu)
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        openStudyForm(tasks.get(which), people.get(tasks.get(which).extId));
                    }
                }).setNegativeButton(R.string.cancel_lbl, null).show();
    }

    private void openStudyForm(org.openhds.mobile.utilities.StudyForms.Task t, Individual listed) {
        if (locationVisit.getVisit() == null) {
            Toast.makeText(this, R.string.studyforms_after_visit, Toast.LENGTH_LONG).show();
            return;
        }
        Individual p = freshIndividual(t.extId);
        if (p.getExtId() == null) {
            p = listed;
        }
        if (p == null) {
            return;
        }
        SocialGroup sg = null;
        Cursor c = Queries.getSocialGroupsByIndividualExtId(getContentResolver(), p.getExtId());
        if (c != null) {
            if (c.moveToFirst()) {
                sg = Converter.convertToSocialGroup(c);
            }
            c.close();
        }
        filledForm = formFiller.fillStudyForm(locationVisit, t.form.formId, sg, p, t.form.idField, t.participantId);
        updatable = new ExtraFormUpdate();
        loadForm(SELECTED_XFORM);
    }

    /** At Finish Visit: study forms of this house still not collected. */
    private void checkStudyForms(final Runnable next) {
        List<org.openhds.mobile.utilities.StudyForms.Task> missing = studyTasks(true);
        if (missing.isEmpty()) {
            next.run();
            return;
        }
        java.util.LinkedHashMap<String, Individual> people = housePeople();
        StringBuilder msg = new StringBuilder(getString(R.string.studyforms_not_collected));
        for (org.openhds.mobile.utilities.StudyForms.Task t : missing) {
            msg.append("\n• ").append(studyTaskLine(t, people.get(t.extId)));
        }
        new AlertDialog.Builder(this).setTitle(R.string.studyforms_title).setMessage(msg.toString())
                .setPositiveButton(R.string.studyforms_collect, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        chooseStudyForm();
                    }
                }).setNegativeButton(R.string.studyforms_finish_anyway, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        next.run();
                    }
                }).show();
    }

    private void pickResidentToCorrect(String locationExtId) {
        java.util.LinkedHashMap<String, Individual> unique = new java.util.LinkedHashMap<String, Individual>();
        for (Individual i : Converter.toIndividualList(
                Queries.getActiveIndividualsByResidency(getContentResolver(), locationExtId))) {
            unique.put(i.getExtId(), i);
        }
        final List<Individual> people = new ArrayList<Individual>(unique.values());
        if (people.isEmpty()) {
            Toast.makeText(this, R.string.no_individuals_found, Toast.LENGTH_LONG).show();
            return;
        }
        CharSequence[] labels = new CharSequence[people.size()];
        for (int i = 0; i < people.size(); i++) {
            labels[i] = personLabel(people.get(i));
        }
        new AlertDialog.Builder(this).setTitle(R.string.correct_pick_person)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        startCorrection(formFiller.fillIndividualCorrection(locationVisit,
                                freshIndividual(people.get(which).getExtId())));
                    }
                }).setNegativeButton(R.string.cancel_lbl, null).show();
    }

    private void startCorrection(FilledForm form) {
        filledForm = form;
        updatable = new org.openhds.mobile.database.CorrectionUpdate();
        correctionInProgress = true;
        loadForm(SELECTED_XFORM);
    }

    private Location fresh(Location l) {
        Cursor c = Queries.getLocationByExtId(getContentResolver(), l.getExtId());
        Location f = Converter.toLocation(c);
        return f.getExtId() == null ? l : f;
    }

    private Individual freshIndividual(String extId) {
        return Converter.toIndividual(Queries.getIndividualByExtId(getContentResolver(), extId));
    }

    /** After a correction: show the new values everywhere and stay on the same screen. */
    private void afterCorrection(boolean saved) {
        if (!saved) {
            createUnfinishedFormDialog();
            return;
        }
        if (locationVisit.getLocation() != null) {
            locationVisit.setLocation(fresh(locationVisit.getLocation()));
        }
        if (locationVisit.getSelectedIndividual() != null) {
            Individual f = freshIndividual(locationVisit.getSelectedIndividual().getExtId());
            if (f.getExtId() != null) {
                locationVisit.setSelectedIndividual(f);
            }
        }
        Toast.makeText(this, R.string.correct_saved, Toast.LENGTH_LONG).show();
        restoreState();
    }

    /**
     * Lists everyone recorded as dead at the selected location, including
     * deaths from earlier rounds, so an extra form such as a verbal autopsy
     * can still be filled for them.
     */
    private void showDeathsAtLocation() {
        if (locationVisit.getLocation() == null) {
            Toast.makeText(this, R.string.deaths_select_location, Toast.LENGTH_LONG).show();
            return;
        }
        String loc = locationVisit.getLocation().getExtId();
        final List<Individual> dead = Converter.toIndividualList(getContentResolver().query(
                OpenHDS.Individuals.CONTENT_ID_URI_BASE, null,
                OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE + "=? AND "
                        + OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE + "='DTH'",
                new String[] { loc }, OpenHDS.Individuals._ID + " DESC"));
        if (dead.isEmpty()) {
            new AlertDialog.Builder(this).setTitle(getString(R.string.deaths_title, loc))
                    .setMessage(R.string.deaths_none).setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        java.util.Map<String, String> deathDates = deathDatesFromForms();
        CharSequence[] labels = new CharSequence[dead.size()];
        for (int i = 0; i < dead.size(); i++) {
            Individual d = dead.get(i);
            StringBuilder b = new StringBuilder(personLabel(d));
            String date = deathDates.get(d.getExtId());
            if (date != null) {
                b.append("\n").append(getString(R.string.deaths_died_on, date));
            }
            if (d.getDob() != null) {
                b.append("\n").append(getString(R.string.deaths_born_on, org.openhds.mobile.utilities.EthiopianCalendar.display(this, d.getDob())));
            }
            labels[i] = b.toString();
        }
        new AlertDialog.Builder(this).setTitle(getString(R.string.deaths_title, loc))
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        startExtraFormForDeceased(dead.get(which));
                    }
                }).setNegativeButton(R.string.cancel_lbl, null).show();
    }

    /** Date of death per person, from the death forms saved on this tablet. */
    private java.util.Map<String, String> deathDatesFromForms() {
        java.util.Map<String, String> dates = new java.util.HashMap<String, String>();
        Cursor c = getContentResolver().query(InstanceProviderAPI.InstanceColumns.CONTENT_URI,
                new String[] { org.openhds.mobile.forms.FormsDatabaseHelper.INSTANCE_XML },
                InstanceProviderAPI.InstanceColumns.JR_FORM_ID + " LIKE 'death%'", null,
                InstanceProviderAPI.InstanceColumns._ID);
        if (c == null) {
            return dates;
        }
        try {
            while (c.moveToNext()) {
                String xml = c.getString(0);
                if (xml == null) continue;
                java.util.regex.Matcher id = java.util.regex.Pattern.compile("<individualId>([^<]+)</individualId>").matcher(xml);
                java.util.regex.Matcher dd = java.util.regex.Pattern.compile("<dateOfDeath>([^<]+)</dateOfDeath>").matcher(xml);
                if (id.find() && dd.find()) {
                    dates.put(id.group(1).trim(), dd.group(1).trim());
                }
            }
        } finally {
            c.close();
        }
        return dates;
    }

    /** Field names that hold the deceased's OpenHDS ID in verbal autopsy forms, when the site set none. */
    private static final String[] DEFAULT_DECEASED_ID_FIELDS = { "deceased_id", "deceasedId", "openhds_id",
            "openhdsId", "perm_id", "permId" };

    /**
     * For a form opened for a dead person (a verbal autopsy form from Deaths
     * here), puts the person's OpenHDS ID in the field the server uses to link
     * the form to the death: the field named in Settings, or a common name.
     */
    private void addDeceasedId(FilledForm form, Individual person) {
        if (form == null || person == null || !isDead(person.getExtId())) {
            return;
        }
        String configured = android.preference.PreferenceManager.getDefaultSharedPreferences(this)
                .getString(PREF_VA_ID_FIELD, "").trim();
        List<String> fields = new ArrayList<String>(java.util.Arrays.asList(DEFAULT_DECEASED_ID_FIELDS));
        for (String f : configured.split("[,\\s]+")) {
            if (f.length() > 0) {
                fields.add(f);
            }
        }
        for (String f : fields) {
            form.putExtra(f, person.getExtId());
        }
    }

    public static final String PREF_VA_ID_FIELD = "va_id_field";

    private boolean isDead(String extId) {
        Cursor c = getContentResolver().query(OpenHDS.Individuals.CONTENT_ID_URI_BASE,
                new String[] { OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE },
                OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID + "=?", new String[] { extId }, null);
        if (c == null) {
            return false;
        }
        try {
            return c.moveToFirst() && "DTH".equals(c.getString(0));
        } finally {
            c.close();
        }
    }

    private void startExtraFormForDeceased(Individual deceased) {
        if (locationVisit.getVisit() == null) {
            Toast.makeText(this, R.string.deaths_need_visit, Toast.LENGTH_LONG).show();
            return;
        }
        // Selected only for the extra form; no other events are offered for a dead person.
        locationVisit.setSelectedIndividual(deceased);
        createFormMenu();
    }

    // ---------------- pregnancy follow-up ----------------

    /** At the start of a visit: pending pregnancies first, then the household check. */
    private void runVisitStartChecks() {
        checkPregnancies(false, new Runnable() {
            public void run() {
                checkHousehold(null);
            }
        });
    }

    /**
     * Lists women living here who were recorded pregnant in an earlier visit
     * and have no pregnancy outcome since. With {@code force} (finishing the
     * visit) the data collector must register the outcome, or record a new
     * observation if she is still pregnant, before going on.
     */
    private void checkPregnancies(final boolean force, final Runnable whenComplete) {
        if (locationVisit.getLocation() == null) {
            whenComplete.run();
            return;
        }
        java.util.Map<String, org.openhds.mobile.forms.PregnancyTracker.Pending> pending =
                org.openhds.mobile.forms.PregnancyTracker.pending(getContentResolver());
        String currentVisit = locationVisit.getVisit() == null ? null : locationVisit.getVisit().getExtId();
        final List<Individual> mothers = new ArrayList<Individual>();
        final List<org.openhds.mobile.forms.PregnancyTracker.Pending> details =
                new ArrayList<org.openhds.mobile.forms.PregnancyTracker.Pending>();
        java.util.Set<String> seen = new java.util.HashSet<String>();
        if (!pending.isEmpty()) {
            for (Individual i : Converter.toIndividualList(Queries.getActiveIndividualsByResidency(
                    getContentResolver(), locationVisit.getLocation().getExtId()))) {
                org.openhds.mobile.forms.PregnancyTracker.Pending p = pending.get(i.getExtId());
                // Only pregnancies recorded in an earlier visit, not the one being done now.
                if (p != null && seen.add(i.getExtId()) && (p.visitId == null || !p.visitId.equals(currentVisit))) {
                    mothers.add(i);
                    details.add(p);
                }
            }
        }
        if (mothers.isEmpty()) {
            whenComplete.run();
            return;
        }
        StringBuilder msg = new StringBuilder(getResources().getQuantityString(
                R.plurals.pregnancy_pending_msg, mothers.size(), mothers.size()));
        for (int i = 0; i < mothers.size(); i++) {
            org.openhds.mobile.forms.PregnancyTracker.Pending p = details.get(i);
            msg.append("\n•  ").append(personLabel(mothers.get(i)));
            if (p.recordedDate != null) {
                msg.append("\n    ").append(getString(R.string.pregnancy_recorded_on, org.openhds.mobile.utilities.EthiopianCalendar.display(this, p.recordedDate)));
            }
            if (p.expectedDeliveryDate != null) {
                msg.append("\n    ").append(getString(R.string.pregnancy_expected_on, org.openhds.mobile.utilities.EthiopianCalendar.display(this, p.expectedDeliveryDate)));
            }
        }
        if (force) {
            msg.append("\n\n").append(getString(R.string.pregnancy_pending_force));
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(R.string.pregnancy_pending_title)
                .setMessage(msg.toString())
                .setCancelable(false)
                .setPositiveButton(R.string.pregnancy_register_outcome, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        pickMother(mothers, true);
                    }
                })
                .setNeutralButton(R.string.pregnancy_still_pregnant, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        pickMother(mothers, false);
                    }
                });
        if (!force) {
            b.setNegativeButton(R.string.check_later, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    whenComplete.run();
                }
            });
        }
        b.show();
    }

    private void pickMother(final List<Individual> mothers, final boolean outcome) {
        if (mothers.size() == 1) {
            startPregnancyForm(mothers.get(0), outcome);
            return;
        }
        CharSequence[] labels = new CharSequence[mothers.size()];
        for (int i = 0; i < mothers.size(); i++) {
            labels[i] = personLabel(mothers.get(i));
        }
        new AlertDialog.Builder(this).setTitle(R.string.pregnancy_pick_mother)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        startPregnancyForm(mothers.get(which), outcome);
                    }
                }).setNegativeButton(R.string.cancel_lbl, null).show();
    }

    private void startPregnancyForm(Individual mother, boolean outcome) {
        internalSelection = true;
        onIndividualSelected(mother);
        internalSelection = false;
        if (outcome) {
            onPregnancyOutcome();
        } else {
            onPregnancyRegistration();
        }
    }

    // ---------------- household completeness checks ----------------

    /**
     * Checks the selected location: when people live there, it must have a
     * social group, and every resident must be a member of one. Shows what is
     * missing and lets the data collector fix it now. Runs {@code whenComplete}
     * (if not null) when nothing is missing or the user chooses to continue.
     */
    private void checkHousehold(final Runnable whenComplete) {
        if (locationVisit.getLocation() == null) {
            if (whenComplete != null) whenComplete.run();
            return;
        }
        String loc = locationVisit.getLocation().getExtId();
        List<Individual> residents = Converter.toIndividualList(
                Queries.getActiveIndividualsByResidency(getContentResolver(), loc));
        // The query joins memberships, so one person can appear more than once.
        java.util.LinkedHashMap<String, Individual> unique = new java.util.LinkedHashMap<String, Individual>();
        for (Individual i : residents) {
            unique.put(i.getExtId(), i);
        }
        if (unique.isEmpty()) {
            if (whenComplete != null) whenComplete.run();
            return;
        }
        final List<Individual> noMembership = new ArrayList<Individual>();
        for (Individual i : unique.values()) {
            Cursor c = Queries.getSocialGroupsByIndividualExtId(getContentResolver(), i.getExtId());
            boolean member = c != null && c.getCount() > 0;
            if (c != null) c.close();
            if (!member) {
                noMembership.add(i);
            }
        }
        Cursor sgc = getContentResolver().query(OpenHDS.SocialGroups.CONTENT_LOCATION_ID_URI_BASE.buildUpon()
                .appendPath(loc).build(), null, null, null, null);
        final boolean hasSocialGroup = sgc != null && sgc.getCount() > 0;
        if (sgc != null) sgc.close();

        if (hasSocialGroup && noMembership.isEmpty()) {
            if (whenComplete != null) whenComplete.run();
            return;
        }

        StringBuilder msg = new StringBuilder();
        if (!hasSocialGroup) {
            msg.append(getResources().getQuantityString(R.plurals.check_no_social_group, unique.size(), unique.size()));
        } else {
            msg.append(getResources().getQuantityString(R.plurals.check_no_membership, noMembership.size(), noMembership.size()));
            for (Individual i : noMembership) {
                msg.append("\n•  ").append(personLabel(i));
            }
        }
        final List<Individual> all = new ArrayList<Individual>(unique.values());
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(R.string.check_title)
                .setMessage(msg.toString())
                .setCancelable(false)
                .setPositiveButton(hasSocialGroup ? R.string.check_add_membership : R.string.check_create_social_group,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                pickPersonFor(hasSocialGroup ? noMembership : all, !hasSocialGroup);
                            }
                        })
                ;
        if (whenComplete != null) {
            b.setNegativeButton(R.string.check_finish_anyway, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    whenComplete.run();
                }
            });
        } else if (hasSocialGroup) {
            b.setNegativeButton(R.string.check_later, null);
        } else {
            // Every house with residents needs a social group before anything else is recorded.
            b.setNegativeButton(R.string.finishVisitBtn_lbl, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    onFinishVisit();
                }
            });
        }
        b.show();
    }

    private static String personLabel(Individual i) {
        String name = ((i.getFirstName() == null ? "" : i.getFirstName()) + " "
                + (i.getLastName() == null ? "" : i.getLastName())).trim();
        return name.length() == 0 ? i.getExtId() : name + " (" + i.getExtId() + ")";
    }

    /** Asks who the household head is (new social group) or who to add (membership), then opens that form. */
    private void pickPersonFor(final List<Individual> people, final boolean socialGroup) {
        CharSequence[] labels = new CharSequence[people.size()];
        for (int i = 0; i < people.size(); i++) {
            labels[i] = personLabel(people.get(i));
        }
        new AlertDialog.Builder(this)
                .setTitle(socialGroup ? R.string.check_pick_head : R.string.check_pick_member)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        internalSelection = true;
                        onIndividualSelected(people.get(which));
                        internalSelection = false;
                        if (socialGroup) {
                            onHousehold();
                        } else {
                            onMembership();
                        }
                    }
                }).setNegativeButton(R.string.cancel_lbl, socialGroup ? new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        checkHousehold(null); // the social group is still required
                    }
                } : null).setCancelable(!socialGroup).show();
    }

    private class CreateVisitTask extends AsyncTask<Void, Void, Void> {

    	@Override
    	protected void onPreExecute() {
    		super.onPreExecute();
    		showProgressFragment();
    	}
    	
        @Override
        protected Void doInBackground(Void... params) {
            updatable = new VisitUpdate();
        	startFilterActivity(FILTER_INDIV_VISIT);
            return null;
        }

        @Override
        protected void onPostExecute(Void result) {
        	super.onPostExecute(result);
            hideProgressFragment();
            CREATING_NEW_LOCATION = 0;
        }
    }

    public void onFinishVisit() {
        if (locationVisit.getVisit() != null && locationVisit.getVisit().getRealVisit()) {
            // Every pending pregnancy must get an outcome (or a new observation) before the visit ends.
            checkPregnancies(true, new Runnable() {
                public void run() {
                    checkHousehold(new Runnable() {
                        public void run() {
                            checkStudyForms(new Runnable() {
                                public void run() {
                                    finishVisitChecked();
                                }
                            });
                        }
                    });
                }
            });
        } else {
            finishVisitChecked();
        }
    }

    private void finishVisitChecked() {
        /* If real visit, run validation*/
    	if(locationVisit.getVisit().getRealVisit()){
    		validateVisit();
    	}
    	/* Else just finish visit since nobody's there to interview*/
    	else{
    		AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
    		alertDialogBuilder.setTitle(getString(R.string.finishVisit_title));
    		alertDialogBuilder.setMessage(getString(R.string.visitFinished_lbl));
    		alertDialogBuilder.setCancelable(false);
    		alertDialogBuilder.setPositiveButton(getString(R.string.ok_lbl),
    				new DialogInterface.OnClickListener() {
    					public void onClick(DialogInterface dialog, int which) {
    						finishVisit();
    					}
    				});
    		AlertDialog alertDialog = alertDialogBuilder.create();
    		alertDialog.show();
    	}
    }
    
    private void validateVisit(){
    	Cursor curs = null;
    	
    	if(VISIT_LEVEL.equalsIgnoreCase("location")){
    		curs = Queries.getActiveIndividualsByResidency(getContentResolver(), locationVisit.getLocation().getExtId());    		
    	}
    	else{
	    	if(locationVisit.getSocialgroup() != null)
	    		curs = Queries.getActiveIndividualsByResidencySG(getContentResolver(), locationVisit.getLocation().getExtId(), locationVisit.getSocialgroup().getExtId());
	    	else
	    		curs = Queries.getActiveIndividualsByResidency(getContentResolver(), locationVisit.getLocation().getExtId());    		
    	}
    	    	
    	final List<Individual> individualList = Converter.toIndividualList(curs);
    	int individualCount = individualList.size();
    	
    	int visitedIndividualsCount = 0;
    	    	
    	for(int i = 0 ; i < individualCount; i++){
    		Individual individual = individualList.get(i);
    		if(individual.getVisited().equalsIgnoreCase("Yes")){
    			visitedIndividualsCount++;
    		}
    	}
    	    	
    	final boolean notAllIndividualsVisited = visitedIndividualsCount < individualCount;
    	String message;
    	if(notAllIndividualsVisited){
    		message = getString(R.string.update_finish_not_all_visited_msg);
    	}
    	else{
    		message = getString(R.string.update_finish_visit_msg);
    	}
    	   		
		AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
		alertDialogBuilder.setTitle(getString(R.string.visit_lbl));
		alertDialogBuilder.setMessage(message);
		alertDialogBuilder.setOnCancelListener(this);
		alertDialogBuilder.setCancelable(true);
		alertDialogBuilder.setPositiveButton(getString(R.string.yes_lbl),
				new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						if (notAllIndividualsVisited) {
							for (Individual ind : individualList) {
								if (!ind.getVisited().equalsIgnoreCase("Yes"))
									setIndividualVisitedFlag(ind);
							}
						}
						finishVisit();
					}
				});
		alertDialogBuilder.setNegativeButton(getString(R.string.cancel_lbl),
				new DialogInterface.OnClickListener() {
			public void onClick(DialogInterface dialog, int which) {
				reloadState();
			}
		});
		AlertDialog alertDialog = alertDialogBuilder.create();
		alertDialog.show();
    }
    
    private void finishVisit(){
        invalidateOptionsMenu();
    	locationVisit = locationVisit.completeVisit();
        sf.setLocationVisit(locationVisit);
        ef.setLocationVisit(locationVisit);
        stateMachine.transitionTo("Finish Visit");
        stateMachine.transitionTo("Select Location");
        vf.onLoaderReset(null);
        vf.setListCurrentlyDisplayed(Displayed.LOCATION);
    }
    
    private void setIndividualVisitedFlag(Individual individiual){
    	IndividualVisitedUpdate update = new IndividualVisitedUpdate();
    	update.updateDatabase(getContentResolver(), individiual);
    }

    public void onHousehold() {
        showProgressFragment();
        new CreateSocialGroupTask().execute();
    }

    private class CreateSocialGroupTask extends AsyncTask<Void, Void, Void> {
        private SocialGroup sg;
        private SocialGroup orphan;

        @Override
        protected Void doInBackground(Void... params) {
            sg = locationVisit.createSocialGroup(getContentResolver());
            if (sg != null) {
            	filledForm = formFiller.fillSocialGroupForm(locationVisit, sg);
            	updatable = new HouseholdUpdate();
            } else {
                // The house's own group exists. Instead of the old "already exists" dead end,
                // offer to add the person to it (or Change HoH when its head has left).
                orphan = locationVisit.existingHouseGroup(getContentResolver());
            }
            return null;
        }

        @Override
        protected void onPostExecute(Void result) {
             hideProgressFragment();
             if (sg == null) {
                if (orphan != null) {
                    offerJoinHouseGroup(orphan);
                } else {
                    onSGexists();
                }
             } else {
                //Check if selected individual meets required age to be the Head of a SG. If not, display a msg and don't proceed.
                Individual individual = locationVisit.getSelectedIndividual();
                boolean meetsMinimumAge = individualMeetsMinimumAge(individual);
                if(meetsMinimumAge){
                	hhCreation = true;
                	loadForm(SELECTED_XFORM);
                }
                else{
                	Toast.makeText(UpdateActivity.this, getString(R.string.younger_than_required_age_for_hoh), Toast.LENGTH_LONG).show();
                }
             }
        }
    }

    /**
     * The house already has its social group on the tablet. If the group's
     * head still lives here, add the chosen person
     * as a member. If the head no longer lives here (moved out or died), use
     * the existing Change HoH form: the chosen person becomes the new head and
     * everyone living here gets a membership to them.
     */
    private void offerJoinHouseGroup(final SocialGroup group) {
        final Individual person = locationVisit.getSelectedIndividual();
        String name = group.getGroupName() == null || group.getGroupName().length() == 0
                ? group.getExtId() : group.getGroupName() + " (" + group.getExtId() + ")";

        List<Individual> rows = Converter.toIndividualList(
                Queries.getActiveIndividualsByResidency(getContentResolver(), locationVisit.getLocation().getExtId()));
        java.util.LinkedHashMap<String, Individual> residents = new java.util.LinkedHashMap<String, Individual>();
        for (Individual i : rows) {
            residents.put(i.getExtId(), i);
        }
        String head = group.getGroupHead() == null ? "" : group.getGroupHead().trim();
        if (head.length() > 0 && residents.containsKey(head)) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.socialgroup_lbl)
                    .setMessage(getString(R.string.sg_orphan_msg, name, personLabel(person)))
                    .setCancelable(false)
                    .setPositiveButton(R.string.sg_orphan_add, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface dialog, int which) {
                            hhCreation = false;
                            membershipCreation = true;
                            filledForm = formFiller.fillMembershipForm(locationVisit);
                            filledForm = formFiller.appendSocialGroup(group, filledForm);
                            updatable = new MembershipUpdate();
                            loadForm(SELECTED_XFORM);
                        }
                    })
                    .setNegativeButton(R.string.cancel_lbl, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface dialog, int which) {
                            checkHousehold(null);
                        }
                    }).show();
            return;
        }

        final List<Individual> members = new ArrayList<Individual>();
        for (Individual i : residents.values()) {
            if (!i.getExtId().equalsIgnoreCase(person.getExtId())) {
                members.add(i);
            }
        }
        String oldHead = head.length() == 0 ? "-" : head;
        new AlertDialog.Builder(this)
                .setTitle(R.string.socialgroup_lbl)
                .setMessage(getString(R.string.sg_head_gone_msg, name, oldHead, personLabel(person)))
                .setCancelable(false)
                .setPositiveButton(R.string.sg_head_gone_change, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (!individualMeetsMinimumAge(person)) {
                            Toast.makeText(UpdateActivity.this, getString(R.string.younger_than_required_age_for_hoh), Toast.LENGTH_LONG).show();
                            checkHousehold(null);
                            return;
                        }
                        startChangeHoH(group, person, members);
                    }
                })
                .setNegativeButton(R.string.cancel_lbl, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        checkHousehold(null);
                    }
                }).show();
    }

    /** Opens the Change HoH form for the house's group with the chosen new head and members. */
    private void startChangeHoH(SocialGroup group, Individual newHead, List<Individual> members) {
        locationVisit.setSocialgroup(group);
        locationVisit.getLocation().setHead(group.getGroupHead());
        hhCreation = false;
        filledForm = formFiller.fillChangeHoHForm(locationVisit, group);
        filledForm.setIndividualExtId(group.getGroupHead());
        filledForm.setIndividualA(newHead.getExtId());
        filledForm.setIndividualFirstName(newHead.getFirstName() + " " + newHead.getLastName());
        filledForm.setHouseHoldMembers(members);
        updatable = new HeadOfHouseholdUpdate();
        membershipCreation = true; // run the household check again when the form is saved
        loadForm(SELECTED_XFORM);
    }

    public void onSGexists() {
    	 AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
         alertDialogBuilder.setTitle(getString(R.string.socialgroup_lbl));
         alertDialogBuilder.setOnCancelListener(this);
         alertDialogBuilder.setMessage(getString(R.string.update_on_sgexists_msg));
         alertDialogBuilder.setCancelable(true);
         alertDialogBuilder.setPositiveButton(getString(android.R.string.ok), new DialogInterface.OnClickListener() {
	        	public void onClick(DialogInterface dialog, int which) {
	        		reloadState();
	        	}
	        });
         alertDialogBuilder.setNegativeButton(getString(R.string.cancel_lbl), new DialogInterface.OnClickListener() {
	        	public void onClick(DialogInterface dialog, int which) {
	        		reloadState();
	        	}
	        });
         AlertDialog alertDialog = alertDialogBuilder.create();
         alertDialog.show();         
    }

    private boolean membershipCreation;

    public void onMembership() {
    	hhCreation=false;
    	membershipCreation = true;
        filledForm = formFiller.fillMembershipForm(locationVisit);
        updatable = new MembershipUpdate();
        getLoaderManager().restartLoader(SOCIAL_GROUP_AT_LOCATION, null, this);
    }

    public void onRelationship() {
        filledForm = formFiller.fillRelationships(locationVisit);
        updatable = new RelationshipUpdate();
        startFilterActivity(FILTER_RELATIONSHIP);
    }
    
    public void onBaseline(){
    	//We call onMigration
    	onInMigration();
    }

    public void onInMigration() {
    	RETURNING_TO_DSS = 0;
        createInMigrationFormDialog();
    }

    private void createInMigrationFormDialog() {
        AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
        alertDialogBuilder.setTitle(getString(R.string.in_migration_lbl));
        alertDialogBuilder.setMessage(getString(R.string.update_create_inmigration_msg));
        alertDialogBuilder.setCancelable(true);
        alertDialogBuilder.setOnCancelListener(this);
        alertDialogBuilder.setPositiveButton(getString(R.string.update_create_inmigration_pos_button), new DialogInterface.OnClickListener() {
        	 public void onClick(DialogInterface dialog, int which) {
            	extInm= true;
            	startFilterActivity(FILTER_INMIGRATION);
     
            }
        });
             alertDialogBuilder.setNegativeButton(getString(R.string.update_create_inmigration_neg_button), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                confirmExternalInMigration();
            }
        });
             
             alertDialogBuilder.setNeutralButton(getString(R.string.update_create_inmigration_neutral_button), new DialogInterface.OnClickListener() {
            	 public void onClick(DialogInterface dialog, int which) {
            	 extInm= true;
            	 RETURNING_TO_DSS = 1;
            	 startFilterActivity(FILTER_INMIGRATION);
            	 }
            	 });
        AlertDialog alertDialog = alertDialogBuilder.create();
        alertDialog.show();
    }

    /**
     * External in-migration creates a brand-new person. Registering someone who
     * already exists in the study area (e.g. after an out-migration) creates a
     * duplicate, so ask the data collector to search first.
     */
    private void confirmExternalInMigration() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.external_img_confirm_title)
                .setMessage(R.string.external_img_confirm_msg)
                .setPositiveButton(R.string.external_img_search_first, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        extInm = true;
                        RETURNING_TO_DSS = 0;
                        startFilterActivity(FILTER_INMIGRATION);
                    }
                })
                .setNegativeButton(R.string.external_img_register_new, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        showProgressFragment();
                        extInm = true;
                        new CreateExternalInmigrationTask().execute();
                    }
                })
                .setNeutralButton(R.string.cancel_lbl, null)
                .show();
    }

    private class CreateExternalInmigrationTask extends AsyncTask<Void, Void, Void> {

        @Override
        protected Void doInBackground(Void... params) {
            String id = locationVisit.generateIndividualId(getContentResolver());
            filledForm = formFiller.fillExternalInmigration(locationVisit, id);
            updatable = new ExternalInMigrationUpdate();            
            return null;
        }

        @Override
        protected void onPostExecute(Void result) {
            hideProgressFragment();
            buildMotherDialog();
         }
    }

    private void selectIndividual(){
        String indExtId = filledForm.getIndividualExtId();
        if(indExtId != null && indExtId.length() > 0){
        	vf.onLoaderReset(null);
        	vf.loadFilteredIndividualById(indExtId);
        	vf.selectItemNoInList(0);
        }    	
    }
    
	private void onFinishExternalInmigration() {
        AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
        alertDialogBuilder.setTitle(getString(R.string.in_migration_lbl));
        alertDialogBuilder.setMessage(getString(R.string.update_finish_ext_inmigration_msg));
        alertDialogBuilder.setCancelable(true);
        alertDialogBuilder.setPositiveButton("Ok", null);
        AlertDialog alertDialog = alertDialogBuilder.create();
        alertDialog.show();		
        extInm= false;
	}

    private void buildMotherDialog() {
        AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
        alertDialogBuilder.setTitle(getString(R.string.mother_lbl));
        alertDialogBuilder.setMessage(getString(R.string.update_build_mother_msg));
        alertDialogBuilder.setCancelable(true);
        alertDialogBuilder.setOnCancelListener(this);
        alertDialogBuilder.setPositiveButton(getString(R.string.yes_lbl), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                startFilterActivity(FILTER_INMIGRATION_MOTHER);
            }
        });
        alertDialogBuilder.setNegativeButton(getString(R.string.no_lbl), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                filledForm.setMotherExtId("UNK");
                buildFatherDialog();
            }
        });
        AlertDialog alertDialog = alertDialogBuilder.create();
        alertDialog.show();
    }

    private void buildFatherDialog() {
        AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(this);
       alertDialogBuilder.setTitle(getString(R.string.father_lbl));
        alertDialogBuilder.setMessage(getString(R.string.update_build_father_msg));
        alertDialogBuilder.setCancelable(true);
        alertDialogBuilder.setOnCancelListener(this);
        alertDialogBuilder.setPositiveButton(getString(R.string.yes_lbl), new DialogInterface.OnClickListener() {
        	  public void onClick(DialogInterface dialog, int which) {
                startFilterActivity(FILTER_INMIGRATION_FATHER);
            }
        });
        alertDialogBuilder.setNegativeButton(getString(R.string.no_lbl), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                filledForm.setFatherExtId("UNK");
                loadForm(SELECTED_XFORM);
            }
        });
        AlertDialog alertDialog = alertDialogBuilder.create();
        alertDialog.show();
    }

    public void onOutMigration() {
        showProgressFragment();
        new CreateOutMigrationTask().execute();
    }

    private class CreateOutMigrationTask extends AsyncTask<Void, Void, Void> {

    	private SocialGroup sg;
        @Override
        protected Void doInBackground(Void... params) {
            filledForm = formFiller.fillOutMigrationForm(locationVisit);
            updatable = new OutMigrationUpdate();
            
            Individual individual = locationVisit.getSelectedIndividual();
            if(individual != null){
            	ContentResolver resolver = getContentResolver();
            	Cursor cursor = Queries.getSocialGroupsByIndividualExtId(resolver,individual.getExtId());
            	if (cursor.moveToFirst()) {
            		SocialGroup socialGroup = Converter.convertToSocialGroup(cursor);
            		this.sg = socialGroup;
            		locationVisit.getLocation().setHead(sg.getGroupHead());
            	}
            	cursor.close();
            }
            return null;
        }

        @Override
        protected void onPostExecute(Void result) {
            hideProgressFragment();
            
            if(this.sg != null){
            	if(locationVisit.getSelectedIndividual().getExtId().equalsIgnoreCase(sg.getGroupHead())){
            		Toast.makeText(UpdateActivity.this, getString(R.string.is_migrating_hoh_warning_lbl) , Toast.LENGTH_LONG).show();
            	}
            	else{
            		//Toast.makeText(UpdateActivity.this, getString(R.string.is_not_migrating_hoh_warning_lbl), Toast.LENGTH_LONG).show();
            	}
            }
    		outMigration = true;
            loadForm(SELECTED_XFORM);
        }
    }

    public void onPregnancyRegistration() {
        showProgressFragment();
        new CreatePregnancyObservationTask().execute();
    }

    private class CreatePregnancyObservationTask extends AsyncTask<Void, Void, Void> {

        @Override
        protected Void doInBackground(Void... params) {
            filledForm = formFiller.fillPregnancyRegistrationForm(locationVisit);
            updatable = new PregnancyObservationUpdate();
            return null;
        }

        @Override
        protected void onPostExecute(Void result) {
            hideProgressFragment();
            loadForm(SELECTED_XFORM);
        }
    }

    /**
     * The pregnancy outcome flow is as follows: <br />
     * 1. Prompt user for the number of live births. This indicates how many
     * child ids will be generated. <br />
     * 2. Prompt user for the father. We attempt to determine the father by
     * looking at any relationships the mother has. The user also has the option
     * of searching for the father as well. <br />
     * 3. Prompt for the social group to use. In this scenario, a search is made
     * for all memberships present at a location.
     */
    public void onPregnancyOutcome() {
        buildPregnancyLiveBirthCountDialog();
    }

    private void buildPregnancyLiveBirthCountDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(getString(R.string.update_build_pregnancy_lbr_count_msg)).setCancelable(true)
                .setItems(new String[] {"1", "2", "3", "4" }, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        showProgressFragment();
                        new PregnancyOutcomeFatherSelectionTask(which+1).execute();
                    }
                });
        builder.setOnCancelListener(this);
        builder.show();
    }

    private class PregnancyOutcomeFatherSelectionTask extends AsyncTask<Void, Void, Individual> {

        private int liveBirthCount;

        public PregnancyOutcomeFatherSelectionTask(int liveBirthCount) {
            this.liveBirthCount = liveBirthCount;
        }

        @Override
        protected Individual doInBackground(Void... params) {
            PregnancyOutcome pregOut = locationVisit.createPregnancyOutcome(getContentResolver(), liveBirthCount);
            filledForm = formFiller.fillPregnancyOutcome(locationVisit, pregOut);
            updatable = new PregnancyOutcomeUpdate();
            final Individual father = locationVisit.determinePregnancyOutcomeFather(getContentResolver());
            return father;
        }

        @Override
        protected void onPostExecute(final Individual father) {
            hideProgressFragment();

            AlertDialog.Builder alertDialogBuilder = new AlertDialog.Builder(UpdateActivity.this);
            alertDialogBuilder.setTitle(getString(R.string.update_pregoutcome_choose_father));
            alertDialogBuilder.setCancelable(true);
            alertDialogBuilder.setCancelable(true);
            alertDialogBuilder.setNegativeButton(getString(R.string.cancel_lbl), new DialogInterface.OnClickListener() {
	        	public void onClick(DialogInterface dialog, int which) {
	        		reloadState();
	        	}
	        });

            if (father != null) {
                String fatherName = father.getFullName() + " (" + father.getExtId() + ")";
                String items[] = { fatherName, getString(R.string.update_pregoutcome_search_hdss), getString(R.string.update_pregoutcome_father_not_found) };
                alertDialogBuilder.setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int choice) {
                        if (choice == 0) {
                            new CreatePregnancyOutcomeTask(father).execute();
                        } else if (choice == 1) {
                            // choose father
                            startFilterActivity(FILTER_BIRTH_FATHER);
                        } else if (choice == 2) {
                            new CreatePregnancyOutcomeTask(null).execute();
                        }
                    }
                });
            } else {
                Toast.makeText(getApplicationContext(), getString(R.string.fatherNotFound), Toast.LENGTH_LONG).show();
                String items[] = { getString(R.string.update_pregoutcome_search_hdss), getString(R.string.update_pregoutcome_not_within_hdss) };
                alertDialogBuilder.setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int choice) {
                        if (choice == 0) {
                            startFilterActivity(FILTER_BIRTH_FATHER);
                        } else if (choice == 1) {
                            new CreatePregnancyOutcomeTask(null).execute();
                        }
                    }
                });
            }

            AlertDialog alertDialog = alertDialogBuilder.create();
            alertDialog.show();
        }
    }

    private class CreatePregnancyOutcomeTask extends AsyncTask<Void, Void, Void> {

        private Individual father;

        public CreatePregnancyOutcomeTask(Individual father) {
            this.father = father;
        }

        @Override
        protected Void doInBackground(Void... params) {
            String fatherId = father == null ? "UNK" : father.getExtId();
            formFiller.appendFatherId(filledForm, fatherId);
            return null;
        }

        @Override
        protected void onPostExecute(Void result) {
            hideProgressFragment();
            loadSocialGroupsForIndividual();
        }
    }

    public void onDeath() {
        showProgressFragment();
        new CreateDeathTask().execute();
    }

    private class CreateDeathTask extends AsyncTask<Void, Void, Void> {

    	private SocialGroup sg;
    	
        @Override
        protected Void doInBackground(Void... params) {
        	ContentResolver resolver = getContentResolver();
        	Cursor cursor = Queries.getSocialGroupsByIndividualExtId(resolver,locationVisit.getSelectedIndividual().getExtId());
        	if (cursor.moveToFirst()) {
        		SocialGroup socialGroup = Converter.convertToSocialGroup(cursor);
        		this.sg = socialGroup;
        		locationVisit.getLocation().setHead(sg.getGroupHead());
        	}
            filledForm = formFiller.fillDeathForm(locationVisit, sg);
            
            updatable = new DeathUpdate();
            cursor.close();
            return null;
        }

        @Override
        protected void onPostExecute(Void result) {
        	hideProgressFragment();
        	if(this.sg != null){
        		deathCreation = true;
        		if(locationVisit.getSelectedIndividual().getExtId().equalsIgnoreCase(locationVisit.getLocation().getHead())){
	    			updatable = new DeathOfHoHUpdate();
	    	        Bundle bundle = new Bundle();
	    	        bundle.putString("sg", sg.getExtId());
	    	        bundle.putString("hohExtId", sg.getGroupHead());
	    	        UpdateActivity.this.getLoaderManager().restartLoader(INDIVIDUALS_IN_SOCIAL_GROUP_ACTIVE, bundle, UpdateActivity.this);
	    	        filledForm = formFiller.fillDeathOfHouseholdForm(locationVisit, sg);
	    		}
	    		else{
	    			loadForm(SELECTED_XFORM);
	    		}
        	}
    		else{
    			Toast.makeText(UpdateActivity.this, getString(R.string.create_membership), Toast.LENGTH_LONG).show();
    		}       
        }
    }

    private void loadSocialGroupsForIndividual() {
        showProgressFragment();
        getLoaderManager().restartLoader(SOCIAL_GROUP_FOR_INDIVIDUAL, null, this);
    }

    public void onClearIndividual() {
        locationVisit.setSelectedIndividual(null);
        stateMachine.transitionTo("Select Individual");
        invalidateOptionsMenu();
    }

    /**
     * Opens the form in {@code filledForm}. For an event about one person, first
     * looks for the same form already filled for that person on this tablet
     * and asks whether to reopen it or fill a new one, so events are not
     * recorded twice by mistake.
     */
    public void loadForm(final int requestCode) {
        if (filledForm != null && !correctionInProgress) {
            List<String[]> earlier = findEarlierForms(filledForm);
            if (!earlier.isEmpty()) {
                askReopenOrNew(earlier, requestCode);
                return;
            }
        }
        loadNewForm(requestCode);
    }

    /** Forms that are not "an event about this person": never checked for duplicates. */
    private static boolean isPersonEvent(String formName) {
        if (formName == null) {
            return false;
        }
        String f = formName.toUpperCase(java.util.Locale.US);
        return !(f.startsWith(UpdateEvent.VISIT) || f.startsWith(UpdateEvent.LOCATION)
                || f.startsWith(UpdateEvent.BASELINE) || f.endsWith("_CORRECTION"));
    }

    /** {row id, status, jrFormId, date, display name} of earlier forms of this kind for the same person. */
    private List<String[]> findEarlierForms(FilledForm form) {
        List<String[]> out = new ArrayList<String[]>();
        if (!isPersonEvent(form.getFormName())) {
            return out;
        }
        List<String> where = new ArrayList<String>();
        List<String> args = new ArrayList<String>();
        args.add(form.getFormName() + "%");
        if (form.getIndividualExtId() != null && form.getIndividualExtId().length() > 0) {
            where.add(org.openhds.mobile.forms.FormsDatabaseHelper.INSTANCE_XML + " LIKE ?");
            args.add("%<individualId>" + form.getIndividualExtId() + "</individualId>%");
        }
        if (form.getMotherExtId() != null && form.getMotherExtId().length() > 0) {
            where.add(org.openhds.mobile.forms.FormsDatabaseHelper.INSTANCE_XML + " LIKE ?");
            args.add("%<motherId>" + form.getMotherExtId() + "</motherId>%");
        }
        if (where.isEmpty() && form.getLocationId() != null && form.getLocationId().length() > 0) {
            // A form for the house itself (e.g. an extra form with no person selected).
            where.add(org.openhds.mobile.forms.FormsDatabaseHelper.INSTANCE_XML + " LIKE ?");
            args.add("%<locationId>" + form.getLocationId() + "</locationId>%");
        }
        if (where.isEmpty()) {
            return out;
        }
        Cursor c = getContentResolver().query(InstanceProviderAPI.InstanceColumns.CONTENT_URI,
                new String[] { InstanceProviderAPI.InstanceColumns._ID, InstanceProviderAPI.InstanceColumns.STATUS,
                        InstanceProviderAPI.InstanceColumns.JR_FORM_ID,
                        InstanceProviderAPI.InstanceColumns.LAST_STATUS_CHANGE_DATE,
                        InstanceProviderAPI.InstanceColumns.DISPLAY_NAME },
                InstanceProviderAPI.InstanceColumns.JR_FORM_ID + " LIKE ?"
                        + org.openhds.mobile.forms.FormLookup.excludeCorrections(
                                InstanceProviderAPI.InstanceColumns.JR_FORM_ID, form.getFormName())
                        + " AND (" + android.text.TextUtils.join(" OR ", where) + ") AND "
                        + InstanceProviderAPI.InstanceColumns.DELETED_DATE + " IS NULL",
                args.toArray(new String[args.size()]), InstanceProviderAPI.InstanceColumns._ID + " DESC");
        if (c == null) {
            return out;
        }
        try {
            while (c.moveToNext()) {
                out.add(new String[] { c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                        c.getString(4) });
            }
        } finally {
            c.close();
        }
        return out;
    }

    private String statusLabel(String status) {
        if (InstanceProviderAPI.STATUS_SUBMITTED.equals(status)) {
            return getString(R.string.earlier_form_sent);
        }
        if (InstanceProviderAPI.STATUS_INCOMPLETE.equals(status)) {
            return getString(R.string.earlier_form_draft);
        }
        return getString(R.string.earlier_form_finished);
    }

    private void askReopenOrNew(final List<String[]> earlier, final int requestCode) {
        Individual who = locationVisit.getSelectedIndividual();
        String person = who != null ? personLabel(who)
                : filledForm.getIndividualExtId() != null ? filledForm.getIndividualExtId()
                : filledForm.getMotherExtId() != null ? filledForm.getMotherExtId()
                : locationVisit.getLocation() != null
                        ? locationVisit.getLocation().getName() + " (" + locationVisit.getLocation().getExtId() + ")"
                        : filledForm.getLocationId();
        final List<CharSequence> items = new ArrayList<CharSequence>();
        java.text.DateFormat df = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,
                java.text.DateFormat.SHORT);
        for (String[] e : earlier) {
            String when = "";
            try {
                when = df.format(new java.util.Date(Long.parseLong(e[3])));
            } catch (RuntimeException ex) {
                // no date stored
            }
            items.add(getString(R.string.earlier_form_item, statusLabel(e[1]), when));
        }
        items.add(getString(R.string.earlier_form_new));
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.earlier_form_title, person))
                .setItems(items.toArray(new CharSequence[items.size()]), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == earlier.size()) {
                            confirmNewForm(requestCode);
                            return;
                        }
                        String[] e = earlier.get(which);
                        jrFormId = e[2];
                        contentUri = android.content.ContentUris.withAppendedId(
                                InstanceProviderAPI.InstanceColumns.CONTENT_URI, Long.parseLong(e[0]));
                        startActivityForResult(org.openhds.mobile.forms.FormEntryActivity
                                .editIntent(UpdateActivity.this, contentUri), requestCode);
                    }
                }).setNegativeButton(R.string.cancel_lbl, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        resetEventFlags();
                    }
                }).show();
    }

    /** A second form of the same kind for the same person is usually a mistake: ask once more. */
    private void confirmNewForm(final int requestCode) {
        new AlertDialog.Builder(this).setTitle(R.string.earlier_form_new_confirm_title)
                .setMessage(R.string.earlier_form_new_confirm)
                .setPositiveButton(R.string.earlier_form_new, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        loadNewForm(requestCode);
                    }
                }).setNegativeButton(R.string.cancel_lbl, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        resetEventFlags();
                    }
                }).show();
    }

    private void resetEventFlags() {
        updatable = null;
        deathCreation = false;
        extInm = false;
        outMigration = false;
        membershipCreation = false;
        hhCreation = false;
    }

    private void loadNewForm(final int requestCode) {
        new OdkGeneratedFormLoadTask(getBaseContext(), filledForm, new OdkFormLoadListener() {
            public void onOdkFormLoadSuccess(Uri contentUri) {
            	Cursor cursor = getCursorForFormsProvider(filledForm.getFormName());
                if (cursor.moveToFirst()) {
                    jrFormId = cursor.getString(0);
                }
                UpdateActivity.this.contentUri = contentUri;
                startActivityForResult(org.openhds.mobile.forms.FormEntryActivity.editIntent(UpdateActivity.this, contentUri), requestCode);
            }

            public void onOdkFormLoadFailure() {
                createXFormNotFoundDialog();
            }
        }).execute();
    }

    public void onHierarchy1() {
        locationVisit.clearLevelsBelow(0);
        stateMachine.transitionTo("Select Hierarchy 1");
        
    	ContentResolver resolver = getContentResolver();
    	Cursor cursor = null;
    	cursor = Queries.getHierarchysByLevel(resolver, vf.getSTART_HIERARCHY_LEVEL_NAME());
    	
    	if(cursor.getCount() == 1){
    		cursor.moveToNext();
    		LocationHierarchy currentLocationHierarchy = Converter.convertToHierarchy(cursor);
    		cursor.close();   
    		onHierarchy1Selected(currentLocationHierarchy);
    	}
    	else{
    		cursor.close();   
    		loadHierarchy1ValueData();
    		vf.onLoaderReset(null); 
    	}        
    }

    public void onHierarchy2() {
        locationVisit.clearLevelsBelow(1);
        stateMachine.transitionTo("Select Hierarchy 2");
        
    	ContentResolver resolver = getContentResolver();
    	Cursor cursor = null;
    	String parentExtId = locationVisit.getHierarchy1().getExtId();
    	cursor = Queries.getHierarchysByParent(resolver, parentExtId);
    	
    	if(cursor.getCount() == 1){
    		cursor.moveToNext();
    		LocationHierarchy currentLocationHierarchy = Converter.convertToHierarchy(cursor);
    		cursor.close();   
    		onHierarchy2Selected(currentLocationHierarchy);
    	}
    	else{
    		cursor.close();   
    		loadHierarchy2ValueData();
    		vf.onLoaderReset(null);
    	}       
    }
    
    public void onHierarchy3() {
        locationVisit.clearLevelsBelow(2);
        stateMachine.transitionTo("Select Hierarchy 3");
        
    	ContentResolver resolver = getContentResolver();
    	Cursor cursor = null;
    	String parentExtId = locationVisit.getHierarchy2().getExtId();
    	cursor = Queries.getHierarchysByParent(resolver, parentExtId);
    	
    	if(cursor.getCount() == 1){
    		cursor.moveToNext();
    		LocationHierarchy currentLocationHierarchy = Converter.convertToHierarchy(cursor);
    		cursor.close();   
    		onHierarchy3Selected(currentLocationHierarchy);
    	}
    	else{
    		cursor.close();   
    		loadHierarchy3ValueData();
    		vf.onLoaderReset(null);
    	}            
    }

    public void onHierarchy4() {
        locationVisit.clearLevelsBelow(3);
        stateMachine.transitionTo("Select Hierarchy 4");

    	ContentResolver resolver = getContentResolver();
    	Cursor cursor = null;
    	String parentExtId = locationVisit.getHierarchy3().getExtId();
    	cursor = Queries.getHierarchysByParent(resolver, parentExtId);
    	
    	if(cursor.getCount() == 1){
    		cursor.moveToNext();
    		LocationHierarchy currentLocationHierarchy = Converter.convertToHierarchy(cursor);
    		cursor.close();   
    		onHierarchy4Selected(currentLocationHierarchy);
    	}
    	else{
    		cursor.close();
    		loadHierarchy4ValueData();
    		vf.onLoaderReset(null);
    	}           
    }
    
    
	public void onHierarchy5() {
		 locationVisit.clearLevelsBelow(4);
	        stateMachine.transitionTo("Select Hierarchy 5");

	    	ContentResolver resolver = getContentResolver();
	    	Cursor cursor = null;
	    	String parentExtId = locationVisit.getHierarchy4().getExtId();
	    	cursor = Queries.getHierarchysByParent(resolver, parentExtId);
	    	
	    	if(cursor.getCount() == 1){
	    		cursor.moveToNext();
	    		LocationHierarchy currentLocationHierarchy = Converter.convertToHierarchy(cursor);
	    		cursor.close();   
	    		onHierarchy5Selected(currentLocationHierarchy);
	    	}
	    	else{
	    		cursor.close();
	    		loadHierarchy5ValueData();
	    		vf.onLoaderReset(null);
	    	}          
	}
    
	
	public void onHierarchy6() {
		 locationVisit.clearLevelsBelow(5);
	        stateMachine.transitionTo("Select Hierarchy 6");

	    	ContentResolver resolver = getContentResolver();
	    	Cursor cursor = null;
	    	String parentExtId = locationVisit.getHierarchy5().getExtId();
	    	cursor = Queries.getHierarchysByParent(resolver, parentExtId);
	    	
	    	if(cursor.getCount() == 1){
	    		cursor.moveToNext();
	    		LocationHierarchy currentLocationHierarchy = Converter.convertToHierarchy(cursor);
	    		cursor.close();   
	    		onHierarchy6Selected(currentLocationHierarchy);
	    	}
	    	else{
	    		cursor.close();
	    		loadHierarchy6ValueData();
	    		vf.onLoaderReset(null);
	    	}          		
	}

	
	public void onHierarchy7() {
		 locationVisit.clearLevelsBelow(6);
	        stateMachine.transitionTo("Select Hierarchy 7");

	    	ContentResolver resolver = getContentResolver();
	    	Cursor cursor = null;
	    	String parentExtId = locationVisit.getHierarchy6().getExtId();
	    	cursor = Queries.getHierarchysByParent(resolver, parentExtId);
	    	
	    	if(cursor.getCount() == 1){
	    		cursor.moveToNext();
	    		LocationHierarchy currentLocationHierarchy = Converter.convertToHierarchy(cursor);
	    		cursor.close();   
	    		onHierarchy7Selected(currentLocationHierarchy);
	    	}
	    	else{
	    		cursor.close();
	    		loadHierarchy7ValueData();
	    		vf.onLoaderReset(null);
	    	}          
	}

	
	public void onHierarchy8() {
		 locationVisit.clearLevelsBelow(7);
	        stateMachine.transitionTo("Select Hierarchy 8");

	    	ContentResolver resolver = getContentResolver();
	    	Cursor cursor = null;
	    	String parentExtId = locationVisit.getHierarchy7().getExtId();
	    	cursor = Queries.getHierarchysByParent(resolver, parentExtId);
	    	
	    	if(cursor.getCount() == 1){
	    		cursor.moveToNext();
	    		LocationHierarchy currentLocationHierarchy = Converter.convertToHierarchy(cursor);
	    		cursor.close();   
	    		onHierarchy8Selected(currentLocationHierarchy);
	    	}
	    	else{
	    		cursor.close();
	    		loadHierarchy8ValueData();
	    		vf.onLoaderReset(null);
	    	}          	
	}


    public void onLocation() {
        locationVisit.clearLevelsBelow(9);
        stateMachine.transitionTo("Select Location");
                
    	ContentResolver resolver = getContentResolver();
    	Cursor cursor = null;
    	if (levelNumbers==2) {
    		parentExtId = locationVisit.getHierarchy2().getExtId();
    	} else if (levelNumbers==3) {
        	parentExtId = locationVisit.getHierarchy3().getExtId(); 
    	} else if (levelNumbers==4) {
    		parentExtId = locationVisit.getHierarchy4().getExtId();
    	} else if (levelNumbers==5) {
    		parentExtId = locationVisit.getHierarchy5().getExtId();
    	} else if (levelNumbers==6) {
    		parentExtId = locationVisit.getHierarchy6().getExtId();
    	} else if (levelNumbers==7) {
    		parentExtId = locationVisit.getHierarchy7().getExtId();
    	} else if (levelNumbers==8) {
    		parentExtId = locationVisit.getHierarchy8().getExtId();
    	}
    	cursor = Queries.getLocationsByHierachy(resolver, parentExtId);
    	
    	if(cursor.getCount() == 1){
    		cursor.moveToNext();
    		Location location = Converter.convertToLocation(cursor);
    		onLocationSelected(location);
    	}
    	else{
    		loadLocationValueData();
    	}
    	cursor.close();
    }

    public void onRound() {
        locationVisit.clearLevelsBelow(8);
        stateMachine.transitionTo("Select Round");        
    	ContentResolver resolver = getContentResolver();
    	Cursor cursor = null;
        cursor = Queries.allRounds(resolver);
        int rows = cursor.getCount();       
        if(rows > 0){        
        	int highestRoundNumber = -1;
        	Round latestRound = null;
        	while(cursor.moveToNext()){
        		Round currentRound = Converter.convertToRound(cursor);
        		String roundNumberString = currentRound.getRoundNumber();
        		try{
        			int currentRoundNumber = Integer.parseInt(roundNumberString);
        			if(currentRoundNumber > highestRoundNumber){
        				latestRound = currentRound;
        				highestRoundNumber = currentRoundNumber;
        			}
        		}
        		catch(NumberFormatException nfe){}
        	}   
        	
    		if(highestRoundNumber == 0){
    			Toast.makeText(this, getString(R.string.round_number_found_lbl), Toast.LENGTH_LONG).show();
    		}
    		else if(highestRoundNumber > 0){
    			onRoundSelected(latestRound);
    		}
    		else{
    			Toast.makeText(this, getString(R.string.couldnt_parse_roundnr_lbl), Toast.LENGTH_LONG).show();
    		}
        }
        else{
        	Toast.makeText(this, getString(R.string.no_round_info_found_lbl), Toast.LENGTH_LONG).show();
        }
                
        vf.onLoaderReset(null);
        cursor.close();          
    }

    public void onIndividual() {
        locationVisit.clearLevelsBelow(10);
        loadIndividualValueData();
    }

    public void onHierarchy1Selected(LocationHierarchy hierarchy) {
        locationVisit.setHierarchy1(hierarchy);
        stateMachine.transitionTo("Select Hierarchy 2");
        updateButtons(0);
        onHierarchy2();
    }

    /** On phone layouts the list below the columns can be collapsed; tablets ignore this. */
    public void showListArea(boolean show) {
        View list = findViewById(R.id.middle_col);
        if (list == null || !"collapsible".equals(list.getTag())) {
            return;
        }
        list.setVisibility(show ? View.VISIBLE : View.GONE);
        View divider = findViewById(R.id.middle_col_divider);
        if (divider != null) {
            divider.setVisibility(show ? View.VISIBLE : View.GONE);
        }
    }

    private void registerTransitions() {
        sf.registerTransitions(stateMachine);
        ef.registerTransitions(stateMachine);
        // Menu items (Extra forms, Correct data) depend on the visit state.
        for (String state : stateSequence) {
            stateMachine.registerListener(state, new StateMachine.StateListener() {
                public void onEnterState() {
                    invalidateOptionsMenu();
                    // Phones: the list area opens when a list is loaded and closes at the next step.
                    showListArea(false);
                }

                public void onExitState() {
                }
            });
        }
    }

    public void onHierarchy2Selected(LocationHierarchy subregion) {
        locationVisit.setHierarchy2(subregion);
        stateMachine.transitionTo("Select Hierarchy 3");
        updateButtons(1);
        if (levelNumbers==2) {
        	stateMachine.transitionTo("Select Round");
        	onRound();	
        } else {
            stateMachine.transitionTo("Select Hierarchy 3");
        	onHierarchy3();
        }   
    }
    
    public void onHierarchy3Selected(LocationHierarchy hierarchy) {
        locationVisit.setHierarchy3(hierarchy);
        stateMachine.transitionTo("Select Hierarchy 4");
        updateButtons(2);
        if (levelNumbers==3) {
        	stateMachine.transitionTo("Select Round");
        	onRound();	
        } else {
            stateMachine.transitionTo("Select Hierarchy 4");
        	onHierarchy4();
        }   
    }
    
    public void onHierarchy4Selected(LocationHierarchy village) {
        locationVisit.setHierarchy4(village);
        updateButtons(3);
        if (levelNumbers==4) {
        	stateMachine.transitionTo("Select Round");
        	onRound();	
        } else {
            stateMachine.transitionTo("Select Hierarchy 5");
        	onHierarchy5();
        }
    }
        
	public void onHierarchy5Selected(LocationHierarchy hierarchy5) {
        locationVisit.setHierarchy5(hierarchy5);
        updateButtons(4);
        if (levelNumbers==5) {
        	stateMachine.transitionTo("Select Round");   	
        	onRound();	
        } else {
        	stateMachine.transitionTo("Select Hierarchy 6");
        	onHierarchy6();
        }
	}
	
	public void onHierarchy6Selected(LocationHierarchy hierarchy6) {
        locationVisit.setHierarchy6(hierarchy6);
        updateButtons(5);
        if (levelNumbers==6) {
        	stateMachine.transitionTo("Select Round"); 
        	onRound();	
        } else {
        	stateMachine.transitionTo("Select Hierarchy 7");
        	onHierarchy7();
        }		
	}
	
	public void onHierarchy7Selected(LocationHierarchy hierarchy7) {
        locationVisit.setHierarchy7(hierarchy7);
        updateButtons(6);
        if (levelNumbers==7) {
        	stateMachine.transitionTo("Select Round"); 
        	onRound();	
        } else {
        	stateMachine.transitionTo("Select Hierarchy 8");
        	onHierarchy8();
        }		
	}
		
	public void onHierarchy8Selected(LocationHierarchy hierarchy8) {
	     locationVisit.setHierarchy8(hierarchy8);
        	onRound();	
	}
        
    private void updateButtons(int level){
    }

    public void onRoundSelected(Round round) {
        locationVisit.setRound(round);
        stateMachine.transitionTo("Select Location");
    }

    public void onLocationSelected(Location location) {
        locationVisit.setLocation(location);
        stateMachine.transitionTo("Create Visit");
        invalidateOptionsMenu();
        remindForHouse();
    }

    /** True while the app itself picks a person (household check, mother), not the data collector's tap. */
    private boolean internalSelection;

    public void onIndividualSelected(Individual individual) {
        locationVisit.setSelectedIndividual(individual);
        stateMachine.transitionTo("Select Event");
        invalidateOptionsMenu();
        invalidateOptionsMenu();
        if (!internalSelection) {
            offerMembershipIfMissing(individual);
        }
    }

    /** A resident with no membership in this house's social group: offer to record it now. */
    private void offerMembershipIfMissing(final Individual individual) {
        if (locationVisit.getLocation() == null || locationVisit.getVisit() == null || individual == null) {
            return;
        }
        Cursor sgc = getContentResolver().query(OpenHDS.SocialGroups.CONTENT_LOCATION_ID_URI_BASE.buildUpon()
                .appendPath(locationVisit.getLocation().getExtId()).build(), null, null, null, null);
        boolean houseHasGroup = sgc != null && sgc.getCount() > 0;
        if (sgc != null) sgc.close();
        if (!houseHasGroup) {
            return;
        }
        Cursor c = Queries.getSocialGroupsByIndividualExtId(getContentResolver(), individual.getExtId());
        boolean member = c != null && c.getCount() > 0;
        if (c != null) c.close();
        if (member) {
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.check_title)
                .setMessage(getString(R.string.member_missing_msg, personLabel(individual)))
                .setPositiveButton(R.string.check_add_membership, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        onMembership();
                    }
                }).setNegativeButton(R.string.check_later, null).show();
    }

    public Loader<Cursor> onCreateLoader(int id, Bundle args) {	
    	
    	showLoadingDialog();
    	
        Uri uri = null;
        switch (id) {
	        case SOCIAL_GROUP_AT_LOCATION:
	        case SOCIAL_GROUP_FOR_EXT_INMIGRATION:
	        {
	            // The households a person here can join: groups that people living here belong
	            // to, groups headed by someone living here (a household just created, or a head
	            // just changed), and the house's own groups (ID starts with the location ID).
	            // Newest first, so a household created in this visit is at the top.
	            String loc = locationVisit.getLocation().getExtId();
	            String residents = "SELECT " + OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID + " FROM "
	                    + OpenHDS.Individuals.TABLE_NAME + " WHERE " + OpenHDS.Individuals.COLUMN_INDIVIDUAL_RESIDENCE
	                    + " = ? AND " + OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE + " = 'NA'";
	            String where = OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID + " IN (SELECT "
	                    + OpenHDS.IndividualGroups.COLUMN_SOCIALGROUPUUID + " FROM " + OpenHDS.IndividualGroups.TABLE_NAME
	                    + " WHERE " + OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID + " IN (" + residents + "))"
	                    + " OR " + OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_GROUPHEAD + " IN (" + residents + ")"
	                    + " OR " + OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID + " LIKE ?";
	            return new CursorLoader(this, OpenHDS.SocialGroups.CONTENT_ID_URI_BASE, null, where,
	                    new String[] { loc, loc, loc + "%" }, OpenHDS.SocialGroups._ID + " DESC");
	        }
	        case SOCIAL_GROUP_FOR_INDIVIDUAL:
	            uri = OpenHDS.SocialGroups.CONTENT_INDIVIDUAL_ID_URI_BASE.buildUpon()
	                    .appendPath(locationVisit.getSelectedIndividual().getExtId()).build();
	            break;
	        case INDIVIDUALS_IN_SOCIAL_GROUP:
	        {
	        	String sg = args.getString("sg");
	        	String hohExtId = args.getString("hohExtId");
	            uri = OpenHDS.IndividualGroups.CONTENT_ID_URI_BASE;
	            String where = "((" + OpenHDS.IndividualGroups.COLUMN_SOCIALGROUPUUID + " = ? ) AND (" + OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID + " != ? ))";
	            String[] criteria = new String[] { sg, hohExtId };
	            return new CursorLoader(this, uri, null, where, criteria, null);
	        }
	        case INDIVIDUALS_IN_SOCIAL_GROUP_ACTIVE:
	        {	        	
	        	Cursor cursor = Queries.getSocialGroupsByIndividualExtId(getContentResolver(), locationVisit.getSelectedIndividual().getExtId());	        	
	        	if(cursor.moveToNext()){	        	
	        		int columnIndex = cursor.getColumnIndex("_id");
	        		int extIdIndex = cursor.getColumnIndex("extId");
	        		if(columnIndex > -1  && extIdIndex > -1) {
	        			String extId = cursor.getString(extIdIndex);
	        			cursor.close();
	        			
	        			uri = OpenHDS.Individuals.CONTENT_SG_ACTIVE_URI_BASE.buildUpon().appendPath(extId).build();
	        			String where = "s." + OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID + " != ?";
	    	            String[] criteria = new String[] { locationVisit.getSelectedIndividual().getExtId() };	    	            
	    	            return new CursorLoader(this, uri, null, where, criteria, null);
	        		}
	        	}       	
	        }
        }

        return new CursorLoader(this, uri, null, null, null, null);
    }

    public void onLoadFinished(Loader<Cursor> loader, Cursor cursor) {      
    	
    	hideProgressFragment();
    	
    	restoreState();
    	
    	dismissLoadingDialog();
    	    	
        if(loader.getId() == -1 ) return;
        
        if (cursor.getCount() == 1 && loader.getId() == SOCIAL_GROUP_FOR_INDIVIDUAL) {
            cursor.moveToFirst();
            appendSocialGroupFromCursor(cursor);
            return;
        } else if(loader.getId() == SOCIAL_GROUP_AT_LOCATION){
        	handleSocialGroup(loader, cursor);
        }
        
        else if(loader.getId() == INDIVIDUALS_IN_SOCIAL_GROUP_ACTIVE){  
        	List<Individual> uniqueIndividuals = new ArrayList<Individual>();
        	
	        if(cursor.moveToNext()){
		        List<String> uniqueExtIds = new ArrayList<String>();     
		        List<Individual> uniqueIndividualsOverMinimumAge = new ArrayList<Individual>();
		        
		        
	        	while(!cursor.isAfterLast()){
	        		String individualExtId = cursor.getString(cursor.getColumnIndex(OpenHDS.IndividualGroups.COLUMN_INDIVIDUALUUID));
	        		
					if(!uniqueExtIds.contains(individualExtId)){
						uniqueExtIds.add(individualExtId);
		        		Cursor individualCursor = Queries.getIndividualByExtId(this.getContentResolver(), individualExtId);
		        		if(individualCursor.moveToNext()){
	        				Individual individual = Converter.convertToIndividual(individualCursor);
	        				if(individual != null && individualMeetsMinimumAge(individual)){
	        					uniqueIndividualsOverMinimumAge.add(individual);
	        				}
	        				if(individual != null){
	        					uniqueIndividuals.add(individual);
	        				}
		        		}
		        		individualCursor.close();		        		
					}
	        		cursor.moveToNext();
	        	}
	        	   	
	        	final List<Individual> list = uniqueIndividualsOverMinimumAge; 
	        	final List<Individual> list2 = uniqueIndividuals;
        		@SuppressWarnings({ "unchecked", "rawtypes" })
				ArrayAdapter adapter = new ArrayAdapter(this, android.R.layout.simple_list_item_2, android.R.id.text1, list) {
        			@Override
      			  	public View getView(int position, View convertView, android.view.ViewGroup parent) {
        				View view = super.getView(position, convertView, parent);
        				TextView text1 = (TextView) view.findViewById(android.R.id.text1);
        				TextView text2 = (TextView) view.findViewById(android.R.id.text2);

        				text1.setTextColor(Color.BLACK);
        				text1.setText(list.get(position).getFirstName() + " " +list.get(position).getLastName());
        				text2.setText("(" + list.get(position).getExtId() + ")");
        				return view;
      			  	}
      			};
    	        AlertDialog.Builder builder = new AlertDialog.Builder(this);
    	        builder.setTitle(getString(R.string.pls_select_new_hoh_lbl));
    	        builder.setAdapter(adapter, new DialogInterface.OnClickListener() {
    	            public void onClick(DialogInterface dialog, int which) {
    	            	ListView lw = ((AlertDialog)dialog).getListView();    	            	
    	            	Object checkedItem = lw.getItemAtPosition(which);
    	            	
    	            	Individual newHoh = null;
    	            	List<Individual> members = new ArrayList<Individual>();
    	            	
    	            	if(checkedItem instanceof Individual){
    	            		newHoh = (Individual)checkedItem;
    	            	}
    	            	
    	            	//Remove selected individual from list
    	            	Individual selectedIndividual = null;
    	            	for(Individual ind : list2){
    	            		if(newHoh != null && newHoh.getExtId().equalsIgnoreCase(ind.getExtId())){
    	            			selectedIndividual = ind;
    	            		}
    	            	}
    	            	if(selectedIndividual != null){
    	            		list2.remove(selectedIndividual);
    	            		members = list2;
    	            	}
    	            	
	            		selectedNewHoh(newHoh, members);
    	            }
    	        });
    	        builder.setNegativeButton(getString(R.string.cancel_lbl), new DialogInterface.OnClickListener() {
    	        	public void onClick(DialogInterface dialog, int which) {
    	        		deathCreation = false;
    	        	}
    	        });
    	        AlertDialog dlg = builder.create();
    	        dlg.show();      
	        }
	        else{    	        
            	ContentResolver resolver = getContentResolver();
            	Cursor c_cursor = Queries.getSocialGroupsByIndividualExtId(resolver,locationVisit.getSelectedIndividual().getExtId());
            	SocialGroup socialGroup = null;
            	if (c_cursor.moveToFirst()) {
            		socialGroup = Converter.convertToSocialGroup(c_cursor);
            		locationVisit.getLocation().setHead(socialGroup.getGroupHead());
            	}
            	
                filledForm = formFiller.fillDeathForm(locationVisit, socialGroup);    
                updatable = new DeathUpdate();
                c_cursor.close();
                
                loadForm(SELECTED_XFORM);
	        }
	        cursor.close();
	        getLoaderManager().destroyLoader(loader.getId());
        }
        else{
	        AlertDialog.Builder builder = new AlertDialog.Builder(this);
	        builder.setTitle(getString(R.string.update_load_finished_select_hh_msg));
	        SimpleCursorAdapter adapter = new SimpleCursorAdapter(this, android.R.layout.simple_list_item_2, cursor,
	                new String[] { OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_GROUPNAME,
	                        OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID }, new int[] { android.R.id.text1,
	                        android.R.id.text2 }, 0);
	        builder.setAdapter(adapter, new DialogInterface.OnClickListener() {
	
	            public void onClick(DialogInterface dialog, int which) {
	                Cursor cursor = (Cursor) householdDialog.getListView().getItemAtPosition(which);
	                appendSocialGroupFromCursor(cursor);
	            }
	        });
	        builder.setNegativeButton(getString(R.string.cancel_lbl), null);
	        householdDialog = builder.create();
	        householdDialog.show();
        }
    }
    
    private boolean individualMeetsMinimumAge(Individual indiv) {
        try {
            DateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
            Date dob = formatter.parse(indiv.getDob());
            Calendar cal = Calendar.getInstance();
            cal.setTime(dob);
            if ((new GregorianCalendar().get(Calendar.YEAR) - cal.get(Calendar.YEAR)) > MINIMUM_HOUSEHOLD_AGE) {
                return true;
            }
        } catch (Exception e) {
            // no dob or malformed
            return true;
        }

        return false;
    }    
    
    private void selectedNewHoh(final Individual newHoh, final List<Individual> members){
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(getString(R.string.update_load_finished_select_hh_msg));
        if(newHoh != null){
        	builder.setMessage(getString(R.string.selected_new_hoh_lbl)  + " " + newHoh.getFirstName() + " " + newHoh.getLastName() +  " (" + getString(R.string.with_extid_lbl)  + " " + newHoh.getExtId() + ")");
        }
        builder.setNegativeButton(getString(R.string.cancel_lbl), new DialogInterface.OnClickListener() {
        	public void onClick(DialogInterface dialog, int id) {
        		if(deathCreation){ //We are in Death of HoH mode
        			deathCreation = false;
        		}
        		else{ //We are in Change HoH mode
        			stateMachine.transitionTo(UpdateActivity.SELECT_INDIVIDUAL);
        		}
        	}
        });
        builder.setPositiveButton(R.string.continue_lbl, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int id) {
            	filledForm.setIndividualA(newHoh.getExtId());
            	filledForm.setHouseHoldMembers(members);
            	if(!deathCreation){ //We are in Change HoH mode
            		inChangeHoH = true;
            	}
            	loadForm(SELECTED_XFORM);
            }
        });
        householdDialog = builder.create();
        householdDialog.show();  
    }

    private void appendSocialGroupFromCursor(Cursor cursor) {
        SocialGroup sg = Converter.convertToSocialGroup(cursor);
        filledForm = formFiller.appendSocialGroup(sg, filledForm);
        loadForm(SELECTED_XFORM);
    }

    public void onLoaderReset(Loader<Cursor> arg0) {
    	if (householdDialog!=null){ 
    		householdDialog.dismiss();
    		householdDialog = null;
    	}
    }

	public void onFilterLocation() {
		startFilterLocActivity(FILTER_LOCATION);	
		
	}
    private Cursor getCursorForFormsProvider(String name) {
        return org.openhds.mobile.forms.FormLookup.find(getContentResolver(), name);
    }

	public void handleResult(Entity entity) {
		if(entity == Entity.INDIVIDUAL){
			vf.selectItemNoInList(0);
		}
	}

	 private void handleSocialGroup(Loader<Cursor> loader, Cursor cursor){	
	    	AlertDialog.Builder builder = new AlertDialog.Builder(this);
	    	
	    	if(cursor.getCount() > 0){
	    		builder.setTitle(getString(R.string.select_household_lbl));
	        	SimpleCursorAdapter adapter = new SimpleCursorAdapter(this, android.R.layout.simple_list_item_2, cursor,
	        			new String[] { OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_GROUPNAME,
	        			OpenHDS.SocialGroups.COLUMN_SOCIALGROUP_EXTID }, new int[] { android.R.id.text1,
	        			android.R.id.text2 }, 0 )
	        			{
	        			    @Override
	        			    public View getView(int position, View convertView, ViewGroup parent)
	        			    {
	        			        final View row = super.getView(position, convertView, parent);
	        			        TextView text1 = (TextView) row.findViewById(android.R.id.text1);
	              			    TextView text2 = (TextView) row.findViewById(android.R.id.text2);
	              			  
	              			    text1.setTextColor(Color.BLACK);
	              			    text2.setTextColor(Color.BLACK);
	        			        if (position % 2 == 0)
	        			            row.setBackgroundResource(android.R.color.darker_gray);
	        			        else
	        			            row.setBackgroundResource(android.R.color.background_light);
	        			        return row;
	        			    }
	        			};
	        		
	        	builder.setAdapter(adapter, new DialogInterface.OnClickListener() {
	        			public void onClick(DialogInterface dialog, int which) {
	        				Cursor cursor = (Cursor) householdDialog.getListView().getItemAtPosition(which);
	        				appendSocialGroupFromCursor(cursor);
	        			}
	        	});     		
	    	}
	    	else{
	    		builder.setTitle(getString(R.string.select_household_lbl));
	    		builder.setMessage(getString(R.string.search_for_household_lbl));
	    	}
	    	
	    	builder.setNegativeButton(getString(R.string.cancel_lbl),new DialogInterface.OnClickListener() {
				public void onClick(DialogInterface dialog,int id) {
					// if this button is clicked, just close
					// the dialog box and do nothing
					dialog.cancel();
				}
			});   	
	    	builder.setPositiveButton(getString(R.string.create_lbl), new DialogInterface.OnClickListener() {
				public void onClick(DialogInterface dialog,int id) {
					onHousehold();
				}
			});           	
			builder.setNeutralButton(getString(R.string.search_lbl), new DialogInterface.OnClickListener() {
				public void onClick(DialogInterface dialog,int id) {
					searchSocialGroup();
				}
			});           	
	        householdDialog = builder.create();
	        householdDialog.show();    	
	    }
	 
	    private void searchSocialGroup(){ 	
	    	startFilterActivity(FILTER_SOCIALGROUP);
	    }
	    
		public void onChangeHouseholdHead() {
			if(locationVisit.getSocialgroup() != null){
				showProgressFragment();
				new CreateChangeHoHTask().execute();
			}
			else{
				Toast.makeText(this, "No Household defined", Toast.LENGTH_LONG).show();
				reloadState();
			}
		}
		
		private class CreateChangeHoHTask extends AsyncTask<Void, Void, Boolean> {
	    	private SocialGroup sg;
	    	
			@Override
			protected Boolean doInBackground(Void... arg0) {				
				boolean foundHoH = false;
	        	Cursor cursor = Queries.getSocialGroupByName(getContentResolver(), locationVisit.getSocialgroup().getGroupName());
	        	if (cursor.moveToFirst()) {
	        		SocialGroup socialGroup = Converter.convertToSocialGroup(cursor);
	        		this.sg = socialGroup;
	        		if(sg != null && sg.getGroupHead().trim().length() > 0 && locationVisit.getLocation() != null){
	        			String hohextId = sg.getGroupHead();
	        			locationVisit.getLocation().setHead(hohextId);
	    	            filledForm = formFiller.fillChangeHoHForm(locationVisit, sg);
	    	            filledForm.setIndividualExtId(hohextId);
	    	            updatable = new HeadOfHouseholdUpdate();
	    	            foundHoH = true;
	        		}
	        	}   
	            cursor.close();
				return foundHoH;
			}
			
			@Override
			protected void onPostExecute(Boolean result) {
				hideProgressFragment();				
				if(result){
	    			changeHoH(sg);
				}
				else{
					Toast.makeText(UpdateActivity.this, getString(R.string.no_hoh_found), Toast.LENGTH_LONG).show();
				}
			}
		}
		
		private void changeHoH(SocialGroup sg){  
        	Cursor cursor = Queries.getActiveIndividualsByResidency(getContentResolver(), locationVisit.getLocation().getExtId());
        	List<Individual> allIndividuals = Converter.toIndividualList(cursor);
	        List<Individual> individualsEligible = new ArrayList<Individual>();
	        List<Individual> individualsActive = new ArrayList<Individual>();
	        
        	for(Individual individual : allIndividuals){
        		if(individual != null){      					
        			//Dont add the current head of household
        			if(individual.getExtId().equalsIgnoreCase(sg.getGroupHead())){
        				individualsActive.add(individual); // Active
        				String info = individual.getFirstName() + " " + individual.getLastName() + " (" + individual.getExtId() + ")";
                    	Toast.makeText(UpdateActivity.this, getString(R.string.current_hoh)+ info, Toast.LENGTH_LONG).show();
        				continue;
        			}
        			        			
        			if(!"DTH".equals(individual.getEndType()) || !"OMG".equals(individual.getEndType())){ //These should never be the case, since we load only Active individuals
        				individualsActive.add(individual);
        				if(individualMeetsMinimumAge(individual)){
        					individualsEligible.add(individual);
        				}
        			}
        		}	
        		cursor.moveToNext();
        	}     	   	
        	cursor.close();
        	
        	if(individualsEligible.size() == 0){
        		Toast.makeText(this, "No valid successor found!", Toast.LENGTH_LONG).show();
        		reloadState();
        		return;
        	}
        	       	
        	final List<Individual> list = individualsEligible; 
        	final List<Individual> list2 = individualsActive; 
    		@SuppressWarnings({ "unchecked", "rawtypes" })
			ArrayAdapter adapter = new ArrayAdapter(this, android.R.layout.simple_list_item_2, android.R.id.text1, list) {
    			@Override
  			  	public View getView(int position, View convertView, android.view.ViewGroup parent) {
    				View view = super.getView(position, convertView, parent);
    				TextView text1 = (TextView) view.findViewById(android.R.id.text1);
    				TextView text2 = (TextView) view.findViewById(android.R.id.text2);

    				Individual ind = list.get(position);
    				text1.setTextColor(Color.BLACK);
    				text1.setText(ind.getFirstName() + " " + ind.getLastName());
    				text2.setText("(" + ind.getExtId() + ")");
    				return view;
  			  	}
  			};
  			  		    
	        AlertDialog.Builder builder = new AlertDialog.Builder(this);
	        builder.setOnCancelListener(this);
	        builder.setTitle(getString(R.string.change_household_head_select_lbl) + " (" + sg.getGroupHead() + ")");
	        builder.setAdapter(adapter, new DialogInterface.OnClickListener() {
	        	public void onClick(DialogInterface dialog, int which) {
	        		ListView lw = ((AlertDialog)dialog).getListView();    	            	
	            	Object checkedItem = lw.getItemAtPosition(which);
	            	       		            	
	            	if(checkedItem instanceof Individual){
	            		//Remove selected new HoH from members list
	            		Individual newHoH = (Individual)checkedItem;
		            	list2.remove(newHoH); 	
		                //Set new HoH in form
		                filledForm.setIndividualA(newHoH.getExtId());
		                filledForm.setIndividualFirstName(newHoH.getFirstName() + " " + newHoH.getLastName());                
		            	selectedNewHoh(newHoH, list2);
	            	}	            	
	            }
	        });
	        builder.setNegativeButton(getString(R.string.cancel_lbl), new DialogInterface.OnClickListener() {
	        	public void onClick(DialogInterface dialog, int which) {
	        		stateMachine.transitionTo(UpdateActivity.SELECT_INDIVIDUAL);
	        	}
	        });
	        AlertDialog dlg = builder.create();
	        dlg.show();  
	    }

		//Dialog cancelled by pressing the back button, refresh state
		public void onCancel(DialogInterface arg0) {
			reloadState();
		}
		
		private void reloadState(){
			stateMachine.transitionTo(stateMachine.getState());
		}
}
