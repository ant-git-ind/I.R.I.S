package com.liquidlens.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.opencv.core.Mat;
import org.opencv.core.MatOfInt;
import org.opencv.imgcodecs.Imgcodecs;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Port of scan_one_video / scan_frame_task / main(): sequential video queue, concurrent frame analysis. */
final class ScanEngine {
    private final Context ctx;
    private final Session s;
    private volatile boolean cancel;

    ScanEngine(Context ctx, Session s) { this.ctx = ctx; this.s = s; }

    void cancel() { cancel = true; }

    static File outputRoot(Context c) {
        File base = c.getExternalFilesDir(null);
        return new File(base != null ? base : c.getFilesDir(), "output/trial");
    }

    private static final class Cand {
        Mat frame; double seconds, score, quality, sharp; String kind;
    }

    private static boolean notStronger(double q, double sh, Cand e) {
        return q < e.quality || (q == e.quality && sh <= e.sharp);
    }

    /** Keep the strongest, sharpest candidates, separated in time (keep_candidate). */
    private static void keepCandidate(List<Cand> list, Mat frame, double ts, double score, String kind, int max) {
        double sharp = FaceCore.sharpness(frame);
        if (sharp < 18) return;
        double quality = kind.equals("face") ? score : Math.min(0.80, 0.40 + score * 0.40);
        for (int i = 0; i < list.size(); i++) {
            Cand e = list.get(i);
            if (Math.abs(e.seconds - ts) < 1.5) {
                if (notStronger(quality, sharp, e)) return;
                e.frame.release();
                list.remove(i);
                break;
            }
        }
        Cand c = new Cand();
        c.frame = frame.clone(); c.seconds = ts; c.score = score; c.kind = kind; c.quality = quality; c.sharp = sharp;
        list.add(c);
        Collections.sort(list, (a, b) -> a.quality != b.quality ? Double.compare(b.quality, a.quality) : Double.compare(b.sharp, a.sharp));
        while (list.size() > max) list.remove(list.size() - 1).frame.release();
    }

    // ------------------------------------------------------------------ queue (main)

    void run(List<Model.Video> selected, String refPath, Model.Args args, String query,
             Map<String, String> filters, int videosFound) {
        ExecutorService pool = null;
        final long queueStart = System.nanoTime();
        try {
            int cpu = Runtime.getRuntime().availableProcessors();
            int workers = args.workers == 0 ? Math.min(6, Math.max(2, cpu / 2)) : Math.max(1, Math.min(12, args.workers));
            s.workersUsed = workers;

            s.say("╔══════════════════════════════════════════════╗");
            s.say(String.format(Locale.US, "║  BALANCED LIVE SCAN  |  %02d CPU WORKERS", workers));
            s.say(String.format(Locale.US, "║  %s FPS sampling | Sequential queue | Live ETA", fmt(args.sampleFps)));
            s.say("╚══════════════════════════════════════════════╝");

            s.say("[ ENGINE ] Loading face models and enrolling the reference image...");
            FaceCore.Engine boot = FaceCore.makeEngine(ctx);
            final FaceCore.Ref ref = FaceCore.enroll(refPath, boot);
            s.say(String.format(Locale.US, "[ ENGINE ] Reference ready: %s | %d SIFT features",
                    ref.faceFeature != null ? "face enrolled" : "no face (object mode only)", ref.keypoints.length));

            pool = Executors.newFixedThreadPool(workers);
            final ThreadLocal<FaceCore.Engine> engines = new ThreadLocal<FaceCore.Engine>() {
                @Override protected FaceCore.Engine initialValue() {
                    try { return FaceCore.makeEngine(ctx); } catch (Exception e) { throw new RuntimeException(e); }
                }
            };

            for (int i = 0; i < selected.size() && !cancel; i++) {
                Model.VideoResult r = scanOne(selected.get(i), i + 1, selected.size(), ref, args, pool, engines, workers);
                s.results.add(r);
                s.fire(Session.VIDEO_DONE);
                if (!r.error.isEmpty()) s.say("[FAILED] " + r.id + ": " + r.error);
                else s.say(String.format(Locale.US, "[DONE] %s | %,d frames | %d images | %s",
                        r.id, r.frames, r.images, Util.fmtTime(r.elapsed)));
                int completed = i + 1;
                double elapsed = (System.nanoTime() - queueStart) / 1e9;
                s.queueElapsed = elapsed;
                s.queueRemaining = elapsed / completed * (selected.size() - completed);
                s.say(String.format(Locale.US, "QUEUE: %d/%d videos | elapsed %s | estimated remaining %s",
                        completed, selected.size(), Util.fmtTime(elapsed), Util.fmtTime(s.queueRemaining)));
                s.fire(Session.QUEUE);
            }
            if (cancel) s.say("Stopped by user.");

            s.totalSeconds = (System.nanoTime() - queueStart) / 1e9;
            writeSummary(query, filters, videosFound, selected.size(), args, workers);
            s.say("TRIAL SEARCH FINISHED. Summary: " + s.summaryPath);
        } catch (Throwable t) {
            s.say("ERROR: " + (t.getMessage() != null ? t.getMessage() : t.toString()));
            s.totalSeconds = (System.nanoTime() - queueStart) / 1e9;
            try { writeSummary(query, filters, videosFound, selected.size(), args, s.workersUsed); } catch (Throwable ignored) { }
        } finally {
            if (pool != null) pool.shutdownNow();
            s.scanning = false;
            s.finished = true;
            s.fire(Session.FINISHED);
        }
    }

    private static String fmt(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d); }

    // ------------------------------------------------------------------ one video

    private Model.VideoResult scanOne(final Model.Video video, int number, int total, final FaceCore.Ref ref,
                                      final Model.Args args, ExecutorService pool,
                                      final ThreadLocal<FaceCore.Engine> engines, int workers) {
        final long started = System.nanoTime();
        Model.VideoResult res = new Model.VideoResult();
        res.id = video.id; res.title = video.title; res.url = video.url;
        s.curIndex = number; s.curTotal = total; s.curVideo = video;
        s.doneFrames = 0; s.totalFrames = 1; s.faceHits = 0; s.objectHits = 0; s.rate = 0; s.eta = 0; s.elapsed = 0;
        s.fire(Session.VIDEO_START);

        final List<Cand> candidates = new ArrayList<>();
        final Object lock = new Object();
        try {
            s.say("");
            s.say(String.format(Locale.US, "╔══ VIDEO %d/%d: %s", number, total, Util.clip(video.title, 60)));
            s.say("  Opening YouTube stream directly; no complete video file will be saved.");

            StreamDecoder.Info info = StreamDecoder.resolve(video.url, args.streamHeight);
            if (info.candidates.isEmpty()) throw new RuntimeException(info.error);
            res.duration = info.duration;
            final int estimated = info.duration > 0 ? Math.max(1, (int) (info.duration * args.sampleFps)) : 1;
            s.totalFrames = estimated;

            final int maxPending = Math.max(workers * 3, workers);
            final AtomicInteger done = new AtomicInteger(), faceHits = new AtomicInteger(), objHits = new AtomicInteger();
            final AtomicReference<Throwable> firstError = new AtomicReference<>();
            final long[] lastPush = {0};
            int frames = 0;
            Exception streamError = null;

            for (StreamDecoder.Source src : info.candidates) {
                if (cancel) break;
                s.say("  Stream: " + src.label);
                final Semaphore sem = new Semaphore(maxPending);
                final int[] counter = {0};
                try {
                    int n = StreamDecoder.decode(src, args.sampleFps, new StreamDecoder.FrameSink() {
                        @Override public void frame(final Mat bgr, final double ts) throws Exception {
                            try { sem.acquire(); } catch (InterruptedException e) { bgr.release(); throw e; }
                            counter[0]++;
                            pool.submit(() -> {
                                try {
                                    if (!cancel) {
                                        int[] hits = scanFrame(bgr, ts, ref, engines.get(), args, candidates, lock);
                                        faceHits.addAndGet(hits[0]); objHits.addAndGet(hits[1]);
                                    }
                                } catch (Throwable t) {
                                    firstError.compareAndSet(null, t);
                                } finally {
                                    bgr.release();
                                    int d = done.incrementAndGet();
                                    pushProgress(d, estimated, started, faceHits.get(), objHits.get(), lastPush);
                                    sem.release();
                                }
                            });
                        }
                    }, () -> cancel);
                    sem.acquire(maxPending);          // wait for in-flight frames
                    frames += counter[0];
                    if (n > 0) { streamError = null; break; }
                } catch (Exception e) {
                    try { sem.acquire(maxPending); } catch (InterruptedException ignored) { }
                    frames += counter[0];
                    streamError = e;
                    if (counter[0] > 0) break;        // partial success: keep what we have
                    s.say("  Stream failed (" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())
                            + "); trying next format...");
                }
            }
            if (frames == 0 && !cancel) {
                throw new RuntimeException("The live stream produced zero decoded frames. This is a stream/YouTube access or decoder failure, not a disk-download failure."
                        + (streamError != null && streamError.getMessage() != null ? " " + streamError.getMessage() : ""));
            }
            if (firstError.get() != null && frames > 0 && done.get() == 0) throw new RuntimeException(firstError.get());

            pushProgress(done.get(), Math.max(done.get(), 1), started, faceHits.get(), objHits.get(), new long[]{0});
            res.frames = frames; res.faceFrames = faceHits.get(); res.objectFrames = objHits.get();

            // ---- choose, save (identical selection rule to the script)
            List<Cand> sorted;
            synchronized (lock) { sorted = new ArrayList<>(candidates); }
            Collections.sort(sorted, (a, b) -> a.quality != b.quality ? Double.compare(b.quality, a.quality) : Double.compare(b.sharp, a.sharp));
            List<Cand> chosen = new ArrayList<>();
            for (Cand c : sorted) {
                boolean ok = true;
                for (Cand o : chosen) if (Math.abs(c.seconds - o.seconds) < 1.5) { ok = false; break; }
                if (ok) chosen.add(c);
                if (chosen.size() >= args.imagesPerVideo) break;
            }
            Collections.sort(chosen, (a, b) -> Double.compare(a.seconds, b.seconds));

            File dir = new File(new File(outputRoot(ctx), video.id), "best_matches");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            int idx = 1;
            for (Cand c : chosen) {
                String ts = Util.secondsToTimestamp(c.seconds);
                File f = new File(dir, String.format(Locale.US, "match_%02d_%s.jpg", idx++, ts.replace(':', '-')));
                Imgcodecs.imwrite(f.getAbsolutePath(), c.frame, new MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, 97));
                Model.Shot shot = new Model.Shot();
                shot.image = f.getAbsolutePath(); shot.timestamp = ts; shot.seconds = c.seconds;
                shot.matchType = c.kind; shot.score = Math.round(c.score * 100000.0) / 100000.0;
                shot.sharpness = Math.round(c.sharp * 100.0) / 100.0;
                res.shots.add(shot);
            }
            res.images = res.shots.size();
            res.elapsed = (System.nanoTime() - started) / 1e9;
            writeVideoReport(video, res, args);
            return res;
        } catch (Throwable t) {
            res.error = t.getMessage() != null ? t.getMessage() : t.toString();
            res.elapsed = (System.nanoTime() - started) / 1e9;
            return res;
        } finally {
            synchronized (lock) { for (Cand c : candidates) c.frame.release(); candidates.clear(); }
        }
    }

    private void pushProgress(int done, int total, long startedNs, int face, int obj, long[] last) {
        long now = System.nanoTime();
        synchronized (last) {
            if (now - last[0] < 500_000_000L && done < total) return;
            last[0] = now;
        }
        double el = Math.max((now - startedNs) / 1e9, 0.01);
        double rate = done / el;
        s.doneFrames = done; s.totalFrames = Math.max(total, 1);
        s.faceHits = face; s.objectHits = obj;
        s.rate = rate; s.elapsed = el; s.eta = rate > 0 ? Math.max(0, total - done) / rate : 0;
        s.fire(Session.PROGRESS);
    }

    // ------------------------------------------------------------------ one frame (scan_frame_task)

    private int[] scanFrame(Mat frame, double ts, FaceCore.Ref ref, FaceCore.Engine e, Model.Args args,
                            List<Cand> shared, Object lock) {
        int faceHits = 0, objectHits = 0;
        List<Cand> local = new ArrayList<>();
        try {
            if (ref.faceFeature != null) {
                Mat faces = FaceCore.detectFaces(frame, e.detector);
                for (int i = 0; !faces.empty() && i < faces.rows(); i++) {
                    Mat row = faces.row(i);
                    Mat emb = FaceCore.faceEmbedding(frame, row, e.recognizer);
                    if (emb == null) continue;
                    double sim = FaceCore.cosine(ref.faceFeature, emb, e.recognizer);
                    emb.release();
                    if (sim >= args.faceThreshold) {
                        faceHits++;
                        keepCandidate(local, frame, ts, sim, "face", args.imagesPerVideo);
                    }
                }
                faces.release();
            }
            double[] obj = FaceCore.objectMatch(frame, ref, e.sift, args.objectMinInliers, args.objectMinInlierRatio);
            if (obj != null) {
                objectHits++;
                keepCandidate(local, frame, ts, obj[1], "object", args.imagesPerVideo);
            }
            if (!local.isEmpty()) {
                synchronized (lock) {
                    for (Cand c : local) keepCandidate(shared, c.frame, c.seconds, c.score, c.kind, args.imagesPerVideo);
                }
            }
        } finally {
            for (Cand c : local) c.frame.release();
        }
        return new int[]{faceHits, objectHits};
    }

    // ------------------------------------------------------------------ reports

    private void writeVideoReport(Model.Video v, Model.VideoResult r, Model.Args a) throws Exception {
        JSONObject o = new JSONObject();
        o.put("video", videoJson(v));
        o.put("frames_scanned", r.frames);
        o.put("sample_fps", a.sampleFps);
        o.put("duration_seconds", r.duration);
        o.put("face_match_frames", r.faceFrames);
        o.put("object_match_frames", r.objectFrames);
        JSONArray arr = new JSONArray();
        for (Model.Shot sh : r.shots) {
            JSONObject j = new JSONObject();
            j.put("image", sh.image); j.put("timestamp", sh.timestamp); j.put("match_type", sh.matchType);
            j.put("score", sh.score); j.put("sharpness", sh.sharpness);
            arr.put(j);
        }
        o.put("best_images", arr);
        o.put("elapsed_seconds", Math.round(r.elapsed * 100.0) / 100.0);
        o.put("method", "NewPipe stream URL -> chunked HTTP -> MediaCodec decode -> fps sampling -> bounded concurrent OpenCV analysis; no video file saved.");
        o.put("note", "Face similarity is not a probability. Screenshots are ranked by match strength and sharpness.");
        write(new File(new File(outputRoot(ctx), v.id), "trial_report.json"), o.toString(2));
    }

    private JSONObject videoJson(Model.Video v) throws Exception {
        JSONObject j = new JSONObject();
        j.put("id", v.id); j.put("url", v.url); j.put("title", v.title);
        j.put("channel", v.channel); j.put("published_at", v.publishedAt);
        return j;
    }

    private void writeSummary(String query, Map<String, String> filters, int found, int selected,
                              Model.Args a, int workers) throws Exception {
        JSONObject o = new JSONObject();
        o.put("query", query);
        JSONObject f = new JSONObject();
        for (Map.Entry<String, String> e : filters.entrySet()) f.put(e.getKey(), e.getValue());
        o.put("filters", f);
        o.put("videos_found", found); o.put("videos_selected", selected);
        o.put("discovery_sources", new JSONArray().put(s.discoverySource));
        o.put("stream_workers", workers); o.put("sample_fps", a.sampleFps);
        JSONArray results = new JSONArray();
        for (Model.VideoResult r : s.results) {
            JSONObject j = new JSONObject();
            j.put("id", r.id); j.put("title", r.title); j.put("frames", r.frames); j.put("images", r.images);
            j.put("face_frames", r.faceFrames); j.put("object_frames", r.objectFrames);
            j.put("error", r.error); j.put("elapsed_seconds", Math.round(r.elapsed * 100.0) / 100.0);
            results.put(j);
        }
        o.put("results", results);
        File out = new File(outputRoot(ctx), "trial_summary.json");
        write(out, o.toString(2));
        s.summaryPath = out.getAbsolutePath();
    }

    private static void write(File f, String text) throws Exception {
        //noinspection ResultOfMethodCallIgnored
        f.getParentFile().mkdirs();
        try (FileOutputStream os = new FileOutputStream(f)) { os.write(text.getBytes(StandardCharsets.UTF_8)); }
    }
}
