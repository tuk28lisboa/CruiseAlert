package com.tuk28lisboa.cruisealert;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the Lisbon cruise schedule from two public websites and merges them:
 *  - cruisedig.com  : arrival/departure times and passenger numbers
 *  - cruisemapper.com: a second list of ships and times (fills gaps)
 * The parsing looks at the visible text rather than the page design, so small
 * design changes on the websites shouldn't break it.
 */
public class Schedule {

    public static final TimeZone LISBON = TimeZone.getTimeZone("Europe/Lisbon");
    static final String CRUISEDIG = "https://cruisedig.com/ports/lisbon-portugal/arrivals";
    static final String CRUISEMAPPER = "https://www.cruisemapper.com/ports/lisbon-port-65?month=";

    /** Result of one check. */
    public static class Result {
        public List<Ship> ships = new ArrayList<Ship>();
        public String status = "";       // human-readable source report
        public boolean anySourceOk = false;
    }

    static final String[] MONTHS = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"};

    // ---------- public entry ----------

    /** Fetch everything for the next few days (today .. today+days). Runs on a background thread. */
    public static Result fetch(Context ctx, int days) {
        Result r = new Result();
        Calendar today = Calendar.getInstance(LISBON);
        List<Ship> dig = new ArrayList<Ship>();
        List<Ship> mapper = new ArrayList<Ship>();
        StringBuilder st = new StringBuilder();

        try {
            dig = parseCruiseDig(WebFetch.smart(ctx, CRUISEDIG), today);
            st.append("cruisedig.com: ").append(dig.size()).append(" calls");
            if (dig.size() > 0) r.anySourceOk = true;
        } catch (Exception e) {
            st.append("cruisedig.com: not available (").append(e.getMessage()).append("), using cruisemapper only");
        }
        st.append("\n");

        // CruiseMapper is by month: this month, plus next month when the window crosses into it
        List<String> months = new ArrayList<String>();
        for (int d = 0; d <= days; d++) {
            Calendar c = (Calendar) today.clone();
            c.add(Calendar.DAY_OF_MONTH, d);
            String m = String.format(Locale.US, "%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1);
            if (!months.contains(m)) months.add(m);
        }
        int mapperCount = 0;
        String mapperErr = null;
        for (String m : months) {
            try {
                List<Ship> got = parseCruiseMapper(WebFetch.smart(ctx, CRUISEMAPPER + m));
                mapper.addAll(got);
                mapperCount += got.size();
            } catch (Exception e) {
                mapperErr = e.getMessage();
            }
        }
        if (mapperCount > 0) {
            r.anySourceOk = true;
            st.append("cruisemapper.com: ").append(mapperCount).append(" calls");
        } else {
            st.append("cruisemapper.com: ").append(mapperErr != null ? "failed (" + mapperErr + ")" : "no calls found");
        }

        r.ships = merge(dig, mapper);
        if (ctx != null) {
            int looked = fillCapacity(ctx, r.ships);
            if (looked > 0) st.append("\nship capacities looked up: ").append(looked);
        }
        r.status = st.toString();
        return r;
    }

    public static String dateKey(Calendar c) {
        return String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    public static String tomorrowKey() {
        Calendar c = Calendar.getInstance(LISBON);
        c.add(Calendar.DAY_OF_MONTH, 1);
        return dateKey(c);
    }

    public static List<Ship> forDate(List<Ship> all, String date) {
        List<Ship> out = new ArrayList<Ship>();
        for (Ship s : all) if (s.date.equals(date)) out.add(s);
        Collections.sort(out, new Comparator<Ship>() {
            @Override public int compare(Ship a, Ship b) { return a.sortKey().compareTo(b.sortKey()); }
        });
        return out;
    }

    // ---------- cruisedig.com ----------

    static final Pattern SHIP_LINK = Pattern.compile("href=\"(?:https?://(?:www\\.)?cruisedig\\.com)?/ships/([a-z0-9\\-_]+)[\"/?#]", Pattern.CASE_INSENSITIVE);
    static final Pattern SHORT_DATE = Pattern.compile("\\b(?:mon|tue|wed|thu|fri|sat|sun)[a-z]*,?\\s+(\\d{1,2})\\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?(?:,?\\s+(\\d{4}))?", Pattern.CASE_INSENSITIVE);
    static final Pattern TIME_OR_NA = Pattern.compile("(\\b\\d{1,2}:\\d{2}\\s*(?:[ap]\\.?\\s?m\\b\\.?)?)|(not yet published|not published|\\btba\\b|\\bn/a\\b)", Pattern.CASE_INSENSITIVE);
    static final Pattern PAX_AFTER = Pattern.compile("(\\d{1,2}[,.\\s]?\\d{3}|\\d{2,4})\\s*(?:passengers|pax|guests)", Pattern.CASE_INSENSITIVE);
    static final Pattern PAX_BEFORE = Pattern.compile("(?:passengers|pax|guests)\\s*:?\\s*(\\d{1,2}[,.]?\\d{3}|\\d{2,4})", Pattern.CASE_INSENSITIVE);
    static final Pattern LINE_LINK = Pattern.compile("href=\"[^\"]*/(?:cruise-lines?|lines?|cruiselines?)/[^\"]*\"[^>]*>(.*?)</a>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    static List<Ship> parseCruiseDig(String html, Calendar today) {
        List<Ship> out = new ArrayList<Ship>();
        html = removeBlocks(html);
        // each entry starts at the first link to its ship page (picture, then name)
        List<Integer> starts = new ArrayList<Integer>();
        List<String> slugs = new ArrayList<String>();
        Matcher m = SHIP_LINK.matcher(html);
        String prev = null;
        while (m.find()) {
            String slug = m.group(1).toLowerCase(Locale.US);
            if (!slug.equals(prev)) {
                int a = html.lastIndexOf("<a", m.start());
                starts.add(a >= 0 ? a : m.start());
                slugs.add(slug);
            }
            prev = slug;
        }
        for (int i = 0; i < starts.size(); i++) {
            int end = i + 1 < starts.size() ? starts.get(i + 1) : Math.min(html.length(), starts.get(i) + 6000);
            String chunk = html.substring(starts.get(i), end);
            String text = text(chunk);
            Matcher dm = SHORT_DATE.matcher(text);
            if (!dm.find()) continue;
            int day = Integer.parseInt(dm.group(1));
            int month = monthIndex(dm.group(2));
            int year = dm.group(3) != null ? Integer.parseInt(dm.group(3)) : guessYear(month, day, today);

            Ship s = new Ship();
            s.source = "cruisedig";
            s.date = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day);
            s.name = shipName(chunk, slugs.get(i));

            // times come after the date: first = arrival, second = departure
            String after = text.substring(dm.end());
            Matcher tm = TIME_OR_NA.matcher(after);
            List<String> times = new ArrayList<String>();
            while (tm.find() && times.size() < 2) times.add(tm.group(1) != null ? to24h(tm.group(1)) : "");
            // if the page puts times before the date, look there instead
            if (times.isEmpty()) {
                tm = TIME_OR_NA.matcher(text);
                while (tm.find() && times.size() < 2) times.add(tm.group(1) != null ? to24h(tm.group(1)) : "");
            }
            if (times.size() > 0) s.arrive = times.get(0);
            if (times.size() > 1) s.depart = times.get(1);

            Matcher pm = PAX_AFTER.matcher(text);
            if (pm.find()) s.pax = digits(pm.group(1));
            else {
                pm = PAX_BEFORE.matcher(text);
                if (pm.find()) s.pax = digits(pm.group(1));
            }
            Matcher lm = LINE_LINK.matcher(chunk);
            if (lm.find()) s.line = text(lm.group(1));
            if (s.name.length() > 0) out.add(s);
        }
        return out;
    }

    static String shipName(String chunk, String slug) {
        Pattern p = Pattern.compile("<a[^>]*/ships/" + Pattern.quote(slug) + "[^>]*>(.*?)</a>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Matcher m = p.matcher(chunk);
        while (m.find()) {
            String t = text(m.group(1));
            if (t.length() > 1 && t.length() < 60) return t;
        }
        // fall back to the link's name: "mein-schiff-7" -> "Mein Schiff 7"
        StringBuilder b = new StringBuilder();
        for (String w : slug.replace('_', '-').split("-")) {
            if (w.length() == 0) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }

    // ---------- cruisemapper.com ----------

    static final Pattern LONG_DATE = Pattern.compile("(\\d{1,2})\\s+(january|february|march|april|may|june|july|august|september|october|november|december),?\\s+(\\d{4})", Pattern.CASE_INSENSITIVE);
    static final Pattern HHMM = Pattern.compile("(?:(\\d{1,2})\\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*,?\\s+)?(\\d{1,2}):(\\d{2})", Pattern.CASE_INSENSITIVE);
    static final Pattern ALT = Pattern.compile("alt=\"([^\"]+)\"", Pattern.CASE_INSENSITIVE);
    static final Pattern MAPPER_SHIP_LINK = Pattern.compile("href=\"((?:https?://(?:www\\.)?cruisemapper\\.com)?/ships/[^\"#?]+)\"", Pattern.CASE_INSENSITIVE);

    /** "P&O Cruises Cruises cruise line" -> "P&O Cruises" */
    static String cleanLine(String alt) {
        String a = alt.replaceAll("(?i)\\s*cruise\\s*line\\s*$", "").replaceAll("(?i)\\s*logo\\s*$", "").trim();
        a = a.replaceAll("(?i)\\b(cruises?)\\s+cruises\\b", "$1").replaceAll("(?i)\\bcruises\\s+cruises\\b", "Cruises");
        return a.trim();
    }

    // ---------- ship capacity (from the ship's own CruiseMapper page) ----------

    static final Pattern CAP_CELL = Pattern.compile("passengers\\s*</t[dh]>\\s*<td[^>]*>(.*?)</td>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    static final Pattern CAP_TEXT = Pattern.compile("\\bpassengers\\s*:?\\s*(\\d{1,2}[,.]\\d{3}|\\d{2,4})\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern NUM = Pattern.compile("(\\d{1,2}[,.]\\d{3}|\\d{2,4})");

    static int parseCapacity(String html) {
        Matcher m = CAP_CELL.matcher(html);
        while (m.find()) {
            Matcher n = NUM.matcher(text(m.group(1)));
            if (n.find()) { int v = digits(n.group(1)); if (v >= 20 && v <= 10000) return v; }
        }
        m = CAP_TEXT.matcher(text(removeBlocks(html)));
        while (m.find()) { int v = digits(m.group(1)); if (v >= 20 && v <= 10000) return v; }
        return 0;
    }

    /** Fill in missing passenger numbers with each ship's capacity; remembered per ship. Returns how many pages were opened. */
    static int fillCapacity(Context ctx, List<Ship> ships) {
        SharedPreferences cap = ctx.getSharedPreferences("capacity", Context.MODE_PRIVATE);
        int opened = 0;
        for (Ship s : ships) {
            if (s.pax > 0) { if (cap.getInt(norm(s.name), 0) == 0) cap.edit().putInt(norm(s.name), s.pax).apply(); continue; }
            int known = cap.getInt(norm(s.name), 0);
            if (known > 0) { s.pax = known; continue; }
            if (s.link.length() == 0 || opened >= 30) continue;
            if (cap.getLong("tried_" + norm(s.name), 0) > System.currentTimeMillis() - 24 * 3600 * 1000L) continue;
            opened++;
            cap.edit().putLong("tried_" + norm(s.name), System.currentTimeMillis()).apply();
            try {
                int v = parseCapacity(WebFetch.smart(ctx, s.link));
                if (v > 0) { s.pax = v; cap.edit().putInt(norm(s.name), v).apply(); }
            } catch (Exception ignored) {
            }
        }
        // same ship on other days
        for (Ship s : ships) if (s.pax == 0) s.pax = cap.getInt(norm(s.name), 0);
        return opened;
    }

    static List<Ship> parseCruiseMapper(String html) {
        List<Ship> out = new ArrayList<Ship>();
        html = removeBlocks(html);
        String[] rows = html.split("(?i)<tr[\\s>]");
        for (String row : rows) {
            int e = row.toLowerCase(Locale.US).indexOf("</tr>");
            if (e >= 0) row = row.substring(0, e);
            String[] cells = row.split("(?i)<td[\\s>]");
            if (cells.length < 5) continue;
            Matcher dm = LONG_DATE.matcher(text(cells[1]));
            if (!dm.find()) continue;
            int day = Integer.parseInt(dm.group(1));
            int month = monthIndex(dm.group(2));
            int year = Integer.parseInt(dm.group(3));

            Ship s = new Ship();
            s.source = "cruisemapper";
            s.date = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day);
            s.name = text(cells[2]);
            if (s.name.length() == 0 || s.name.length() > 60) continue;
            Matcher hm = MAPPER_SHIP_LINK.matcher(cells[2]);
            if (hm.find()) {
                String h = hm.group(1);
                s.link = h.startsWith("http") ? h : "https://www.cruisemapper.com" + (h.startsWith("/") ? "" : "/") + h;
            }
            Matcher am = ALT.matcher(cells[2]);
            while (am.find()) {
                String alt = cleanLine(text(am.group(1)));
                if (alt.length() > 1 && !alt.equalsIgnoreCase(s.name)) { s.line = alt; break; }
            }
            s.arrive = mapperTime(text(cells[3]), s.date);
            s.depart = mapperTime(text(cells[4]), s.date);
            out.add(s);
        }
        return out;
    }

    /** "08:00" -> "08:00"; "12 Dec, 14:00" -> "12 Dec 14:00"; nonsense "01 Jan, 02:00" placeholder -> "" */
    static String mapperTime(String cell, String date) {
        Matcher m = HHMM.matcher(cell);
        if (!m.find()) return "";
        String hhmm = String.format(Locale.US, "%02d:%s", Integer.parseInt(m.group(3)), m.group(4));
        if (m.group(1) == null) return hhmm;
        int d = Integer.parseInt(m.group(1));
        int mon = monthIndex(m.group(2));
        // the site shows "01 Jan, 02:00" when it doesn't know; only trust it around New Year
        if (d == 1 && mon == 0 && hhmm.equals("02:00") && !(date.endsWith("-12-31") || date.endsWith("-01-01"))) return "";
        String cap = MONTHS[mon].substring(0, 1).toUpperCase(Locale.US) + MONTHS[mon].substring(1);
        return d + " " + cap + " " + hhmm;
    }

    // ---------- merging ----------

    static List<Ship> merge(List<Ship> dig, List<Ship> mapper) {
        List<Ship> out = new ArrayList<Ship>(dig);
        for (Ship m : mapper) {
            Ship match = null;
            for (Ship d : dig) {
                if (d.date.equals(m.date) && sameShip(d.name, m.name)) { match = d; break; }
            }
            if (match == null) {
                // cruisedig only lists arrival days; a ship staying overnight shows up here on its second day
                for (Ship d : dig) {
                    if (sameShip(d.name, m.name) && dayBefore(d.date, m.date)) {
                        m.arrive = "already docked";
                        if (m.depart.length() == 0) m.depart = d.depart;
                        m.pax = d.pax;
                        if (m.line.length() == 0) m.line = d.line;
                        m.source = "cruisemapper (in port since " + d.date.substring(8) + ")";
                        break;
                    }
                }
                // no passenger count yet? borrow it from any other call of the same ship
                if (m.pax == 0) {
                    for (Ship d : dig) if (d.pax > 0 && sameShip(d.name, m.name)) { m.pax = d.pax; break; }
                }
                out.add(m);
            } else {
                if (match.arrive.length() == 0) match.arrive = m.arrive;
                if (match.depart.length() == 0) match.depart = m.depart;
                if (match.line.length() == 0) match.line = m.line;
                if (match.link.length() == 0) match.link = m.link;
            }
        }
        return out;
    }

    static boolean dayBefore(String a, String b) {
        Calendar c = parseKey(a);
        if (c == null) return false;
        c.add(Calendar.DAY_OF_MONTH, 1);
        return dateKey(c).equals(b);
    }

    public static Calendar parseKey(String key) {
        try {
            Calendar c = Calendar.getInstance(LISBON);
            c.clear();
            c.set(Integer.parseInt(key.substring(0, 4)), Integer.parseInt(key.substring(5, 7)) - 1, Integer.parseInt(key.substring(8, 10)), 12, 0, 0);
            return c;
        } catch (Exception e) {
            return null;
        }
    }

    static boolean sameShip(String a, String b) {
        String x = norm(a), y = norm(b);
        if (x.length() < 3 || y.length() < 3) return x.equals(y);
        return x.equals(y) || (Math.min(x.length(), y.length()) >= 4 && (x.contains(y) || y.contains(x)));
    }

    static String norm(String s) {
        String t = " " + s.toLowerCase(Locale.US) + " ";
        t = t.replaceAll("\\biv\\b", "4").replaceAll("\\biii\\b", "3").replaceAll("\\bii\\b", "2");
        t = t.replaceAll("\\b(ms|mv|ss|the|msc|fred olsen|aida)\\b", " ");
        return t.replaceAll("[^a-z0-9]", "");
    }

    // ---------- small helpers ----------

    static int monthIndex(String m) {
        String k = m.toLowerCase(Locale.US).substring(0, 3);
        for (int i = 0; i < 12; i++) if (MONTHS[i].equals(k)) return i;
        return 0;
    }

    /** Pages often leave out the year: pick the one that puts the date closest to today. */
    static int guessYear(int month, int day, Calendar today) {
        int y = today.get(Calendar.YEAR);
        int todayMonth = today.get(Calendar.MONTH);
        if (month < todayMonth - 2) return y + 1;   // e.g. "Jan" seen in December
        if (month > todayMonth + 9) return y - 1;
        return y;
    }

    static String to24h(String t) {
        String s = t.toLowerCase(Locale.US).replace(".", "").replaceAll("\\s", "");
        boolean pm = s.contains("p"), am = s.contains("a");
        s = s.replaceAll("[apm:]+$", "").replaceAll("[a-z]", "");
        String[] p = s.split(":");
        if (p.length < 2) return "";
        int h, mi;
        try {
            h = Integer.parseInt(p[0]);
            mi = Integer.parseInt(p[1].length() > 2 ? p[1].substring(0, 2) : p[1]);
        } catch (NumberFormatException e) {
            return "";
        }
        if (pm && h < 12) h += 12;
        if (am && h == 12) h = 0;
        if (h > 23 || mi > 59) return "";
        return String.format(Locale.US, "%02d:%02d", h, mi);
    }

    static int digits(String s) {
        String d = s.replaceAll("[^0-9]", "");
        try {
            return d.length() == 0 ? 0 : Integer.parseInt(d);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static String removeBlocks(String html) {
        return html.replaceAll("(?is)<script.*?</script>", " ")
                .replaceAll("(?is)<style.*?</style>", " ")
                .replaceAll("(?is)<!--.*?-->", " ");
    }

    /** HTML -> plain text on one line. */
    static String text(String html) {
        String t = html.replaceAll("(?s)<[^>]*>", " ");
        // a tag cut in half at the start of a chunk
        int gt = t.indexOf('>'), lt = t.indexOf('<');
        if (gt >= 0 && (lt < 0 || gt < lt) && gt < 300) t = t.substring(gt + 1);
        t = t.replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&#039;", "'").replace("&rsquo;", "'").replace("&#8217;", "'")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&middot;", "·");
        t = t.replaceAll("&#x?[0-9a-fA-F]+;", " ");
        return t.replaceAll("\\s+", " ").trim();
    }
}
