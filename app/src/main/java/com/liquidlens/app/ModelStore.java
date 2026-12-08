package com.liquidlens.app;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Neural-network models for the on-device engine. They ship inside the APK (assets/models);
 * if a build was made without them, they are downloaded once on first launch and cached.
 */
final class ModelStore {
    static final String YUNET = "face_detection_yunet_2023mar.onnx";
    static final String SFACE = "face_recognition_sface_2021dec.onnx";

    private static final String[][] URLS = {
            {YUNET,
                    "https://github.com/opencv/opencv_zoo/raw/main/models/face_detection_yunet/" + YUNET,
                    "https://huggingface.co/opencv/face_detection_yunet/resolve/main/" + YUNET},
            {SFACE,
                    "https://github.com/opencv/opencv_zoo/raw/main/models/face_recognition_sface/" + SFACE,
                    "https://huggingface.co/opencv/face_recognition_sface/resolve/main/" + SFACE},
    };

    private ModelStore() {}

    static synchronized String path(Context ctx, String name) throws IOException {
        File dir = new File(ctx.getFilesDir(), "models");
        File f = new File(dir, name);
        if (f.length() > 100_000) return f.getAbsolutePath();
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        try (InputStream in = ctx.getAssets().open("models/" + name); OutputStream out = new FileOutputStream(f)) {
            copy(in, out);
            if (f.length() > 100_000) return f.getAbsolutePath();
        } catch (IOException ignored) { /* not bundled -> download */ }

        IOException last = null;
        for (String[] row : URLS) {
            if (!row[0].equals(name)) continue;
            for (int i = 1; i < row.length; i++) {
                try {
                    Session.I.say("[ ENGINE ] Downloading model " + name + " (first run only)...");
                    download(row[i], f);
                    if (f.length() > 100_000) return f.getAbsolutePath();
                } catch (IOException e) { last = e; }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
        throw new IOException("Face model '" + name + "' is missing and could not be downloaded"
                + (last != null ? ": " + last.getMessage() : "") + ". Connect to the internet once and retry.");
    }

    private static void download(String url, File dest) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setInstanceFollowRedirects(true);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(dest)) { copy(in, out); }
        } finally { c.disconnect(); }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }
}
