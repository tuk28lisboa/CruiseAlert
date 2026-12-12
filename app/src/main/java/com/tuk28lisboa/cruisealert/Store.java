package com.tuk28lisboa.cruisealert;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** Settings and saved data, kept on the phone. */
public class Store {
    private final SharedPreferences p;

    public Store(Context c) {
        p = c.getSharedPreferences("cruisealert", Context.MODE_PRIVATE);
    }

    // when the evening alert goes off (default 20:00)
    public int hour() { return p.getInt("hour", 20); }
    public int minute() { return p.getInt("minute", 0); }
    public void setTime(int h, int m) { p.edit().putInt("hour", h).putInt("minute", m).apply(); }

    public boolean notifyWhenNone() { return p.getBoolean("notifyNone", false); }
    public void setNotifyWhenNone(boolean b) { p.edit().putBoolean("notifyNone", b).apply(); }

    public boolean veraAlerts() { return p.getBoolean("veraAlerts", true); }
    public void setVeraAlerts(boolean b) { p.edit().putBoolean("veraAlerts", b).apply(); }

    // last download of the schedule
    public List<Ship> cached() { return read("cache"); }
    public void setCached(List<Ship> ships, String status, long when) {
        p.edit().putString("cache", write(ships)).putString("status", status).putLong("checked", when).apply();
    }
    public String status() { return p.getString("status", ""); }
    public long checked() { return p.getLong("checked", 0); }

    // visits added by hand (e.g. the Vera Cruz when Aporvela announces it)
    public List<Ship> manual() { return read("manual"); }
    public void setManual(List<Ship> ships) { p.edit().putString("manual", write(ships)).apply(); }

    // Vera Cruz tracking
    public boolean veraWasInLisbon() { return p.getBoolean("veraIn", false); }
    public String veraInfo() { return p.getString("veraInfo", "Not checked yet"); }
    public void setVera(boolean inLisbon, String info) {
        p.edit().putBoolean("veraIn", inLisbon).putString("veraInfo", info).apply();
    }

    private List<Ship> read(String key) {
        List<Ship> out = new ArrayList<Ship>();
        try {
            JSONArray a = new JSONArray(p.getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Ship.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) {
        }
        return out;
    }

    private static String write(List<Ship> ships) {
        JSONArray a = new JSONArray();
        for (Ship s : ships) a.put(s.toJson());
        return a.toString();
    }
}
