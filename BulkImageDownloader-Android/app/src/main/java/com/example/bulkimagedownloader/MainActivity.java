package com.example.bulkimagedownloader;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends Activity {
    EditText links;
    TextView status;
    Button download;
    ExecutorService pool = Executors.newFixedThreadPool(4);
    AtomicInteger done = new AtomicInteger(), saved = new AtomicInteger(), failed = new AtomicInteger();
    volatile int total = 0;
    static final int PICK_TEXT = 22;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 28, 24, 20);
        root.setBackgroundColor(Color.rgb(247,249,252));

        TextView title = new TextView(this);
        title.setText("Bulk Image Downloader");
        title.setTextSize(25);
        title.setTextColor(Color.rgb(25,40,65));
        root.addView(title);

        TextView note = new TextView(this);
        note.setText("Paste direct image URLs below, one per line. Internet is used only to download images.");
        note.setPadding(0,10,0,10);
        root.addView(note);

        links = new EditText(this);
        links.setGravity(Gravity.TOP | Gravity.START);
        links.setHint("https://example.com/image1.jpg");
        links.setMinLines(8);
        links.setInputType( android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE );
        root.addView(links, new LinearLayout.LayoutParams(-1,0,1));

        Button importBtn = new Button(this);
        importBtn.setText("Import links from TXT");
        importBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("text/plain");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, PICK_TEXT);
        });
        root.addView(importBtn);

        download = new Button(this);
        download.setText("Download all images");
        download.setOnClickListener(v -> startBatch());
        root.addView(download);

        Button clear = new Button(this);
        clear.setText("Clear links");
        clear.setOnClickListener(v -> { links.setText(""); status.setText("Ready."); });
        root.addView(clear);

        status = new TextView(this);
        status.setText("Ready. Images save to Pictures/BulkImageDownloader.");
        status.setPadding(0,16,0,0);
        status.setTextColor(Color.DKGRAY);
        root.addView(status);
        setContentView(root);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req,res,data);
        if (req == PICK_TEXT && res == RESULT_OK && data != null) {
            try (InputStream in = getContentResolver().openInputStream(data.getData());
                 BufferedReader br = new BufferedReader(new InputStreamReader(in))) {
                StringBuilder text = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) text.append(line).append('\n');
                links.append(text.toString());
                status.setText("TXT links imported.");
            } catch (Exception e) { status.setText("Import failed: " + e.getMessage()); }
        }
    }

    void startBatch() {
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String raw : links.getText().toString().split("\\R")) {
            String s = raw.trim();
            if (s.isEmpty()) continue;
            try {
                URL u = new URL(s);
                if (u.getProtocol().equalsIgnoreCase("http") || u.getProtocol().equalsIgnoreCase("https")) unique.add(s);
            } catch (Exception ignored) {}
        }
        if (unique.isEmpty()) { status.setText("No valid HTTP/HTTPS URLs found."); return; }
        total = unique.size(); done.set(0); saved.set(0); failed.set(0);
        download.setEnabled(false);
        status.setText("Starting " + total + " unique downloads...");
        int index = 0;
        for (String url : unique) {
            final int fileNo = ++index;
            pool.execute(() -> downloadOne(url,fileNo));
        }
    }

    void downloadOne(String address, int number) {
        HttpURLConnection connection = null;
        Uri fileUri = null;
        try {
            connection = (HttpURLConnection)new URL(address).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent","BulkImageDownloader/1.0");
            int response = connection.getResponseCode();
            if (response < 200 || response >= 300) throw new IOException("HTTP " + response);
            String mime = connection.getContentType();
            if (mime == null || !mime.toLowerCase(Locale.ROOT).startsWith("image/")) throw new IOException("URL did not return an image");

            String ext = getExtension(mime, new URL(address).getPath());
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, String.format(Locale.US,"Image_%03d.%s",number,ext));
            values.put(MediaStore.Images.Media.MIME_TYPE,mime.split(";")[0]);
            values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/BulkImageDownloader");
            values.put(MediaStore.Images.Media.IS_PENDING,1);
            fileUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
            if (fileUri == null) throw new IOException("Cannot create gallery image");

            try (InputStream in = connection.getInputStream();
                 OutputStream out = getContentResolver().openOutputStream(fileUri)) {
                if (out == null) throw new IOException("Cannot open output file");
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer,0,count);
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Images.Media.IS_PENDING,0);
            getContentResolver().update(fileUri,ready,null,null);
            saved.incrementAndGet();
        } catch (Exception e) {
            failed.incrementAndGet();
            if (fileUri != null) getContentResolver().delete(fileUri,null,null);
        } finally {
            if (connection != null) connection.disconnect();
            int finished = done.incrementAndGet();
            runOnUiThread(() -> {
                status.setText("Progress: " + finished + "/" + total + "\nSaved: " + saved.get() + " | Failed: " + failed.get() + "\nPictures/BulkImageDownloader");
                if (finished >= total) {
                    download.setEnabled(true);
                    status.append("\nAll downloads completed.");
                }
            });
        }
    }

    String getExtension(String mime, String path) {
        String p = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (p.endsWith(".png") || mime.contains("png")) return "png";
        if (p.endsWith(".webp") || mime.contains("webp")) return "webp";
        if (p.endsWith(".gif") || mime.contains("gif")) return "gif";
        if (p.endsWith(".bmp") || mime.contains("bmp")) return "bmp";
        return "jpg";
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        pool.shutdown();
    }
}
