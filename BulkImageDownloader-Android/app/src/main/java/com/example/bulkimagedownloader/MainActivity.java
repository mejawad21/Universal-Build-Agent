package com.example.bulkimagedownloader;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.*;

public class MainActivity extends Activity {
    EditText links;
    TextView status;
    Button download;
    ProgressBar progress;
    ExecutorService pool = Executors.newFixedThreadPool(4);
    AtomicInteger done = new AtomicInteger(), saved = new AtomicInteger(), failed = new AtomicInteger(), serial = new AtomicInteger();
    Set<String> downloaded = Collections.synchronizedSet(new HashSet<String>());
    volatile int total = 0;
    static final int PICK_TEXT = 22;
    static final int MAX_IMAGES_PER_PAGE = 25;
    static final int MAX_BYTES = 25 * 1024 * 1024;

    int dp(float n) { return (int)(n * getResources().getDisplayMetrics().density + 0.5f); }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        root.setBackgroundColor(Color.rgb(247,249,252));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("Bulk Image Downloader");
        title.setTextSize(27);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.rgb(25,40,65));
        root.addView(title);

        TextView note = new TextView(this);
        note.setText("Paste image links or webpage links below. One link per line. The app follows redirects and looks for images on public webpages.");
        note.setTextSize(15);
        note.setTextColor(Color.rgb(85,96,112));
        note.setPadding(0,dp(8),0,dp(14));
        root.addView(note);

        TextView label = new TextView(this);
        label.setText("IMAGE / WEBPAGE LINKS");
        label.setTextSize(12);
        label.setTypeface(null,Typeface.BOLD);
        label.setTextColor(Color.rgb(55,75,95));
        root.addView(label);

        links = new EditText(this);
        links.setGravity(Gravity.TOP | Gravity.START);
        links.setHint("https://example.com/photo.jpg\nhttps://example.com/gallery-page");
        links.setTextSize(15);
        links.setMinLines(5);
        links.setMaxLines(9);
        links.setPadding(dp(12),dp(12),dp(12),dp(12));
        links.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(0,137,123)));
        links.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(-1, dp(180));
        editParams.bottomMargin = dp(14);
        root.addView(links,editParams);

        Button importBtn = makeButton("IMPORT LINKS FROM TXT");
        importBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("text/plain");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i,PICK_TEXT);
        });
        root.addView(importBtn);

        download = makeButton("DOWNLOAD IMAGES");
        download.setTextColor(Color.WHITE);
        download.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(0,137,123)));
        download.setOnClickListener(v -> startBatch());
        root.addView(download);

        Button clear = makeButton("CLEAR LINKS");
        clear.setOnClickListener(v -> { links.setText(""); status.setText("Ready. Add links to get started."); progress.setProgress(0); });
        root.addView(clear);

        progress = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress(0);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1,dp(8));
        pp.topMargin = dp(16);
        pp.bottomMargin = dp(10);
        root.addView(progress,pp);

        status = new TextView(this);
        status.setText("Ready. Images will be saved to Pictures/BulkImageDownloader.");
        status.setTextSize(14);
        status.setTextColor(Color.rgb(65,75,88));
        status.setPadding(0,dp(6),0,dp(8));
        root.addView(status);

        TextView hint = new TextView(this);
        hint.setText("Note: Public webpages may work. Sites that require sign-in, block automated access, or load images only after scripts run may not allow image extraction.");
        hint.setTextSize(12);
        hint.setTextColor(Color.rgb(120,125,135));
        hint.setPadding(0,dp(8),0,0);
        root.addView(hint);
        setContentView(scroll);
    }

    Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setPadding(dp(10),dp(8),dp(10),dp(8));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,dp(52));
        p.bottomMargin = dp(8);
        b.setLayoutParams(p);
        return b;
    }

    @Override protected void onActivityResult(int req,int res,Intent data) {
        super.onActivityResult(req,res,data);
        if(req==PICK_TEXT && res==RESULT_OK && data!=null) {
            try(InputStream in=getContentResolver().openInputStream(data.getData());
                BufferedReader br=new BufferedReader(new InputStreamReader(in))) {
                StringBuilder out=new StringBuilder(); String line;
                while((line=br.readLine())!=null) out.append(line).append('\n');
                links.append(out.toString());
                status.setText("TXT links imported.");
            } catch(Exception e) { status.setText("Import failed: "+message(e)); }
        }
    }

    void startBatch() {
        LinkedHashSet<String> unique=new LinkedHashSet<>();
        for(String raw:links.getText().toString().split("\\R")) {
            String s=raw.trim(); if(s.isEmpty()) continue;
            try {
                URL u=new URL(s);
                if("http".equalsIgnoreCase(u.getProtocol()) || "https".equalsIgnoreCase(u.getProtocol())) unique.add(s);
            } catch(Exception ignored) {}
        }
        if(unique.isEmpty()) { status.setText("No valid HTTP or HTTPS links found. Paste one link per line."); return; }
        total=unique.size(); done.set(0); saved.set(0); failed.set(0); serial.set(0); downloaded.clear(); progress.setProgress(0);
        download.setEnabled(false);
        status.setText("Checking "+total+" link(s)...");
        for(String url:unique) pool.execute(() -> processLink(url));
    }

    void processLink(String address) {
        try {
            Page page=open(address);
            String mime=page.connection.getContentType();
            if(mime!=null && mime.toLowerCase(Locale.ROOT).startsWith("image/")) {
                saveImage(page.connection.getInputStream(),mime,page.connection.getURL().getPath());
            } else if(mime!=null && (mime.toLowerCase(Locale.ROOT).contains("text/html") || mime.toLowerCase(Locale.ROOT).contains("application/xhtml"))) {
                String html=readText(page.connection.getInputStream(),page.connection.getContentEncoding());
                List<String> images=extractImages(html,page.connection.getURL().toString());
                if(images.isEmpty()) throw new IOException("No images found. The page may require sign-in or block access.");
                int count=0;
                for(String imageUrl:images) {
                    if(count>=MAX_IMAGES_PER_PAGE) break;
                    if(!downloaded.add(imageUrl)) continue;
                    try { downloadImage(imageUrl); count++; }
                    catch(Exception e) { logError("Image failed: "+shortUrl(imageUrl)+" — "+message(e)); }
                }
                if(count==0) throw new IOException("No downloadable images found on this page.");
            } else {
                throw new IOException("Unsupported content type: "+(mime==null?"unknown":mime));
            }
        } catch(Exception e) {
            failed.incrementAndGet();
            logError(shortUrl(address)+" — "+message(e));
        } finally {
            int finished=done.incrementAndGet();
            runOnUiThread(() -> {
                progress.setProgress((int)(finished*100f/Math.max(1,total)));
                status.setText("Links checked: "+finished+"/"+total+"\nImages saved: "+saved.get()+" | Failed links: "+failed.get()+"\nSaved in Pictures/BulkImageDownloader");
                if(finished>=total) {
                    download.setEnabled(true);
                    status.append("\nFinished. Check the counts above.");
                }
            });
        }
    }

    static class Page {
        HttpURLConnection connection;
        Page(HttpURLConnection c) { connection=c; }
    }

    Page open(String address) throws Exception {
        URL url=new URL(address);
        HttpURLConnection c=(HttpURLConnection)url.openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(30000); c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
        c.setRequestProperty("Accept","image/avif,image/webp,image/apng,image/svg+xml,image/*,text/html,*/*;q=0.8");
        int code=c.getResponseCode();
        if(code<200 || code>=300) { c.disconnect(); throw new IOException("HTTP "+code); }
        return new Page(c);
    }

    void downloadImage(String address) throws Exception {
        Page p=open(address);
        try {
            String mime=p.connection.getContentType();
            if(mime==null || !mime.toLowerCase(Locale.ROOT).startsWith("image/")) throw new IOException("Image URL returned "+(mime==null?"unknown content":mime));
            saveImage(p.connection.getInputStream(),mime,p.connection.getURL().getPath());
        } finally { p.connection.disconnect(); }
    }

    void saveImage(InputStream input,String mime,String path) throws Exception {
        String cleanMime=mime.split(";")[0].trim().toLowerCase(Locale.ROOT);
        String ext=getExtension(cleanMime,path);
        int n=serial.incrementAndGet();
        ContentValues values=new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME,String.format(Locale.US,"BulkImage_%d_%03d.%s",System.currentTimeMillis(),n,ext));
        values.put(MediaStore.Images.Media.MIME_TYPE,cleanMime);
        values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/BulkImageDownloader");
        values.put(MediaStore.Images.Media.IS_PENDING,1);
        Uri uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
        if(uri==null) throw new IOException("Could not create image in Gallery");
        boolean ok=false;
        try(InputStream in=input; OutputStream out=getContentResolver().openOutputStream(uri)) {
            if(out==null) throw new IOException("Could not open saved image");
            byte[] buf=new byte[8192]; int read; long size=0;
            while((read=in.read(buf))!=-1) {
                size+=read; if(size>MAX_BYTES) throw new IOException("Image exceeds 25 MB limit");
                out.write(buf,0,read);
            }
            ContentValues ready=new ContentValues(); ready.put(MediaStore.Images.Media.IS_PENDING,0);
            getContentResolver().update(uri,ready,null,null); ok=true; saved.incrementAndGet();
        } finally { if(!ok) getContentResolver().delete(uri,null,null); }
    }

    List<String> extractImages(String html,String pageUrl) {
        LinkedHashSet<String> found=new LinkedHashSet<>();
        String[] patterns={
            "(?is)<meta[^>]+(?:property|name)\\s*=\\s*['\"](?:og:image|og:image:url|twitter:image|twitter:image:src)['\"][^>]+content\\s*=\\s*['\"]([^'\"]+)",
            "(?is)<meta[^>]+content\\s*=\\s*['\"]([^'\"]+)['\"][^>]+(?:property|name)\\s*=\\s*['\"](?:og:image|og:image:url|twitter:image|twitter:image:src)['\"]",
            "(?is)<img[^>]+(?:src|data-src|data-delayed-url)\\s*=\\s*['\"]([^'\"]+)",
            "(?is)<img[^>]+srcset\\s*=\\s*['\"]([^'\"]+)"
        };
        for(int i=0;i<patterns.length;i++) {
            Matcher m=Pattern.compile(patterns[i]).matcher(html);
            while(m.find() && found.size()<MAX_IMAGES_PER_PAGE*3) {
                String value=m.group(1).trim();
                if(i==3) value=value.split(",")[0].trim().split("\\s+")[0];
                addResolved(found,value,pageUrl);
            }
        }
        return new ArrayList<>(found);
    }

    void addResolved(Set<String> found,String value,String base) {
        value=htmlDecode(value);
        if(value.isEmpty() || value.startsWith("data:") || value.startsWith("blob:")) return;
        try {
            String resolved=new URL(new URL(base),value).toString();
            if(resolved.startsWith("http://") || resolved.startsWith("https://")) found.add(resolved);
        } catch(Exception ignored) {}
    }

    String readText(InputStream in,String encoding) throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] b=new byte[8192]; int n; int max=3*1024*1024;
        while((n=in.read(b))!=-1) { if(out.size()+n>max) throw new IOException("Webpage is too large to scan"); out.write(b,0,n); }
        String charset="UTF-8";
        if(encoding!=null) try { charset=encoding; } catch(Exception ignored) {}
        return out.toString(charset);
    }

    String htmlDecode(String s) {
        return s.replace("&amp;","&").replace("&quot;","\"").replace("&#39;","'").replace("&lt;","<").replace("&gt;",">").replace("\\u0026","&");
    }
    String shortUrl(String s) { return s.length()>65?s.substring(0,62)+"...":s; }
    String message(Exception e) { return e.getMessage()==null?e.getClass().getSimpleName():e.getMessage(); }
    void logError(String s) { runOnUiThread(() -> status.append("\n"+s)); }

    String getExtension(String mime,String path) {
        String p=path==null?"":path.toLowerCase(Locale.ROOT);
        if(p.endsWith(".png")||mime.contains("png")) return "png";
        if(p.endsWith(".webp")||mime.contains("webp")) return "webp";
        if(p.endsWith(".gif")||mime.contains("gif")) return "gif";
        if(p.endsWith(".bmp")||mime.contains("bmp")) return "bmp";
        if(p.endsWith(".avif")||mime.contains("avif")) return "avif";
        return "jpg";
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        pool.shutdown();
    }
}
