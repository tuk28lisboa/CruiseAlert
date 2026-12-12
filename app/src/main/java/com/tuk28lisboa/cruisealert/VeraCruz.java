package com.tuk28lisboa.cruisealert;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Caravela Vera Cruz (Aporvela replica caravel, MMSI 263804290) has no published
 * schedule, so we follow its live AIS position and check whether it is in Lisbon.
 */
public class VeraCruz {
    public static final String NAME = "Caravela Vera Cruz";
    static final String URL = "https://www.myshiptracking.com/vessels/vera-cruz-mmsi-263804290-imo-0";

    /** Lisbon waterfront on the Tagus: Oeiras/Paço de Arcos to Parque das Nações, incl. the south bank. */
    static final double LAT_MIN = 38.65, LAT_MAX = 38.80, LON_MIN = -9.33, LON_MAX = -9.03;

    public static class Position {
        public double lat, lon;
        public String reported = "";   // as written on the page, e.g. "2026-12-08 15:48"
        public boolean inLisbon() {
            return lat >= LAT_MIN && lat <= LAT_MAX && lon >= LON_MIN && lon <= LON_MAX;
        }
    }

    static final Pattern COORDS = Pattern.compile("(-?\\d{1,2}\\.\\d{3,7})\\s*°?\\s*/\\s*(-?\\d{1,3}\\.\\d{3,7})\\s*°?");
    static final Pattern LATLON_LABELS = Pattern.compile("latitude\\s*:?\\s*(-?\\d{1,2}\\.\\d{3,7}).{0,200}?longitude\\s*:?\\s*(-?\\d{1,3}\\.\\d{3,7})", Pattern.CASE_INSENSITIVE);
    static final Pattern REPORTED = Pattern.compile("reported on\\s*(\\d{4}-\\d{2}-\\d{2}\\s+\\d{2}:\\d{2})", Pattern.CASE_INSENSITIVE);
    static final Pattern ANY_STAMP = Pattern.compile("(\\d{4}-\\d{2}-\\d{2}\\s+\\d{2}:\\d{2})");

    /** Returns null when the position can't be read. Runs on a background thread. */
    public static Position fetch(android.content.Context ctx) throws Exception {
        String text = Schedule.text(Schedule.removeBlocks(WebFetch.smart(ctx, URL)));
        Position p = new Position();
        Matcher m = LATLON_LABELS.matcher(text);
        boolean found = false;
        if (m.find()) {
            p.lat = Double.parseDouble(m.group(1));
            p.lon = Double.parseDouble(m.group(2));
            found = true;
        }
        if (!found) {
            m = COORDS.matcher(text);
            while (m.find()) {
                double a = Double.parseDouble(m.group(1)), b = Double.parseDouble(m.group(2));
                if (Math.abs(a) <= 90 && !(a == 0 && b == 0)) {
                    p.lat = a;
                    p.lon = b;
                    found = true;
                    break;
                }
            }
        }
        if (!found) return null;
        Matcher r = REPORTED.matcher(text);
        if (r.find()) p.reported = r.group(1) + " UTC";
        else {
            r = ANY_STAMP.matcher(text);
            if (r.find()) p.reported = r.group(1) + " UTC";
        }
        return p;
    }
}
