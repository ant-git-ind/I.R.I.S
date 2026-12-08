package com.liquidlens.app;

import java.util.ArrayList;
import java.util.List;

/** Plain data holders shared by the engine and the UI. */
final class Model {
    private Model() {}

    static final class Video {
        String id = "", url = "", title = "", channel = "", publishedAt = "", source = "YouTube Data API v3";
        long durationSeconds = -1;
    }

    /** Mirrors the argparse options of the Python script. */
    static final class Args {
        int streamHeight = 360;
        double faceThreshold = 0.363;          // SFace's published cosine threshold (main.py value was not supplied)
        int objectMinInliers = 15;             // main.py default was not supplied
        double objectMinInlierRatio = 0.30;    // main.py default was not supplied
        int workers = 0;                       // 0 = automatic
        double sampleFps = 2.0;
        int maxDiscovery = 500;
        int imagesPerVideo = 5;

        Args copy() {
            Args a = new Args();
            a.streamHeight = streamHeight; a.faceThreshold = faceThreshold;
            a.objectMinInliers = objectMinInliers; a.objectMinInlierRatio = objectMinInlierRatio;
            a.workers = workers; a.sampleFps = sampleFps; a.maxDiscovery = maxDiscovery;
            a.imagesPerVideo = imagesPerVideo;
            return a;
        }
    }

    static final class Shot {
        String image = "", timestamp = "", matchType = "";
        double seconds, score, sharpness;
    }

    static final class VideoResult {
        String id = "", title = "", url = "", error = "";
        int frames, images, faceFrames, objectFrames;
        double elapsed, duration;
        List<Shot> shots = new ArrayList<>();
    }
}
