package com.liquidlens.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Process-wide state so a scan keeps running (and the UI can re-attach) independent of the Activity. */
final class Session {
    static final Session I = new Session();
    static final int LOG = 1, DISCOVERY = 2, VIDEO_START = 3, PROGRESS = 4, VIDEO_DONE = 5, QUEUE = 6, FINISHED = 7;

    interface Listener { void on(int what); }

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    // ---- user inputs
    String refPath = "";
    String query = "";
    String apiKey = "";
    LinkedHashMap<String, String> filters = new LinkedHashMap<>();
    Model.Args args = new Model.Args();

    // ---- discovery
    volatile boolean discovering;
    String discoveryError = "";
    String discoverySource = "";
    List<Model.Video> videos = new ArrayList<>();
    int selectCount = 1;

    // ---- scan
    volatile boolean scanning, finished, cancelled;
    ScanEngine engine;
    int curIndex, curTotal;
    Model.Video curVideo;
    volatile int doneFrames, totalFrames, faceHits, objectHits;
    volatile double rate, eta, elapsed, queueElapsed, queueRemaining;
    final List<Model.VideoResult> results = new CopyOnWriteArrayList<>();
    String summaryPath = "";
    double totalSeconds;
    int workersUsed;

    private final ArrayList<String> log = new ArrayList<>();

    void addListener(Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    void removeListener(Listener l) { listeners.remove(l); }

    void fire(final int what) {
        main.post(() -> { for (Listener l : listeners) l.on(what); });
    }

    void say(String line) {
        synchronized (log) {
            log.add(line);
            if (log.size() > 800) log.remove(0);
        }
        fire(LOG);
    }

    List<String> logSnapshot() { synchronized (log) { return new ArrayList<>(log); } }
    void clearLog() { synchronized (log) { log.clear(); } }

    void resetScan() {
        finished = false; cancelled = false; scanning = false;
        curIndex = curTotal = 0; curVideo = null;
        doneFrames = totalFrames = faceHits = objectHits = 0;
        rate = eta = elapsed = queueElapsed = queueRemaining = 0;
        results.clear(); summaryPath = ""; totalSeconds = 0;
    }

    /** Starts discovery on a worker thread. Results land in {@link #videos}. */
    void startDiscovery(final Context ctx) {
        if (discovering) return;
        discovering = true; discoveryError = ""; videos = new ArrayList<>();
        clearLog();
        final String q = query, key = apiKey;
        final LinkedHashMap<String, String> f = new LinkedHashMap<>(filters);
        final int cap = Math.max(1, Math.min(args.maxDiscovery, 500));
        new Thread(() -> {
            try {
                List<Model.Video> found = Discovery.run(q, f, key, cap, this);
                videos = found;
                selectCount = Math.max(1, Math.min(found.size(), Math.max(1, selectCount)));
            } catch (Throwable t) {
                discoveryError = String.valueOf(t.getMessage() != null ? t.getMessage() : t);
            } finally {
                discovering = false;
                fire(DISCOVERY);
            }
        }, "discovery").start();
    }

    void startScan(Context ctx) {
        if (scanning) return;
        resetScan();
        clearLog();
        scanning = true;
        final Context app = ctx.getApplicationContext();
        ScanService.start(app);
        final List<Model.Video> selected = new ArrayList<>(videos.subList(0, Math.min(selectCount, videos.size())));
        final Model.Args a = args.copy();
        engine = new ScanEngine(app, this);
        new Thread(() -> engine.run(selected, refPath, a, query, new LinkedHashMap<>(filters), videos.size()), "scan-queue").start();
    }

    void cancelScan() {
        cancelled = true;
        if (engine != null) engine.cancel();
    }
}
