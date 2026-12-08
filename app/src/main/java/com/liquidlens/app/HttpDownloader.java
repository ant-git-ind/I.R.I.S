package com.liquidlens.app;

import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;


/** Minimal HTTP bridge NewPipeExtractor needs (no extra dependencies). */
final class HttpDownloader extends Downloader {
    static final String DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0";

    @Override
    public Response execute(Request request) throws IOException, ReCaptchaException {
        final String url = request.url();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(true);
            c.setRequestMethod(request.httpMethod());
            boolean hasUa = false;
            for (Map.Entry<String, List<String>> e : request.headers().entrySet()) {
                if ("User-Agent".equalsIgnoreCase(e.getKey())) hasUa = true;
                boolean first = true;
                for (String v : e.getValue()) {
                    if (first) c.setRequestProperty(e.getKey(), v); else c.addRequestProperty(e.getKey(), v);
                    first = false;
                }
            }
            if (!hasUa) c.setRequestProperty("User-Agent", DEFAULT_UA);
            byte[] data = request.dataToSend();
            if (data != null) {
                c.setDoOutput(true);
                c.getOutputStream().write(data);
            }
            int code = c.getResponseCode();
            if (code == 429) throw new ReCaptchaException("reCaptcha Challenge requested", url);

            InputStream raw = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = "";
            if (raw != null) {
                InputStream in = "gzip".equalsIgnoreCase(c.getContentEncoding()) ? new GZIPInputStream(raw) : raw;
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                body = bo.toString("UTF-8");
            }
            Map<String, List<String>> headers = new HashMap<>();
            for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet())
                if (e.getKey() != null) headers.put(e.getKey(), e.getValue());
            return new Response(code, c.getResponseMessage(), headers, body, c.getURL().toString());
        } finally {
            c.disconnect();
        }
    }
}
