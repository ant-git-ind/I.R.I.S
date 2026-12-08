package com.liquidlens.app;

import org.json.JSONArray;
import org.json.JSONObject;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.DateWrapper;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Port of build_filters / discover_videos / discover_videos_fallback. */
final class Discovery {
    private static final String API_URL = "https://www.googleapis.com/youtube/v3/search";
    private static final Pattern VID = Pattern.compile("(?:v=|youtu\\.be/|/shorts/|/live/)([A-Za-z0-9_-]{11})");

    private Discovery() {}

    // ------------------------------------------------------------------ filters (build_filters)

    static LinkedHashMap<String, String> buildFilters(String region, String language, String after, String before,
                                                      String event, String duration, boolean geo,
                                                      String lat, String lon, String radius) {
        LinkedHashMap<String, String> f = new LinkedHashMap<>();

        region = region.trim();
        if (!region.isEmpty()) {
            Map<String, String> alias = new HashMap<>();
            alias.put("USA", "US"); alias.put("UNITED STATES", "US"); alias.put("UNITED STATES OF AMERICA", "US");
            alias.put("UK", "GB"); alias.put("UNITED KINGDOM", "GB"); alias.put("INDIA", "IN");
            alias.put("CANADA", "CA"); alias.put("AUSTRALIA", "AU");
            String up = region.toUpperCase();
            String r = alias.containsKey(up) ? alias.get(up) : up;
            if (!r.matches("[A-Z]{2}"))
                throw new IllegalArgumentException("Country/region must be a 2-letter ISO code, e.g. US, IN, GB. Common names such as USA are accepted.");
            f.put("regionCode", r);
        }

        language = language.trim();
        if (!language.isEmpty()) {
            String[][] pairs = {{"ENG", "en"}, {"ENGLISH", "en"}, {"TAM", "ta"}, {"TAMIL", "ta"}, {"TEL", "te"},
                    {"TELUGU", "te"}, {"MAL", "ml"}, {"MALAYALAM", "ml"}, {"HIN", "hi"}, {"HINDI", "hi"},
                    {"SPA", "es"}, {"SPANISH", "es"}, {"FRE", "fr"}, {"FRENCH", "fr"}, {"GER", "de"},
                    {"GERMAN", "de"}, {"JPN", "ja"}, {"JAPANESE", "ja"}, {"KOR", "ko"}, {"KOREAN", "ko"},
                    {"ARA", "ar"}, {"ARABIC", "ar"}, {"POR", "pt"}, {"PORTUGUESE", "pt"}, {"RUS", "ru"},
                    {"RUSSIAN", "ru"}, {"CHI", "zh"}, {"CHINESE", "zh"}};
            Map<String, String> alias = new HashMap<>();
            for (String[] p : pairs) alias.put(p[0], p[1]);
            String l = alias.containsKey(language.toUpperCase()) ? alias.get(language.toUpperCase()) : language.toLowerCase();
            if (!l.matches("[a-z]{2}"))
                throw new IllegalArgumentException("Language must be a 2-letter ISO 639-1 code, e.g. en, ta, hi. Common names and ENG are accepted.");
            f.put("relevanceLanguage", l);
        }

        after = after.trim(); before = before.trim();
        if (!after.isEmpty()) f.put("publishedAfter", parseApiTime(after, false));
        if (!before.isEmpty()) f.put("publishedBefore", parseApiTime(before, true));

        event = event.trim().toLowerCase();
        if (event.equals("live") || event.equals("upcoming") || event.equals("completed")) f.put("eventType", event);
        else if (!event.equals("any") && !event.isEmpty())
            throw new IllegalArgumentException("Broadcast status must be any, live, upcoming, or completed.");

        duration = duration.trim().toLowerCase();
        if (!(duration.equals("any") || duration.equals("short") || duration.equals("medium") || duration.equals("long") || duration.isEmpty()))
            throw new IllegalArgumentException("Duration must be any, short, medium, or long.");
        if (!duration.equals("any") && !duration.isEmpty()) f.put("videoDuration", duration);

        if (geo) {
            lat = lat.trim(); lon = lon.trim();
            if (!lat.isEmpty() && !lon.isEmpty()) {
                double la, lo;
                try { la = Double.parseDouble(lat); lo = Double.parseDouble(lon); }
                catch (NumberFormatException e) { throw new IllegalArgumentException("Latitude and longitude must be numeric."); }
                if (la < -90 || la > 90 || lo < -180 || lo > 180)
                    throw new IllegalArgumentException("Latitude must be -90..90 and longitude -180..180.");
                radius = radius.trim().isEmpty() ? "25km" : radius.trim();
                if (!radius.matches("\\d+(?:\\.\\d+)?km"))
                    throw new IllegalArgumentException("Radius must look like 25km.");
                f.put("location", la + "," + lo);
                f.put("locationRadius", radius);
            }
        }
        return f;
    }

    static String parseApiTime(String v, boolean endOfDate) {
        try {
            Instant ins;
            if (v.length() == 10) {
                LocalDateTime t = LocalDate.parse(v).atStartOfDay();
                if (endOfDate) t = t.plusDays(1);
                ins = t.toInstant(ZoneOffset.UTC);
            } else {
                String n = v.endsWith("Z") ? v.substring(0, v.length() - 1) + "+00:00" : v;
                try { ins = OffsetDateTime.parse(n).toInstant(); }
                catch (DateTimeParseException e) { ins = LocalDateTime.parse(n).toInstant(ZoneOffset.UTC); }
            }
            return DateTimeFormatter.ISO_INSTANT.format(ins.truncatedTo(ChronoUnit.SECONDS));
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Use YYYY-MM-DD or an ISO timestamp such as 2026-11-16T09:30:00Z.");
        }
    }

    // ------------------------------------------------------------------ entry point

    static List<Model.Video> run(String query, Map<String, String> filters, String apiKey, int cap, Session s) throws Exception {
        List<Model.Video> videos;
        s.say("Searching YouTube...");
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            try {
                videos = viaApi(query, filters, apiKey.trim(), cap);
                s.discoverySource = "YouTube Data API v3";
                s.say("[ DISCOVERY ] Source: YouTube Data API v3");
            } catch (Exception e) {
                s.say("[ API SEARCH FAILED ] " + e.getMessage());
                s.say("[ AUTO-FALLBACK ] Switching to direct YouTube search now...");
                videos = viaFallback(query, filters, cap, s);
                s.discoverySource = "Direct YouTube search (on-device engine)";
            }
        } else {
            s.say("[ DISCOVERY ] No API key found; using direct YouTube search fallback.");
            videos = viaFallback(query, filters, cap, s);
            s.discoverySource = "Direct YouTube search (on-device engine)";
        }
        s.say("VIDEO LINKS FOUND: " + videos.size());
        return videos;
    }

    // ------------------------------------------------------------------ Data API (api_search / discover_videos)

    private static JSONObject apiSearch(Map<String, String> params, String key) throws Exception {
        StringBuilder q = new StringBuilder();
        Map<String, String> all = new LinkedHashMap<>(params);
        all.put("key", key); all.put("part", "snippet"); all.put("type", "video"); all.put("maxResults", "50");
        for (Map.Entry<String, String> e : all.entrySet()) {
            if (q.length() > 0) q.append('&');
            q.append(URLEncoder.encode(e.getKey(), "UTF-8")).append('=').append(URLEncoder.encode(e.getValue(), "UTF-8"));
        }
        HttpURLConnection c = (HttpURLConnection) new URL(API_URL + "?" + q).openConnection();
        c.setConnectTimeout(30000); c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "LiquidLens/1.0");
        try {
            int code = c.getResponseCode();
            if (code >= 400) {
                String detail = c.getResponseMessage();
                try {
                    JSONObject err = new JSONObject(readAll(c.getErrorStream())).optJSONObject("error");
                    if (err != null) {
                        detail = err.optString("message", detail);
                        JSONArray errs = err.optJSONArray("errors");
                        List<String> reasons = new ArrayList<>();
                        if (errs != null) for (int i = 0; i < errs.length(); i++) {
                            String r = errs.getJSONObject(i).optString("reason", "");
                            if (!r.isEmpty()) reasons.add(r);
                        }
                        if (!reasons.isEmpty()) detail += " (reason: " + String.join(", ", reasons) + ")";
                    }
                } catch (Exception ignored) { }
                throw new RuntimeException("YouTube Data API returned HTTP " + code + ": " + detail);
            }
            return new JSONObject(readAll(c.getInputStream()));
        } finally { c.disconnect(); }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        return bo.toString("UTF-8");
    }

    private static List<Model.Video> viaApi(String query, Map<String, String> filters, String key, int cap) throws Exception {
        List<Model.Video> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String pageToken = null;
        while (found.size() < cap) {
            Map<String, String> p = new LinkedHashMap<>();
            p.put("q", query); p.putAll(filters);
            if (pageToken != null) p.put("pageToken", pageToken);
            JSONObject data = apiSearch(p, key);
            JSONArray items = data.optJSONArray("items");
            if (items != null) for (int i = 0; i < items.length() && found.size() < cap; i++) {
                JSONObject item = items.getJSONObject(i);
                JSONObject idObj = item.optJSONObject("id");
                String id = idObj == null ? "" : idObj.optString("videoId", "");
                if (id.isEmpty() || !seen.add(id)) continue;
                JSONObject sn = item.optJSONObject("snippet");
                Model.Video v = new Model.Video();
                v.id = id; v.url = "https://www.youtube.com/watch?v=" + id;
                v.title = sn == null ? "" : sn.optString("title", "");
                v.channel = sn == null ? "" : sn.optString("channelTitle", "");
                v.publishedAt = sn == null ? "" : sn.optString("publishedAt", "");
                found.add(v);
            }
            pageToken = data.optString("nextPageToken", "");
            if (pageToken.isEmpty()) break;
        }
        return found;
    }

    // ------------------------------------------------------------------ fallback (yt-dlp ytsearch replacement)

    private static Instant parseInstant(String v) {
        if (v == null || v.isEmpty()) return null;
        try { return Instant.parse(v); } catch (Exception e) { return null; }
    }

    private static List<Model.Video> viaFallback(String query, Map<String, String> filters, int cap, Session s) throws Exception {
        s.say("[ FALLBACK ] YouTube Data API unavailable/quota exceeded or no key set.");
        s.say("[ FALLBACK ] Searching YouTube directly with the built-in extractor; no API key or quota used.");

        String region = filters.get("regionCode"), lang = filters.get("relevanceLanguage");
        if (region != null || lang != null) {
            NewPipe.setupLocalization(new Localization(lang != null ? lang : "en", region != null ? region : "IN"),
                    new ContentCountry(region != null ? region : "IN"));
        }

        Instant after = parseInstant(filters.get("publishedAfter"));
        Instant before = parseInstant(filters.get("publishedBefore"));
        String durationFilter = filters.containsKey("videoDuration") ? filters.get("videoDuration") : "any";
        String eventFilter = filters.containsKey("eventType") ? filters.get("eventType") : "any";

        StreamingService yt = ServiceList.YouTube;
        SearchQueryHandler handler = yt.getSearchQHFactory().fromQuery(query,
                Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS), "");
        SearchInfo info = SearchInfo.getInfo(yt, handler);

        List<Model.Video> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        consume(info.getRelatedItems(), found, seen, after, before, durationFilter, eventFilter, cap);
        Page next = info.getNextPage();
        int pages = 0;
        while (found.size() < cap && next != null && Page.isValid(next) && pages++ < 60) {
            ListExtractor.InfoItemsPage<InfoItem> page = SearchInfo.getMoreItems(yt, handler, next);
            consume(page.getItems(), found, seen, after, before, durationFilter, eventFilter, cap);
            next = page.getNextPage();
        }

        if (filters.containsKey("location"))
            s.say("[ FALLBACK NOTE ] Filming-coordinate filters are only available through the Data API.");
        if (eventFilter.equals("upcoming"))
            s.say("[ FALLBACK NOTE ] Upcoming-premiere detection is not exposed by direct search.");
        if (after != null || before != null)
            s.say("[ FALLBACK NOTE ] Publication-date filtering uses YouTube's relative upload dates (approximate).");
        return found;
    }

    private static void consume(List<InfoItem> items, List<Model.Video> found, Set<String> seen, Instant after,
                                Instant before, String durationFilter, String eventFilter, int cap) {
        for (InfoItem it : items) {
            if (found.size() >= cap) return;
            if (!(it instanceof StreamInfoItem)) continue;
            StreamInfoItem si = (StreamInfoItem) it;
            Matcher m = VID.matcher(si.getUrl() == null ? "" : si.getUrl());
            if (!m.find()) continue;
            String id = m.group(1);
            if (!seen.add(id)) continue;

            DateWrapper dw = si.getUploadDate();
            Instant published = dw == null ? null : dw.getInstant();
            if (after != null && (published == null || published.isBefore(after))) continue;
            if (before != null && (published == null || published.isAfter(before))) continue;

            long dur = si.getDuration();   // seconds, -1 when unknown
            if (!durationFilter.equals("any")) {
                if (dur < 0) continue;
                if (durationFilter.equals("short") && dur > 240) continue;
                if (durationFilter.equals("medium") && !(dur > 240 && dur <= 1200)) continue;
                if (durationFilter.equals("long") && dur <= 1200) continue;
            }
            boolean live = si.getStreamType() == StreamType.LIVE_STREAM || si.getStreamType() == StreamType.AUDIO_LIVE_STREAM;
            if (eventFilter.equals("live") && !live) continue;
            if (eventFilter.equals("upcoming")) continue;
            if (eventFilter.equals("completed") && live) continue;

            Model.Video v = new Model.Video();
            v.id = id; v.url = "https://www.youtube.com/watch?v=" + id;
            v.title = si.getName() == null || si.getName().isEmpty() ? "(title unavailable)" : si.getName();
            v.channel = si.getUploaderName() == null ? "" : si.getUploaderName();
            v.publishedAt = published == null ? "" : published.toString();
            v.durationSeconds = dur;
            v.source = "On-device direct YouTube search";
            found.add(v);
        }
    }
}
