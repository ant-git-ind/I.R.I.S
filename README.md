# LiquidLens — YouTube visual search, standalone Android app (Java)

Port of `YouTubeVisualSearch_BALANCED.py`. Same workflow, running entirely on the phone:
reference image → keywords → filters → discovery → choose count / images per video → sequential
live-stream scan (concurrent frame analysis) → best screenshots + reports.

## Get the APK (no Android Studio needed)
1. Create a GitHub repo and upload this folder's contents (or `git push`).
2. Open the **Actions** tab → **Build APK** → *Run workflow* (it also runs on every push).
3. When it finishes, download the **LiquidLens-apk** artifact (zip) → install `app-release.apk`
   (allow "Install unknown apps"). Needs Android 10+ and a 64-bit ARM phone.

## Or build locally
`bash fetch_models.sh` then open in Android Studio (Ladybug+) → Build ▸ Build APK, or `./gradlew assembleRelease`.
(If you skip `fetch_models.sh` the app downloads the two models once on first launch.)

## Python → Android mapping
| Python | Android |
|---|---|
| yt-dlp search / stream | NewPipeExtractor (pure Java) |
| FFmpeg `fps=N` over a pipe | HTTP range chunks → MediaExtractor → MediaCodec, sampled at N fps |
| `main.py` YuNet/SFace/SIFT | OpenCV Android (same models and algorithms) |
| ThreadPool + bounded queue | ExecutorService + Semaphore (3×workers in flight) |
| `.env` YOUTUBE_API_KEY | Engine & API card in the app |
| `output/trial/<id>/best_matches` | `Android/data/com.liquidlens.app/files/output/trial/…` + "Save all" to Pictures/LiquidLens |

## Assumptions to check (main.py was not provided)
Face threshold 0.363 (SFace's published value), object min inliers 15, min inlier ratio 0.30,
Lowe ratio 0.75, RANSAC 5 px. All are sliders under **Engine & API**; set them to your main.py values.
