package com.tuk28lisboa.cruisealert;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** The actual work: download, compare, notify. Always called on a background thread. */
public class Checker {

    /** Evening check: tell the user about tomorrow's ships. */
    public static void nightly(Context c, boolean forceNotify) {
        Store st = new Store(c);
        Schedule.Result r = Schedule.fetch(c, 7);
        if (r.anySourceOk) st.setCached(r.ships, r.status, System.currentTimeMillis());

        String tomorrow = Schedule.tomorrowKey();
        List<Ship> list = new ArrayList<Ship>();
        if (r.anySourceOk) list.addAll(Schedule.forDate(r.ships, tomorrow));
        for (Ship m : Schedule.forDate(st.manual(), tomorrow)) {
            boolean dup = false;
            for (Ship s : list) if (Schedule.sameShip(s.name, m.name)) dup = true;
            if (!dup) list.add(m);
        }
        list = Schedule.forDate(list, tomorrow); // sorts by time

        // Vera Cruz: refresh where it is, mention it if it's in Lisbon
        String veraLine = null;
        try {
            VeraCruz.Position p = VeraCruz.fetch(c);
            if (p != null) {
                st.setVera(p.inLisbon(), describe(p));
                if (p.inLisbon()) veraLine = "⛵ " + VeraCruz.NAME + " is in Lisbon now (position " + p.reported + ")";
            }
        } catch (Exception ignored) {
        }

        String dayName = dayName(tomorrow);
        if (!r.anySourceOk && list.isEmpty()) {
            Notifier.show(c, Notifier.ID_TOMORROW, "Couldn't check tomorrow's cruise ships",
                    "The schedule websites didn't answer. Open Cruise Alert to try again.\n" + r.status);
            return;
        }
        if (list.isEmpty()) {
            if (st.notifyWhenNone() || forceNotify) {
                Notifier.show(c, Notifier.ID_TOMORROW, "No cruise ships in Lisbon " + dayName,
                        veraLine != null ? veraLine : "Nothing scheduled.");
            }
            return;
        }
        int total = 0;
        StringBuilder body = new StringBuilder();
        for (Ship s : list) {
            total += s.pax;
            if (body.length() > 0) body.append("\n");
            body.append("🚢 ").append(s.describe());
        }
        if (veraLine != null) body.append("\n").append(veraLine);
        String title = list.size() + (list.size() == 1 ? " ship" : " ships") + " in Lisbon " + dayName
                + (total > 0 ? String.format(Locale.US, " · up to %,d passengers", total) : "");
        Notifier.show(c, Notifier.ID_TOMORROW, title, body.toString());
    }

    /** Every few hours: did the Vera Cruz just arrive in Lisbon? */
    public static void vera(Context c) {
        Store st = new Store(c);
        try {
            VeraCruz.Position p = VeraCruz.fetch(c);
            if (p == null) return;
            boolean was = st.veraWasInLisbon();
            boolean now = p.inLisbon();
            st.setVera(now, describe(p));
            if (now && !was && st.veraAlerts()) {
                Notifier.show(c, Notifier.ID_VERA, VeraCruz.NAME + " has arrived in Lisbon",
                        "Position reported " + p.reported + String.format(Locale.US, " (%.4f, %.4f)", p.lat, p.lon));
            }
        } catch (Exception ignored) {
        }
    }

    static String describe(VeraCruz.Position p) {
        return (p.inLisbon() ? "In Lisbon" : "Away from Lisbon")
                + String.format(Locale.US, " · %.4f, %.4f", p.lat, p.lon)
                + (p.reported.length() > 0 ? " · reported " + p.reported : "");
    }

    /** "tomorrow (Sun 13 Dec)" */
    static String dayName(String key) {
        Calendar cal = Schedule.parseKey(key);
        if (cal == null) return "tomorrow";
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK);
        f.setTimeZone(Schedule.LISBON);
        return "tomorrow (" + f.format(cal.getTime()) + ")";
    }
}
