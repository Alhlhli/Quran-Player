package com.alhlhli.quranplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {

    private SharedPreferences prefs;
    private Context strings;

    // The player language is independent of the system locale. Preserve the
    // same digits as the media timeline and stored page references.
    private String text(int resource, Object... args) {
        return String.format(Locale.US, strings.getString(resource), args);
    }

    private String verseCount(int count) {
        String pattern=strings.getResources().getQuantityString(R.plurals.verse_count,count);
        return String.format(Locale.US,pattern,count);
    }

    private boolean isAr = true;
    private String currentTheme = "beige";
    private ThemeManager.Palette pal;

    // Data & State
    private List<QuranData.SurahMeta> allSurahs;
    private List<QuranData.ReciterItem> reciters = new ArrayList<>();
    private List<QuranData.ReciterItem> filteredReciters = new ArrayList<>();
    private List<QuranData.SurahMeta> filteredSurahs = new ArrayList<>();

    private int selectedReciterIdx = 0;
    private int selectedMoshafIdx = 0;
    private int selectedSurahNum = 1; // 1..114

    private String currentScript="qcf", textPageMode="pages";
    private boolean twoPages, vertical, fitPage;
    private Button spreadOption, distributionOption;
    private int bookPage=1, bookChapter, audioPage, playbackId, playingSurah;
    private String recording="", preferred;
    private final java.util.Set<Integer> activeWords=new java.util.HashSet<>();
    private List<QuranData.AyahTiming> wordTimes=new ArrayList<>();
    private String mushafPageDist = "mushaf"; // "mushaf" (shared page), "surah" (single surah)
    private boolean autoScrollText = true;
    private boolean autoHighlight = true;
    private boolean autoPlayOnChange = true;
    private int qpFontSize = 24;
    private int mushafSourceIdx = 0;
    private int repeatMode = 0; // 0=no, 1=1x, 2=2x, 3=3x, 4=inf
    private int repeatCount = 0;
    private int nextMode = 0; // 0=nextSurah, 1=randSurah, 2=randReciter, 3=randAll
    private float playbackSpeed = 1.0f;
    private int volumePercent = 85;
    private boolean isMuted = false;

    // Audio & Sync Engine
    private MediaPlayer mediaPlayer;
    private boolean isPrepared = false;
    private boolean isPlaying = false;
    private List<QuranData.AyahTiming> currentTimings = new ArrayList<>();
    private final Runnable wordTick=new Runnable(){
        @Override public void run() {
            if(!isPrepared || !isPlaying) return;
            syncText();
            tickHandler.postDelayed(this,32);
        }
    };
    private final Handler tickHandler = new Handler(Looper.getMainLooper());
    private long stopTimerEndMs = 0;
    private String stopAfterMode = "none";

    // Main Native UI Views
    private FrameLayout rootContainer;
    private LinearLayout mainSplitLayout;
    private LinearLayout mobileTabStrip;
    private Button mtabPlayerBtn, mtabQuranBtn;
    private String activeMobileTab = "player"; // "player" or "quran"

    // Player Column Views
    private ScrollView playerScrollView;
    private LinearLayout playerContentCol;
    private TextView appTitleTv, statusTv, npSurahTv, npReciterTv, npBadgeTv;
    private Spinner reciterSpinner, moshafSpinner, surahSpinner, stopAfterSpinner;
    private EditText reciterSearchEt, surahSearchEt;
    private Button playBtn, prevBtn, nextBtn, repeatBtn, muteBtn, nextModeBtn;
    private SeekBar audioSeekBar, volSeekBar, speedSeekBar;
    private TextView tElapsedTv, tRemainingTv, volValTv, speedValTv, stopClockTv;
    private LinearLayout surahGridContainer, bookmarksContainer, statsContainer, recentContainer;

    // Quran Panel Views
    private LinearLayout quranPanelCol;
    private TextView qpTitleTv, qpMetaTv;
    private Spinner qpMobReciterSpinner, qpMobSurahSpinner;
    private Button qpTabTextBtn, qpTabMushafBtn, qpTabInfoBtn;
    private String currentQpTab = "text"; // "text", "mushaf", "info"
    private LinearLayout qpOptsBar, tajweedLegendBox, qpSearchWrap;
    private EditText qpSearchEt;
    private ScrollView qpTextScrollView;
    private MushafView book;
    private LinearLayout qpPageNavBar;
    private TextView qpPageLabelTv;
    private Button qpPrevPageBtn, qpNextPageBtn;
    private List<int[]> currentSurahPageRanges = new ArrayList<>();
    // Mushaf Image Tab Views
    private LinearLayout qpMushafPane, mushafSourceTabsLayout;
    private ImageView mushafPageImageView;
    private TextView mushafPageLabelTv;
    private List<Integer> mushafPagesList = new ArrayList<>();
    private int currentMushafPageIdx = 0, imageRequest;

    // Info Tab Views
    private ScrollView qpInfoScrollView;
    private LinearLayout qpInfoContainer;

    // Floating Mini Player Bar
    private LinearLayout floatingBar;
    private TextView fbSurahTv, fbReciterTv, fbTimeTv;
    private Button fbPlayBtn, fbPrevBtn, fbNextBtn, fbRepeatBtn;
    private ProgressBar fbProgressBar;
    private boolean toolsCollapsed;
    private LinearLayout readingBar, readerTools;
    private View appHeader, readingShade;
    private Button readingPlay, comfort;
    private TextView readingPage;
    private int tapMode;

    private boolean suppressSpinnerEvents = false;
    private final Random random = new Random();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        prefs = getSharedPreferences("QuranPlayerNativePrefs", Context.MODE_PRIVATE);
        loadSavedPreferences();
        Configuration language=new Configuration(getResources().getConfiguration());
        language.setLocale(isAr ? new Locale("ar") : Locale.ENGLISH);
        strings=createConfigurationContext(language);
        allSurahs = QuranData.getAllSurahs();
        filteredSurahs = new ArrayList<>(allSurahs);
        pal = ThemeManager.getPalette(currentTheme);

        Window window = getWindow();
        tapMode=prefs.getInt("readingTap",0);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(lp);
        }

        try {
            buildNativeUserInterface();
            applyPaletteToViews();
            initMediaPlayer();
        } catch (Throwable t) {
            TextView errTv = new TextView(this);
            errTv.setText(text(R.string.startup_error,t));
            errTv.setPadding(40, 40, 40, 40);
            setContentView(errTv);
            return;
        }

        reciters.add(QuranData.defaultReader(isAr));
        filteredReciters.addAll(reciters);
        populateReciterSpinner();
        populateSurahSpinner();
        NativeNetAndCache.loadReciters(this,isAr,loaded -> {
            if (isDestroyed()) return;
            reciters=loaded;
            filterReciters(reciterSearchEt.getText().toString());
            updateNowPlayingHeader();
        });

        loadQuranTextAndRender(selectedSurahNum);
        startUiTickLoop();
    }

    private void loadSavedPreferences() {
        isAr = !"en".equals(prefs.getString("lang", "ar"));
        currentTheme = prefs.getString("theme", "beige");
        currentScript = prefs.getString("script", "qcf");
        twoPages=prefs.getBoolean("twoPages",getResources().getConfiguration().smallestScreenWidthDp>=720);
        vertical=prefs.getBoolean("vertical",false);
        fitPage=prefs.getBoolean("fitPage",true);
        preferred=prefs.getString("recording","saad-ghamdi/r1");
        textPageMode = prefs.getString("textPageMode", "pages");
        mushafPageDist = prefs.getString("mushafPageDist", "mushaf");
        autoScrollText = prefs.getBoolean("autoScrollText", true);
        autoHighlight = prefs.getBoolean("autoHighlight", true);
        autoPlayOnChange = prefs.getBoolean("autoPlayOnChange", true);
        qpFontSize = prefs.getInt("qpFontSize", 24);
        mushafSourceIdx = prefs.getInt("mushafSourceIdx", 0);
        repeatMode = prefs.getInt("repeatMode", 0);
        nextMode = prefs.getInt("nextMode", 0);
        selectedReciterIdx=0;
        selectedSurahNum = prefs.getInt("surahNum", 1);
        volumePercent = prefs.getInt("volume", 85);
        playbackSpeed = prefs.getFloat("speed", 1.0f);
    }

    private void savePreferences() {
        prefs.edit()
            .putString("lang", isAr ? "ar" : "en")
            .putString("theme", currentTheme)
            .putString("script", currentScript)
            .putBoolean("twoPages",twoPages).putBoolean("vertical",vertical)
            .putBoolean("fitPage",fitPage).putString("recording",preferred)
            .putString("textPageMode", textPageMode)
            .putString("mushafPageDist", mushafPageDist)
            .putBoolean("autoScrollText", autoScrollText)
            .putBoolean("autoHighlight", autoHighlight)
            .putBoolean("autoPlayOnChange", autoPlayOnChange)
            .putInt("qpFontSize", qpFontSize)
            .putInt("mushafSourceIdx", mushafSourceIdx)
            .putInt("repeatMode", repeatMode)
            .putInt("nextMode", nextMode)
            .putInt("surahNum", selectedSurahNum)
            .putInt("volume", volumePercent)
            .putFloat("speed", playbackSpeed)
            .apply();
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private boolean isTabletOrLandscape() {
        int sw = getResources().getConfiguration().smallestScreenWidthDp;
        int ori = getResources().getConfiguration().orientation;
        return sw >= 600 || ori == Configuration.ORIENTATION_LANDSCAPE;
    }

    private void buildNativeUserInterface() {
        rootContainer = new FrameLayout(this);
        rootContainer.setLayoutDirection(isAr ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        LinearLayout masterVertical = new LinearLayout(this);
        masterVertical.setOrientation(LinearLayout.VERTICAL);
        rootContainer.addView(masterVertical, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 1. Top Action Bar (Theme Dots, Dark/Light, Settings, Share, Lang, Collapse)
        appHeader=buildTopHeaderBar();
        masterVertical.addView(appHeader, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 2. Mobile Tab Switcher (🎵 المشغل | 📖 المصحف والنص) - Shown on phones in portrait
        mobileTabStrip = new LinearLayout(this);
        mobileTabStrip.setOrientation(LinearLayout.HORIZONTAL);
        mobileTabStrip.setPadding(dp(10), dp(4), dp(10), dp(4));

        mtabPlayerBtn = makeActionButton(isAr ? "🎵 المشغل الصوتي" : "🎵 Audio Player", () -> switchMobileTab("player"));
        mtabQuranBtn = makeActionButton(isAr ? "📖 المصحف والنص" : "📖 Mushaf & Text", () -> switchMobileTab("quran"));

        LinearLayout.LayoutParams tabLp1 = new LinearLayout.LayoutParams(0, dp(40), 1f);
        tabLp1.setMargins(dp(4), 0, dp(4), 0);
        LinearLayout.LayoutParams tabLp2 = new LinearLayout.LayoutParams(0, dp(40), 1f);
        tabLp2.setMargins(dp(4), 0, dp(4), 0);
        mobileTabStrip.addView(mtabPlayerBtn, tabLp1);
        mobileTabStrip.addView(mtabQuranBtn, tabLp2);
        masterVertical.addView(mobileTabStrip, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 3. Main Split Content Area (Side-by-Side on Tablets/TV/Landscape, Tabbed on Portrait Phones)
        mainSplitLayout = new LinearLayout(this);
        mainSplitLayout.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams splitLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        masterVertical.addView(mainSplitLayout, splitLp);

        buildPlayerColumn();
        buildQuranPanelColumn();


        // 4. Bottom Floating Mini-Player Bar
        floatingBar = buildFloatingMiniPlayer();
        masterVertical.addView(floatingBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        readingShade=new View(this);
        readingShade.setBackgroundColor(0xff000000);
        readingShade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        rootContainer.addView(readingShade,new FrameLayout.LayoutParams(-1,-1));
        if(Build.VERSION.SDK_INT>=35) rootContainer.setOnApplyWindowInsetsListener((view,insets)->{
            android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars() |
                android.view.WindowInsets.Type.displayCutout());
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            return insets;
        });
        updateResponsiveLayoutMode();
        wirePlayerControlEvents();
        setContentView(rootContainer);
    }

    private View buildTopHeaderBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(8), dp(10), dp(6));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.app_logo);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(32), dp(32));
        logoLp.setMargins(dp(4), 0, dp(8), 0);
        bar.addView(logo, logoLp);

        appTitleTv = new TextView(this);
        appTitleTv.setText(isAr ? "مشغل القرآن الكريم" : "Quran Player");
        appTitleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        appTitleTv.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(appTitleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 4 Theme Dots (Beige, Gold Light/Dark, Emerald Light/Dark, Purple Light/Dark)
        bar.addView(makeThemeDot(0xFFCBB89D, "beige"), makeDotLp());
        bar.addView(makeThemeDot(0xFFD97706, "gold"), makeDotLp());
        bar.addView(makeThemeDot(0xFF059669, "emerald"), makeDotLp());
        bar.addView(makeThemeDot(0xFF6366F1, "default"), makeDotLp());

        Button darkBtn = makeIconBtn("🌙", () -> {
            currentTheme = ThemeManager.toggleDarkLight(currentTheme);
            pal = ThemeManager.getPalette(currentTheme);
            savePreferences();
            applyPaletteToViews();
            loadQuranTextAndRender(selectedSurahNum);
        });
        bar.addView(darkBtn, makeSmallBtnLp());

        Button dlCenterBtn = makeIconBtn("📥", this::openOfflineDownloadsDialog);
        bar.addView(dlCenterBtn, makeSmallBtnLp());

        Button settingsBtn = makeIconBtn("⚙️", this::openSettingsDialog);
        bar.addView(settingsBtn, makeSmallBtnLp());

        Button langBtn = makeIconBtn(isAr ? "EN" : "ع", () -> {
            isAr = !isAr;
            savePreferences();
            recreate();
        });
        bar.addView(langBtn, makeSmallBtnLp());

        return bar;
    }

    private LinearLayout.LayoutParams makeDotLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(22), dp(22));
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private LinearLayout.LayoutParams makeSmallBtnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(34));
        lp.setMargins(dp(2), 0, dp(2), 0);
        return lp;
    }

    private View makeThemeDot(int color, String category) {
        View v = new View(this);
        v.setBackground(ThemeManager.makeCircle(color, 0xFFFFFFFF, dp(2)));
        v.setOnClickListener(view -> {
            currentTheme = ThemeManager.cycleThemeButton(currentTheme, category);
            pal = ThemeManager.getPalette(currentTheme);
            savePreferences();
            applyPaletteToViews();
            loadQuranTextAndRender(selectedSurahNum);
            if ("mushaf".equals(currentQpTab)) renderMushafImagePage();
        });
        return v;
    }

    private Button makeIconBtn(String txt, Runnable action) {
        Button b = new Button(this);
        b.setText(txt);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setPadding(0, 0, 0, 0);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private Button makeActionButton(String txt, Runnable action) {
        Button b = new Button(this);
        b.setText(txt);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setAllCaps(false);
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void buildPlayerColumn() {
        playerScrollView = new ScrollView(this);
        playerScrollView.setFillViewport(true);

        playerContentCol = new LinearLayout(this);
        playerContentCol.setOrientation(LinearLayout.VERTICAL);
        playerContentCol.setPadding(dp(12), dp(8), dp(12), dp(20));
        playerScrollView.addView(playerContentCol, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Now Playing Card
        LinearLayout npCard = new LinearLayout(this);
        npCard.setOrientation(LinearLayout.VERTICAL);
        npCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        npCard.setTag("card");

        LinearLayout npTop = new LinearLayout(this);
        npTop.setOrientation(LinearLayout.HORIZONTAL);
        npTop.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout npTitles = new LinearLayout(this);
        npTitles.setOrientation(LinearLayout.VERTICAL);
        npSurahTv = new TextView(this);
        npSurahTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        npSurahTv.setTypeface(Typeface.DEFAULT_BOLD);
        npReciterTv = new TextView(this);
        npReciterTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        npBadgeTv = new TextView(this);
        npBadgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        npTitles.addView(npSurahTv);
        npTitles.addView(npReciterTv);
        npTitles.addView(npBadgeTv);

        npTop.addView(npTitles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button shareBtn = makeIconBtn("🔗", this::openShareDialog);
        npTop.addView(shareBtn, new LinearLayout.LayoutParams(dp(40), dp(38)));
        npCard.addView(npTop);

        playerContentCol.addView(npCard, makeCardLp());

        // Reciter Selector Row (Compact Single Row: Spinner + Search + Random)
        TextView recLbl = new TextView(this);
        recLbl.setText(isAr ? "🎙️ اختر القارئ:" : "🎙️ Select Reciter:");
        recLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        recLbl.setTypeface(Typeface.DEFAULT_BOLD);
        playerContentCol.addView(recLbl);

        LinearLayout recRow = new LinearLayout(this);
        recRow.setOrientation(LinearLayout.HORIZONTAL);
        recRow.setGravity(Gravity.CENTER_VERTICAL);
        recRow.setPadding(0, dp(4), 0, dp(8));

        reciterSpinner = new Spinner(this);
        recRow.addView(reciterSpinner, new LinearLayout.LayoutParams(0, dp(42), 1.6f));

        reciterSearchEt = new EditText(this);
        reciterSearchEt.setHint(isAr ? "🔍 بحث..." : "🔍 Search...");
        reciterSearchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        reciterSearchEt.setSingleLine(true);
        reciterSearchEt.setPadding(dp(8), dp(4), dp(8), dp(4));
        LinearLayout.LayoutParams searchLp1 = new LinearLayout.LayoutParams(0, dp(38), 0.8f);
        searchLp1.setMargins(dp(4), 0, dp(4), 0);
        recRow.addView(reciterSearchEt, searchLp1);

        Button randRecBtn = makeIconBtn("🎲", this::pickRandomReciter);
        recRow.addView(randRecBtn, new LinearLayout.LayoutParams(dp(40), dp(38)));
        playerContentCol.addView(recRow);

        // Moshaf (Riwayah) Row
        TextView moshLbl = new TextView(this);
        moshLbl.setText(isAr ? "📀 الرواية / المصحف:" : "📀 Riwayah / Moshaf:");
        moshLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        moshLbl.setTypeface(Typeface.DEFAULT_BOLD);
        playerContentCol.addView(moshLbl);

        moshafSpinner = new Spinner(this);
        LinearLayout.LayoutParams moshLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        moshLp.setMargins(0, dp(4), 0, dp(8));
        playerContentCol.addView(moshafSpinner, moshLp);

        // Surah Selector Row (Compact Single Row: Spinner + Search + Random)
        TextView surahLbl = new TextView(this);
        surahLbl.setText(isAr ? "📖 اختر السورة:" : "📖 Select Surah:");
        surahLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        surahLbl.setTypeface(Typeface.DEFAULT_BOLD);
        playerContentCol.addView(surahLbl);

        LinearLayout surahRow = new LinearLayout(this);
        surahRow.setOrientation(LinearLayout.HORIZONTAL);
        surahRow.setGravity(Gravity.CENTER_VERTICAL);
        surahRow.setPadding(0, dp(4), 0, dp(8));

        surahSpinner = new Spinner(this);
        surahRow.addView(surahSpinner, new LinearLayout.LayoutParams(0, dp(42), 1.6f));

        surahSearchEt = new EditText(this);
        surahSearchEt.setHint(isAr ? "🔍 سورة..." : "🔍 Surah...");
        surahSearchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        surahSearchEt.setSingleLine(true);
        surahSearchEt.setPadding(dp(8), dp(4), dp(8), dp(4));
        LinearLayout.LayoutParams searchLp2 = new LinearLayout.LayoutParams(0, dp(38), 0.8f);
        searchLp2.setMargins(dp(4), 0, dp(4), 0);
        surahRow.addView(surahSearchEt, searchLp2);

        Button randSurahBtn = makeIconBtn("🎲", this::pickRandomSurah);
        surahRow.addView(randSurahBtn, new LinearLayout.LayoutParams(dp(40), dp(38)));
        playerContentCol.addView(surahRow);

        // Main Audio Player Controls Card
        LinearLayout ctrlCard = new LinearLayout(this);
        ctrlCard.setOrientation(LinearLayout.VERTICAL);
        ctrlCard.setPadding(dp(12), dp(12), dp(12), dp(12));
        ctrlCard.setTag("card");

        statusTv = new TextView(this);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusTv.setGravity(Gravity.CENTER);
        ctrlCard.addView(statusTv);

        audioSeekBar = new SeekBar(this);
        audioSeekBar.setMax(1000);
        ctrlCard.addView(audioSeekBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        tElapsedTv = new TextView(this);
        tElapsedTv.setText(formatTimeMs(0));
        tElapsedTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tRemainingTv = new TextView(this);
        tRemainingTv.setText(text(R.string.time_remaining,formatTimeMs(0)));
        tRemainingTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tRemainingTv.setGravity(Gravity.END);
        timeRow.addView(tElapsedTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        timeRow.addView(tRemainingTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ctrlCard.addView(timeRow);

        // Transport Buttons Row
        LinearLayout transportRow = new LinearLayout(this);
        transportRow.setOrientation(LinearLayout.HORIZONTAL);
        transportRow.setGravity(Gravity.CENTER);
        transportRow.setPadding(0, dp(8), 0, dp(8));

        prevBtn = makeActionButton("⏮", this::playPreviousSurah);
        repeatBtn = makeActionButton(getRepeatLabel(), this::cycleRepeatMode);
        playBtn = makeActionButton(isAr ? "▶ تشغيل" : "▶ Play", this::togglePlayPause);
        muteBtn = makeActionButton("🔊", this::toggleMute);
        nextBtn = makeActionButton("⏭", () -> executeNextAction(true));

        transportRow.addView(prevBtn, new LinearLayout.LayoutParams(dp(48), dp(42)));
        transportRow.addView(repeatBtn, makeMarginLp(dp(56), dp(42), 4));
        transportRow.addView(playBtn, makeMarginLp(dp(105), dp(46), 6));
        transportRow.addView(muteBtn, makeMarginLp(dp(48), dp(42), 4));
        transportRow.addView(nextBtn, new LinearLayout.LayoutParams(dp(48), dp(42)));
        ctrlCard.addView(transportRow);

        // Next Mode & Open Mushaf Button Row
        LinearLayout quickRow = new LinearLayout(this);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setGravity(Gravity.CENTER_VERTICAL);

        nextModeBtn = makeActionButton(getNextModeLabel(), this::cycleNextMode);
        Button openMushafFullBtn = makeActionButton(isAr ? "📜 فتح شاشة المصحف" : "📜 Open Mushaf", () -> switchMobileTab("quran"));
        quickRow.addView(nextModeBtn, new LinearLayout.LayoutParams(0, dp(38), 1f));
        LinearLayout.LayoutParams omLp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        omLp.setMargins(dp(6), 0, 0, 0);
        quickRow.addView(openMushafFullBtn, omLp);
        ctrlCard.addView(quickRow);

        // Volume & Speed Sliders
        LinearLayout volRow = new LinearLayout(this);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        volRow.setGravity(Gravity.CENTER_VERTICAL);
        volRow.setPadding(0, dp(8), 0, 0);
        TextView vIcon = new TextView(this);
        vIcon.setText("🔊");
        volSeekBar = new SeekBar(this);
        volSeekBar.setMax(100);
        volSeekBar.setProgress(volumePercent);
        volValTv = new TextView(this);
        volValTv.setText(text(R.string.percentage,volumePercent));
        volValTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        volRow.addView(vIcon);
        volRow.addView(volSeekBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        volRow.addView(volValTv);
        ctrlCard.addView(volRow);

        LinearLayout spdRow = new LinearLayout(this);
        spdRow.setOrientation(LinearLayout.HORIZONTAL);
        spdRow.setGravity(Gravity.CENTER_VERTICAL);
        spdRow.setPadding(0, dp(4), 0, 0);
        TextView sIcon = new TextView(this);
        sIcon.setText(isAr ? "السرعة:" : "Speed:");
        sIcon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        speedSeekBar = new SeekBar(this);
        speedSeekBar.setMax(15); // 0.5x to 2.0x in 0.1 steps
        speedSeekBar.setProgress(Math.round((playbackSpeed - 0.5f) * 10f));
        speedValTv = new TextView(this);
        speedValTv.setText(String.format(Locale.US, "%.1fx", playbackSpeed));
        speedValTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        spdRow.addView(sIcon);
        spdRow.addView(speedSeekBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        spdRow.addView(speedValTv);
        ctrlCard.addView(spdRow);

        // Sleep / Stop Timer Row
        LinearLayout stopRow = new LinearLayout(this);
        stopRow.setOrientation(LinearLayout.HORIZONTAL);
        stopRow.setGravity(Gravity.CENTER_VERTICAL);
        stopRow.setPadding(0, dp(6), 0, 0);
        TextView stLbl = new TextView(this);
        stLbl.setText(isAr ? "⏱️ إيقاف بعد:" : "⏱️ Stop after:");
        stLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        stopAfterSpinner = new Spinner(this);
        stopClockTv = new TextView(this);
        stopClockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        stopRow.addView(stLbl);
        stopRow.addView(stopAfterSpinner, new LinearLayout.LayoutParams(0, dp(38), 1f));
        stopRow.addView(stopClockTv);
        ctrlCard.addView(stopRow);

        playerContentCol.addView(ctrlCard, makeCardLp());

        // Quick Actions Row: Download Current Surah MP3 | Bookmark | Offline Center
        LinearLayout actionsRow = new LinearLayout(this);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        Button dlSurahBtn = makeActionButton(isAr ? "📥 حفظ السورة" : "📥 Save MP3", this::downloadCurrentSurahOffline);
        Button addBmBtn = makeActionButton(isAr ? "📑 إشارة مرجعية" : "📑 Bookmark", this::addCurrentBookmark);
        actionsRow.addView(dlSurahBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
        LinearLayout.LayoutParams bmLp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        bmLp.setMargins(dp(6), 0, 0, 0);
        actionsRow.addView(addBmBtn, bmLp);
        playerContentCol.addView(actionsRow, makeCardLp());

        // Bookmarks & Listening Stats Container
        bookmarksContainer=fold(isAr?"📌 الإشارات المرجعية المحفوظة":"📌 Saved Bookmarks",this::refreshBookmarksView);
        recentContainer=fold(isAr?"آخر ما استمعت إليه":"Recently played",()->refreshListening(recentContainer,true));
        statsContainer=fold(isAr?"إحصائيات الاستماع":"Listening statistics",()->refreshListening(statsContainer,false));
    }

    private long lastTick, listened, persisted;
    private LinearLayout fold(String title,Runnable refresh) {
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(View.GONE);
        Button header=new Button(this);
        header.setAllCaps(false);
        header.setText(text(R.string.section_heading,title,"▾"));
        header.setOnClickListener(v->{
            boolean open=body.getVisibility()!=View.VISIBLE;
            body.setVisibility(open?View.VISIBLE:View.GONE);
            header.setText(text(R.string.section_heading,title,open?"▴":"▾"));
            if(open) refresh.run();
        });
        playerContentCol.addView(header,makeCardLp());
        playerContentCol.addView(body,makeCardLp());
        return body;
    }

    private void refreshListening(LinearLayout box,boolean recent) {
        box.removeAllViews();
        if(recent) {
            for(String entry:prefs.getString("recent","").split(";")) {
                String[] fields=entry.split(",");
                if(fields.length!=3) continue;
                int n=Integer.parseInt(fields[0]);
                String label=(isAr?QuranData.NAMES_AR[n-1]:QuranData.NAMES_EN[n-1])+" • "+fields[2];
                box.addView(makeActionButton(label,()->{
                    if(chooseRecording(fields[1])) selectSurahByNumber(n,true);
                }));
            }
            if(box.getChildCount()>0) {applyPaletteRecursive(box);return;}
        }
        TextView text=new TextView(this);
        text.setPadding(dp(12),dp(8),dp(12),dp(10));
        text.setTextColor(pal.textMain);
        int sessions=prefs.getInt("sessions",0);
        long minutes=(prefs.getLong("listenMs",0)+listened)/60000;
        text.setText(recent?(isAr?"لم تبدأ الاستماع بعد":"No history yet"):
            (isAr?"جلسات الاستماع  ":"Sessions  ")+sessions+(isAr?"   •   الدقائق  ":"   •   Minutes  ")+minutes);
        box.addView(text);
    }
    private void remember(int n,String name,String id) {
        String key=n+","+id+",";
        StringBuilder rows=new StringBuilder(key).append(name.replace(","," ").replace(";"," "));
        int count=1;
        for(String item:prefs.getString("recent","").split(";"))
            if(!item.isEmpty() && !item.startsWith(key) && count++<10) rows.append(';').append(item);
        prefs.edit().putString("recent",rows.toString()).putInt("sessions",prefs.getInt("sessions",0)+1).apply();
        if(recentContainer.isShown()) refreshListening(recentContainer,true);
        if(statsContainer.isShown()) refreshListening(statsContainer,false);
    }
    private void storeListening() {
        if(listened>0) prefs.edit().putLong("listenMs",prefs.getLong("listenMs",0)+listened).apply();
        listened=0;
    }

    private LinearLayout.LayoutParams makeCardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        return lp;
    }

    private LinearLayout.LayoutParams makeMarginLp(int w, int h, int marginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(dp(marginDp), 0, dp(marginDp), 0);
        return lp;
    }

    private void buildQuranPanelColumn() {
        quranPanelCol = new LinearLayout(this);
        quranPanelCol.setOrientation(LinearLayout.VERTICAL);
        quranPanelCol.setPadding(dp(8), dp(4), dp(8), dp(8));

        readingBar=new LinearLayout(this);
        readingBar.setGravity(Gravity.CENTER_VERTICAL);
        readingPage=new TextView(this);
        readingPage.setGravity(Gravity.CENTER);
        readingPage.setSingleLine();
        readingPage.setOnClickListener(v->spreadOption.performClick());
        readingBar.addView(readingPage,new LinearLayout.LayoutParams(0,dp(44),1));
        readingPlay=readingButton("▶",isAr?"تشغيل":"Play",this::togglePlayPause);
        readingButton("☼",isAr?"راحة القراءة":"Reading options",this::readingOptions);
        readingButton("☰",isAr?"إظهار الأدوات":"Show tools",this::toggleToolsCollapse);
        readingButton("×",isAr?"المشغل":"Player",()->switchMobileTab("player"));
        quranPanelCol.addView(readingBar);
        readerTools=new LinearLayout(this);
        readerTools.setOrientation(LinearLayout.VERTICAL);
        quranPanelCol.addView(readerTools);
        // 1. Quran Panel Header (Title + A-/A+ Font Zoom + Search Toggle + Collapse Tools Button)
        LinearLayout qpHeader = new LinearLayout(this);
        qpHeader.setOrientation(LinearLayout.HORIZONTAL);
        qpHeader.setGravity(Gravity.CENTER_VERTICAL);
        qpHeader.setPadding(dp(6), dp(4), dp(6), dp(4));

        LinearLayout titleWrap = new LinearLayout(this);
        titleWrap.setOrientation(LinearLayout.VERTICAL);
        qpTitleTv = new TextView(this);
        qpTitleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        qpTitleTv.setTypeface(Typeface.DEFAULT_BOLD);
        qpMetaTv = new TextView(this);
        qpMetaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        titleWrap.addView(qpTitleTv);
        titleWrap.addView(qpMetaTv);
        qpHeader.addView(titleWrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button fontMinusBtn = makeIconBtn("A−", () -> changeQuranFontSize(-2));
        Button fontPlusBtn = makeIconBtn("A+", () -> changeQuranFontSize(+2));
        Button searchToggleBtn = makeIconBtn("🔍", () -> {
            if (qpSearchWrap.getVisibility() == View.VISIBLE) {
                qpSearchWrap.setVisibility(View.GONE);
                qpSearchEt.setText("");
            } else {
                qpSearchWrap.setVisibility(View.VISIBLE);
                qpSearchEt.requestFocus();
            }
        });
        Button cornerCollapseBtn = makeIconBtn("🔼", this::toggleToolsCollapse);

        comfort=makeIconBtn("☼",this::readingOptions);
        comfort.setContentDescription(isAr?"راحة القراءة":"Reading options");
        qpHeader.addView(comfort,makeSmallBtnLp());
        qpHeader.addView(fontMinusBtn, makeSmallBtnLp());
        qpHeader.addView(fontPlusBtn, makeSmallBtnLp());
        qpHeader.addView(searchToggleBtn, makeSmallBtnLp());
        qpHeader.addView(cornerCollapseBtn, makeSmallBtnLp());
        readerTools.addView(qpHeader);

        // 2. Quick Mobile Reciter & Surah Selectors inside Quran Screen
        LinearLayout mobSelectorsRow = new LinearLayout(this);
        mobSelectorsRow.setOrientation(LinearLayout.HORIZONTAL);
        mobSelectorsRow.setPadding(dp(4), dp(2), dp(4), dp(4));
        qpMobReciterSpinner = new Spinner(this);
        qpMobSurahSpinner = new Spinner(this);
        mobSelectorsRow.addView(qpMobReciterSpinner, new LinearLayout.LayoutParams(0, dp(38), 1f));
        LinearLayout.LayoutParams msLp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        msLp.setMargins(dp(4), 0, 0, 0);
        mobSelectorsRow.addView(qpMobSurahSpinner, msLp);
        readerTools.addView(mobSelectorsRow);

        // 3. Quran Panel Mode Tabs: 📖 النص | 🖼️ المصحف المصور | ℹ️ معلومات السورة
        LinearLayout qpTabsRow = new LinearLayout(this);
        qpTabsRow.setOrientation(LinearLayout.HORIZONTAL);
        qpTabsRow.setPadding(dp(4), dp(2), dp(4), dp(4));
        qpTabTextBtn = makeActionButton(isAr ? "📖 النص القرآني" : "📖 Quran Text", () -> switchQpTab("text"));
        qpTabMushafBtn = makeActionButton(isAr ? "🖼️ المصحف المصور" : "🖼️ Mushaf Pages", () -> switchQpTab("mushaf"));
        qpTabInfoBtn = makeActionButton(isAr ? "ℹ️ معلومات السورة" : "ℹ️ Surah Info", () -> switchQpTab("info"));
        qpTabsRow.addView(qpTabTextBtn, new LinearLayout.LayoutParams(0, dp(36), 1f));
        qpTabsRow.addView(qpTabMushafBtn, makeMarginLp(0, dp(36), 4));
        ((LinearLayout.LayoutParams) qpTabMushafBtn.getLayoutParams()).weight = 1f;
        qpTabsRow.addView(qpTabInfoBtn, new LinearLayout.LayoutParams(0, dp(36), 1f));
        readerTools.addView(qpTabsRow);

        // 4. Script & Layout Options Bar (Horizontal Scrollable Pill Buttons)
        HorizontalScrollView optsScroll = new HorizontalScrollView(this);
        optsScroll.setHorizontalScrollBarEnabled(false);
        qpOptsBar = new LinearLayout(this);
        qpOptsBar.setOrientation(LinearLayout.HORIZONTAL);
        qpOptsBar.setPadding(dp(4), dp(2), dp(4), dp(4));

        String[] ids={"qcf","amiri","makkah","tajweed","uthmani","print","simple"};
        String[] titles=isAr?new String[]{"مصحف ١٤٤١","الأميري","مكة · me_quran","التجويد","عثماني","مطبوع","إملائي"}
            :new String[]{"QCF4 1441","Amiri","me_quran","Tajweed","Uthmani","Print","Plain"};
        for(int i=0;i<ids.length;i++) qpOptsBar.addView(makeScriptBtn(titles[i],ids[i]),makeMarginLp(-2,dp(44),3));
        spreadOption=option(isAr?"صفحة":"Single",isAr?"صفحتان":"Facing",twoPages,v->{
            twoPages=v;
            if(v) {
                mushafPageDist="mushaf";
                distributionOption.setSelected(false);
                distributionOption.setText(isAr?"المصحف":"All pages");
            }
        });
        option(isAr?"أفقي":"Horizontal",isAr?"رأسي":"Vertical",vertical,v->vertical=v);
        option(isAr?"ملاءمة العرض":"Fit width",isAr?"احتواء الصفحة":"Fit page",fitPage,v->{fitPage=v;qpFontSize=24;});
        option(isAr?"صفحات":"Pages",isAr?"تمرير":"Scroll","scroll".equals(textPageMode),v->textPageMode=v?"scroll":"pages");
        distributionOption=option(isAr?"المصحف":"All pages",isAr?"سورة مستقلة":"Surah only","surah".equals(mushafPageDist),v->{
            mushafPageDist=v?"surah":"mushaf";
            if(v) {
                twoPages=false;
                spreadOption.setSelected(false);
                spreadOption.setText(isAr?"صفحة":"Single");
            }
        });

        optsScroll.addView(qpOptsBar);
        readerTools.addView(optsScroll);

        // 5. Search inside Surah Bar
        qpSearchWrap = new LinearLayout(this);
        qpSearchWrap.setOrientation(LinearLayout.HORIZONTAL);
        qpSearchWrap.setVisibility(View.GONE);
        qpSearchWrap.setPadding(dp(6), dp(2), dp(6), dp(4));
        qpSearchEt = new EditText(this);
        qpSearchEt.setHint(isAr ? "🔍 ابحث في آيات السورة أو اكتب رقم الآية..." : "🔍 Search verse text or ayah number...");
        qpSearchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        qpSearchEt.setSingleLine(true);
        qpSearchWrap.addView(qpSearchEt, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));
        readerTools.addView(qpSearchWrap);

        qpSearchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if(book!=null) book.search(s.toString());
            }
        });

        // 6. Colored Tajweed Rules Legend (Auto-hides after 3 seconds when Tajweed mode is selected!)
        tajweedLegendBox = buildTajweedLegendBox();
        readerTools.addView(tajweedLegendBox);

        // 7. Main Content Panes (Text Scroll / Mushaf Image / Surah Info)
        FrameLayout panesFrame = new FrameLayout(this);
        quranPanelCol.addView(panesFrame, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Pane A: Quran Text ScrollView
        qpTextScrollView = new ScrollView(this);
        qpTextScrollView.setFillViewport(true);
        qpTextScrollView.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(b-t!=ob-ot || r-l!=or-ol) v.post(()->book.requestLayout());
        });
        book=new MushafView(this);
        book.setListener(new MushafView.Listener(){
            public void turn(int delta){
                if(prefs.getBoolean("readingSwipe",true)) navigateTextPage(delta);
            }
            public boolean interceptTap(){
                if(tapMode==1) togglePlayPause();
                if(tapMode==2) toggleToolsCollapse();
                return tapMode!=0;
            }
            public void play(int n,int a){
                if(n!=selectedSurahNum) selectSurahByNumber(n,false);
                if(isPrepared && playingSurah==n && recording.equals(selectedMoshaf().id)) seekToAyahNumber(a);
                else startSelectedPlayback(a);
            }
            public void page(int p){
                if(qpPageLabelTv==null)return;
                bookPage=p;
                String range=p+(twoPages && "mushaf".equals(mushafPageDist)?" – "+(p+1):"");
                readingPage.setText(text(R.string.page,range));
                readingPage.setContentDescription(readingPage.getText()+(isAr?"، تبديل عرض الصفحات":", Toggle facing pages"));
                qpPageLabelTv.setText(text(R.string.page_total,range));
            }
        });
        qpTextScrollView.addView(book);
        panesFrame.addView(qpTextScrollView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));



        // Pane B: Mushaf Image View
        qpMushafPane = new LinearLayout(this);
        qpMushafPane.setOrientation(LinearLayout.VERTICAL);
        qpMushafPane.setVisibility(View.GONE);

        HorizontalScrollView srcTabsScroll = new HorizontalScrollView(this);
        srcTabsScroll.setHorizontalScrollBarEnabled(false);
        mushafSourceTabsLayout = new LinearLayout(this);
        mushafSourceTabsLayout.setOrientation(LinearLayout.HORIZONTAL);
        mushafSourceTabsLayout.setPadding(dp(4), dp(4), dp(4), dp(4));
        srcTabsScroll.addView(mushafSourceTabsLayout);
        qpMushafPane.addView(srcTabsScroll);

        mushafPageImageView = new ImageView(this);
        mushafPageImageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mushafPageImageView.setAdjustViewBounds(true);
        LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        imgLp.setMargins(dp(4), dp(4), dp(4), dp(4));
        qpMushafPane.addView(mushafPageImageView, imgLp);
        setupImageSwipe(mushafPageImageView);

        LinearLayout mushafNavRow = new LinearLayout(this);
        mushafNavRow.setOrientation(LinearLayout.HORIZONTAL);
        mushafNavRow.setGravity(Gravity.CENTER);
        mushafNavRow.setPadding(dp(8), dp(4), dp(8), dp(4));
        Button mPrevBtn = makeActionButton("◀", () -> navigateMushafImagePage(-1));
        mushafPageLabelTv = new TextView(this);
        mushafPageLabelTv.setGravity(Gravity.CENTER);
        mushafPageLabelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        Button mNextBtn = makeActionButton("▶", () -> navigateMushafImagePage(+1));
        mushafNavRow.addView(mPrevBtn, new LinearLayout.LayoutParams(dp(50), dp(36)));
        mushafNavRow.addView(mushafPageLabelTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mushafNavRow.addView(mNextBtn, new LinearLayout.LayoutParams(dp(50), dp(36)));
        qpMushafPane.addView(mushafNavRow);

        panesFrame.addView(qpMushafPane, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Pane C: Surah Information & Encyclopedia
        qpInfoScrollView = new ScrollView(this);
        qpInfoScrollView.setVisibility(View.GONE);
        qpInfoContainer = new LinearLayout(this);
        qpInfoContainer.setOrientation(LinearLayout.VERTICAL);
        qpInfoContainer.setPadding(dp(12), dp(10), dp(12), dp(20));
        qpInfoScrollView.addView(qpInfoContainer);
        panesFrame.addView(qpInfoScrollView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 8. Independent Text Page Navigation Bar (when textPageMode == "pages")
        qpPageNavBar = new LinearLayout(this);
        qpPageNavBar.setOrientation(LinearLayout.HORIZONTAL);
        qpPageNavBar.setGravity(Gravity.CENTER);
        qpPageNavBar.setPadding(dp(8), dp(4), dp(8), dp(4));
        qpPrevPageBtn = makeActionButton("◀", () -> navigateTextPage(-1));
        qpPageLabelTv = new TextView(this);
        qpPageLabelTv.setGravity(Gravity.CENTER);
        qpPageLabelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        qpNextPageBtn = makeActionButton("▶", () -> navigateTextPage(+1));
        qpPageNavBar.addView(qpPrevPageBtn, new LinearLayout.LayoutParams(dp(50), dp(36)));
        qpPageNavBar.addView(qpPageLabelTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        qpPageNavBar.addView(qpNextPageBtn, new LinearLayout.LayoutParams(dp(50), dp(36)));
        quranPanelCol.addView(qpPageNavBar);
    }

    private interface ToggleOption { void change(boolean enabled); }
    private Button option(String off,String on,boolean value,ToggleOption action){
        Button b=new Button(this);
        b.setSelected(value); b.setText(value?on:off);
        b.setAllCaps(false); b.setTextSize(13);
        b.setPadding(dp(8),0,dp(8),0);
        b.setOnClickListener(v->{
            boolean enabled=!b.isSelected();
            b.setSelected(enabled);b.setText(enabled?on:off);
            action.change(enabled);savePreferences();renderCurrentQuranTextView();
        });
        qpOptsBar.addView(b,makeMarginLp(-2,dp(44),3));
        return b;
    }

    private Button makeScriptBtn(String label, String scriptId) {
        return makeActionButton(label, () -> {
            currentScript = scriptId;
            savePreferences();
            if ("tajweed".equals(scriptId)) {
                showTajweedLegendTemporarily();
            } else {
                tajweedLegendBox.setVisibility(View.GONE);
            }
            loadQuranTextAndRender(selectedSurahNum);
        });
    }

    private LinearLayout buildTajweedLegendBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(10), dp(6), dp(10), dp(6));
        box.setVisibility(View.GONE);
        box.setTag("card");

        String[][] rules = new String[][]{
            {"#A5A5A5", isAr ? "الحرف الساكن" : "Silent"},
            {"#09B000", isAr ? "غنّة / إخفاء" : "Ghunnah"},
            {"#2FADFF", isAr ? "قلقلة" : "Qalqalah"},
            {"#3F48E6", isAr ? "تفخيم" : "Tafkheem"},
            {"#CE9E00", isAr ? "مدّ طبيعي" : "Madd 2"},
            {"#FF7B00", isAr ? "مدّ منفصل" : "Munfasil"},
            {"#F40000", isAr ? "مدّ متّصل" : "Muttasil"},
            {"#B50000", isAr ? "مدّ لازم" : "Lazim 6"}
        };

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);

        for (int i = 0; i < rules.length; i++) {
            TextView tv = new TextView(this);
            tv.setText(text(R.string.bullet,rules[i][1]));
            tv.setTextColor(Color.parseColor(rules[i][0]));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 4) row1.addView(tv, lp);
            else row2.addView(tv, lp);
        }
        box.addView(row1);
        box.addView(row2);
        return box;
    }

    private final Runnable hideTajweedLegendRunnable = () -> {
        if (tajweedLegendBox != null) tajweedLegendBox.setVisibility(View.GONE);
    };

    private void showTajweedLegendTemporarily() {
        if (tajweedLegendBox == null) return;
        tajweedLegendBox.setVisibility(View.VISIBLE);
        tickHandler.removeCallbacks(hideTajweedLegendRunnable);
        tickHandler.postDelayed(hideTajweedLegendRunnable, 3000); // Auto-hide after 3 seconds
    }

    private LinearLayout buildFloatingMiniPlayer() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(dp(10), dp(6), dp(10), dp(6));

        fbProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        fbProgressBar.setMax(1000);
        bar.addView(fbProgressBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        fbSurahTv = new TextView(this);
        fbSurahTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        fbSurahTv.setTypeface(Typeface.DEFAULT_BOLD);
        fbReciterTv = new TextView(this);
        fbReciterTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        infoCol.addView(fbSurahTv);
        infoCol.addView(fbReciterTv);
        row.addView(infoCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        fbTimeTv = new TextView(this);
        fbTimeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        fbTimeTv.setPadding(dp(6), 0, dp(6), 0);
        row.addView(fbTimeTv);

        fbPrevBtn = makeIconBtn("⏮", this::playPreviousSurah);
        fbPlayBtn = makeIconBtn("▶", this::togglePlayPause);
        fbNextBtn = makeIconBtn("⏭", () -> executeNextAction(true));
        fbRepeatBtn = makeIconBtn("🔄", this::cycleRepeatMode);

        row.addView(fbPrevBtn, makeSmallBtnLp());
        row.addView(fbPlayBtn, makeSmallBtnLp());
        row.addView(fbNextBtn, makeSmallBtnLp());
        row.addView(fbRepeatBtn, makeSmallBtnLp());
        bar.addView(row);

        return bar;
    }

    private void updateResponsiveLayoutMode() {
        mainSplitLayout.removeAllViews();
        boolean reading="text".equals(currentQpTab) && ("quran".equals(activeMobileTab) || isTabletOrLandscape());
        toolsCollapsed=reading && prefs.getBoolean("compactReader",getResources().getConfiguration().smallestScreenWidthDp<600)
            && "quran".equals(activeMobileTab);
        updateReaderBackGesture();
        updatePageNavigation();
        readingBar.setVisibility(toolsCollapsed?View.VISIBLE:View.GONE);
        readerTools.setVisibility(toolsCollapsed?View.GONE:View.VISIBLE);
        appHeader.setVisibility(toolsCollapsed?View.GONE:View.VISIBLE);
        floatingBar.setVisibility(toolsCollapsed?View.GONE:View.VISIBLE);
        int pad=toolsCollapsed?0:dp(8);
        quranPanelCol.setPadding(pad,pad/2,pad,pad);
        comfort.setVisibility("text".equals(currentQpTab)?View.VISIBLE:View.GONE);
        updateComfort(reading);
        if(toolsCollapsed){
            mobileTabStrip.setVisibility(View.GONE);
            quranPanelCol.setVisibility(View.VISIBLE);
            mainSplitLayout.addView(quranPanelCol,new LinearLayout.LayoutParams(-1,-1));
        } else if (isTabletOrLandscape()) {
            mobileTabStrip.setVisibility(View.GONE);
            playerScrollView.setVisibility(View.VISIBLE);
            quranPanelCol.setVisibility(View.VISIBLE);
            mainSplitLayout.addView(quranPanelCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.35f));
            mainSplitLayout.addView(playerScrollView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f));
        } else {
            mobileTabStrip.setVisibility(View.VISIBLE);
            mainSplitLayout.addView(playerScrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            mainSplitLayout.addView(quranPanelCol, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            playerScrollView.setVisibility("player".equals(activeMobileTab) ? View.VISIBLE : View.GONE);
            quranPanelCol.setVisibility("quran".equals(activeMobileTab) ? View.VISIBLE : View.GONE);
        }
    }

    private void switchMobileTab(String tab) {
        activeMobileTab = tab;
        updateResponsiveLayoutMode();
        applyPaletteToViews();
    }

    private Button readingButton(String icon,String description,Runnable action){
        Button button=makeIconBtn(icon,action);
        button.setContentDescription(description);
        button.setTextSize(19);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(44),dp(44));
        lp.setMargins(dp(2),0,dp(2),0);
        readingBar.addView(button,lp);
        return button;
    }

    private void toggleToolsCollapse() {
        if(!"text".equals(currentQpTab)) { switchQpTab("text"); return; }
        activeMobileTab="quran";
        prefs.edit().putBoolean("compactReader",!toolsCollapsed).apply();
        updateResponsiveLayoutMode();
    }

    private void updateComfort(boolean reading){
        readingShade.setAlpha(reading?prefs.getInt("readingDim",0)/100f:0f);
        rootContainer.setKeepScreenOn(reading && prefs.getBoolean("readingAwake",false));
    }

    private void readingOptions(){
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(8),dp(20),dp(8));
        TextView label=new TextView(this);
        SeekBar dim=new SeekBar(this);
        dim.setMax(75);
        dim.setProgress(prefs.getInt("readingDim",0));
        label.setText(text(R.string.dimming,dim.getProgress()));
        dim.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int n,boolean user){
                label.setText(text(R.string.dimming,n));
                prefs.edit().putInt("readingDim",n).apply();
                updateComfort(true);
            }
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        box.addView(label);
        box.addView(dim,-1,dp(48));
        addReadingSwitch(box,"readingAwake",isAr?"إبقاء الشاشة مضاءة":"Keep screen awake",false);
        addReadingSwitch(box,"readingSwipe",isAr?"تقليب الصفحات بالسحب":"Swipe to turn pages",true);
        TextView taps=new TextView(this);
        taps.setText(isAr?"عند لمس النص":"Tap text");
        box.addView(taps);
        android.widget.RadioGroup group=new android.widget.RadioGroup(this);
        String[] names=isAr?new String[]{"تشغيل الآية","تشغيل أو إيقاف","إظهار الأدوات وإخفاؤها","تجاهل اللمس"}:
            new String[]{"Play verse","Play or pause","Toggle tools","Ignore taps"};
        for(int i=0;i<names.length;i++){
            android.widget.RadioButton button=new android.widget.RadioButton(this);
            button.setText(names[i]);
            button.setId(View.generateViewId());
            group.addView(button,-1,dp(46));
            if(i==tapMode) group.check(button.getId());
        }
        group.setOnCheckedChangeListener((g,id)->{
            tapMode=g.indexOfChild(g.findViewById(id));
            prefs.edit().putInt("readingTap",tapMode).apply();
        });
        box.addView(group);
        ScrollView scroll=new ScrollView(this);
        scroll.addView(box);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(isAr?"راحة القراءة":"Reading options")
            .setView(scroll).setPositiveButton(isAr?"تم":"Done",null).create();
        dialog.show();
        dialog.getWindow().setDimAmount(0f);
    }

    private void addReadingSwitch(LinearLayout box,String key,String title,boolean initial){
        android.widget.Switch toggle=new android.widget.Switch(this);
        toggle.setText(title);
        toggle.setChecked(prefs.getBoolean(key,initial));
        toggle.setOnCheckedChangeListener((v,value)->{
            prefs.edit().putBoolean(key,value).apply();
            updateComfort(true);
        });
        box.addView(toggle,-1,dp(50));
    }

    private void switchQpTab(String tab) {
        currentQpTab = tab;
        updateResponsiveLayoutMode();
        qpTextScrollView.setVisibility("text".equals(tab) ? View.VISIBLE : View.GONE);
        qpOptsBar.setVisibility("text".equals(tab) ? View.VISIBLE : View.GONE);
        qpMushafPane.setVisibility("mushaf".equals(tab) ? View.VISIBLE : View.GONE);
        qpInfoScrollView.setVisibility("info".equals(tab) ? View.VISIBLE : View.GONE);

        if ("mushaf".equals(tab)) {
            initMushafImageTab(selectedSurahNum);
        } else if ("info".equals(tab)) {
            loadAndRenderSurahInfo(selectedSurahNum);
        }
        applyPaletteToViews();
    }

    private void applyPaletteToViews() {
        if (pal == null) pal = ThemeManager.getPalette(currentTheme);
        if(Build.VERSION.SDK_INT<35) {
            getWindow().setStatusBarColor(pal.bgSecondary);
            getWindow().setNavigationBarColor(pal.bgSecondary);
        }
        rootContainer.setBackgroundColor(pal.bgPrimary);
        quranPanelCol.setBackgroundColor(pal.mushafPageBg);
        floatingBar.setBackground(ThemeManager.makeRoundedRect(pal.bgSecondary, pal.cardBorder, dp(1), 0));
        applyPaletteRecursive(rootContainer);
    }

    private void applyPaletteRecursive(View v) {
        if (v == null) return;
        if ("card".equals(v.getTag())) {
            v.setBackground(ThemeManager.makeRoundedRect(pal.cardBg, pal.cardBorder, dp(1), dp(12)));
        }
        if (v instanceof Button) {
            Button b = (Button) v;
            boolean isPrimary = (b == playBtn || b == fbPlayBtn ||
                ("player".equals(activeMobileTab) && b == mtabPlayerBtn) ||
                ("quran".equals(activeMobileTab) && b == mtabQuranBtn) ||
                ("text".equals(currentQpTab) && b == qpTabTextBtn) ||
                ("mushaf".equals(currentQpTab) && b == qpTabMushafBtn) ||
                ("info".equals(currentQpTab) && b == qpTabInfoBtn));
            b.setBackground(ThemeManager.makeRoundedRect(
                isPrimary ? pal.accent : pal.accentSoft,
                pal.cardBorder, dp(1), dp(8)));
            b.setTextColor(isPrimary ? 0xFFFFFFFF : pal.textMain);
        } else if (v instanceof EditText) {
            EditText et = (EditText) v;
            et.setBackground(ThemeManager.makeRoundedRect(pal.cardBg, pal.cardBorder, dp(1), dp(8)));
            et.setTextColor(pal.textMain);
            et.setHintTextColor(pal.textSoft);
        } else if (v instanceof TextView) {
            TextView tv = (TextView) v;
            if (!"keep_color".equals(tv.getTag())) {
                tv.setTextColor(pal.textMain);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                applyPaletteRecursive(vg.getChildAt(i));
            }
        }
    }

    // ==================== SPINNERS & FILTERING ====================

    private void populateReciterSpinner() {
        suppressSpinnerEvents = true;
        List<String> names = new ArrayList<>();
        for (QuranData.ReciterItem r : filteredReciters) names.add(r.name);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        reciterSpinner.setAdapter(adapter);
        qpMobReciterSpinner.setAdapter(adapter);

        int idx = Math.max(0, Math.min(selectedReciterIdx, filteredReciters.size() - 1));
        reciterSpinner.setSelection(idx);
        qpMobReciterSpinner.setSelection(idx);
        populateMoshafSpinner();
        suppressSpinnerEvents = false;
    }

    private void populateMoshafSpinner() {
        if (filteredReciters.isEmpty()) return;
        int rIdx = Math.max(0, Math.min(selectedReciterIdx, filteredReciters.size() - 1));
        QuranData.ReciterItem r = filteredReciters.get(rIdx);
        List<String> mNames = new ArrayList<>();
        for (QuranData.MoshafItem m : r.moshafs) mNames.add(m.name);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, mNames);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        moshafSpinner.setAdapter(adapter);
        selectedMoshafIdx = Math.max(0, Math.min(selectedMoshafIdx, r.moshafs.size() - 1));
        moshafSpinner.setSelection(selectedMoshafIdx);
    }

    private void populateSurahSpinner() {
        suppressSpinnerEvents = true;
        List<String> sNames = new ArrayList<>();
        int selPos = 0;
        for (int i = 0; i < filteredSurahs.size(); i++) {
            QuranData.SurahMeta s = filteredSurahs.get(i);
            sNames.add(s.number + ". " + (isAr ? s.nameAr : s.nameEn) + " (" + s.ayahCount + ")");
            if (s.number == selectedSurahNum) selPos = i;
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, sNames);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        surahSpinner.setAdapter(adapter);
        qpMobSurahSpinner.setAdapter(adapter);
        surahSpinner.setSelection(selPos);
        qpMobSurahSpinner.setSelection(selPos);
        suppressSpinnerEvents = false;
        updateNowPlayingHeader();
    }

    private boolean chooseRecording(String id) {
        for(QuranData.ReciterItem r:reciters) for(QuranData.MoshafItem m:r.moshafs) {
            if(!m.id.equals(id)) continue;
            preferred=id;
            if(reciterSearchEt.length()>0) reciterSearchEt.setText("");
            else filterReciters("");
            return true;
        }
        Toast.makeText(this,isAr?"التسجيل غير متاح":"Recording unavailable",Toast.LENGTH_SHORT).show();
        return false;
    }

    private void filterReciters(String query) {
        String q = QuranData.normalizeArabic(query.toLowerCase(Locale.ROOT));
        filteredReciters.clear();
        for (QuranData.ReciterItem r : reciters) {
            if (q.isEmpty() || QuranData.normalizeArabic(r.name.toLowerCase(Locale.ROOT)).contains(q)) {
                filteredReciters.add(r);
            }
        }
        if (filteredReciters.isEmpty()) filteredReciters.addAll(reciters);
        selectedReciterIdx=selectedMoshafIdx=0;
        for(int i=0;i<filteredReciters.size();i++) {
            List<QuranData.MoshafItem> list=filteredReciters.get(i).moshafs;
            for(int k=0;k<list.size();k++) if(list.get(k).id.equals(preferred)) {
                selectedReciterIdx=i;selectedMoshafIdx=k;
            }
        }
        populateReciterSpinner();
    }

    private void filterSurahs(String query) {
        String q = QuranData.normalizeArabic(query.toLowerCase(Locale.ROOT));
        filteredSurahs.clear();
        for (QuranData.SurahMeta s : allSurahs) {
            String target = s.number + " " + QuranData.normalizeArabic(s.nameAr) + " " + s.nameEn.toLowerCase(Locale.ROOT);
            if (q.isEmpty() || target.contains(q)) {
                filteredSurahs.add(s);
            }
        }
        if (filteredSurahs.isEmpty()) filteredSurahs.addAll(allSurahs);
        populateSurahSpinner();
    }

    private void wirePlayerControlEvents() {
        reciterSearchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { filterReciters(s.toString()); }
        });

        surahSearchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { filterSurahs(s.toString()); }
        });

        AdapterView.OnItemSelectedListener recListener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (suppressSpinnerEvents || position < 0 || position >= filteredReciters.size()) return;
                if (selectedReciterIdx == position) return;
                selectedReciterIdx = position;
                preferred=filteredReciters.get(position).moshafs.get(0).id;
                selectedMoshafIdx = 0;
                suppressSpinnerEvents = true;
                reciterSpinner.setSelection(position);
                qpMobReciterSpinner.setSelection(position);
                populateMoshafSpinner();
                suppressSpinnerEvents = false;
                savePreferences();
                updateNowPlayingHeader();
                if (autoPlayOnChange) startSelectedPlayback(0);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };
        reciterSpinner.setOnItemSelectedListener(recListener);
        qpMobReciterSpinner.setOnItemSelectedListener(recListener);

        moshafSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (suppressSpinnerEvents) return;
                if(position==selectedMoshafIdx || position<0 || position>=filteredReciters.get(selectedReciterIdx).moshafs.size()) return;
                selectedMoshafIdx = position;
                preferred=selectedMoshaf().id;
                savePreferences();
                updateNowPlayingHeader();
                if(autoPlayOnChange) startSelectedPlayback(0);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        AdapterView.OnItemSelectedListener surahListener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (suppressSpinnerEvents || position < 0 || position >= filteredSurahs.size()) return;
                int newNum = filteredSurahs.get(position).number;
                if (selectedSurahNum == newNum) return;
                selectedSurahNum = newNum;
                suppressSpinnerEvents = true;
                surahSpinner.setSelection(position);
                qpMobSurahSpinner.setSelection(position);
                suppressSpinnerEvents = false;
                savePreferences();
                updateNowPlayingHeader();
                loadQuranTextAndRender(selectedSurahNum);
                if ("mushaf".equals(currentQpTab)) initMushafImageTab(selectedSurahNum);
                if ("info".equals(currentQpTab)) loadAndRenderSurahInfo(selectedSurahNum);
                if (autoPlayOnChange) startSelectedPlayback(0);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };
        surahSpinner.setOnItemSelectedListener(surahListener);
        qpMobSurahSpinner.setOnItemSelectedListener(surahListener);

        audioSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && isPrepared && mediaPlayer != null) {
                    int dur = mediaPlayer.getDuration();
                    if (dur > 0) {
                        mediaPlayer.seekTo((int) ((progress / 1000.0) * dur));
                        updateSyncHighlightAndProgress();
                    }
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        volSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                volumePercent = progress;
                isMuted = (progress == 0);
                volValTv.setText(text(R.string.percentage,progress));
                applyVolumeToPlayer();
                savePreferences();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        speedSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                playbackSpeed = 0.5f + (progress * 0.1f);
                speedValTv.setText(String.format(Locale.US, "%.1fx", playbackSpeed));
                applySpeedToPlayer();
                savePreferences();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        String[] stopLabels = isAr
            ? new String[]{"لا يوجد", "عند انتهاء السورة", "عند انتهاء المصحف", "15 دقيقة", "30 دقيقة", "60 دقيقة"}
            : new String[]{"None", "End of Surah", "End of Mushaf", "15 min", "30 min", "60 min"};
        final String[] stopValues = new String[]{"none", "endSurah", "endMoshaf", "15", "30", "60"};
        ArrayAdapter<String> stopAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, stopLabels);
        stopAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        stopAfterSpinner.setAdapter(stopAdapter);
        stopAfterSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                stopAfterMode = stopValues[position];
                if (position >= 3) {
                    int mins = Integer.parseInt(stopAfterMode);
                    stopTimerEndMs = System.currentTimeMillis() + mins * 60_000L;
                } else {
                    stopTimerEndMs = 0;
                    stopClockTv.setText("");
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

    }

    // ==================== NATIVE MEDIAPLAYER & PRECISION SYNC ====================

    private void initMediaPlayer() {
        mediaPlayer = new MediaPlayer();
        mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build());
        mediaPlayer.setOnSeekCompleteListener(mp-> { audioPage=0; syncText(); });
        mediaPlayer.setOnCompletionListener(mp -> onAudioSurahCompleted());
        mediaPlayer.setOnErrorListener((mp, what, extra) -> {
            isPrepared = isPlaying = false;
            updateTransportButtonsUI();
            statusTv.setText(isAr ? "⚠️ تعذر تشغيل الملف الصوتي (تحقق من الاتصال)" : "⚠️ Audio playback error");
            return true;
        });
    }

    private QuranData.MoshafItem selectedMoshaf() {
        return filteredReciters.get(selectedReciterIdx).moshafs.get(selectedMoshafIdx);
    }
    private void startSelectedPlayback(int seekAyah) {
        startSelectedPlayback(seekAyah,0);
    }

    private void startSelectedPlayback(int seekAyah,int resumeMs) {
        if(filteredReciters.isEmpty()) return;
        QuranData.ReciterItem r=filteredReciters.get(selectedReciterIdx);
        QuranData.MoshafItem m=selectedMoshaf();
        int n=selectedSurahNum;
        if(!m.getAvailableSurahs().contains(n)) {
            statusTv.setText(isAr?"السورة غير متاحة لهذا التسجيل":"Surah unavailable for this recording");
            return;
        }
        int id=++playbackId;
        playingSurah=n;recording=m.id;preferred=m.id;savePreferences();
        isPrepared=false;isPlaying=false;mediaPlayer.reset();
        currentTimings.clear();wordTimes.clear();audioPage=0;
        book.highlight(0,0,Collections.emptySet());
        statusTv.setText(isAr?"جاري تحضير التلاوة…":"Preparing recitation…");
        updateTransportButtonsUI();
        NativeNetAndCache.runBg(()->{
            List<QuranData.AyahTiming> words=NativeNetAndCache.timings(this,m,n,true);
            NativeNetAndCache.runUi(()->{
                if(playbackId==id) {wordTimes=words;syncText();}
            });
        });
        NativeNetAndCache.runBg(()->{
            List<QuranData.AyahTiming> times=NativeNetAndCache.timings(this,m,n,false);
            NativeNetAndCache.runUi(()->{
                if(playbackId!=id) return;
                currentTimings=times;
                if(seekAyah>0) prepareAudio(id,n,r,m,seekAyah,0);
                else syncText();
            });
        });
        if(seekAyah<=0) prepareAudio(id,n,r,m,0,resumeMs);
    }
    private void prepareAudio(int id,int n,QuranData.ReciterItem r,QuranData.MoshafItem m,int seekAyah,int resumeMs) {
        String url=m.url(n);
        File cached=NativeNetAndCache.getCachedAudioFileIfPresent(this,url);
        try {
            mediaPlayer.setDataSource(cached==null?url:cached.getAbsolutePath());
            mediaPlayer.setOnPreparedListener(mp->{
                if(id!=playbackId)return;
                isPrepared=true;
                applyVolumeToPlayer();applySpeedToPlayer();
                if(seekAyah>0) seekToAyahNumber(seekAyah);
                else if(resumeMs>0) mp.seekTo(resumeMs);
                mp.start();isPlaying=true;
                remember(n,r.cleanName,m.id);
                updateTransportButtonsUI();
                statusTv.setText(text(R.string.title_pair,isAr?QuranData.NAMES_AR[n-1]:QuranData.NAMES_EN[n-1],r.cleanName));
                showMediaNotification();
            });
            mediaPlayer.prepareAsync();
        } catch(Exception e) {
            statusTv.setText(isAr?"تعذّر تشغيل التسجيل":"Audio unavailable");
        }
    }

    private void togglePlayPause() {
        if (mediaPlayer == null) return;
        if (isPrepared && playingSurah==selectedSurahNum && recording.equals(selectedMoshaf().id)) {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                isPlaying = false;
            } else {
                mediaPlayer.start();
                isPlaying = true;
            }
            updateTransportButtonsUI();
        } else {
            startSelectedPlayback(0);
        }
    }

    private void seekToAyahNumber(int ayahNum) {
        if (!isPrepared || mediaPlayer == null) {
            startSelectedPlayback(ayahNum);
            return;
        }
        if (!currentTimings.isEmpty()) {
            for (QuranData.AyahTiming t : currentTimings) {
                if (t.ayah == ayahNum) {
                    mediaPlayer.seekTo((int) t.fromMs);
                    if (!mediaPlayer.isPlaying()) {
                        mediaPlayer.start();
                        isPlaying = true;
                        updateTransportButtonsUI();
                    }
                    updateSyncHighlightAndProgress();
                    return;
                }
            }
        }
        int totalAyahs = QuranData.AYAH_COUNTS[selectedSurahNum - 1];
        int dur = mediaPlayer.getDuration();
        if (dur > 0 && totalAyahs > 0) {
            int pos = (int) (((ayahNum - 1.0) / totalAyahs) * dur);
            mediaPlayer.seekTo(pos);
            if (!mediaPlayer.isPlaying()) {
                mediaPlayer.start();
                isPlaying = true;
                updateTransportButtonsUI();
            }
        }
    }

    private void onAudioSurahCompleted() {
        isPlaying = false;
        updateTransportButtonsUI();

        if ("endSurah".equals(stopAfterMode)) {
            Toast.makeText(this, isAr ? "⏹️ تم إيقاف التلاوة عند انتهاء السورة" : "⏹️ Stopped at end of Surah", Toast.LENGTH_SHORT).show();
            return;
        }

        // Handle Repeat Modes (1x, 2x, 3x, Infinite)
        if (repeatMode == 4 || (repeatMode > 0 && repeatCount < repeatMode)) {
            repeatCount++;
            mediaPlayer.seekTo(0);
            mediaPlayer.start();
            isPlaying = true;
            updateTransportButtonsUI();
            return;
        }
        repeatCount = 0;

        // Khatm Al-Quran alert when Surat An-Nas (114) finishes!
        if (selectedSurahNum == 114 && nextMode == 0) {
            new AlertDialog.Builder(this)
                .setTitle(isAr ? "🎉 تقبل الله طاعتكم — ختم المصحف الشريف" : "🎉 Khatm Al-Quran Completed")
                .setMessage(isAr
                    ? "الحمد لله الذي بنعمته تتم الصالحات. أتممت الاستماع إلى سورة الناس وخاتمة المصحف الشريف."
                    : "Praise be to Allah. You have completed listening to Surat An-Nas and the Noble Quran.")
                .setPositiveButton(isAr ? "الحمد لله" : "Alhamdulillah", null)
                .show();
            return;
        }

        executeNextAction(false);
    }

    private void executeNextAction(boolean manual) {
        if (nextMode == 0) {
            playNextSurah();
        } else if (nextMode == 1) {
            pickRandomSurah();
        } else if (nextMode == 2) {
            pickRandomReciter();
        } else {
            pickRandomReciter();
            pickRandomSurah();
        }
    }

    private void playNextSurah() {
        if (selectedSurahNum < 114) {
            selectSurahByNumber(selectedSurahNum + 1, true);
        }
    }

    private void playPreviousSurah() {
        if (selectedSurahNum > 1) {
            selectSurahByNumber(selectedSurahNum - 1, true);
        }
    }

    private void pickRandomReciter() {
        if (filteredReciters.isEmpty()) return;
        selectedReciterIdx = random.nextInt(filteredReciters.size());
        populateReciterSpinner();
        startSelectedPlayback(0);
    }

    private void pickRandomSurah() {
        int nextNum = 1 + random.nextInt(114);
        selectSurahByNumber(nextNum, true);
    }

    private void selectSurahByNumber(int surahNum, boolean autoStart) {
        selectedSurahNum = Math.max(1, Math.min(114, surahNum));
        savePreferences();
        populateSurahSpinner();
        loadQuranTextAndRender(selectedSurahNum);
        if ("mushaf".equals(currentQpTab)) initMushafImageTab(selectedSurahNum);
        if ("info".equals(currentQpTab)) loadAndRenderSurahInfo(selectedSurahNum);
        if (autoStart) startSelectedPlayback(0);
    }

    // ==================== NATIVE 15-LINE MUSHAF & TAJWEED RENDERER ====================

    private void loadQuranTextAndRender(int n) {
        currentSurahPageRanges=QuranData.getSurahPageRanges(this,n);
        if(bookChapter!=n) {
            bookChapter=n;bookPage=currentSurahPageRanges.get(0)[2];audioPage=0;
            qpSearchEt.setText("");
        }
        QuranData.SurahMeta sm=allSurahs.get(n-1);
        qpTitleTv.setText(text(R.string.surah_title,isAr?sm.nameAr:sm.nameEn));
        qpMetaTv.setText(text(R.string.surah_meta,sm.getTypeLabel(isAr),verseCount(sm.ayahCount),sm.juz));
        renderCurrentQuranTextView();
    }

    private void updatePageNavigation(){
        boolean show=!toolsCollapsed && "pages".equals(textPageMode) && "text".equals(currentQpTab);
        qpPageNavBar.setVisibility(show?View.VISIBLE:View.GONE);
    }

    private void renderCurrentQuranTextView() {
        if(book==null || currentSurahPageRanges.isEmpty()) return;
        boolean pages="pages".equals(textPageMode);
        updatePageNavigation();
        book.configure(selectedSurahNum,bookPage,currentSurahPageRanges.get(0)[2],
            currentSurahPageRanges.get(currentSurahPageRanges.size()-1)[2],currentScript,pal,
            twoPages,!pages,vertical,fitPage,qpFontSize,"mushaf".equals(mushafPageDist));
    }

    private void navigateTextPage(int delta) {
        int page=bookPage+delta*(twoPages?2:1);
        if("surah".equals(mushafPageDist) && (page<currentSurahPageRanges.get(0)[2] ||
            page>currentSurahPageRanges.get(currentSurahPageRanges.size()-1)[2])) {
            selectSurahByNumber(selectedSurahNum+delta,false);
        } else if(page>=1 && page<=604) book.show(page);
    }

    private void changeQuranFontSize(int delta) {
        qpFontSize=Math.max(16,Math.min(40,qpFontSize+delta));
        savePreferences();
        renderCurrentQuranTextView();
    }

    // ==================== MUSHAF IMAGE TAB (WITH DARK MODE SMART FILTER) ====================

    private void initMushafImageTab(int surahNum) {
        mushafSourceTabsLayout.removeAllViews();
        for (int i = 0; i < QuranData.MUSHAF_SOURCES.length; i++) {
            final int idx = i;
            QuranData.MushafSource src = QuranData.MUSHAF_SOURCES[i];
            Button b = makeActionButton(src.label, () -> {
                mushafSourceIdx = idx;
                savePreferences();
                initMushafImageTab(selectedSurahNum);
            });
            if (i == mushafSourceIdx) {
                b.setBackground(ThemeManager.makeRoundedRect(pal.accent, pal.cardBorder, dp(1), dp(8)));
                b.setTextColor(0xFFFFFFFF);
            }
            mushafSourceTabsLayout.addView(b, makeMarginLp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34), 3));
        }

        mushafPagesList.clear();
        List<int[]> ranges = QuranData.getSurahPageRanges(this, surahNum);
        for (int[] r : ranges) {
            if (!mushafPagesList.contains(r[2])) mushafPagesList.add(r[2]);
        }
        if (mushafPagesList.isEmpty()) {
            mushafPagesList.add(QuranData.SURAH_START_PAGES[surahNum - 1]);
        }
        currentMushafPageIdx = 0;
        renderMushafImagePage();
    }

    private void renderMushafImagePage() {
        if (mushafPagesList.isEmpty()) return;
        currentMushafPageIdx = Math.max(0, Math.min(currentMushafPageIdx, mushafPagesList.size() - 1));
        final int pageNum = mushafPagesList.get(currentMushafPageIdx);
        mushafPageLabelTv.setText(text(R.string.image_page,pageNum,currentMushafPageIdx+1,mushafPagesList.size()));

        // Apply smart Dark Mode inversion filter on Mushaf page images when dark theme is active
        if (pal.isDark) {
            mushafPageImageView.setBackgroundColor(0xFF141820);
            float[] negMatrix = {
                -0.90f,  0,      0,     0, 240,
                 0,     -0.90f,  0,     0, 240,
                 0,      0,     -0.88f, 0, 235,
                 0,      0,      0,     1,   0
            };
            mushafPageImageView.setColorFilter(new ColorMatrixColorFilter(negMatrix));
        } else {
            mushafPageImageView.setBackgroundColor(0xFFFFFFFF);
            mushafPageImageView.clearColorFilter();
        }

        int request=++imageRequest, source=mushafSourceIdx;
        NativeNetAndCache.runBg(() -> {
            final Bitmap bm = NativeNetAndCache.loadMushafPageBitmapSync(this, source, pageNum);
            NativeNetAndCache.runUi(() -> {
                if(request!=imageRequest || isDestroyed()) return;
                if (bm != null) {
                    mushafPageImageView.setImageBitmap(bm);
                } else {
                    Toast.makeText(this, isAr ? "⏳ جاري تحميل صورة الصفحة..." : "⏳ Loading page image...", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void navigateMushafImagePage(int delta) {
        if (mushafPagesList.isEmpty()) return;
        int next = currentMushafPageIdx + delta;
        if (next >= 0 && next < mushafPagesList.size()) {
            currentMushafPageIdx = next;
            renderMushafImagePage();
        } else if (delta > 0 && selectedSurahNum < 114) {
            selectSurahByNumber(selectedSurahNum + 1, isPlaying);
        } else if (delta < 0 && selectedSurahNum > 1) {
            selectSurahByNumber(selectedSurahNum - 1, isPlaying);
        }
    }

    // ==================== SURAH INFO & ENCYCLOPEDIA TAB ====================

    private void loadAndRenderSurahInfo(final int surahNum) {
        qpInfoContainer.removeAllViews();
        QuranData.SurahMeta sm = allSurahs.get(surahNum - 1);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(14), dp(14), dp(14), dp(14));
        hero.setTag("card");

        TextView title = new TextView(this);
        title.setText(text(R.string.title_pair,text(R.string.surah_title,sm.nameAr),sm.nameEn));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        hero.addView(title);

        TextView details = new TextView(this);
        details.setText(text(R.string.surah_details,sm.meaningEn,sm.number,sm.ayahCount,
            sm.getTypeLabel(isAr),sm.juz,sm.revOrder,sm.startPage));
        details.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        details.setPadding(0, dp(8), 0, 0);
        hero.addView(details);
        qpInfoContainer.addView(hero);

        NativeNetAndCache.runBg(() -> {
            final JSONObject infoJson = NativeNetAndCache.fetchSurahInfoSync(this, surahNum);
            NativeNetAndCache.runUi(() -> {
                if (infoJson == null || selectedSurahNum != surahNum) return;
                String[][] keys = new String[][]{
                    {"introduction", isAr ? "📖 نبذة عن السورة" : "📖 Introduction"},
                    {"topics", isAr ? "📌 موضوعات السورة" : "📌 Topics"},
                    {"purposes", isAr ? "🎯 مقاصد السورة" : "🎯 Purposes"},
                    {"revelation", isAr ? "🌙 أسباب النزول" : "🌙 Revelation"},
                    {"grace", isAr ? "✨ فضل السورة" : "✨ Virtues"}
                };
                for (String[] kv : keys) {
                    JSONObject sec = infoJson.optJSONObject(kv[0]);
                    String val = sec != null ? sec.optString("value", "").trim() : "";
                    if (!val.isEmpty()) {
                        LinearLayout card = new LinearLayout(this);
                        card.setOrientation(LinearLayout.VERTICAL);
                        card.setPadding(dp(12), dp(10), dp(12), dp(10));
                        card.setTag("card");
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lp.setMargins(0, dp(8), 0, 0);

                        TextView h = new TextView(this);
                        h.setText(kv[1]);
                        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                        h.setTypeface(Typeface.DEFAULT_BOLD);
                        card.addView(h);

                        TextView body = new TextView(this);
                        body.setText(val.replaceAll("<[^>]*>", ""));
                        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                        body.setPadding(0, dp(4), 0, 0);
                        card.addView(body);
                        qpInfoContainer.addView(card, lp);
                    }
                }
                applyPaletteToViews();
            });
        });
        applyPaletteToViews();
    }

    // ==================== REAL-TIME SYNC LOOP & TIMERS ====================

    private void startUiTickLoop() {
        tickHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateSyncHighlightAndProgress();
                checkStopTimer();
                tickHandler.postDelayed(this, 250);
            }
        }, 250);
    }

    private void updateSyncHighlightAndProgress() {
        if (mediaPlayer == null || !isPrepared) return;
        try {
            int cur = mediaPlayer.getCurrentPosition();
            int dur = mediaPlayer.getDuration();
            if (dur > 0) {
                int prog = (int) ((cur * 1000L) / dur);
                audioSeekBar.setProgress(prog);
                fbProgressBar.setProgress(prog);
                tElapsedTv.setText(formatTimeMs(cur));
                tRemainingTv.setText(text(R.string.time_remaining,formatTimeMs(Math.max(0,dur-cur))));
                fbTimeTv.setText(text(R.string.time_progress,formatTimeMs(cur),formatTimeMs(dur)));
            }

            long now=android.os.SystemClock.elapsedRealtime();
            if(isPlaying && mediaPlayer.isPlaying() && lastTick!=0) listened+=Math.min(500,now-lastTick);
            lastTick=now;
            if(now-persisted>=15000) {
                storeListening();persisted=now;
                if(statsContainer.isShown()) refreshListening(statsContainer,false);
            }
        } catch(IllegalStateException ignored) {}
    }

    private void syncText() {
        if(!isPrepared || mediaPlayer==null || !book.isShown() || filteredReciters.isEmpty()) return;
        int ms=mediaPlayer.getCurrentPosition(),ayah=0;
        for(int i=QuranData.AyahTiming.lastStart(currentTimings,ms);i>=0;i--) {
            QuranData.AyahTiming t=currentTimings.get(i);
            if(t.until<=ms) break;
            if(ms<t.toMs){ayah=t.ayah;break;}
        }
        activeWords.clear();
        for(int i=QuranData.AyahTiming.lastStart(wordTimes,ms);i>=0;i--) {
            QuranData.AyahTiming t=wordTimes.get(i);
            if(t.until<=ms) break;
            if(ms<t.toMs) {
                if(ayah==0) ayah=t.ayah;
                if(t.ayah==ayah) activeWords.add(t.word);
            }
        }
        if(playingSurah!=selectedSurahNum || !recording.equals(selectedMoshaf().id) ||
           (!selectedMoshaf().hafs && wordTimes.isEmpty())) ayah=0;
        if(ayah>0 && autoScrollText) for(int[] range:currentSurahPageRanges) {
            if(ayah<range[0] || ayah>range[1])continue;
            int page=range[2];
            if(page!=audioPage) {
                audioPage=page;
                if(page!=bookPage && !(twoPages && page==bookPage+1)) book.show(page);
            }
            break;
        }
        book.highlight(playingSurah,autoHighlight?ayah:0,activeWords);
    }

    private void checkStopTimer() {
        if (stopTimerEndMs > 0) {
            long rem = stopTimerEndMs - System.currentTimeMillis();
            if (rem <= 0) {
                stopTimerEndMs = 0;
                stopClockTv.setText("");
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    mediaPlayer.pause();
                    isPlaying = false;
                    updateTransportButtonsUI();
                }
                Toast.makeText(this, isAr ? "⏰ انتهى مؤقت النوم وتوقفت التلاوة" : "⏰ Sleep timer finished", Toast.LENGTH_LONG).show();
            } else {
                stopClockTv.setText(formatTimeMs(rem));
            }
        }
    }

    private String formatTimeMs(long ms) {
        long totalSec = Math.max(0, ms / 1000);
        long m = totalSec / 60;
        long s = totalSec % 60;
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    // ==================== DIALOGS: SETTINGS, OFFLINE DOWNLOADS, SHARE ====================

    private void openSettingsDialog() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(14), dp(18), dp(14));
        sv.addView(col);

        CheckBox chkAutoScroll = new CheckBox(this);
        chkAutoScroll.setText(isAr ? "تمرير النص تلقائياً مع التلاوة" : "Auto-scroll text with audio");
        chkAutoScroll.setChecked(autoScrollText);
        chkAutoScroll.setOnCheckedChangeListener((b, v) -> { autoScrollText = v; audioPage=0; syncText(); savePreferences(); });
        col.addView(chkAutoScroll);

        CheckBox chkAutoHi = new CheckBox(this);
        chkAutoHi.setText(isAr ? "تظليل الآية تلقائياً للقراء المتزامنين" : "Auto-highlight active verse");
        chkAutoHi.setChecked(autoHighlight);
        chkAutoHi.setOnCheckedChangeListener((b, v) -> { autoHighlight = v; savePreferences(); syncText(); });
        col.addView(chkAutoHi);

        CheckBox chkAutoPlay = new CheckBox(this);
        chkAutoPlay.setText(isAr ? "تشغيل مباشر عند تغيير القارئ أو السورة" : "Auto-play on reciter/surah change");
        chkAutoPlay.setChecked(autoPlayOnChange);
        chkAutoPlay.setOnCheckedChangeListener((b, v) -> { autoPlayOnChange = v; savePreferences(); });
        col.addView(chkAutoPlay);

        Button openDlBtn = makeActionButton(isAr ? "📥 فتح مركز التحميلات والتخزين بدون إنترنت" : "📥 Offline Downloads Center", this::openOfflineDownloadsDialog);
        LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        dlLp.setMargins(0, dp(12), 0, dp(8));
        col.addView(openDlBtn, dlLp);

        Button clearBtn = makeActionButton(isAr ? "🗑️ مسح جميع البيانات والتنزيلات" : "🗑️ Clear All Cached Data", () -> {
            NativeNetAndCache.clearOfflineStorage(this);
            listened=0;
            prefs.edit().clear().apply();
            refreshListening(statsContainer,false);
            refreshListening(recentContainer,true);
            Toast.makeText(this, isAr ? "✅ تم مسح البيانات" : "✅ Cleared", Toast.LENGTH_SHORT).show();
        });
        col.addView(clearBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        new AlertDialog.Builder(this)
            .setTitle(isAr ? "⚙️ الإعدادات العامة" : "⚙️ Settings")
            .setView(sv)
            .setPositiveButton(isAr ? "إغلاق" : "Close", null)
            .show();
    }

    private void openOfflineDownloadsDialog() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(14), dp(18), dp(14));
        sv.addView(col);

        long usedBytes = NativeNetAndCache.getOfflineStorageBytes(this);
        final TextView storageTv = new TextView(this);
        storageTv.setText(text(R.string.storage_used,usedBytes/(1024.0*1024.0)));
        storageTv.setPadding(0, 0, 0, dp(10));
        col.addView(storageTv);

        final CheckBox chkTexts = new CheckBox(this);
        chkTexts.setText(isAr ? "📦 نصوص ومعلومات سور القرآن الكريم" : "📦 Surah Texts & Encyclopedia Info");
        chkTexts.setChecked(true);
        col.addView(chkTexts);

        final CheckBox chkFonts = new CheckBox(this);
        chkFonts.setText(isAr ? "🔤 خطوط صفحات المصحف والتجويد الملون" : "🔤 Mushaf & Colored Tajweed Page Fonts");
        chkFonts.setChecked(true);
        col.addView(chkFonts);

        final CheckBox chkImages = new CheckBox(this);
        chkImages.setText(isAr ? "🖼️ صور صفحات المصحف المصور" : "🖼️ Mushaf Page Images");
        col.addView(chkImages);

        final CheckBox chkAudio = new CheckBox(this);
        chkAudio.setText(isAr ? "🎧 التلاوات الصوتية والتوقيتات للقارئ الحالي" : "🎧 Current Reciter Audio & Sync Timings");
        col.addView(chkAudio);

        LinearLayout rangeRow = new LinearLayout(this);
        rangeRow.setOrientation(LinearLayout.HORIZONTAL);
        rangeRow.setGravity(Gravity.CENTER_VERTICAL);
        rangeRow.setPadding(0, dp(8), 0, dp(8));
        TextView fromLbl = new TextView(this);
        fromLbl.setText(isAr ? "من سورة/صفحة: " : "From: ");
        final EditText fromEt = new EditText(this);
        fromEt.setText(String.valueOf(selectedSurahNum));
        TextView toLbl = new TextView(this);
        toLbl.setText(isAr ? " إلى: " : " To: ");
        final EditText toEt = new EditText(this);
        toEt.setText(String.valueOf(Math.min(114, selectedSurahNum + 4)));
        rangeRow.addView(fromLbl);
        rangeRow.addView(fromEt, new LinearLayout.LayoutParams(dp(60), ViewGroup.LayoutParams.WRAP_CONTENT));
        rangeRow.addView(toLbl);
        rangeRow.addView(toEt, new LinearLayout.LayoutParams(dp(60), ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(rangeRow);

        final ProgressBar progBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progBar.setMax(100);
        col.addView(progBar);

        final TextView progStatusTv = new TextView(this);
        progStatusTv.setPadding(0, dp(6), 0, dp(6));
        col.addView(progStatusTv);

        final AtomicBoolean cancelFlag = new AtomicBoolean(false);
        Button startDlBtn = makeActionButton(isAr ? "⬇️ بدء التنزيل للعمل بدون إنترنت" : "⬇️ Start Offline Download", () -> {
            cancelFlag.set(false);
            int sFrom = 1, sTo = 5;
            try {
                sFrom = Math.max(1, Math.min(604, Integer.parseInt(fromEt.getText().toString().trim())));
                sTo = Math.max(sFrom, Math.min(604, Integer.parseInt(toEt.getText().toString().trim())));
            } catch (Exception ignored) {}
            final int lo = sFrom, hi = sTo;
            final boolean doTxt = chkTexts.isChecked();
            final boolean doFnt = chkFonts.isChecked();
            final boolean doImg = chkImages.isChecked();
            final boolean doAud = chkAudio.isChecked();
            final QuranData.MoshafItem download=selectedMoshaf();

            NativeNetAndCache.runBg(() -> {
                int total = (hi - lo + 1);
                int done = 0;
                for (int i = lo; i <= hi && !cancelFlag.get(); i++) {
                    final int curItem = i;
                    final int curDone = done;
                    NativeNetAndCache.runUi(() -> {
                        progBar.setProgress((curDone * 100) / Math.max(1, total));
                        progStatusTv.setText(text(R.string.download_progress,curItem,hi));
                    });
                    if (doTxt && i <= 114) {
                            NativeNetAndCache.fetchSurahInfoSync(this, i);
                    }
                    if (doFnt) {
                        NativeNetAndCache.loadPageFontSync(this, "tajweed", i, false);
                        NativeNetAndCache.loadPageFontSync(this, "tajweed", i, true);
                    }
                    if (doImg) {
                        NativeNetAndCache.loadMushafPageBitmapSync(this, mushafSourceIdx, i);
                    }
                    if(doAud && i<=114 && download.getAvailableSurahs().contains(i)) {
                        try { cacheRecording(download,i); } catch(Exception e){ android.util.Log.w("Audio","Download failed",e); }
                    }
                    done++;
                }
                final long newSize = NativeNetAndCache.getOfflineStorageBytes(this);
                NativeNetAndCache.runUi(() -> {
                    progBar.setProgress(100);
                    progStatusTv.setText(isAr ? "✅ اكتمل التنزيل والحفظ في ذاكرة التطبيق!" : "✅ Offline download complete!");
                    storageTv.setText(text(R.string.storage_used,newSize/(1024.0*1024.0)));
                });
            });
        });
        col.addView(startDlBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        new AlertDialog.Builder(this)
            .setTitle(isAr ? "📥 مركز التحميلات والتخزين" : "📥 Offline Downloads")
            .setView(sv)
            .setNegativeButton(isAr ? "إغلاق" : "Close", (d, w) -> cancelFlag.set(true))
            .show();
    }

    private void cacheRecording(QuranData.MoshafItem m,int n) throws Exception {
        NativeNetAndCache.downloadAudioToCacheSync(this,m.url(n));
        NativeNetAndCache.timings(this,m,n,false);
        NativeNetAndCache.timings(this,m,n,true);
    }
    private void downloadCurrentSurahOffline() {
        if (filteredReciters.isEmpty()) return;
        final QuranData.ReciterItem r = filteredReciters.get(selectedReciterIdx);
        final QuranData.MoshafItem m = r.moshafs.get(selectedMoshafIdx);
        final int sNum = selectedSurahNum;
        Toast.makeText(this, isAr ? "⏳ جاري حفظ السورة للعمل بدون إنترنت..." : "⏳ Caching surah MP3...", Toast.LENGTH_SHORT).show();
        NativeNetAndCache.runBg(() -> {
            try {
                if(m.getAvailableSurahs().contains(sNum)) {
                    cacheRecording(m,sNum);
                    NativeNetAndCache.runUi(() -> Toast.makeText(this, isAr ? "✅ تم حفظ السورة في ذاكرة التطبيق!" : "✅ Surah saved offline!", Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                NativeNetAndCache.runUi(() -> Toast.makeText(this, isAr ? "⚠️ تعذر تنزيل السورة" : "⚠️ Download failed", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void openShareDialog() {
        QuranData.SurahMeta sm = allSurahs.get(selectedSurahNum - 1);
        QuranData.ReciterItem r = filteredReciters.isEmpty() ? null : filteredReciters.get(selectedReciterIdx);
        String recName = r != null ? r.cleanName : "";
        String shareText = (isAr ? "🎧 أستمع الآن إلى سورة " : "🎧 Listening to Surah ") +
            (isAr ? sm.nameAr : sm.nameEn) + " — " + recName + "\nhttps://alhlhli.github.io/Quran-Player/?s=" + selectedSurahNum;

        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_TEXT, shareText);
        startActivity(Intent.createChooser(sendIntent, isAr ? "مشاركة" : "Share"));
    }

    // ==================== BOOKMARKS ====================

    private void addCurrentBookmark() {
        QuranData.SurahMeta sm = allSurahs.get(selectedSurahNum - 1);
        QuranData.ReciterItem r = filteredReciters.isEmpty() ? null : filteredReciters.get(selectedReciterIdx);
        if(r==null) return;
        String source=selectedMoshaf().id;
        int posSec = isPrepared && playingSurah==selectedSurahNum && source.equals(recording)
            ? mediaPlayer.getCurrentPosition()/1000 : 0;
        String entry = selectedSurahNum + "|" + (isAr ? sm.nameAr : sm.nameEn) + "|" + r.cleanName + "|" + posSec + "|" + source;
        String existing = prefs.getString("bookmarks_list", "");
        prefs.edit().putString("bookmarks_list", entry + (existing.isEmpty() ? "" : (";" + existing))).apply();
        if(bookmarksContainer.isShown()) refreshBookmarksView();
        Toast.makeText(this, isAr ? "✅ تمت إضافة الإشارة المرجعية" : "✅ Bookmark added", Toast.LENGTH_SHORT).show();
    }

    private void refreshBookmarksView() {
        bookmarksContainer.removeAllViews();
        String raw = prefs.getString("bookmarks_list", "");
        if (raw.isEmpty()) {
            TextView empty=new TextView(this);
            empty.setText(isAr?"لم تحفظ أي إشارة بعد":"No saved bookmarks yet");
            bookmarksContainer.addView(empty);
            applyPaletteRecursive(empty);
            return;
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setTag("card");

        for (String item : raw.split(";")) {
            String[] p = item.split("\\|");
            if (p.length < 4) continue;
            int sNum, position;
            try {
                sNum=Integer.parseInt(p[0]);
                int seconds=Integer.parseInt(p[3]);
                if(seconds<0 || seconds>Integer.MAX_VALUE/1000) continue;
                position=seconds*1000;
            } catch(NumberFormatException invalid){continue;}
            if(sNum<1 || sNum>114) continue;
            String label = "📖 " + p[1] + " — " + p[2] + " (" + formatTimeMs(position) + ")";
            Button b = makeActionButton(label, () -> {
                String source=p.length>=5?p[4]:"";
                if(source.isEmpty()) {
                    for(QuranData.ReciterItem r:reciters)
                        if(r.cleanName.equals(p[2]) && !r.moshafs.isEmpty()) {source=r.moshafs.get(0).id;break;}
                }
                if(!source.isEmpty() && !chooseRecording(source)) return;
                selectSurahByNumber(sNum,false);
                startSelectedPlayback(0,position);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
            lp.setMargins(0, dp(4), 0, 0);
            card.addView(b, lp);
        }
        bookmarksContainer.addView(card);
        applyPaletteToViews();
    }

    // ==================== HELPERS, GESTURES & MEDIA NOTIFICATION ====================

    private void setupImageSwipe(View target) {
        target.setOnTouchListener(new View.OnTouchListener() {
            private float x0, y0;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    x0 = event.getX();
                    y0 = event.getY();
                } else if (event.getAction() == MotionEvent.ACTION_UP) {
                    float dx = event.getX() - x0;
                    float dy = event.getY() - y0;
                    if (Math.max(Math.abs(dx),Math.abs(dy)) <= android.view.ViewConfiguration.get(v.getContext()).getScaledTouchSlop()) {
                        v.performClick();
                        return true;
                    }
                    if (Math.abs(dx) > dp(65) && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                        if(prefs.getBoolean("readingSwipe",true)) navigateMushafImagePage(dx>0?1:-1);
                        return true;
                    }
                }
                return true;
            }
        });
    }

    private void updateNowPlayingHeader() {
        if (allSurahs == null || allSurahs.isEmpty()) return;
        QuranData.SurahMeta sm = allSurahs.get(Math.max(0, Math.min(113, selectedSurahNum - 1)));
        QuranData.ReciterItem r = filteredReciters.isEmpty() ? null : filteredReciters.get(Math.max(0, Math.min(selectedReciterIdx, filteredReciters.size() - 1)));

        String sTitle = text(R.string.surah_title,isAr?sm.nameAr:sm.nameEn);
        String rTitle = r != null ? r.cleanName : "";
        npSurahTv.setText(sTitle);
        npReciterTv.setText(rTitle);
        npBadgeTv.setText(text(r!=null && selectedMoshaf().timed ? R.string.synced_badge : R.string.surah_badge,
            sm.getTypeLabel(isAr),verseCount(sm.ayahCount)));

        fbSurahTv.setText(sTitle);
        fbReciterTv.setText(rTitle);
    }

    private void updateTransportButtonsUI() {
        tickHandler.removeCallbacks(wordTick);
        if(isPlaying) tickHandler.post(wordTick);
        playBtn.setText(isPlaying ? (isAr ? "⏸ إيقاف" : "⏸ Pause") : (isAr ? "▶ تشغيل" : "▶ Play"));
        readingPlay.setText(isPlaying?"Ⅱ":"▶");
        readingPlay.setContentDescription(isPlaying?(isAr?"إيقاف مؤقت":"Pause"):(isAr?"تشغيل":"Play"));
        fbPlayBtn.setText(isPlaying ? "⏸" : "▶");
        repeatBtn.setText(getRepeatLabel());
        muteBtn.setText(isMuted ? "🔇" : "🔊");
    }

    private String getRepeatLabel() {
        String[] modes = isAr ? new String[]{"🔄 ٠", "🔄 ١", "🔄 ٢", "🔄 ٣", "🔄 ∞"} : new String[]{"🔄 0", "🔄 1", "🔄 2", "🔄 3", "🔄 ∞"};
        return modes[Math.max(0, Math.min(4, repeatMode))];
    }

    private void cycleRepeatMode() {
        repeatMode = (repeatMode + 1) % 5;
        repeatCount = 0;
        savePreferences();
        updateTransportButtonsUI();
    }

    private String getNextModeLabel() {
        String[] ar = {"⏭ التالي: السورة التالية", "🎲 التالي: سورة عشوائية", "🎙️ التالي: قارئ عشوائي", "✨ التالي: قارئ وسورة عشوائية"};
        String[] en = {"⏭ Next: Next Surah", "🎲 Next: Random Surah", "🎙️ Next: Random Reciter", "✨ Next: Random All"};
        return (isAr ? ar : en)[Math.max(0, Math.min(3, nextMode))];
    }

    private void cycleNextMode() {
        nextMode = (nextMode + 1) % 4;
        nextModeBtn.setText(getNextModeLabel());
        savePreferences();
    }

    private void toggleMute() {
        isMuted = !isMuted;
        applyVolumeToPlayer();
        updateTransportButtonsUI();
    }

    private void applyVolumeToPlayer() {
        if (mediaPlayer == null) return;
        float v = isMuted ? 0f : (volumePercent / 100.0f);
        try { mediaPlayer.setVolume(v, v); } catch (Exception ignored) {}
    }

    private void applySpeedToPlayer() {
        if (mediaPlayer == null || !isPrepared) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                boolean wasPlaying = mediaPlayer.isPlaying();
                PlaybackParams params = new PlaybackParams();
                params.setSpeed(playbackSpeed);
                mediaPlayer.setPlaybackParams(params);
                if (!wasPlaying) mediaPlayer.pause();
            } catch (Exception ignored) {}
        }
    }

    private void showMediaNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String chId = "quran_native_playback";
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel ch = new NotificationChannel(chId, "Quran Playback", NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
            QuranData.SurahMeta sm = allSurahs.get(selectedSurahNum - 1);
            QuranData.ReciterItem r = filteredReciters.isEmpty() ? null : filteredReciters.get(selectedReciterIdx);
            Intent intent = new Intent(this, MainActivity.class);
            int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0;
            PendingIntent pi = PendingIntent.getActivity(this, 0, intent, flags);

            Notification.Builder nb = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, chId)
                : new Notification.Builder(this);
            nb.setSmallIcon(android.R.drawable.ic_media_play)
              .setContentTitle((isAr ? "سورة " : "Surah ") + (isAr ? sm.nameAr : sm.nameEn))
              .setContentText(r != null ? r.cleanName : "")
              .setContentIntent(pi)
              .setOngoing(isPlaying);
            nm.notify(1001, nb.build());
        } catch (Exception ignored) {}
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateResponsiveLayoutMode();
        renderCurrentQuranTextView();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY || keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE) {
            togglePlayPause();
            return true;
        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) {
            playNextSurah();
            return true;
        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            playPreviousSurah();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private boolean backReturnsToPlayer() {
        return toolsCollapsed || (!isTabletOrLandscape() && "quran".equals(activeMobileTab));
    }

    private android.window.OnBackInvokedCallback readerBack;

    private void updateReaderBackGesture() {
        if(Build.VERSION.SDK_INT<33) return;
        if(backReturnsToPlayer() && readerBack==null) {
            readerBack=()->switchMobileTab("player");
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,readerBack);
        } else if(!backReturnsToPlayer() && readerBack!=null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(readerBack);
            readerBack=null;
        }
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if(Build.VERSION.SDK_INT<33 && keyCode==KeyEvent.KEYCODE_BACK && !event.isCanceled()
                && event.isTracking() && backReturnsToPlayer()) {
            switchMobileTab("player");
            return true;
        }
        return super.onKeyUp(keyCode,event);
    }

    @Override
    protected void onDestroy() {
        playbackId++;storeListening();
        tickHandler.removeCallbacksAndMessages(null);
        if (mediaPlayer != null) {
            try { mediaPlayer.release(); } catch (Exception ignored) {}
            mediaPlayer = null;
        }
        super.onDestroy();
    }
}
