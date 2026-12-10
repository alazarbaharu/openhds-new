package org.openhds.mobile.forms;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.javarosa.core.model.Constants;
import org.javarosa.core.model.SelectChoice;
import org.javarosa.core.model.data.DateData;
import org.javarosa.core.model.data.DateTimeData;
import org.javarosa.core.model.data.DecimalData;
import org.javarosa.core.model.data.GeoPointData;
import org.javarosa.core.model.data.IAnswerData;
import org.javarosa.core.model.data.IntegerData;
import org.javarosa.core.model.data.SelectMultiData;
import org.javarosa.core.model.data.SelectOneData;
import org.javarosa.core.model.data.StringData;
import org.javarosa.core.model.data.helper.Selection;
import org.javarosa.form.api.FormEntryPrompt;
import org.openhds.mobile.R;

import android.annotation.SuppressLint;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationManager;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

/** One question on the form screen: label, hint, input and error line. */
public abstract class QuestionWidget extends LinearLayout {

	protected final FormEntryPrompt prompt;
	private final TextView errorView;

	protected QuestionWidget(Context context, FormEntryPrompt prompt) {
		super(context);
		this.prompt = prompt;
		setOrientation(VERTICAL);
		int pad = dp(8);
		setPadding(0, pad, 0, pad * 2);

		TextView label = new TextView(context);
		String text = prompt.getLongText();
		if (text == null) {
			text = prompt.getQuestionText();
		}
		if (text == null) {
			text = "";
		}
		label.setText(prompt.isRequired() && !prompt.isReadOnly() ? text + " *" : text);
		label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
		label.setTextColor(context.getResources().getColor(org.openhds.mobile.R.color.ohds_text));
		label.setTypeface(null, Typeface.BOLD);
		addView(label);

		String hint = prompt.getHelpText();
		if (hint != null && hint.length() > 0) {
			TextView hv = new TextView(context);
			hv.setText(hint);
			hv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
			hv.setTextColor(context.getResources().getColor(org.openhds.mobile.R.color.ohds_text_secondary));
			hv.setTypeface(null, Typeface.ITALIC);
			addView(hv);
		}

		errorView = new TextView(context);
		errorView.setTextColor(Color.rgb(0xC6, 0x28, 0x28));
		errorView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
		errorView.setVisibility(GONE);
	}

	/** Adds the input view, then the (hidden) error line under it. */
	protected void addInput(View v) {
		addView(v);
		addView(errorView);
	}

	public FormEntryPrompt getPrompt() {
		return prompt;
	}

	/** The current answer, or null when empty. Throws IllegalArgumentException for unparseable input. */
	public abstract IAnswerData getAnswer();

	public void setError(String message) {
		errorView.setText(message);
		errorView.setVisibility(message == null ? GONE : VISIBLE);
	}

	protected int dp(int v) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
	}

	/** Picks the right widget for a prompt. */
	public static QuestionWidget create(Context c, FormEntryPrompt p) {
		if (p.isReadOnly()) {
			return new ReadOnlyWidget(c, p);
		}
		switch (p.getControlType()) {
		case Constants.CONTROL_SELECT_ONE:
			return new SelectOneWidget(c, p);
		case Constants.CONTROL_SELECT_MULTI:
			return new SelectMultiWidget(c, p);
		case Constants.CONTROL_TRIGGER:
			return new TriggerWidget(c, p);
		default:
			break;
		}
		switch (p.getDataType()) {
		case Constants.DATATYPE_DATE:
			return new DateWidget(c, p, false);
		case Constants.DATATYPE_DATE_TIME:
			return new DateWidget(c, p, true);
		case Constants.DATATYPE_GEOPOINT:
			return new GeoPointWidget(c, p);
		default:
			return new TextWidget(c, p);
		}
	}

	// ---- Widgets ----

	static class ReadOnlyWidget extends QuestionWidget {
		ReadOnlyWidget(Context c, FormEntryPrompt p) {
			super(c, p);
			TextView v = new TextView(c);
			String answer = p.getAnswerText();
			v.setText(answer == null ? "" : answer);
			v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
			addInput(v);
		}

		@Override
		public IAnswerData getAnswer() {
			return prompt.getAnswerValue();
		}
	}

	public static class TextWidget extends QuestionWidget {
		private final EditText edit;

		TextWidget(Context c, FormEntryPrompt p) {
			super(c, p);
			edit = new EditText(c);
			int type = p.getDataType();
			if (type == Constants.DATATYPE_INTEGER) {
				edit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
			} else if (type == Constants.DATATYPE_DECIMAL) {
				edit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
						| InputType.TYPE_NUMBER_FLAG_SIGNED);
			} else {
				edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
			}
			IAnswerData v = p.getAnswerValue();
			if (v != null) {
				edit.setText(v.getDisplayText());
			}
			if (type == Constants.DATATYPE_BARCODE) {
				edit.setHint(R.string.form_barcode_hint);
				Button scan = new Button(c);
				scan.setText(R.string.form_scan);
				scan.setOnClickListener(new OnClickListener() {
					public void onClick(View view) {
						if (getContext() instanceof FormEntryActivity) {
							((FormEntryActivity) getContext()).startScan(TextWidget.this);
						}
					}
				});
				LinearLayout box = new LinearLayout(c);
				box.setOrientation(VERTICAL);
				box.addView(scan);
				box.addView(edit);
				addInput(box);
			} else {
				addInput(edit);
			}
		}

		public void setScannedText(String text) {
			edit.setText(text);
		}

		@Override
		public IAnswerData getAnswer() {
			String s = edit.getText().toString().trim();
			if (s.length() == 0) {
				return null;
			}
			try {
				switch (prompt.getDataType()) {
				case Constants.DATATYPE_INTEGER:
					return new IntegerData(Integer.parseInt(s));
				case Constants.DATATYPE_DECIMAL:
					return new DecimalData(Double.parseDouble(s));
				default:
					return new StringData(s);
				}
			} catch (NumberFormatException e) {
				throw new IllegalArgumentException(getContext().getString(R.string.form_not_a_number));
			}
		}
	}

	static class DateWidget extends QuestionWidget {
		private final boolean withTime;
		private final Button button;
		private Date value;

		DateWidget(Context c, FormEntryPrompt p, boolean withTime) {
			super(c, p);
			this.withTime = withTime;
			IAnswerData v = p.getAnswerValue();
			if (v != null && v.getValue() instanceof Date) {
				value = (Date) v.getValue();
			}
			LinearLayout row = new LinearLayout(c);
			button = new Button(c);
			Button clear = new Button(c);
			clear.setText(R.string.form_clear);
			row.addView(button);
			row.addView(clear);
			addInput(row);
			refresh();
			button.setOnClickListener(new OnClickListener() {
				public void onClick(View view) {
					pickDate();
				}
			});
			clear.setOnClickListener(new OnClickListener() {
				public void onClick(View view) {
					value = null;
					refresh();
				}
			});
		}

		private void refresh() {
			if (value == null) {
				button.setText(R.string.form_choose_date);
			} else {
				DateFormat f = withTime ? DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
						: DateFormat.getDateInstance(DateFormat.MEDIUM);
				button.setText(f.format(value));
			}
		}

		private void pickDate() {
			final Calendar cal = Calendar.getInstance();
			if (value != null) {
				cal.setTime(value);
			}
			new DatePickerDialog(getContext(), new DatePickerDialog.OnDateSetListener() {
				public void onDateSet(DatePicker view, int y, int m, int d) {
					cal.set(y, m, d, withTime ? cal.get(Calendar.HOUR_OF_DAY) : 12, withTime ? cal.get(Calendar.MINUTE) : 0, 0);
					cal.set(Calendar.MILLISECOND, 0);
					value = cal.getTime();
					refresh();
					if (withTime) {
						pickTime(cal);
					}
				}
			}, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
		}

		private void pickTime(final Calendar cal) {
			new TimePickerDialog(getContext(), new TimePickerDialog.OnTimeSetListener() {
				public void onTimeSet(TimePicker view, int h, int min) {
					cal.set(Calendar.HOUR_OF_DAY, h);
					cal.set(Calendar.MINUTE, min);
					value = cal.getTime();
					refresh();
				}
			}, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show();
		}

		@Override
		public IAnswerData getAnswer() {
			if (value == null) {
				return null;
			}
			return withTime ? new DateTimeData(value) : new DateData(value);
		}
	}

	static class SelectOneWidget extends QuestionWidget {
		private final RadioGroup group;
		private final List<SelectChoice> choices;

		SelectOneWidget(Context c, FormEntryPrompt p) {
			super(c, p);
			choices = p.getSelectChoices();
			group = new RadioGroup(c);
			String current = null;
			IAnswerData v = p.getAnswerValue();
			if (v != null && v.getValue() instanceof Selection) {
				current = ((Selection) v.getValue()).getValue();
			}
			for (int i = 0; i < choices.size(); i++) {
				RadioButton rb = new RadioButton(c);
				rb.setId(1000 + i);
				rb.setText(p.getSelectChoiceText(choices.get(i)));
				rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
				group.addView(rb);
				if (choices.get(i).getValue().equals(current)) {
					rb.setChecked(true);
				}
			}
			addInput(group);
		}

		@Override
		public IAnswerData getAnswer() {
			int id = group.getCheckedRadioButtonId();
			if (id < 1000) {
				return null;
			}
			return new SelectOneData(choices.get(id - 1000).selection());
		}
	}

	static class SelectMultiWidget extends QuestionWidget {
		private final List<CheckBox> boxes = new ArrayList<CheckBox>();
		private final List<SelectChoice> choices;

		@SuppressWarnings("unchecked")
		SelectMultiWidget(Context c, FormEntryPrompt p) {
			super(c, p);
			choices = p.getSelectChoices();
			List<String> current = new ArrayList<String>();
			IAnswerData v = p.getAnswerValue();
			if (v != null && v.getValue() instanceof List) {
				for (Selection s : (List<Selection>) v.getValue()) {
					current.add(s.getValue());
				}
			}
			LinearLayout list = new LinearLayout(c);
			list.setOrientation(VERTICAL);
			for (SelectChoice ch : choices) {
				CheckBox cb = new CheckBox(c);
				cb.setText(p.getSelectChoiceText(ch));
				cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
				cb.setChecked(current.contains(ch.getValue()));
				boxes.add(cb);
				list.addView(cb);
			}
			addInput(list);
		}

		@Override
		public IAnswerData getAnswer() {
			List<Selection> sel = new ArrayList<Selection>();
			for (int i = 0; i < boxes.size(); i++) {
				if (boxes.get(i).isChecked()) {
					sel.add(choices.get(i).selection());
				}
			}
			return sel.isEmpty() ? null : new SelectMultiData(sel);
		}
	}

	static class TriggerWidget extends QuestionWidget {
		private final CheckBox box;

		TriggerWidget(Context c, FormEntryPrompt p) {
			super(c, p);
			box = new CheckBox(c);
			box.setText(R.string.form_trigger_ok);
			box.setChecked(p.getAnswerValue() != null);
			addInput(box);
		}

		@Override
		public IAnswerData getAnswer() {
			return box.isChecked() ? new StringData("OK") : null;
		}
	}

	static class GeoPointWidget extends QuestionWidget {
		private final TextView text;
		private double[] value;

		GeoPointWidget(Context c, FormEntryPrompt p) {
			super(c, p);
			IAnswerData v = p.getAnswerValue();
			if (v instanceof GeoPointData) {
				value = (double[]) ((GeoPointData) v).getValue();
			}
			Button record = new Button(c);
			record.setText(R.string.form_record_location);
			text = new TextView(c);
			text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
			LinearLayout box = new LinearLayout(c);
			box.setOrientation(VERTICAL);
			box.addView(record);
			box.addView(text);
			addInput(box);
			refresh();
			record.setOnClickListener(new OnClickListener() {
				public void onClick(View view) {
					record();
				}
			});
		}

		private void refresh() {
			if (value == null) {
				text.setText(R.string.form_no_location);
			} else {
				text.setText(getContext().getString(R.string.form_location_format, value[0], value[1], value[3]));
			}
		}

		private LocationManager lm;
		private android.location.LocationListener listener;

		@SuppressLint("MissingPermission")
		private void record() {
			if (!org.openhds.mobile.utilities.PermissionsHelper.hasLocationPermission(getContext())) {
				Toast.makeText(getContext(), R.string.permission_location_needed, Toast.LENGTH_LONG).show();
				return;
			}
			lm = (LocationManager) getContext().getSystemService(Context.LOCATION_SERVICE);
			// Start from the best recent fix, then keep improving it while the screen is open.
			for (String provider : lm.getProviders(true)) {
				Location l = lm.getLastKnownLocation(provider);
				if (l != null && System.currentTimeMillis() - l.getTime() < 5 * 60 * 1000) {
					accept(l);
				}
			}
			if (listener == null) {
				listener = new android.location.LocationListener() {
					public void onLocationChanged(Location l) {
						accept(l);
					}

					public void onStatusChanged(String p, int s, android.os.Bundle b) {
					}

					public void onProviderEnabled(String p) {
					}

					public void onProviderDisabled(String p) {
					}
				};
				for (String provider : lm.getProviders(true)) {
					if (LocationManager.GPS_PROVIDER.equals(provider) || LocationManager.NETWORK_PROVIDER.equals(provider)) {
						lm.requestLocationUpdates(provider, 1000, 0, listener);
					}
				}
			}
			if (value == null) {
				text.setText(R.string.form_location_waiting);
			}
		}

		private void accept(Location l) {
			if (value == null || l.getAccuracy() <= value[3]) {
				value = new double[] { l.getLatitude(), l.getLongitude(), l.getAltitude(), l.getAccuracy() };
				refresh();
			}
		}

		@Override
		protected void onDetachedFromWindow() {
			super.onDetachedFromWindow();
			if (lm != null && listener != null) {
				lm.removeUpdates(listener);
				listener = null;
			}
		}

		@Override
		public IAnswerData getAnswer() {
			return value == null ? null : new GeoPointData(value);
		}
	}
}
