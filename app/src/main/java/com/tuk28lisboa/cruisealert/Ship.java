package com.tuk28lisboa.cruisealert;

import org.json.JSONException;
import org.json.JSONObject;

/** One ship call in Lisbon on one day. */
public class Ship {
    public String name = "";
    public String line = "";      // cruise line, may be empty
    public String date = "";      // yyyy-MM-dd (Lisbon)
    public String arrive = "";    // "08:00", or "" when not published
    public String depart = "";    // "18:00", "13 Dec 18:00", or ""
    public int pax = 0;           // passenger capacity, 0 = unknown
    public String source = "";    // where it came from
    public boolean manual = false;
    public String link = "";      // ship page on cruisemapper

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("name", name);
            o.put("line", line);
            o.put("date", date);
            o.put("arrive", arrive);
            o.put("depart", depart);
            o.put("pax", pax);
            o.put("source", source);
            o.put("manual", manual);
            o.put("link", link);
        } catch (JSONException ignored) {
        }
        return o;
    }

    public static Ship fromJson(JSONObject o) {
        Ship s = new Ship();
        s.name = o.optString("name", "");
        s.line = o.optString("line", "");
        s.date = o.optString("date", "");
        s.arrive = o.optString("arrive", "");
        s.depart = o.optString("depart", "");
        s.pax = o.optInt("pax", 0);
        s.source = o.optString("source", "");
        s.manual = o.optBoolean("manual", false);
        s.link = o.optString("link", "");
        return s;
    }

    /** "08:00 · Iona (P&O Cruises) · 5,200 passengers · leaves 18:00" */
    public String describe() {
        StringBuilder b = new StringBuilder();
        b.append(arrive.length() > 0 ? arrive : "time n/a");
        b.append(" · ").append(name);
        if (line.length() > 0) b.append(" (").append(line).append(")");
        b.append(" · ");
        b.append(pax > 0 ? String.format(java.util.Locale.US, "up to %,d passengers", pax) : "capacity n/a");
        if (depart.length() > 0) b.append(" · leaves ").append(depart);
        return b.toString();
    }

    /** sort key: ships with a time first, by time */
    public String sortKey() {
        return (arrive.matches("\\d\\d:\\d\\d") ? arrive : "99:99") + name;
    }
}
