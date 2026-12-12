package com.tuk28lisboa.cruisealert;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    static final int BLUE = 0xFF0B5394;
    Store st;
    LinearLayout root, daysBox, manualBox;
    TextView statusText, veraText;
    Button timeButton, checkButton;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        st = new Store(this);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        Alarms.setupAll(this);
        buildUi();
        refreshViews();
        if (System.currentTimeMillis() - st.checked() > 3 * 60 * 60 * 1000L) checkNow(false);
    }

    // ---------- layout ----------

    void buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFFF4F6F9);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad * 2);
        sv.addView(root);
        setContentView(sv);

        // alert settings
        LinearLayout card = card();
        card.addView(heading("Evening alert"));
        card.addView(small("Every evening the app looks up the ships docking in Lisbon the next day and notifies you."));
        timeButton = button("");
        timeButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickTime(); }
        });
        card.addView(timeButton);
        CheckBox none = new CheckBox(this);
        none.setText("Also notify me when no ships are coming");
        none.setChecked(st.notifyWhenNone());
        none.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) { st.setNotifyWhenNone(on); }
        });
        card.addView(none);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        checkButton = button("Check now");
        checkButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { checkNow(false); }
        });
        Button test = button("Test alert");
        test.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Alarms.runNightlyJob(MainActivity.this, Alarms.JOB_NOW, true);
                Toast.makeText(MainActivity.this, "Checking… the notification arrives in a moment", Toast.LENGTH_LONG).show();
            }
        });
        row.addView(checkButton, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(test, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(row);

        // the schedule
        card = card();
        card.addView(heading("Next 7 days in Lisbon"));
        daysBox = new LinearLayout(this);
        daysBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(daysBox);
        statusText = small("");
        statusText.setPadding(0, dp(10), 0, 0);
        card.addView(statusText);

        // Vera Cruz
        card = card();
        card.addView(heading("⛵ Caravela Vera Cruz"));
        card.addView(small("It has no published schedule, so the app checks its live position every 3 hours "
                + "and tells you when it arrives in Lisbon. If you hear of a date, add it below and it "
                + "goes into the evening alert like a cruise ship."));
        veraText = text("", 15, Color.BLACK);
        veraText.setPadding(0, dp(8), 0, dp(4));
        card.addView(veraText);
        CheckBox va = new CheckBox(this);
        va.setText("Notify me when it arrives in Lisbon");
        va.setChecked(st.veraAlerts());
        va.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) { st.setVeraAlerts(on); }
        });
        card.addView(va);

        // manual visits
        card = card();
        card.addView(heading("Visits added by hand"));
        manualBox = new LinearLayout(this);
        manualBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(manualBox);
        Button add = button("+ Add a visit (Vera Cruz or any ship)");
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { addVisit(); }
        });
        card.addView(add);

        root.addView(small("Data from cruisedig.com and cruisemapper.com (cruise ships) and myshiptracking.com (Vera Cruz). Times are Lisbon time and can change; check with the port when it matters."));
    }

    void refreshViews() {
        timeButton.setText(String.format(Locale.US, "Alert time: %02d:%02d  (tap to change)", st.hour(), st.minute()));

        daysBox.removeAllViews();
        List<Ship> all = new ArrayList<Ship>(st.cached());
        all.addAll(st.manual());
        Calendar day = Calendar.getInstance(Schedule.LISBON);
        SimpleDateFormat f = new SimpleDateFormat("EEEE d MMMM", Locale.UK);
        f.setTimeZone(Schedule.LISBON);
        for (int i = 0; i <= 7; i++) {
            String key = Schedule.dateKey(day);
            List<Ship> ships = Schedule.forDate(dedupe(all, key), key);
            String label = (i == 0 ? "Today · " : i == 1 ? "Tomorrow · " : "") + f.format(day.getTime());
            int total = 0;
            for (Ship s : ships) total += s.pax;
            TextView h = text(label + (total > 0 ? String.format(Locale.US, "  ·  up to %,d passengers", total) : ""), 15, BLUE);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setPadding(0, dp(10), 0, dp(2));
            daysBox.addView(h);
            if (ships.isEmpty()) daysBox.addView(text("No ships", 14, Color.GRAY));
            for (Ship s : ships) daysBox.addView(text("🚢 " + s.describe() + (s.manual ? "  (added by hand)" : ""), 14, Color.BLACK));
            day.add(Calendar.DAY_OF_MONTH, 1);
        }
        String when = st.checked() == 0 ? "never" :
                new SimpleDateFormat("d MMM HH:mm", Locale.UK).format(new Date(st.checked()));
        statusText.setText("Last checked: " + when + (st.status().length() > 0 ? "\n" + st.status() : ""));

        veraText.setText(st.veraInfo());

        manualBox.removeAllViews();
        final List<Ship> manual = st.manual();
        if (manual.isEmpty()) manualBox.addView(text("None yet", 14, Color.GRAY));
        for (int i = 0; i < manual.size(); i++) {
            final int idx = i;
            Ship s = manual.get(i);
            TextView t = text(s.date + "  " + s.describe() + "   ✕", 14, Color.BLACK);
            t.setPadding(0, dp(6), 0, dp(6));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    new AlertDialog.Builder(MainActivity.this)
                            .setMessage("Remove this visit?")
                            .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    List<Ship> m = st.manual();
                                    if (idx < m.size()) m.remove(idx);
                                    st.setManual(m);
                                    refreshViews();
                                }
                            })
                            .setNegativeButton("Keep", null)
                            .show();
                }
            });
            manualBox.addView(t);
        }
    }

    /** schedule ships for the day, without hand-added duplicates */
    static List<Ship> dedupe(List<Ship> all, String key) {
        List<Ship> out = new ArrayList<Ship>();
        for (Ship s : Schedule.forDate(all, key)) {
            boolean dup = false;
            for (Ship o : out) if (Schedule.sameShip(o.name, s.name)) dup = true;
            if (!dup) out.add(s);
        }
        return out;
    }

    // ---------- actions ----------

    void checkNow(final boolean quiet) {
        checkButton.setEnabled(false);
        checkButton.setText("Checking…");
        new Thread(new Runnable() {
            @Override public void run() {
                final Schedule.Result r = Schedule.fetch(MainActivity.this, 7);
                if (r.anySourceOk) st.setCached(r.ships, r.status, System.currentTimeMillis());
                try {
                    VeraCruz.Position p = VeraCruz.fetch(MainActivity.this);
                    if (p != null) st.setVera(p.inLisbon(), Checker.describe(p));
                    else st.setVera(st.veraWasInLisbon(), "Couldn't read its position just now");
                } catch (Exception e) {
                    st.setVera(st.veraWasInLisbon(), "Couldn't reach the ship tracker (" + e.getMessage() + ")");
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        checkButton.setEnabled(true);
                        checkButton.setText("Check now");
                        if (!r.anySourceOk) {
                            Toast.makeText(MainActivity.this, "Couldn't reach the schedule websites", Toast.LENGTH_LONG).show();
                            statusText.setText(r.status);
                        } else {
                            refreshViews();
                        }
                    }
                });
            }
        }).start();
    }

    void pickTime() {
        new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override public void onTimeSet(TimePicker v, int h, int m) {
                st.setTime(h, m);
                Alarms.scheduleEvening(MainActivity.this);
                refreshViews();
            }
        }, st.hour(), st.minute(), true).show();
    }

    void addVisit() {
        final Calendar c = Calendar.getInstance(Schedule.LISBON);
        c.add(Calendar.DAY_OF_MONTH, 1);
        new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(DatePicker v, final int y, final int mo, final int d) {
                new TimePickerDialog(MainActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker tv, int h, int mi) {
                        visitDetails(String.format(Locale.US, "%04d-%02d-%02d", y, mo + 1, d),
                                String.format(Locale.US, "%02d:%02d", h, mi));
                    }
                }, 10, 0, true).show();
            }
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    void visitDetails(final String date, final String time) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText name = new EditText(this);
        name.setHint("Ship name");
        name.setText(VeraCruz.NAME);
        box.addView(name);
        final EditText pax = new EditText(this);
        pax.setHint("Passengers / people on board (optional)");
        pax.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.addView(pax);
        new AlertDialog.Builder(this)
                .setTitle("Docking " + date + " at " + time)
                .setView(box)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int w) {
                        Ship s = new Ship();
                        s.name = name.getText().toString().trim();
                        if (s.name.length() == 0) s.name = VeraCruz.NAME;
                        s.date = date;
                        s.arrive = time;
                        s.pax = Schedule.digits(pax.getText().toString());
                        s.manual = true;
                        s.source = "added by hand";
                        List<Ship> m = st.manual();
                        m.add(s);
                        st.setManual(m);
                        refreshViews();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------- little view helpers ----------

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(Color.WHITE);
        int p = dp(14);
        c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        if (Build.VERSION.SDK_INT >= 21) c.setElevation(dp(2));
        root.addView(c, lp);
        return c;
    }

    TextView heading(String s) {
        TextView t = text(s, 19, BLUE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 0, 0, dp(4));
        return t;
    }

    TextView small(String s) {
        return text(s, 13, 0xFF5F6B7A);
    }

    TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.START);
        return t;
    }

    Button button(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        return b;
    }

    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
