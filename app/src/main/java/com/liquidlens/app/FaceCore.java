package com.liquidlens.app;

import android.content.Context;

import org.opencv.calib3d.Calib3d;
import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.DMatch;
import org.opencv.core.Mat;
import org.opencv.core.MatOfDMatch;
import org.opencv.core.MatOfDouble;
import org.opencv.core.MatOfKeyPoint;
import org.opencv.core.MatOfPoint2f;
import org.opencv.core.Point;
import org.opencv.core.Size;
import org.opencv.features2d.DescriptorMatcher;
import org.opencv.features2d.SIFT;
import org.opencv.core.KeyPoint;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.opencv.objdetect.FaceDetectorYN;
import org.opencv.objdetect.FaceRecognizerSF;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * On-device recognition engine - the Java/OpenCV counterpart of the helpers the Python script
 * imported from main.py: YuNet face detection, SFace embeddings (cosine similarity), and SIFT +
 * FLANN + RANSAC-homography object matching.
 */
final class FaceCore {
    private FaceCore() {}

    /** One per worker thread (OpenCV DNN / SIFT objects are not thread-safe). */
    static final class Engine {
        FaceDetectorYN detector;
        FaceRecognizerSF recognizer;
        SIFT sift;
    }

    /** Reference image data, read-only and shared by all workers. */
    static final class Ref {
        int width, height, faceCount;
        Mat faceFeature;          // null when the reference contains no face
        KeyPoint[] keypoints = new KeyPoint[0];
        Mat descriptors = new Mat();
    }

    static Engine makeEngine(Context ctx) throws IOException {
        Engine e = new Engine();
        e.detector = FaceDetectorYN.create(ModelStore.path(ctx, ModelStore.YUNET), "", new Size(640, 480), 0.80f, 0.3f, 5000);
        e.recognizer = FaceRecognizerSF.create(ModelStore.path(ctx, ModelStore.SFACE), "");
        e.sift = SIFT.create(5000);
        return e;
    }

    /** Returns an N x 15 matrix (x,y,w,h, 5 landmarks, score) or an empty Mat. */
    static Mat detectFaces(Mat frame, FaceDetectorYN det) {
        det.setInputSize(new Size(frame.cols(), frame.rows()));
        Mat faces = new Mat();
        det.detect(frame, faces);
        return faces;
    }

    static Mat faceEmbedding(Mat frame, Mat faceRow, FaceRecognizerSF rec) {
        Mat aligned = new Mat(), feat = new Mat();
        try {
            rec.alignCrop(frame, faceRow, aligned);
            if (aligned.empty()) return null;
            rec.feature(aligned, feat);
            return feat.clone();
        } catch (Exception e) {
            return null;
        } finally { aligned.release(); feat.release(); }
    }

    static double cosine(Mat a, Mat b, FaceRecognizerSF rec) {
        return rec.match(a, b, FaceRecognizerSF.FR_COSINE);
    }

    static Ref enroll(String imagePath, Engine e) throws IOException {
        Mat img = Imgcodecs.imread(imagePath, Imgcodecs.IMREAD_COLOR);
        if (img.empty()) throw new IOException("Reference image could not be read.");
        int longest = Math.max(img.cols(), img.rows());
        if (longest > 1600) {
            Mat small = new Mat();
            double sc = 1600.0 / longest;
            Imgproc.resize(img, small, new Size(), sc, sc, Imgproc.INTER_AREA);
            img.release(); img = small;
        }
        Ref ref = new Ref();
        ref.width = img.cols(); ref.height = img.rows();

        Mat faces = detectFaces(img, e.detector);
        ref.faceCount = faces.empty() ? 0 : faces.rows();
        if (ref.faceCount > 0) {
            int best = 0; double bestArea = -1;
            for (int i = 0; i < faces.rows(); i++) {
                double area = faces.get(i, 2)[0] * faces.get(i, 3)[0];
                if (area > bestArea) { bestArea = area; best = i; }
            }
            ref.faceFeature = faceEmbedding(img, faces.row(best), e.recognizer);
        }
        faces.release();

        Mat gray = new Mat();
        Imgproc.cvtColor(img, gray, Imgproc.COLOR_BGR2GRAY);
        MatOfKeyPoint kp = new MatOfKeyPoint();
        Mat desc = new Mat();
        e.sift.detectAndCompute(gray, new Mat(), kp, desc);
        ref.keypoints = kp.toArray();
        ref.descriptors = desc;
        gray.release(); img.release();

        if (ref.faceFeature == null && ref.keypoints.length < 8)
            throw new IOException("The reference image has no detectable face and too few visual features. Choose a clearer image.");
        return ref;
    }

    static double sharpness(Mat frame) {
        Mat gray = new Mat(), lap = new Mat();
        MatOfDouble mean = new MatOfDouble(), std = new MatOfDouble();
        try {
            Imgproc.cvtColor(frame, gray, Imgproc.COLOR_BGR2GRAY);
            Imgproc.Laplacian(gray, lap, CvType.CV_64F);
            Core.meanStdDev(lap, mean, std);
            double s = std.toArray()[0];
            return s * s;
        } finally { gray.release(); lap.release(); mean.release(); std.release(); }
    }

    /**
     * SIFT + Lowe ratio test + RANSAC homography. Returns {inliers, inlierRatio} or null.
     * The projected outline must be a convex, plausibly-sized quadrilateral.
     */
    static double[] objectMatch(Mat frame, Ref ref, SIFT sift, int minInliers, double minRatio) {
        if (ref.descriptors.empty() || ref.keypoints.length < minInliers) return null;
        Mat gray = new Mat(), desc = new Mat();
        MatOfKeyPoint kp = new MatOfKeyPoint();
        List<MatOfDMatch> knn = new ArrayList<>();
        Mat mask = new Mat(), H = new Mat();
        try {
            Imgproc.cvtColor(frame, gray, Imgproc.COLOR_BGR2GRAY);
            sift.detectAndCompute(gray, new Mat(), kp, desc);
            if (desc.rows() < Math.max(2, minInliers)) return null;

            DescriptorMatcher matcher = DescriptorMatcher.create(DescriptorMatcher.FLANNBASED);
            matcher.knnMatch(ref.descriptors, desc, knn, 2);

            KeyPoint[] fk = kp.toArray();
            List<Point> src = new ArrayList<>(), dst = new ArrayList<>();
            for (MatOfDMatch m : knn) {
                DMatch[] d = m.toArray();
                if (d.length >= 2 && d[0].distance < 0.75f * d[1].distance) {
                    src.add(ref.keypoints[d[0].queryIdx].pt);
                    dst.add(fk[d[0].trainIdx].pt);
                }
                m.release();
            }
            if (src.size() < minInliers) return null;

            MatOfPoint2f s = new MatOfPoint2f(), t = new MatOfPoint2f();
            s.fromList(src); t.fromList(dst);
            H = Calib3d.findHomography(s, t, Calib3d.RANSAC, 5.0, mask);
            s.release(); t.release();
            if (H == null || H.empty()) return null;

            int inliers = Core.countNonZero(mask);
            double ratio = inliers / (double) src.size();
            if (inliers < minInliers || ratio < minRatio) return null;

            MatOfPoint2f corners = new MatOfPoint2f(new Point(0, 0), new Point(ref.width, 0),
                    new Point(ref.width, ref.height), new Point(0, ref.height));
            MatOfPoint2f proj = new MatOfPoint2f();
            Core.perspectiveTransform(corners, proj, H);
            Point[] q = proj.toArray();
            corners.release(); proj.release();
            if (!plausibleQuad(q, frame.cols() * (double) frame.rows())) return null;
            return new double[]{inliers, ratio};
        } catch (Exception ex) {
            return null;
        } finally {
            gray.release(); desc.release(); kp.release(); mask.release(); H.release();
        }
    }

    private static boolean plausibleQuad(Point[] q, double frameArea) {
        if (q.length != 4) return false;
        double area = 0; int sign = 0;
        for (int i = 0; i < 4; i++) {
            Point a = q[i], b = q[(i + 1) % 4], c = q[(i + 2) % 4];
            area += a.x * b.y - b.x * a.y;
            double cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x);
            int sg = cross > 0 ? 1 : -1;
            if (sign == 0) sign = sg; else if (sg != sign) return false;   // not convex
        }
        area = Math.abs(area) / 2.0;
        return area > frameArea * 0.002 && area < frameArea * 4.0;
    }
}
