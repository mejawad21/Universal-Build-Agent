package com.imdaad.hseobservations;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.database.*;
import android.database.sqlite.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.*;
import android.view.Gravity;
import android.widget.*;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int EXPORT_REQUEST = 41;
    private final int navy = Color.rgb(18,52,82);
    private Db db;
    private LinearLayout root, records;
    private EditText site, location, title, description, action, responsible, target, search;
    private Spinner priority, status;
    private TextView total, open, closed;
    private String csv = "";

    private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
    private LinearLayout col() { LinearLayout l=new LinearLayout(this); l.setOrientation(1); return l; }
    private LinearLayout.LayoutParams params(int w,int h) { return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h)); }
    private TextView label(String s,int size,boolean bold,int color) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD); return t;
    }
    private EditText field(String hint,int lines) {
        EditText e=new EditText(this); e.setHint(hint); e.setTextSize(15); e.setMinLines(lines);
        e.setSingleLine(lines==1); e.setPadding(dp(12),dp(8),dp(12),dp(8));
        e.setBackgroundTintList(ColorStateList.valueOf(Color.LTGRAY));
        LinearLayout.LayoutParams p=params(-1,-2); p.bottomMargin=dp(7); root.addView(e,p); return e;
    }
    private Spinner spinner(String[] values) {
        Spinner s=new Spinner(this);
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,values);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); s.setAdapter(a);
        LinearLayout.LayoutParams p=params(-1,48); p.bottomMargin=dp(7); root.addView(s,p); return s;
    }
    private Button button(String name,int color) {
        Button b=new Button(this); b.setText(name); b.setAllCaps(false); b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(ColorStateList.valueOf(color)); return b;
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b); getWindow().setStatusBarColor(navy); getWindow().setNavigationBarColor(navy);
        db=new Db(); draw(); refresh();
    }
    private void draw() {
        ScrollView scroll=new ScrollView(this); root=col(); root.setPadding(dp(15),dp(15),dp(15),dp(24));
        root.setBackgroundColor(Color.rgb(245,247,250)); scroll.addView(root); setContentView(scroll);

        LinearLayout banner=col(); banner.setPadding(dp(15),dp(17),dp(15),dp(15)); banner.setBackgroundColor(navy);
        banner.addView(label("HSE Observation Tracker",23,true,Color.WHITE));
        banner.addView(label("Offline site inspection and corrective action log",13,false,Color.WHITE));
        root.addView(banner,params(-1,-2));

        LinearLayout stats=new LinearLayout(this); stats.setPadding(0,dp(10),0,dp(12));
        total=stat(stats,"TOTAL"); open=stat(stats,"OPEN"); closed=stat(stats,"CLOSED"); root.addView(stats,params(-1,-2));

        root.addView(label("NEW OBSERVATION",16,true,navy));
        site=field("Site name (e.g. JGE, DG, AF)",1);
        location=field("Exact location / area",1);
        title=field("Observation title",1);
        description=field("Observation description",3);
        action=field("Required corrective action",3);
        responsible=field("Responsible person / team",1);
        target=field("Target closure date (DD-MM-YYYY)",1);
        target.setText(today());
        root.addView(label("Priority",12,true,Color.DKGRAY)); priority=spinner(new String[]{"P1 - High","P2 - Medium","P3 - Low"});
        root.addView(label("Status",12,true,Color.DKGRAY)); status=spinner(new String[]{"Open","In Progress","Closed"});
        Button save=button("SAVE OBSERVATION",Color.rgb(20,116,86));
        LinearLayout.LayoutParams sp=params(-1,50); sp.bottomMargin=dp(18); root.addView(save,sp);
        save.setOnClickListener(v->save());

        root.addView(label("SAVED OBSERVATIONS",16,true,navy));
        search=field("Search site, title, location or responsible person",1);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int before,int count){refresh();}
            public void afterTextChanged(Editable e){}
        });
        LinearLayout row=new LinearLayout(this);
        Button export=button("EXPORT CSV",Color.rgb(40,83,130));
        Button clear=button("CLEAR FORM",Color.rgb(100,110,120));
        row.addView(export,new LinearLayout.LayoutParams(0,dp(46),1));
        row.addView(clear,new LinearLayout.LayoutParams(0,dp(46),1)); root.addView(row,params(-1,-2));
        export.setOnClickListener(v->exportCsv()); clear.setOnClickListener(v->clear());
        records=col(); LinearLayout.LayoutParams rp=params(-1,-2); rp.topMargin=dp(8); root.addView(records,rp);
    }
    private TextView stat(LinearLayout parent,String name) {
        LinearLayout box=col(); box.setGravity(Gravity.CENTER); box.setPadding(dp(4),dp(9),dp(4),dp(9)); box.setBackgroundColor(Color.WHITE);
        TextView n=label("0",22,true,navy); box.addView(n); box.addView(label(name,10,true,Color.DKGRAY));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(62),1); p.setMargins(dp(3),0,dp(3),0); parent.addView(box,p); return n;
    }
    private String today(){return new SimpleDateFormat("dd-MM-yyyy",Locale.UK).format(new Date());}
    private String val(EditText e){return e.getText().toString().trim();}
    private void save() {
        if(val(site).isEmpty()||val(title).isEmpty()||val(description).isEmpty()||val(action).isEmpty()){
            new AlertDialog.Builder(this).setMessage("Enter site, title, observation description and corrective action.")
                .setPositiveButton("OK",null).show(); return;
        }
        ContentValues v=new ContentValues();
        v.put("created",new SimpleDateFormat("dd-MM-yyyy HH:mm",Locale.UK).format(new Date()));
        v.put("site",val(site)); v.put("location",val(location)); v.put("title",val(title));
        v.put("description",val(description)); v.put("action",val(action)); v.put("responsible",val(responsible));
        v.put("target",val(target)); v.put("priority",priority.getSelectedItem().toString()); v.put("status",status.getSelectedItem().toString());
        db.getWritableDatabase().insert("observations",null,v);
        Toast.makeText(this,"Observation saved offline.",Toast.LENGTH_SHORT).show(); clear(); refresh();
    }
    private void clear() {
        site.setText("");location.setText("");title.setText("");description.setText("");action.setText("");responsible.setText("");
        target.setText(today());priority.setSelection(0);status.setSelection(0);
    }
    private void refresh() {
        if(records==null)return; records.removeAllViews(); SQLiteDatabase sql=db.getReadableDatabase();
        Cursor k=sql.rawQuery("SELECT COUNT(*),SUM(status='Open'),SUM(status='Closed') FROM observations",null);
        if(k.moveToFirst()){total.setText(k.getString(0));open.setText(k.isNull(1)?"0":k.getString(1));closed.setText(k.isNull(2)?"0":k.getString(2));} k.close();
        String q=search==null?"":search.getText().toString().trim();
        Cursor c=sql.rawQuery("SELECT id,created,site,location,title,description,action,responsible,target,priority,status FROM observations WHERE site LIKE ? OR location LIKE ? OR title LIKE ? OR responsible LIKE ? ORDER BY id DESC",
            new String[]{"%"+q+"%","%"+q+"%","%"+q+"%","%"+q+"%"});
        if(c.getCount()==0)records.addView(label("No observations found.",13,false,Color.GRAY));
        while(c.moveToNext()){
            long id=c.getLong(0); String state=c.getString(10);
            LinearLayout card=col(); card.setPadding(dp(12),dp(11),dp(12),dp(11)); card.setBackgroundColor(Color.WHITE);
            LinearLayout.LayoutParams cp=params(-1,-2);cp.topMargin=dp(8);records.addView(card,cp);
            card.addView(label(c.getString(4),16,true,navy));
            card.addView(label(c.getString(2)+" • "+c.getString(3),12,false,Color.DKGRAY));
            card.addView(label(c.getString(1)+" | "+c.getString(9)+" | "+state,11,true,Color.rgb(50,100,80)));
            card.addView(label("Observation: "+c.getString(5),13,false,Color.DKGRAY));
            card.addView(label("Corrective action: "+c.getString(6),13,false,Color.DKGRAY));
            card.addView(label("Responsible: "+c.getString(7)+" | Target: "+c.getString(8),12,false,Color.DKGRAY));
            LinearLayout buttons=new LinearLayout(this); Button change=button("UPDATE STATUS",Color.rgb(40,83,130)); Button del=button("DELETE",Color.rgb(160,55,55));
            buttons.addView(change,new LinearLayout.LayoutParams(0,dp(43),1));buttons.addView(del,new LinearLayout.LayoutParams(0,dp(43),1));card.addView(buttons);
            change.setOnClickListener(v->changeStatus(id,state));del.setOnClickListener(v->delete(id));
        } c.close();
    }
    private void changeStatus(long id,String state) {
        String next=state.equals("Open")?"In Progress":state.equals("In Progress")?"Closed":"Open";
        ContentValues v=new ContentValues();v.put("status",next);
        db.getWritableDatabase().update("observations",v,"id=?",new String[]{String.valueOf(id)});
        refresh();Toast.makeText(this,"Status: "+next,Toast.LENGTH_SHORT).show();
    }
    private void delete(long id) {
        new AlertDialog.Builder(this).setTitle("Delete observation?").setMessage("This cannot be undone.")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                db.getWritableDatabase().delete("observations","id=?",new String[]{String.valueOf(id)});refresh();
            }).show();
    }
    private void exportCsv() {
        Cursor c=db.getReadableDatabase().rawQuery("SELECT created,site,location,title,description,action,responsible,target,priority,status FROM observations ORDER BY id DESC",null);
        StringBuilder b=new StringBuilder("Date,Site,Location,Title,Observation,Corrective Action,Responsible,Target Date,Priority,Status\n");
        while(c.moveToNext()){for(int i=0;i<10;i++){if(i>0)b.append(',');String s=c.getString(i)==null?"":c.getString(i).replace("\"","\"\"");b.append('"').append(s).append('"');}b.append('\n');}c.close();
        csv=b.toString();Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("text/csv");i.putExtra(Intent.EXTRA_TITLE,"HSE_Observations.csv");startActivityForResult(i,EXPORT_REQUEST);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==EXPORT_REQUEST&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            try(OutputStream out=getContentResolver().openOutputStream(data.getData())){out.write(csv.getBytes(StandardCharsets.UTF_8));Toast.makeText(this,"CSV exported.",Toast.LENGTH_LONG).show();}
            catch(Exception e){Toast.makeText(this,"Export failed: "+e.getMessage(),Toast.LENGTH_LONG).show();}
        }
    }
    private static class Db extends SQLiteOpenHelper {
        Db(Activity a){super(a,"hse_observations.db",null,1);}
        public void onCreate(SQLiteDatabase d){d.execSQL("CREATE TABLE observations(id INTEGER PRIMARY KEY AUTOINCREMENT,created TEXT,site TEXT,location TEXT,title TEXT,description TEXT,action TEXT,responsible TEXT,target TEXT,priority TEXT,status TEXT)");}
        public void onUpgrade(SQLiteDatabase d,int oldVersion,int newVersion){}
    }
}
