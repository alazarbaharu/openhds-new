package org.openhds.mobile.activity;

import static org.openhds.mobile.utilities.ConfigUtils.getPreferenceString;
import static org.openhds.mobile.utilities.ConfigUtils.getResourceString;
import static org.openhds.mobile.utilities.LayoutUtils.makeNewGenericButton;
import static org.openhds.mobile.utilities.UrlUtils.buildServerUrl;

import java.util.Map;

import org.openhds.mobile.OpenHDS;
import org.openhds.mobile.R;
import org.openhds.mobile.database.queries.Converter;
import org.openhds.mobile.database.queries.Queries;
import org.openhds.mobile.fragment.LoginPreferenceFragment;
import org.openhds.mobile.model.Settings;
import org.openhds.mobile.provider.OpenHDSProvider;
import org.openhds.mobile.task.HttpTask.RequestContext;
import org.openhds.mobile.task.SyncEntitiesTask;
import org.openhds.mobile.task.SyncFieldworkersTask;
import org.openhds.mobile.task.SyncFormsTask;
import org.openhds.mobile.utilities.SyncDatabaseHelper;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentProvider;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.Html;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

public class SupervisorMainActivity extends Activity implements OnClickListener, SharedPreferences.OnSharedPreferenceChangeListener {

	@Override
	protected void attachBaseContext(android.content.Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}


	private FrameLayout prefContainer;
	private LinearLayout supervisorOptionsList;
	private SyncDatabaseHelper syncDatabaseHelper;
	private TextView lastSyncedDatabase;
	private TextView lastSyncedFieldWorkers;
	private TextView lastSyncedExtraForms;
	private static final String completeColor = "#9ACD32";
	private static final String incompleteColor = "#FF4500";

	@Override
	public void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.supervisor_main);
		if (savedInstanceState == null) {
			org.openhds.mobile.utilities.AppLock.afterLogin(this, null);
		}

		prefContainer = (FrameLayout) findViewById(R.id.login_pref_container);
		supervisorOptionsList = (LinearLayout) findViewById(R.id.supervisor_activity_options);
		syncDatabaseHelper = new SyncDatabaseHelper(this);
		
		makeNewGenericButton(this,
				getResourceString(this, R.string.sync_database_description),
				getResourceString(this, R.string.sync_database_name),
				getResourceString(this, R.string.sync_database_name), this,
				supervisorOptionsList);
		
        // add text view to display last settings sync time
        lastSyncedDatabase = new TextView(this);
        supervisorOptionsList.addView(lastSyncedDatabase);		

		makeNewGenericButton(
				this,
				getResourceString(this, R.string.sync_field_worker_description),
				getResourceString(this, R.string.sync_field_worker_name),
				getResourceString(this, R.string.sync_field_worker_name), this,
				supervisorOptionsList);	
		
        // add text view to display last settings sync time
		lastSyncedFieldWorkers = new TextView(this);
        supervisorOptionsList.addView(lastSyncedFieldWorkers);			
		
		makeNewGenericButton(
				this,
				getResourceString(this, R.string.download_extraform_button),
				getResourceString(this, R.string.sync_extraforms),
				getResourceString(this, R.string.sync_extraforms), this,
				supervisorOptionsList);	
		
        // add text view to display last settings sync time
		lastSyncedExtraForms = new TextView(this);
        supervisorOptionsList.addView(lastSyncedExtraForms);		
        final int syncEnd = supervisorOptionsList.getChildCount();
        
        // In-app forms: send finished forms / get forms from the form server (replaces ODK Collect)
        makeNewGenericButton(this,
                getString(R.string.send_forms_description),
                getString(R.string.send_forms_name),
                "btnSendForms", this, supervisorOptionsList);
        pendingFormsText = new TextView(this);
        supervisorOptionsList.addView(pendingFormsText);

        makeNewGenericButton(this,
                getString(R.string.get_forms_description),
                getString(R.string.get_forms_name),
                "btnGetForms", this, supervisorOptionsList);
        final int formsEnd = supervisorOptionsList.getChildCount();

        //Button to open statistics view        
        makeNewGenericButton(
				this,
				getResourceString(this, R.string.sync_stats_button),
				getResourceString(this, R.string.sync_stats),
				"btnStats", this,
				supervisorOptionsList);	

        // Set up this tablet (or another one) from a settings QR code
        makeNewGenericButton(this, getString(R.string.qr_scan_summary), getString(R.string.qr_scan_title),
                "btnQrScan", this, supervisorOptionsList);
        makeNewGenericButton(this, getString(R.string.qr_show_summary), getString(R.string.qr_show_title),
                "btnQrConfig", this, supervisorOptionsList);
        makeNewGenericButton(this, getString(R.string.bc_summary), getString(R.string.bc_title),
                "btnBackchecks", this, supervisorOptionsList);
        makeNewGenericButton(this, getString(R.string.dashboard_summary), getString(R.string.dashboard_title),
                "btnDashboard", this, supervisorOptionsList);
        makeNewGenericButton(this, getString(R.string.transfer_summary), getString(R.string.transfer_title),
                "btnTransfer", this, supervisorOptionsList);
        makeNewGenericButton(this, getString(R.string.backup_summary), getString(R.string.backup_title),
                "btnBackups", this, supervisorOptionsList);

        // Tabs: Sync | Forms | Tools
        final int total = supervisorOptionsList.getChildCount();
        final org.openhds.mobile.utilities.TabStrip tabs = new org.openhds.mobile.utilities.TabStrip(this);
        tabs.addTab(getString(R.string.supervisor_tab_sync), R.drawable.ic_sync_teal);
        tabs.addTab(getString(R.string.supervisor_tab_forms), R.drawable.ic_form_teal);
        tabs.addTab(getString(R.string.supervisor_tab_tools), R.drawable.ic_tune_teal);
        final int[][] ranges = { { 0, syncEnd }, { syncEnd, formsEnd }, { formsEnd, total } };
        tabs.setListener(new org.openhds.mobile.utilities.TabStrip.Listener() {
            public void onTabSelected(int index) {
                for (int i = 0; i < total; i++) {
                    boolean show = i >= ranges[index][0] && i < ranges[index][1];
                    supervisorOptionsList.getChildAt(i + 1).setVisibility(show ? android.view.View.VISIBLE
                            : android.view.View.GONE);
                }
                supervisorTab = index;
            }
        });
        supervisorOptionsList.addView(tabs, 0);
        if (savedInstanceState != null) {
            supervisorTab = savedInstanceState.getInt("supervisorTab", 0);
        }
        tabs.select(supervisorTab, true);

		if (null != savedInstanceState) {
			return;
		}

		getFragmentManager().beginTransaction()
				.add(R.id.login_pref_container, new LoginPreferenceFragment())
				.commit();

	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		MenuInflater inflater = getMenuInflater();
		inflater.inflate(R.menu.login_menu, menu);
		return super.onCreateOptionsMenu(menu);
	}

	/**
	 * Defining what happens when a main menu item is selected
	 */
	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		boolean isShowingPreferences = View.VISIBLE == prefContainer
				.getVisibility();
		if (isShowingPreferences) {
			prefContainer.setVisibility(View.GONE);
		} else {
			prefContainer.setVisibility(View.VISIBLE);
		}
		return true;
	}

	public void onClick(View v) {
		String tag = (String) v.getTag();
		if (tag.equals(getResourceString(this, R.string.sync_database_name))) {
			syncDatabase();
		} else if (tag.equals(getResourceString(this,
				R.string.sync_field_worker_name))) {
			syncFieldWorkers();
		} else if (tag.equals(getResourceString(this,
				R.string.sync_extraforms))) {
			syncExtraForms();
		}
		else if (tag.equals("btnStats")) {
			displaySyncStats();
		}
		else if (tag.equals("btnSendForms")) {
			startActivity(org.openhds.mobile.forms.FormReviewActivity.intent(this,
					(String) getIntent().getExtras().get(OpeningActivity.USERNAME_KEY),
					(String) getIntent().getExtras().get(OpeningActivity.PASSWORD_KEY)));
		}
		else if (tag.equals("btnBackchecks")) {
			startActivity(BackcheckActivity.intent(this, (String) getIntent().getExtras().get(OpeningActivity.USERNAME_KEY)));
		}
		else if (tag.equals("btnDashboard")) {
			startActivity(new android.content.Intent(this, DashboardActivity.class));
		}
		else if (tag.equals("btnBackups")) {
			startActivity(new android.content.Intent(this, BackupsActivity.class));
		}
		else if (tag.equals("btnTransfer")) {
			startActivity(new android.content.Intent(this, DataTransferActivity.class));
		}
		else if (tag.equals("btnQrScan")) {
			org.openhds.mobile.utilities.ConfigQr.scan(this);
		}
		else if (tag.equals("btnQrConfig")) {
			org.openhds.mobile.utilities.ConfigQr.show(this);
		}
		else if (tag.equals("btnGetForms")) {
			startActivity(org.openhds.mobile.forms.BlankFormsActivity.intent(this,
					(String) getIntent().getExtras().get(OpeningActivity.USERNAME_KEY),
					(String) getIntent().getExtras().get(OpeningActivity.PASSWORD_KEY)));
		}
	}
	
	private int supervisorTab = 0;

	@Override
	protected void onSaveInstanceState(Bundle out) {
		super.onSaveInstanceState(out);
		out.putInt("supervisorTab", supervisorTab);
	}

	@Override
	protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
		if (org.openhds.mobile.utilities.ConfigQr.handleResult(this, requestCode, resultCode, data)) {
			return;
		}
		super.onActivityResult(requestCode, resultCode, data);
	}

	/** Gives each supervisor button an icon that matches what it does. */
	private void decorateButtons(android.view.ViewGroup group) {
		for (int i = 0; i < group.getChildCount(); i++) {
			android.view.View v = group.getChildAt(i);
			if (v instanceof android.widget.Button && v.getTag() != null) {
				String tag = v.getTag().toString();
				int icon = 0;
				if (tag.equals(getString(R.string.sync_database_name))) icon = R.drawable.ic_sync;
				else if (tag.equals(getString(R.string.sync_field_worker_name))) icon = R.drawable.ic_group;
				else if (tag.equals(getString(R.string.sync_extraforms))) icon = R.drawable.ic_form;
				else if (tag.equals("btnSendForms")) icon = R.drawable.ic_upload;
				else if (tag.equals("btnGetForms")) icon = R.drawable.ic_download;
				else if (tag.equals("btnStats")) icon = R.drawable.ic_chart;
				else if (tag.equals("btnQrConfig") || tag.equals("btnQrScan")) icon = R.drawable.ic_qr;
				else if (tag.equals("btnDashboard")) icon = R.drawable.ic_dashboard;
				else if (tag.equals("btnBackchecks")) icon = R.drawable.ic_check;
				else if (tag.equals("btnTransfer")) icon = R.drawable.ic_share;
				if (icon != 0) {
					org.openhds.mobile.utilities.LayoutUtils.setIcon((android.widget.Button) v, icon);
				}
			} else if (v instanceof android.view.ViewGroup) {
				decorateButtons((android.view.ViewGroup) v);
			}
		}
	}

	@Override
	protected void onResume() {
		decorateButtons((android.view.ViewGroup) findViewById(android.R.id.content));
		PreferenceManager.getDefaultSharedPreferences(this).registerOnSharedPreferenceChangeListener(this);
		
		displayLastSyncDate();
		displayPendingForms();
		super.onResume();
	}

	private TextView pendingFormsText;

	private void displayPendingForms() {
		if (pendingFormsText != null) {
			pendingFormsText.setText(getString(R.string.send_forms_pending,
					org.openhds.mobile.forms.FormServerClient.countPending(this)));
		}
	}

	/** Downloads blank forms (including the extra forms) from the form server. */
	public void downloadFormsFromFormServer() {
		if (getPreferenceString(this, R.string.form_server_url_key, "").trim().length() == 0) {
			new android.app.AlertDialog.Builder(this).setMessage(R.string.extra_forms_need_form_server)
					.setPositiveButton(android.R.string.ok, null).show();
			return;
		}
		runFormServerTask(false);
	}

	/** Uploads finished forms (upload=true) or downloads forms from the form server. */
	private void runFormServerTask(final boolean upload) {
		final String url = getPreferenceString(this, R.string.form_server_url_key, "");
		if (url.trim().length() == 0) {
			new android.app.AlertDialog.Builder(this).setMessage(R.string.form_server_missing)
					.setPositiveButton(android.R.string.ok, null).show();
			prefContainer.setVisibility(View.VISIBLE);
			return;
		}
		String user = getPreferenceString(this, R.string.form_server_username_key, "");
		String pass = getPreferenceString(this, R.string.form_server_password_key, "");
		if (user.trim().length() == 0) {
			// Default to the supervisor's own login
			user = (String) getIntent().getExtras().get(OpeningActivity.USERNAME_KEY);
			pass = (String) getIntent().getExtras().get(OpeningActivity.PASSWORD_KEY);
		}
		final String fUser = user;
		final String fPass = pass;
		final android.app.ProgressDialog progress = android.app.ProgressDialog.show(this, null,
				getString(upload ? R.string.send_forms_progress : R.string.get_forms_progress), true, false);
		new android.os.AsyncTask<Void, Void, org.openhds.mobile.forms.FormServerClient.Result>() {
			@Override
			protected org.openhds.mobile.forms.FormServerClient.Result doInBackground(Void... p) {
				org.openhds.mobile.forms.FormServerClient client =
						new org.openhds.mobile.forms.FormServerClient(url, fUser, fPass);
				return upload ? client.uploadFinished(SupervisorMainActivity.this)
						: client.downloadForms(SupervisorMainActivity.this);
			}

			@Override
			protected void onPostExecute(org.openhds.mobile.forms.FormServerClient.Result r) {
				progress.dismiss();
				displayPendingForms();
				StringBuilder msg = new StringBuilder(getString(
						upload ? R.string.send_forms_result : R.string.get_forms_result, r.ok, r.failed));
				for (String e : r.errors) {
					msg.append("\n\n").append(e);
				}
				new android.app.AlertDialog.Builder(SupervisorMainActivity.this).setMessage(msg.toString())
						.setPositiveButton(android.R.string.ok, null).show();
			}
		}.execute();
	}
	
	private void syncExtraForms(){
		String url = getPreferenceString(this, R.string.openhds_server_url_key, "");
		String username = (String) getIntent().getExtras().get( OpeningActivity.USERNAME_KEY);
		String password = (String) getIntent().getExtras().get( OpeningActivity.PASSWORD_KEY);

		SyncFormsTask task = new SyncFormsTask(url, username, password,
				syncDatabaseHelper.getProgressDialog(), this, syncDatabaseHelper);
		
		syncDatabaseHelper.setCurrentTask(task);
		syncDatabaseHelper.startSync();
	}

	private void syncDatabase() {

		String username = (String) getIntent().getExtras().get(
				OpeningActivity.USERNAME_KEY);
		String password = (String) getIntent().getExtras().get(
				OpeningActivity.PASSWORD_KEY);

		String openHdsBaseUrl = getPreferenceString(this,
				R.string.openhds_server_url_key, "");
		SyncEntitiesTask currentTask = new SyncEntitiesTask(openHdsBaseUrl,
				username, password, syncDatabaseHelper.getProgressDialog(),
				this, syncDatabaseHelper);
		syncDatabaseHelper.setCurrentTask(currentTask);
		syncDatabaseHelper.startSync();
	}

	private void syncFieldWorkers() {

		String username = (String) getIntent().getExtras().get(
				OpeningActivity.USERNAME_KEY);
		String password = (String) getIntent().getExtras().get(
				OpeningActivity.PASSWORD_KEY);
		String path = getResourceString(this, R.string.field_workers_sync_url);

		RequestContext requestContext = new RequestContext().user(username)
				.password(password).url(buildServerUrl(this, path));
		SyncFieldworkersTask currentTask = new SyncFieldworkersTask(
				getApplicationContext(), requestContext, getContentResolver(),
				syncDatabaseHelper.getProgressDialog(), syncDatabaseHelper);
		syncDatabaseHelper.setCurrentTask(currentTask);

		syncDatabaseHelper.startSync();
	}
		
	public void displayLastSyncDate(){
		android.database.Cursor c = Queries.getAllSettings(getContentResolver());
		Settings settings = Converter.convertToSettings(c); 
		c.close();
		
		String lastDatabaseSyncDate = settings.getDateOfLastSync();
		String lastSyncDesc = getResourceString(this,R.string.sync_last_sync);
		String lastSyncUnavailable = getResourceString(this,R.string.sync_last_sync_unavailable);		
		lastDatabaseSyncDate = ((lastDatabaseSyncDate==null)||lastDatabaseSyncDate.isEmpty())?lastSyncUnavailable:lastDatabaseSyncDate;
		if(lastSyncedDatabase != null)
			lastSyncedDatabase.setText(lastSyncDesc + " " + lastDatabaseSyncDate);
		
		String lastFieldWorkerSyncDate = settings.getDateOfLastFieldWorkerSync();
		lastFieldWorkerSyncDate = ((lastFieldWorkerSyncDate==null)||lastFieldWorkerSyncDate.isEmpty())?lastSyncUnavailable:lastFieldWorkerSyncDate;
		if(lastSyncedFieldWorkers != null)
			lastSyncedFieldWorkers.setText(lastSyncDesc + " " + lastFieldWorkerSyncDate);
		
		String lastExtraFormsSyncDate = settings.getDateOfLastFormsSync();
		lastExtraFormsSyncDate = ((lastExtraFormsSyncDate==null)||lastExtraFormsSyncDate.isEmpty())?lastSyncUnavailable:lastExtraFormsSyncDate;
		if(lastSyncedExtraForms != null)
			lastSyncedExtraForms.setText(lastSyncDesc + " " + lastExtraFormsSyncDate);
	}
	
	public void displaySyncStats(){
		ContentProvider contentProvider = getContentResolver().acquireContentProviderClient(OpenHDS.AUTHORITY).getLocalContentProvider();
		OpenHDSProvider provider = ((OpenHDSProvider)contentProvider);
		Map<String, Integer> rowCount = provider.getRowCount(Uri.parse(OpenHDS.AUTHORITY));

		android.database.Cursor c = Queries.getAllSettings(getContentResolver());
		Settings settings = Converter.convertToSettings(c); 
		c.close();
		
		AlertDialog.Builder builder = new AlertDialog.Builder(this);
		builder.setPositiveButton(getResourceString(this,R.string.ok_lbl), null);
		StringBuilder sb = new StringBuilder();
		sb.append("<b>"+ getResourceString(this,R.string.sync_stats_info) +"</b><br/><br/>");
		boolean incompleteEntries = false;
		for(String key: rowCount.keySet()){
			int serverCount = getServerCountForEntity(key, settings);
			int localCount = rowCount.get(key);
			double completeness = calculateEntityCompleteness(key, localCount, serverCount);
			sb.append(getHtmlForEntry(key.trim(), localCount, serverCount, completeness, settings));
			if(completeness != -1 && completeness != 1) incompleteEntries = true;
		}
		sb.append("<br/>Legend: <font color='" + completeColor + "'>--</font>= Complete, " + "<font color='" + incompleteColor + "'>--</font>= Incomplete<br/>");
		builder.setTitle(getResourceString(this,R.string.sync_stats_title));
		builder.setMessage(Html.fromHtml(sb.toString()));
		builder.setCancelable(false);
		AlertDialog dialog = builder.create();
		dialog.show();
	}
	
	private String getHtmlForEntry(String key, Integer localCount, int serverCount, double completeness, Settings settings){		
		StringBuffer sb = new StringBuffer();
		if(serverCount != -1){
			String myDouble = String.format("%1$,.2f", completeness*100.0);
			String upperCaseEntity = key.substring(0, 1).toUpperCase() + key.substring(1);
			sb.append("<font color='" + (completeness==1?completeColor:incompleteColor) + "'><b>" + upperCaseEntity + "</b>: " + localCount + "/" + (completeness>=0?serverCount:"?") + " (" + (completeness>=0?myDouble:"?") + "%)</font><br/>");
		}
		return sb.toString();
	}
	
	private int getServerCountForEntity(String entity, Settings settings){
		int serverCount = -1;
		if(OpenHDS.Locations.TABLE_NAME.equalsIgnoreCase(entity)){
			serverCount = settings.getNumberOfLocations();
		}
		else if(OpenHDS.Individuals.TABLE_NAME.equalsIgnoreCase(entity)){
			serverCount = settings.getNumberOfIndividuals();
		}	
		else if(OpenHDS.Relationships.TABLE_NAME.equalsIgnoreCase(entity)){
			serverCount = settings.getNumberOfRelationships();
		}		
		else if(OpenHDS.SocialGroups.TABLE_NAME.equalsIgnoreCase(entity)){
			serverCount = settings.getNumberOfHouseHolds();
		}	
		else if(OpenHDS.Forms.TABLE_NAME.equalsIgnoreCase(entity)){
			serverCount = settings.getNumberOfExtraForms();
		}	
		else if(OpenHDS.FieldWorkers.TABLE_NAME.equalsIgnoreCase(entity)){
			serverCount = settings.getNumberOfFieldWorkers();
		}		
		else if(OpenHDS.Visits.TABLE_NAME.equalsIgnoreCase(entity)){}
		
		return serverCount;
	}
		
	private double calculateEntityCompleteness(String key, int localCount, int serverCount){
		double ratio = -1;
		if(serverCount > 0){
			ratio = (double)localCount/serverCount;
		}
		return ratio;
	}

	public void onSharedPreferenceChanged(SharedPreferences sharedPreferences,
			String key) {
		if(key.equals("displayLanguage")){
			recreate();
		}
	}
}
