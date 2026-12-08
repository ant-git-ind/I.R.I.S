package com.liquidlens.app;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;

import org.opencv.android.OpenCVLoader;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;

public class App extends Application {
    static final String CHANNEL = "scan";
    static volatile boolean openCvReady;

    @Override
    public void onCreate() {
        super.onCreate();
        try { openCvReady = OpenCVLoader.initLocal(); } catch (Throwable t) { openCvReady = false; }
        NewPipe.init(new HttpDownloader(), new Localization("en", "IN"), new ContentCountry("IN"));
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Visual scan", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Progress of a running visual search");
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }
}
