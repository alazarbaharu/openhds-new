package org.openhds.mobile.activity;

import org.openhds.mobile.R;
import org.openhds.mobile.fragment.FieldWorkerLoginFragment;
import org.openhds.mobile.fragment.LoginPreferenceFragment;
import org.openhds.mobile.fragment.SupervisorLoginFragment;
import org.openhds.mobile.utilities.PermissionsHelper;

import android.app.Activity;
import android.app.Fragment;
import android.content.SharedPreferences;
import android.content.pm.PackageManager.NameNotFoundException;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.Spinner;

public class OpeningActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {

	@Override
	protected void attachBaseContext(android.content.Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}

	
	
	public static final String USERNAME_KEY = "usernameKey";
	public static final String PASSWORD_KEY = "passwordKey";

	private FrameLayout loginPrefContainer;

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.opening_activity);

		loginPrefContainer = (FrameLayout) findViewById(R.id.login_pref_container);

		setUpRoleChoice(savedInstanceState == null);
		fitLoginCard();

		if (null != savedInstanceState) {
			return;
		}

		getFragmentManager()
				.beginTransaction()
				.add(R.id.login_pref_container, new LoginPreferenceFragment())
				.commit();

		try {
			String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
			CharSequence title = getTitle();
			setTitle(title.toString() + " (v" + version + ")");
		} catch (NameNotFoundException e) {
		}

	}

	/**
	 * Keeps the login card at most 480dp wide and centred, and lets it
	 * shrink when the settings are open beside it.
	 */
	private void fitLoginCard() {
		final View column = findViewById(R.id.login_column);
		final View inner = findViewById(R.id.login_inner);
		column.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
			public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
				float d = getResources().getDisplayMetrics().density;
				int side = Math.max((int) (24 * d), (int) ((r - l - 480 * d) / 2));
				if (inner.getPaddingLeft() != side) {
					inner.setPadding(side, inner.getPaddingTop(), side, inner.getPaddingBottom());
				}
			}
		});
	}

	/** Remembers which login was used last, so the tablet opens on it. */
	private static final String PREF_LOGIN_ROLE = "login_role";
	private static final int ROLE_FIELD_WORKER = 0;
	private static final int ROLE_SUPERVISOR = 1;

	/**
	 * The drop-down at the top of the screen picks field worker or supervisor
	 * login; the matching login form is shown below it.
	 */
	private void setUpRoleChoice(final boolean fresh) {
		final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
		Spinner role = (Spinner) findViewById(R.id.login_role);
		ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item,
				new String[] { getString(R.string.fieldworker_login), getString(R.string.supervisor_login) });
		adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
		role.setAdapter(adapter);
		int saved = prefs.getInt(PREF_LOGIN_ROLE, ROLE_FIELD_WORKER);
		role.setSelection(saved == ROLE_SUPERVISOR ? ROLE_SUPERVISOR : ROLE_FIELD_WORKER, false);
		if (fresh || getFragmentManager().findFragmentById(R.id.login_container) == null) {
			showLogin(role.getSelectedItemPosition());
		}
		role.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
			public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
				Fragment current = getFragmentManager().findFragmentById(R.id.login_container);
				boolean same = position == ROLE_SUPERVISOR ? current instanceof SupervisorLoginFragment
						: current instanceof FieldWorkerLoginFragment;
				if (!same) {
					showLogin(position);
				}
				prefs.edit().putInt(PREF_LOGIN_ROLE, position).apply();
			}

			public void onNothingSelected(AdapterView<?> parent) {
			}
		});
	}

	private void showLogin(int role) {
		Fragment f = role == ROLE_SUPERVISOR ? new SupervisorLoginFragment() : new FieldWorkerLoginFragment();
		getFragmentManager().beginTransaction().replace(R.id.login_container, f).commit();
	}

	/**
	 * Login forms placed under the drop-down lose their own card and title,
	 * since the drop-down already says which login it is.
	 */
	public static void fitInLoginCard(View form, ViewGroup container) {
		if (container == null || container.getId() != R.id.login_container) {
			return;
		}
		View title = form.findViewById(R.id.titleTextView);
		if (title != null) {
			title.setVisibility(View.GONE);
		}
		form.setBackgroundDrawable(null);
		int top = (int) (8 * form.getResources().getDisplayMetrics().density);
		form.setPadding(0, top, 0, 0);
	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		// Inflate the menu items for use in the action bar
		MenuInflater inflater = getMenuInflater();
		inflater.inflate(R.menu.login_menu, menu);
		return super.onCreateOptionsMenu(menu);
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		boolean isShowingPreferences = View.VISIBLE == loginPrefContainer
				.getVisibility();
		// On phones the settings take the whole screen while open.
		boolean small = getResources().getConfiguration().smallestScreenWidthDp < 600;
		if (isShowingPreferences) {
			loginPrefContainer.setVisibility(View.GONE);
			findViewById(R.id.login_column).setVisibility(View.VISIBLE);
		} else {
			loginPrefContainer.setVisibility(View.VISIBLE);
			if (small) {
				findViewById(R.id.login_column).setVisibility(View.GONE);
			}
		}
		
		return true;
	}
	
	@Override
	protected void onResume() {
		// TODO Auto-generated method stub
		getFragmentManager()
		.beginTransaction()
		.replace(R.id.login_pref_container, new LoginPreferenceFragment()).commit();
		
		PreferenceManager.getDefaultSharedPreferences(this).registerOnSharedPreferenceChangeListener(this);
		try {
			String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
			CharSequence title = getString(R.string.app_name);
			setTitle(title.toString() + " (v" + version + ")");
		} catch (NameNotFoundException e) {
		}
		super.onResume();
		PermissionsHelper.requestMissing(this);
		org.openhds.mobile.utilities.CrashReport.offer(this);
		// A newer app on the OpenHDS server (Tablet app page)? At most once an hour.
		org.openhds.mobile.utilities.AppUpdate.checkQuietly(this);
	}

	@Override
	public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults);
		PermissionsHelper.onRequestPermissionsResult(this, requestCode);
	}

	public void onSharedPreferenceChanged(SharedPreferences sharedPreferences,
			String key) {
		if(key.equals("displayLanguage")){
			recreate();
		}
	}	

}
