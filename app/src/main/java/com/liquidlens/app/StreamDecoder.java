package com.liquidlens.app;

import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.imgproc.Imgproc;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replacement for "yt-dlp stdout -> FFmpeg fps filter":
 * NewPipeExtractor resolves a video-only stream URL, a chunked HTTP source feeds MediaExtractor,
 * MediaCodec decodes it (hardware where available) and frames are sampled at N fps.
 * Nothing is ever written to disk.
 */
final class StreamDecoder {
    private StreamDecoder() {}

    static final class Source {
        String url, userAgent, label;
        int height;
        double fps = 30;
    }

    static final class Info {
        double duration;
        List<Source> candidates = new ArrayList<>();
        boolean live;
        String error = "";
    }

    interface FrameSink { void frame(Mat bgr, double seconds) throws Exception; }

    // ------------------------------------------------------------------ stream selection

    private static String uaFor(String url) {
        if (YoutubeParsingHelper.isAndroidStreamingUrl(url)) return YoutubeParsingHelper.getAndroidUserAgent(null);
        if (YoutubeParsingHelper.isIosStreamingUrl(url)) return YoutubeParsingHelper.getIosUserAgent(null);
        if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) return YoutubeParsingHelper.getVisionOsUserAgent(null);
        return HttpDownloader.DEFAULT_UA;
    }

    private static boolean isMobileClient(String url) {
        return YoutubeParsingHelper.isAndroidStreamingUrl(url) || YoutubeParsingHelper.isIosStreamingUrl(url)
                || YoutubeParsingHelper.isVisionOsStreamingUrl(url);
    }

    /** Equivalent of: bestvideo[height<=H][ext=mp4] / bestvideo[height<=H] / bestvideo */
    static Info resolve(String videoUrl, final int maxHeight) throws Exception {
        StreamInfo si = StreamInfo.getInfo(videoUrl);
        Info info = new Info();
        info.duration = Math.max(0, si.getDuration());
        info.live = si.getStreamType() != null && si.getStreamType().name().contains("LIVE");

        List<VideoStream> pool = new ArrayList<>();
        pool.addAll(si.getVideoOnlyStreams());
        pool.addAll(si.getVideoStreams());          // muxed fallback (audio track is simply ignored)
        List<VideoStream> usable = new ArrayList<>();
        for (VideoStream v : pool)
            if (v.isUrl() && v.getDeliveryMethod() == DeliveryMethod.PROGRESSIVE_HTTP && v.getContent() != null) usable.add(v);

        Collections.sort(usable, new Comparator<VideoStream>() {
            int group(VideoStream v) {
                boolean fit = v.getHeight() <= maxHeight;
                boolean mp4avc = v.getFormat() != null && "mp4".equals(v.getFormat().getSuffix())
                        && v.getCodec() != null && v.getCodec().startsWith("avc1");
                return fit ? (mp4avc ? 0 : 1) : 2;
            }
            @Override public int compare(VideoStream a, VideoStream b) {
                int ca = isMobileClient(a.getContent()) ? 0 : 1, cb = isMobileClient(b.getContent()) ? 0 : 1;
                if (ca != cb) return ca - cb;
                int ga = group(a), gb = group(b);
                if (ga != gb) return ga - gb;
                if (ga == 2) return a.getHeight() - b.getHeight();       // too tall: smallest first
                if (a.getHeight() != b.getHeight()) return b.getHeight() - a.getHeight();
                return b.getBitrate() - a.getBitrate();
            }
        });

        for (VideoStream v : usable) {
            if (info.candidates.size() >= 4) break;
            Source s = new Source();
            s.url = v.getContent();
            s.userAgent = uaFor(s.url);
            s.height = v.getHeight();
            s.fps = v.getFps() > 0 ? v.getFps() : 30;
            s.label = v.getHeight() + "p " + (v.getFormat() != null ? v.getFormat().getSuffix() : "?")
                    + " " + (v.getCodec() == null ? "" : v.getCodec());
            info.candidates.add(s);
        }
        if (info.candidates.isEmpty())
            info.error = info.live
                    ? "This is a live broadcast; only finished videos can be scanned on-device."
                    : "No directly streamable video format was returned for this video (it may be restricted or require sign-in).";
        return info;
    }

    // ------------------------------------------------------------------ decoding

    static int decode(Source src, double sampleFps, FrameSink sink, BooleanSupplier cancelled) throws Exception {
        ChunkedSource data = new ChunkedSource(src.url, src.userAgent);
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        int sampled = 0;
        try {
            ex.setDataSource(data);
            int track = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) { track = i; break; }
            }
            if (track < 0) throw new IOException("No video track found in the stream.");
            ex.selectTrack(track);
            MediaFormat fmt = ex.getTrackFormat(track);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();

            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            boolean inEos = false, outEos = false;
            final double step = 1.0 / sampleFps;
            double nextT = 0;
            int idle = 0;

            while (!outEos && !cancelled.getAsBoolean()) {
                if (!inEos) {
                    int ii = codec.dequeueInputBuffer(10_000);
                    if (ii >= 0) {
                        ByteBuffer buf = codec.getInputBuffer(ii);
                        int size = ex.readSampleData(buf, 0);
                        if (size < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inEos = true;
                        } else {
                            codec.queueInputBuffer(ii, 0, size, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = codec.dequeueOutputBuffer(bi, 10_000);
                if (oi >= 0) {
                    idle = 0;
                    boolean eos = (bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    double ts = bi.presentationTimeUs / 1e6;
                    if (bi.size > 0 && ts + 1e-6 >= nextT) {
                        Image img = codec.getOutputImage(oi);
                        if (img != null) {
                            Mat bgr;
                            try { bgr = toBgr(img); } finally { img.close(); }
                            sampled++;
                            try { sink.frame(bgr, ts); } catch (Exception e) { codec.releaseOutputBuffer(oi, false); throw e; }
                        }
                        while (nextT <= ts + 1e-6) nextT += step;
                    }
                    codec.releaseOutputBuffer(oi, false);
                    if (eos) outEos = true;
                } else if (inEos && ++idle > 600) {
                    break;   // decoder stalled after end of input (~6 s)
                }
            }
        } finally {
            if (codec != null) { try { codec.stop(); } catch (Exception ignored) { } codec.release(); }
            ex.release();
            data.close();
        }
        return sampled;
    }

    /** YUV_420_888 (any stride/pixel-stride) -> BGR Mat. */
    private static Mat toBgr(Image img) {
        android.graphics.Rect crop = img.getCropRect();
        int w = crop.width() & ~1, h = crop.height() & ~1;
        Image.Plane[] p = img.getPlanes();
        byte[] out = new byte[w * h * 3 / 2];
        copyPlane(p[0], crop.left, crop.top, w, h, out, 0, w);
        int cw = w / 2, ch = h / 2;
        copyPlane(p[1], crop.left / 2, crop.top / 2, cw, ch, out, w * h, cw);
        copyPlane(p[2], crop.left / 2, crop.top / 2, cw, ch, out, w * h + cw * ch, cw);
        Mat yuv = new Mat(h * 3 / 2, w, CvType.CV_8UC1);
        yuv.put(0, 0, out);
        Mat bgr = new Mat();
        Imgproc.cvtColor(yuv, bgr, Imgproc.COLOR_YUV2BGR_I420);
        yuv.release();
        return bgr;
    }

    private static void copyPlane(Image.Plane pl, int cx, int cy, int cw, int ch, byte[] dst, int dstOff, int dstStride) {
        ByteBuffer b = pl.getBuffer();
        int rs = pl.getRowStride(), ps = pl.getPixelStride();
        byte[] row = ps == 1 ? null : new byte[(cw - 1) * ps + 1];
        for (int y = 0; y < ch; y++) {
            int pos = (cy + y) * rs + cx * ps;
            if (ps == 1) {
                b.position(pos);
                b.get(dst, dstOff + y * dstStride, cw);
            } else {
                b.position(pos);
                b.get(row, 0, Math.min(row.length, b.remaining()));
                for (int x = 0; x < cw; x++) dst[dstOff + y * dstStride + x] = row[x * ps];
            }
        }
    }

    // ------------------------------------------------------------------ chunked HTTP source

    /** Streams a googlevideo URL in ranged chunks (the way YouTube clients do), never storing the file. */
    static final class ChunkedSource extends MediaDataSource {
        private static final int CHUNK = 2 * 1024 * 1024;
        private static final Pattern CLEN = Pattern.compile("[?&]clen=(\\d+)");
        private final String url, ua;
        private long size = -1, cacheStart = -1;
        private byte[] cache = new byte[CHUNK];
        private int cacheLen;
        private boolean useHeaderRange;

        ChunkedSource(String url, String ua) { this.url = url; this.ua = ua; }

        @Override public synchronized long getSize() throws IOException {
            if (size >= 0) return size;
            Matcher m = CLEN.matcher(url);
            if (m.find()) { size = Long.parseLong(m.group(1)); return size; }
            fetch(0);                                   // learns total size from Content-Range
            return size;
        }

        @Override public synchronized int readAt(long position, byte[] buffer, int offset, int length) throws IOException {
            long total = getSize();
            if (position >= total) return -1;
            if (cacheStart < 0 || position < cacheStart || position >= cacheStart + cacheLen) fetch(position);
            int avail = (int) (cacheStart + cacheLen - position);
            if (avail <= 0) return -1;
            int n = Math.min(length, avail);
            System.arraycopy(cache, (int) (position - cacheStart), buffer, offset, n);
            return n;
        }

        private void fetch(long pos) throws IOException {
            IOException last = null;
            for (int attempt = 0; attempt < 4; attempt++) {
                long end = (size > 0 ? Math.min(size - 1, pos + CHUNK - 1) : pos + CHUNK - 1);
                String target = useHeaderRange ? url : url + (url.contains("?") ? "&" : "?") + "range=" + pos + "-" + end;
                HttpURLConnection c = (HttpURLConnection) new URL(target).openConnection();
                try {
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(25000);
                    c.setRequestProperty("User-Agent", ua);
                    c.setRequestProperty("Accept-Encoding", "identity");
                    if (useHeaderRange) c.setRequestProperty("Range", "bytes=" + pos + "-" + end);
                    int code = c.getResponseCode();
                    if (code >= 400) {
                        if (!useHeaderRange) { useHeaderRange = true; continue; }
                        throw new IOException("Stream request failed: HTTP " + code);
                    }
                    String cr = c.getHeaderField("Content-Range");
                    if (cr != null && cr.contains("/")) {
                        try { size = Long.parseLong(cr.substring(cr.indexOf('/') + 1).trim()); } catch (NumberFormatException ignored) { }
                    } else if (size < 0 && code == 200 && c.getContentLengthLong() > 0 && pos == 0) {
                        size = c.getContentLengthLong();
                    }
                    int total = 0;
                    try (InputStream in = c.getInputStream()) {
                        int n;
                        while (total < CHUNK && (n = in.read(cache, total, CHUNK - total)) > 0) total += n;
                    }
                    if (total <= 0) throw new IOException("Empty stream chunk");
                    cacheStart = pos;
                    cacheLen = total;
                    return;
                } catch (IOException e) {
                    last = e;
                } finally { c.disconnect(); }
            }
            throw last != null ? last : new IOException("Stream unavailable");
        }

        @Override public void close() { cacheLen = 0; cache = new byte[0]; }
    }
}
