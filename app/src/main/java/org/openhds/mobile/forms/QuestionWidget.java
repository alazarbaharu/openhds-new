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

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.location.Location;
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

	/** The answer as text; dates in the Ethiopian calendar when it is on. */
	public static String answerText(Context c, FormEntryPrompt p) {
		IAnswerData value = p.getAnswerValue();
		if (value != null && value.getValue() instanceof Date
				&& org.openhds.mobile.utilities.EthiopianCalendar.isOn(c)) {
			return DateWidget.format(c, (Date) value.getValue(), value instanceof DateTimeData);
		}
		return p.getAnswerText();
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
		case Constants.CONTROL_UPLOAD:
		case Constants.CONTROL_IMAGE_CHOOSE:
			if (p.getDataType() == Constants.DATATYPE_BINARY) {
				return new ImageWidget(c, p);
			}
			break;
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

	/** Photo or on-screen signature, saved as a file next to the form; the answer is the file name. */
	public static class ImageWidget extends QuestionWidget {
		private final boolean signature;
		private final android.widget.ImageView preview;
		private String fileName;

		ImageWidget(Context c, FormEntryPrompt p) {
			super(c, p);
			String app = p.getAppearanceHint();
			signature = app != null && app.toLowerCase(java.util.Locale.US).contains("signature");
			IAnswerData v = p.getAnswerValue();
			if (v != null && v.getDisplayText() != null && v.getDisplayText().length() > 0) {
				fileName = v.getDisplayText();
			}
			LinearLayout box = new LinearLayout(c);
			box.setOrientation(VERTICAL);
			LinearLayout row = new LinearLayout(c);
			if (signature) {
				row.addView(button(c, R.string.consent_sign, new OnClickListener() {
					public void onClick(View view) {
						activity().startSignature(ImageWidget.this);
					}
				}));
			} else {
				row.addView(button(c, R.string.form_take_photo, new OnClickListener() {
					public void onClick(View view) {
						activity().startPhoto(ImageWidget.this, false);
					}
				}));
				row.addView(button(c, R.string.form_choose_image, new OnClickListener() {
					public void onClick(View view) {
						activity().startPhoto(ImageWidget.this, true);
					}
				}));
			}
			row.addView(button(c, R.string.form_clear, new OnClickListener() {
				public void onClick(View view) {
					setFile(null);
				}
			}));
			box.addView(row);
			preview = new android.widget.ImageView(c);
			preview.setAdjustViewBounds(true);
			preview.setMaxHeight(dp(240));
			preview.setScaleType(android.widget.ImageView.ScaleType.FIT_START);
			preview.setPadding(0, dp(8), 0, 0);
			box.addView(preview);
			addInput(box);
			refresh();
		}

		private Button button(Context c, int text, OnClickListener l) {
			Button b = new Button(c);
			b.setText(text);
			b.setOnClickListener(l);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
			lp.rightMargin = dp(8);
			b.setLayoutParams(lp);
			return b;
		}

		private FormEntryActivity activity() {
			return (FormEntryActivity) getContext();
		}

		/** Stable key for this question, to find it again after the camera returns. */
		public String key() {
			return prompt.getIndex().getReference().toString();
		}

		public void setFile(String name) {
			fileName = name;
			refresh();
		}

		private void refresh() {
			if (fileName == null || !(getContext() instanceof FormEntryActivity)) {
				preview.setImageDrawable(null);
				preview.setVisibility(GONE);
				return;
			}
			java.io.File f = activity().mediaFile(fileName);
			android.graphics.Bitmap b = f == null ? null : decode(f, dp(480));
			if (b == null) {
				preview.setImageDrawable(null);
				preview.setVisibility(GONE);
				setError(getContext().getString(R.string.form_image_missing, fileName));
				return;
			}
			preview.setImageBitmap(b);
			preview.setVisibility(VISIBLE);
		}

		static android.graphics.Bitmap decode(java.io.File f, int maxSide) {
			android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
			o.inJustDecodeBounds = true;
			android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), o);
			if (o.outWidth <= 0) {
				return null;
			}
			int s = 1;
			while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= maxSide) {
				s *= 2;
			}
			o = new android.graphics.BitmapFactory.Options();
			o.inSampleSize = s;
			return android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), o);
		}

		@Override
		public IAnswerData getAnswer() {
			return fileName == null ? null : new StringData(fileName);
		}
	}

	static class ReadOnlyWidget extends QuestionWidget {
		ReadOnlyWidget(Context c, FormEntryPrompt p) {
			super(c, p);
			TextView v = new TextView(c);
			String answer = answerText(c, p);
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
				button.setText(format(value));
			}
		}

		/**
		 * Shows a date (and time) picker in a plain dialog. The calendar style of
		 * DatePickerDialog needs an extra tap on OK that some tablets hide or that
		 * users miss, so the date was not kept; spinners show the chosen date at
		 * once and the dialog keeps its OK button on screen.
		 */
		private void pickDate() {
			final Calendar cal = Calendar.getInstance();
			if (value != null) {
				cal.setTime(value);
			}
			final boolean ec = org.openhds.mobile.utilities.EthiopianCalendar.isOn(getContext());
			View v = View.inflate(getContext(), R.layout.form_date_picker, null);
			final DatePicker dp = (DatePicker) v.findViewById(R.id.date_picker);
			final TimePicker tp = (TimePicker) v.findViewById(R.id.time_picker);
			final TextView preview = (TextView) v.findViewById(R.id.date_preview);
			final android.widget.NumberPicker ecDay = (android.widget.NumberPicker) v.findViewById(R.id.ec_day);
			final android.widget.NumberPicker ecMonth = (android.widget.NumberPicker) v.findViewById(R.id.ec_month);
			final android.widget.NumberPicker ecYear = (android.widget.NumberPicker) v.findViewById(R.id.ec_year);
			final TextView gregorian = (TextView) v.findViewById(R.id.ec_gregorian);
			final Runnable update = new Runnable() {
				public void run() {
					Date d = read(dp, tp, ec, ecDay, ecMonth, ecYear);
					preview.setText(format(getContext(), d, withTime));
					if (ec) {
						gregorian.setText(getContext().getString(R.string.ec_picker_gc,
								DateFormat.getDateInstance(DateFormat.MEDIUM).format(d)));
					}
				}
			};
			if (ec) {
				dp.setVisibility(GONE);
				v.findViewById(R.id.ec_picker).setVisibility(VISIBLE);
				gregorian.setVisibility(VISIBLE);
				int[] e = org.openhds.mobile.utilities.EthiopianCalendar.toEthiopian(cal.getTime());
				int thisYear = org.openhds.mobile.utilities.EthiopianCalendar.toEthiopian(new Date())[0];
				ecYear.setMinValue(Math.min(1890, e[0]));
				ecYear.setMaxValue(Math.max(thisYear + 1, e[0]));
				ecYear.setValue(e[0]);
				ecYear.setWrapSelectorWheel(false);
				ecMonth.setMinValue(1);
				ecMonth.setMaxValue(13);
				ecMonth.setDisplayedValues(getResources().getStringArray(R.array.ec_months));
				ecMonth.setValue(e[1]);
				ecDay.setMinValue(1);
				ecDay.setMaxValue(org.openhds.mobile.utilities.EthiopianCalendar.daysInMonth(e[0], e[1]));
				ecDay.setValue(e[2]);
				android.widget.NumberPicker.OnValueChangeListener l = new android.widget.NumberPicker.OnValueChangeListener() {
					public void onValueChange(android.widget.NumberPicker picker, int oldVal, int newVal) {
						// Pagume has 5 or 6 days; keep the day within the month.
						ecDay.setMaxValue(org.openhds.mobile.utilities.EthiopianCalendar.daysInMonth(ecYear.getValue(),
								ecMonth.getValue()));
						update.run();
					}
				};
				// Scroll only: typing into the wheels pops up the keyboard over the OK button.
				ecDay.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
				ecMonth.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
				ecYear.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
				ecDay.setOnValueChangedListener(l);
				ecMonth.setOnValueChangedListener(l);
				ecYear.setOnValueChangedListener(l);
			} else {
				dp.init(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH),
						new DatePicker.OnDateChangedListener() {
							public void onDateChanged(DatePicker view, int y, int m, int d) {
								update.run();
							}
						});
			}
			if (withTime) {
				tp.setVisibility(VISIBLE);
				tp.setIs24HourView(true);
				tp.setCurrentHour(cal.get(Calendar.HOUR_OF_DAY));
				tp.setCurrentMinute(cal.get(Calendar.MINUTE));
				tp.setOnTimeChangedListener(new TimePicker.OnTimeChangedListener() {
					public void onTimeChanged(TimePicker view, int h, int m) {
						update.run();
					}
				});
			}
			update.run();
			new android.app.AlertDialog.Builder(getContext())
					.setTitle(R.string.form_choose_date)
					.setView(v)
					.setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
						public void onClick(android.content.DialogInterface d, int which) {
							dp.clearFocus(); // commits a value typed into a spinner
							tp.clearFocus();
							ecDay.clearFocus();
							ecMonth.clearFocus();
							ecYear.clearFocus();
							value = read(dp, tp, ec, ecDay, ecMonth, ecYear);
							refresh();
						}
					})
					.setNegativeButton(android.R.string.cancel, null)
					.show();
		}

		/** The chosen date as a Gregorian Date, whichever calendar the picker shows. */
		private Date read(DatePicker dp, TimePicker tp, boolean ec, android.widget.NumberPicker ecDay,
				android.widget.NumberPicker ecMonth, android.widget.NumberPicker ecYear) {
			int y, m, d;
			if (ec) {
				int day = Math.min(ecDay.getValue(),
						org.openhds.mobile.utilities.EthiopianCalendar.daysInMonth(ecYear.getValue(), ecMonth.getValue()));
				int[] g = org.openhds.mobile.utilities.EthiopianCalendar.toGregorian(ecYear.getValue(), ecMonth.getValue(), day);
				y = g[0];
				m = g[1] - 1;
				d = g[2];
			} else {
				y = dp.getYear();
				m = dp.getMonth();
				d = dp.getDayOfMonth();
			}
			Calendar c = Calendar.getInstance();
			c.clear();
			if (withTime) {
				c.set(y, m, d, tp.getCurrentHour(), tp.getCurrentMinute(), 0);
			} else {
				c.set(y, m, d, 12, 0, 0);
			}
			return c.getTime();
		}

		private String format(Date d) {
			return format(getContext(), d, withTime);
		}

		/** A date answer for display, in the Ethiopian calendar when it is on. */
		static String format(Context c, Date d, boolean withTime) {
			DateFormat f = withTime ? DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
					: DateFormat.getDateInstance(DateFormat.MEDIUM);
			if (!org.openhds.mobile.utilities.EthiopianCalendar.isOn(c)) {
				return f.format(d);
			}
			String s = org.openhds.mobile.utilities.EthiopianCalendar.format(c, d, f);
			if (withTime) {
				s += " " + DateFormat.getTimeInstance(DateFormat.SHORT).format(d);
			}
			return s;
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

		private void record() {
			if (!(getContext() instanceof android.app.Activity)) {
				return;
			}
			org.openhds.mobile.utilities.GpsCapture.start((android.app.Activity) getContext(),
					org.openhds.mobile.utilities.GpsCapture.DEFAULT_TARGET_ACCURACY, R.string.gps_capture_title,
					new org.openhds.mobile.utilities.GpsCapture.Listener() {
						public void onLocation(Location l) {
							value = new double[] { l.getLatitude(), l.getLongitude(), l.getAltitude(), l.getAccuracy() };
							refresh();
						}
					});
		}

		@Override
		public IAnswerData getAnswer() {
			return value == null ? null : new GeoPointData(value);
		}
	}
}
