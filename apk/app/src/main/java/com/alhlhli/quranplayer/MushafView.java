package com.alhlhli.quranplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ScrollView;
import org.json.JSONArray;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Only visible pages and the next spread need typefaces and measured word positions.
final class MushafView extends View {
    interface Listener {
        void turn(int delta);
        boolean interceptTap();
        void play(int surah, int ayah);
        void page(int number);
    }
    private Listener listener;
    private final LruCache<Integer,Sheet> cache=new LruCache<>(8);
    private final Set<Integer> pending=new HashSet<>();
    private static final LruCache<String,Typeface> fonts=new LruCache<>(8);
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF box=new RectF();
    private ThemeManager.Palette palette;
    private int first=1, count=1, chapter=1, low=1, high=604, generation, searchId;
    private int activeSurah, activeAyah, hit, rowHeight=1;
    private final Set<Integer> lit=new HashSet<>();
    private String mode="qcf";
    private boolean continuous, vertical, fit, shared;
    private boolean singleTouch;
    private float zoom=1, downX, downY;

    private static final class Token {
        int n,a,w;
        String text;
        float x,width;
    }
    private static final class Line {
        final List<Token> tokens=new ArrayList<>();
        Typeface face;
        float fs,scale,baseline;
    }
    private static final class Sheet {
        final List<Line> lines=new ArrayList<>();
        float width;
        int height;
        String description;
    }
    public MushafView(Context ctx) {
        super(ctx);
        setFocusable(true);
        setClickable(true);
    }
    void setListener(Listener listener) { this.listener=listener; }
    static JSONArray asset(Context ctx,String name) throws Exception {
        try(InputStream in=ctx.getAssets().open("reader/"+name+".json");
            ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buf=new byte[8192];
            int size;
            while((size=in.read(buf))!=-1) out.write(buf,0,size);
            return new JSONArray(new String(out.toByteArray(),StandardCharsets.UTF_8));
        }
    }
    private static synchronized Typeface face(Context ctx,String name) {
        Typeface tf=fonts.get(name);
        if(tf==null) {
            tf=Typeface.createFromAsset(ctx.getAssets(),"reader/"+name+(name.startsWith("QCF4")?".font":".ttf"));
            fonts.put(name,tf);
        }
        return tf;
    }
    private static Sheet read(Context ctx,int p,String script,boolean dark,int only) throws Exception {
        boolean color=script.equals("tajweed");
        Typeface tf=color?NativeNetAndCache.loadPageFontSync(ctx,"tajweed",p,dark):null;
        if(color && tf==null) return read(ctx,p,"qcf",dark,only);
        JSONArray data=asset(ctx,(color?"color":"page")+p), rows=data.getJSONArray(1);
        boolean glyphs=color || script.equals("qcf");
        if(!color) tf=face(ctx,glyphs?data.getString(0):script.equals("makkah")?"me_quran":"AmiriQuran-Regular");
        if(script.equals("simple") || script.equals("print")) tf=Typeface.DEFAULT;
        Sheet sheet=new Sheet();
        StringBuilder description=new StringBuilder();
        for(int i=0;i<rows.length();i++) {
            JSONArray row=rows.getJSONArray(i);
            Line line=new Line();
            for(int k=0;k<row.length();k++) {
                JSONArray item=row.getJSONArray(k);
                Token t=new Token();
                t.n=item.getInt(0); t.a=item.getInt(1); t.w=item.getInt(2);
                if(only!=0 && t.n!=only) continue;
                String plain=item.getString(4);
                if(!glyphs && t.a>0 && plain.isEmpty()) continue;
                t.text=glyphs || t.a<=0 ? item.getString(3) :
                    item.optString(script.equals("simple")?6:script.equals("print")?5:4,plain);
                if(!glyphs && t.a>0 && t.w==0 && plain.startsWith("۝"))
                    t.text="﴿"+QuranData.toArabicDigits(t.a)+"﴾";
                line.face=t.a==0?face(ctx,"QCF4_QBSML"):t.a<0?face(ctx,"QCF4_Hafs_01"):tf;
                line.tokens.add(t);
                description.append(t.a==0?QuranData.NAMES_AR[t.n-1]:t.a<0?"بسم الله الرحمن الرحيم":plain).append(' ');
            }
            if(!line.tokens.isEmpty()) sheet.lines.add(line);
        }
        sheet.description=description.toString();
        return sheet;
    }
    private void prepare(int p) {
        if(p<1 || p>604 || cache.get(p)!=null || !pending.add(p)) return;
        int id=generation, only=shared?0:chapter;
        String script=mode;
        boolean dark=palette.isDark;
        Context ctx=getContext().getApplicationContext();
        NativeNetAndCache.runBg(()->{
            Sheet result;
            try { result=read(ctx,p,script,dark,only); }
            catch(Exception e) { android.util.Log.e("Mushaf","Page "+p,e); result=new Sheet(); }
            final Sheet sheet=result;
            NativeNetAndCache.runUi(()->{
                if(id!=generation) return;
                pending.remove(p);
                cache.put(p,sheet);
                if(p==first) setContentDescription(sheet.description);
                if(getWidth()>0) measureSheet(sheet,p,pageWidth());
                invalidate();
            });
        });
    }
    void configure(int n,int page,int start,int end,String script,ThemeManager.Palette pal,
                   boolean two,boolean scroll,boolean y,boolean fill,int size,boolean full) {
        if(!mode.equals(script)||palette!=pal||shared!=full||(!full && chapter!=n)) {
            generation++;cache.evictAll();pending.clear();
        }
        if(chapter!=n) { hit=0;searchId++; }
        chapter=n;palette=pal;mode=script;shared=full;
        continuous=scroll;vertical=y;fit=fill;zoom=size/24f;
        count=two && full?2:1;
        low=full && !scroll?1:start;
        high=full && !scroll?604:end;
        low=align(low);
        show(page);
        requestLayout();
    }
    private int align(int p) { return p-(p-1)%count; }
    void show(int p) {
        first=align(Math.max(low,Math.min(high,p)));
        for(int i=0;i<count*2 && first+i<=align(high)+count-1;i++) prepare(first+i);
        Sheet current=cache.get(first);
        setContentDescription(current==null?"":current.description);
        if(listener!=null) listener.page(first);
        if(getParent() instanceof ScrollView) {
            ScrollView sv=(ScrollView)getParent();
            sv.scrollTo(0,continuous?((first-low)/count)*rowHeight:0);
        }
        invalidate();
    }
    void search(String text) {
        int id=++searchId,n=chapter;
        String q=QuranData.normalizeArabic(text);
        hit=0;invalidate();
        if(q.isEmpty()) return;
        NativeNetAndCache.runBg(()->{
            try {
                JSONArray verses=asset(getContext(),"search"+n);
                for(int i=0;i<verses.length();i++) {
                    if(q.equals(""+(i+1)) || q.equals(QuranData.toArabicDigits(i+1)) ||
                       QuranData.normalizeArabic(verses.getString(i)).contains(q)) {
                        final int a=i+1;
                        NativeNetAndCache.runUi(()->{
                            if(id!=searchId) return;
                            hit=a;
                            for(int[] r:QuranData.getSurahPageRanges(getContext(),n))
                                if(a>=r[0] && a<=r[1]) { show(r[2]); break; }
                        });
                        break;
                    }
                }
            } catch(Exception e) { android.util.Log.w("Mushaf","Search",e); }
        });
    }
    void highlight(int n,int a,Set<Integer> words) {
        if(activeSurah==n && activeAyah==a && lit.equals(words)) return;
        activeSurah=n; activeAyah=a; lit.clear();lit.addAll(words);invalidate();
    }
    @Override protected void onMeasure(int w,int h) {
        int width=MeasureSpec.getSize(w), height=((View)getParent()).getMeasuredHeight();
        if(height<=0) height=MeasureSpec.getSize(h);
        rowHeight=Math.max(1,Math.round(width/count/0.715f*zoom));
        if(!continuous && fit && height>0) {
            if(count==1 && zoom==1 && getResources().getConfiguration().smallestScreenWidthDp<600)
                rowHeight=Math.round(rowHeight*1.45f);
            rowHeight=Math.min(rowHeight,height);
        }
        setMeasuredDimension(width,Math.max(height,continuous?rowHeight*((high-low)/count+1):rowHeight));
    }
    private float pageWidth() {return Math.min(getWidth()/(float)count,rowHeight*.715f);}
    private void measureSheet(Sheet sheet,int p,float width) {
        if((sheet.width==width && sheet.height==rowHeight) || width<=0) return;
        sheet.height=rowHeight;
        sheet.width=width;
        float row=lineHeight(p);
        float typeRow=Math.min(row,width*(p<=2?.123f:.082f)*1.06f);
        float y=rowHeight/2f-row*sheet.lines.size()/2;
        for(Line line:sheet.lines) {
            Token head=line.tokens.get(0);
            int gaps=line.tokens.size()-1;
            line.fs=typeRow*(head.a<=0?.68f:mode.equals("makkah")?.52f:.59f);
            ink.setTypeface(line.face);ink.setTextSize(line.fs);
            float natural=0;
            for(Token t:line.tokens) { t.width=ink.measureText(t.text);natural+=t.width; }
            float gap=line.fs*(mode.equals("qcf")?.015f:mode.equals("tajweed")?.075f:.17f);
            float limit=width*.875f;
            if(gaps>0 && p>2 && natural>limit*.55f)
                gap=Math.max(gap,Math.min(line.fs*.6f,(limit-natural)/gaps));
            float total=natural+gaps*gap;
            line.scale=Math.min(1,limit/Math.max(1,total));
            float x=total/2;
            for(Token t:line.tokens) { x-=t.width;t.x=x;x-=gap; }
            line.baseline=y+row/2-(ink.ascent()+ink.descent())/2;
            y+=row;
        }
    }
    private float lineHeight(int page) {
        return (rowHeight-pageWidth()*.17f)/(page<=2?10:15);
    }
    private float top() {return continuous?0:Math.max(0,(getHeight()-rowHeight)/2f);}
    private float left(int i) {return getWidth()/2f+(count/2f-1-i)*pageWidth();}
    @Override protected void onDraw(Canvas c) {
        if(palette==null) return;
        int scroll=((View)getParent()).getScrollY();
        int start=continuous?low+scroll/rowHeight*count:first;
        int end=continuous?Math.min(align(high),start+count*(1+((View)getParent()).getHeight()/rowHeight)):start;
        float width=pageWidth();
        for(int p=start;p<=end;p+=count) {
            for(int i=0;i<count;i++) {
                int page=p+i;
                Sheet sheet=cache.get(page);
                if(sheet==null) {prepare(page);continue;}
                measureSheet(sheet,page,width);
                c.save();
                c.translate(left(i),top()+(continuous?(p-low)/count*rowHeight:0));
                drawSheet(c,sheet,page,width);
                c.restore();
            }
        }
        if(continuous && end<high) for(int i=0;i<count;i++)prepare(end+count+i);
    }
    private void drawSheet(Canvas c,Sheet sheet,int p,float w) {
        float h=rowHeight;
        ink.setColor(palette.mushafPageBg);
        c.drawRect(0,0,w,h,ink);
        ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(Math.max(1,w*.002f));ink.setColor(0xffb39555);
        c.drawRect(w*.035f,w*.066f,w*.965f,h-w*.066f,ink);
        c.drawRect(w*.041f,w*.072f,w*.959f,h-w*.072f,ink);
        ink.setStyle(Paint.Style.FILL);ink.setTypeface(Typeface.DEFAULT);ink.setColor(palette.textMain);
        ink.setTextSize(w*.034f);ink.setTextAlign(Paint.Align.CENTER);
        c.drawText(QuranData.toArabicDigits(p),w/2,h-w*.02f,ink);
        if(sheet.lines.isEmpty()) { c.drawText("تعذر عرض الصفحة",w/2,h/2,ink);return; }
        c.drawText("سورة "+QuranData.NAMES_AR[sheet.lines.get(0).tokens.get(0).n-1],w/2,w*.047f,ink);
        ink.setTextAlign(Paint.Align.LEFT);
        for(Line line:sheet.lines) {
            ink.setTypeface(line.face);ink.setTextSize(line.fs);
            c.save();c.translate(w/2,line.baseline);c.scale(line.scale,1);
            for(Token t:line.tokens) {
                boolean active=t.a>0 && activeSurah==t.n && activeAyah==t.a;
                if(active || (t.n==chapter && hit>0 && hit==t.a) || t.a==0) {
                    ink.setColor(active?(lit.contains(t.w)?0x9bf0b638:0x4025b78b):0x35cca44c);
                    box.set(t.x-1,ink.ascent(),t.x+t.width+1,ink.descent());
                    c.drawRoundRect(box,3,3,ink);
                }
                ink.setColor(t.a==0?palette.accent:palette.textMain);
                c.drawText(t.text,t.x,0,ink);
            }
            c.restore();
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if(listener==null) return super.onTouchEvent(e);
        float x=e.getX(),y=e.getY();
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN) {
            singleTouch=true;downX=x;downY=y;
            if(!continuous && getHeight()<=((View)getParent()).getHeight()) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if(e.getPointerCount()>1 || e.getActionMasked()==MotionEvent.ACTION_CANCEL) singleTouch=false;
        if(!singleTouch || e.getActionMasked()!=MotionEvent.ACTION_UP) return true;
        float dx=x-downX,dy=y-downY,unit=getResources().getDisplayMetrics().density;
        if(Math.max(Math.abs(dx),Math.abs(dy))>32*unit) {
            if(!continuous && Math.abs(dx)>Math.abs(dy)*1.2f) listener.turn(dx>0?1:-1);
            else if(!continuous && vertical && Math.abs(dy)>Math.abs(dx)*1.2f) listener.turn(dy<0?1:-1);
            return true;
        }
        if(Math.max(Math.abs(dx),Math.abs(dy))>android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop()) return true;
        performClick();
        if(listener.interceptTap()) return true;
        for(int i=0;i<count;i++) {
            if(x<left(i)||x>=left(i)+pageWidth()) continue;
            int p=(continuous?low+(int)(y/rowHeight)*count:first)+i;
            Sheet sheet=cache.get(p);
            if(sheet==null) break;
            float local=(continuous?y%rowHeight:y-top());
            for(Line line:sheet.lines) {
                ink.setTypeface(line.face);ink.setTextSize(line.fs);
                float center=line.baseline+(ink.ascent()+ink.descent())/2;
                if(Math.abs(local-center)>lineHeight(p)/2) continue;
                float tx=(x-left(i)-pageWidth()/2)/line.scale;
                for(Token t:line.tokens) if(t.a>0 && tx>=t.x && tx<=t.x+t.width) {
                    listener.play(t.n,t.a);return true;
                }
            }
        }
        return true;
    }
    @Override public boolean performClick() { super.performClick(); return true; }
}