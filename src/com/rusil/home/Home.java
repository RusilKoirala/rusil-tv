package com.rusil.home;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.res.AssetFileDescriptor;
import android.media.*;
import android.animation.ValueAnimator;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Intent;
import android.content.ComponentName;
import android.app.NotificationManager;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.text.Html;
import android.text.TextUtils;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

public class Home extends Activity {
    static class Poster { String title; Bitmap image, blur; }
    static class App {
        String name, pkg; Intent intent; int tileBg, c1, c2; String[] feeds;
        final List<Poster> posters = Collections.synchronizedList(new ArrayList<Poster>());
        int posterIndex; Bitmap fallbackBlur;
    }

    private final List<App> apps = new ArrayList<>();
    private ImageView heroA, heroB, peekL, peekR, glassImg, pillGlass;
    private boolean heroFront = true;
    private TextView clock, kicker, title;
    private int focusIndex = -1, lastIndex = 0, gridRow = 0, lastDock = 0;
    private FrameLayout grid; private View dimView; private LinearLayout dockRow;
    private final List<View> tiles = new ArrayList<>();
    private final List<View> gridRows = new ArrayList<>();
    private FrameLayout nfShelf; private ImageView nfCard1, nfCard2;
    private boolean backHeld, resumed, homeAtSleep, booting;
    private FrameLayout bootRoot; private View bootDock; private long pausedAt;
    // replay the Rusil TV intro when the TV wakes up on the home screen
    private final android.content.BroadcastReceiver screenRx = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                homeAtSleep = resumed || SystemClock.uptimeMillis() - pausedAt < 2000;   // sleep pauses us just before this arrives
                android.util.Log.i("RusilHome", "screen off, home on top=" + homeAtSleep);
                if (cc != null && cc.getVisibility() == View.VISIBLE) { cc.setVisibility(View.GONE); grid.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS); }
            } else if (homeAtSleep && !booting && bootRoot != null) {
                boot(bootRoot, bootDock);
            }
        }};
    private FrameLayout rootView, cc, ccCard; private View ccPill; private TextView ccClock;
    private ImageView ccGlass; private View ccReturn; private long lastHome;
    private final List<View> ccChecks = new ArrayList<>();
    private float blurAmt = 0; private ValueAnimator blurAnim;
    private View focusedTile, focusedIcon, focusedSpec;
    private final Handler h = new Handler(Looper.getMainLooper());

    private final Runnable tick = new Runnable() { public void run() {
        String now = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date());
        clock.setText(now);
        if (ccClock != null) ccClock.setText(now);
        h.postDelayed(this, 60000 - System.currentTimeMillis() % 60000);
    }};
    // Top shelf carousel: next poster every 8 s.
    private final Runnable rotate = new Runnable() { public void run() {
        if (focusIndex >= 0) {
            App a = apps.get(focusIndex);
            if (a.posters.size() > 1) { a.posterIndex = (a.posterIndex + 1) % a.posters.size(); showHero(a, true); }
        }
        h.postDelayed(this, 8000);
    }};
    // Gentle idle "float" of the focused tile, like a layered icon catching light.
    private long floatStart;
    private final Runnable floater = new Runnable() { public void run() {
        if (focusedTile != null) {
            double t = (SystemClock.uptimeMillis() - floatStart) / 1000.0;
            if (t > 0.35) {
                float rx = (float) (Math.sin(t * 0.7) * 0.8), ry = (float) (Math.cos(t * 0.5) * 1.2);
                focusedTile.setRotationX(rx); focusedTile.setRotationY(ry);
                if (focusedIcon != null) { focusedIcon.setTranslationX(ry * dp(0.8f)); focusedIcon.setTranslationY(-rx * dp(0.8f)); }
                if (focusedSpec != null) { focusedSpec.setTranslationX(-ry * dp(22)); focusedSpec.setTranslationY(-dp(40) + rx * dp(14)); }
            }
        }
        rootView.postOnAnimation(this);   // vsync-driven
    }};

    // ---------- sounds ----------
    private static boolean booted = false;
    private SoundPool sounds;
    private int sNav, sClick, sBack;
    private boolean soundsReady = false;
    private MediaPlayer bootPlayer;

    private void initSounds() {
        sounds = new SoundPool.Builder().setMaxStreams(3).setAudioAttributes(new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        try {
            sNav = sounds.load(getAssets().openFd("navigate.wav"), 1);
            sClick = sounds.load(getAssets().openFd("click.wav"), 1);
            sBack = sounds.load(getAssets().openFd("back.wav"), 1);
        } catch (IOException ignored) {}
    }

    private void play(int id) { if (sounds != null && id != 0) sounds.play(id, 0.8f, 0.8f, 1, 0, 1f); }

    // Boot screen: "Rusil TV" with the boot music, then fade into the home screen.
    private void boot(final FrameLayout root, final View dock) {
        booting = true;
        if (bootPlayer != null) { bootPlayer.release(); bootPlayer = null; }
        final FrameLayout splash = new FrameLayout(this);
        splash.setBackgroundColor(Color.BLACK);
        splash.setClickable(true);

        final BootView bv = new BootView(this);
        splash.addView(bv, new FrameLayout.LayoutParams(-1, -1));
        root.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        splash.setElevation(dp(100));
        dock.setTranslationY(dp(220));

        try {
            AssetFileDescriptor fd = getAssets().openFd("boot.mp3");
            bootPlayer = new MediaPlayer();
            bootPlayer.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            bootPlayer.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            fd.close();
            bootPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() { public void onCompletion(MediaPlayer mp) {
                mp.release(); bootPlayer = null;
            }});
            bootPlayer.prepare();
            bootPlayer.start();
        } catch (Exception ignored) {}

        ValueAnimator va = ValueAnimator.ofFloat(0f, 4.6f);
        va.setDuration(realMs(4600));
        va.setInterpolator(new LinearInterpolator());
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator a) {
            bv.t = (Float) a.getAnimatedValue(); bv.invalidate();
        }});
        va.start();
        h.postDelayed(new Runnable() { public void run() {
            splash.animate().alpha(0f).setDuration(realMs(600)).withEndAction(new Runnable() { public void run() {
                root.removeView(splash); booting = false;
            }}).start();
            dock.animate().translationY(0).setStartDelay(200).setDuration(realMs(700))
                .setInterpolator(new DecelerateInterpolator(2.5f)).start();
        }}, 4250);
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        app("YouTube", "com.google.android.youtube.tv", null, 0xFFFFFFFF, 0xFF8A0D0D, 0xFF1A0202, new String[0]);
        {   // YouTube shows its brand banner instead of video thumbnails
            Poster yb = new Poster(); yb.title = "YouTube";
            Bitmap ban = asset("banner_youtube.jpg");
            if (ban != null) {   // full width on its own dark colour, centred in the area above the dock
                yb.image = Bitmap.createBitmap(1280, 720, Bitmap.Config.RGB_565);
                Canvas yc = new Canvas(yb.image);
                yc.drawColor(0xFF1B1B1B);
                float bh = 1280f * ban.getHeight() / ban.getWidth(), cy = 720 * 0.37f;
                yc.drawBitmap(ban, null, new RectF(0, cy - bh / 2, 1280, cy + bh / 2), new Paint(Paint.FILTER_BITMAP_FLAG));
                ban.recycle();
            }
            if (yb.image != null) apps.get(apps.size() - 1).posters.add(yb);
        }
        app("Netflix", "com.netflix.ninja", null, 0xFF000000, 0xFF6E0710, 0xFF0D0102,
            new String[]{"UCWOA1ZGywLbqmigxE4Qlvuw"});
        app("Spotify", "com.spotify.tv.android", null, 0xFF121212, 0xFF0E6B33, 0xFF04140A, new String[0]);
        app("Play Store", "com.android.vending", null, 0xFF1A8CF5, 0xFF0B4FB3, 0xFF020A1C, new String[0]);
        app("Settings", null, new Intent(Settings.ACTION_SETTINGS), 0xFFB9BEC7, 0xFF3A4252, 0xFF0C0E13, new String[0]);
        for (String n : new String[]{"Music", "TV", "Photos", "FaceTime", "Arcade", "Hulu", "Fitness", "abc", "FOX Sports"})
            app(n, null, null, 0xFF3A3A3C, 0xFF2A2C30, 0xFF0C0E13, new String[0]);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(null);   // the banner always covers the screen; skip extra full-screen fills
        getWindow().setBackgroundDrawable(null);
        root.setClipChildren(false);

        peekL = hero(); peekR = hero();   // unused off-screen; kept for showHero
        heroA = hero(); heroB = hero();
        root.addView(heroB, new FrameLayout.LayoutParams(-1, -1));
        root.addView(heroA, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x40000000, 0x00000000, 0x00000000, 0x66000000}));
        buildNetflixShelf(root);
        // scrim removed: a full-screen blend every frame was too costly

        LinearLayout shelf = new LinearLayout(this);
        shelf.setOrientation(LinearLayout.VERTICAL);
        kicker = new TextView(this);
        kicker.setTextColor(0xB3FFFFFF); kicker.setTextSize(14);
        kicker.setShadowLayer(dp(8), 0, dp(1), 0x99000000);
        kicker.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title = new TextView(this);
        title.setTextColor(Color.WHITE); title.setTextSize(34);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(0, 0.92f);
        title.setShadowLayer(dp(14), 0, dp(2), 0x99000000);
        shelf.addView(kicker);
        LinearLayout.LayoutParams ttp = new LinearLayout.LayoutParams(-2, -2);
        ttp.topMargin = (int) dp(4);
        shelf.addView(title, ttp);
        FrameLayout.LayoutParams shp = new FrameLayout.LayoutParams((int) dp(680), -2, Gravity.BOTTOM | Gravity.START);
        shp.setMargins((int) dp(48), 0, 0, (int) dp(136));
        shelf.setVisibility(View.GONE);   // kit's home screen has no shelf text
        root.addView(shelf, shp);

        // Status pill (tvOS 26): glass capsule with time, a Siri waveform and the profile picture.
        final float ph = dp(36);
        final FrameLayout pill = new FrameLayout(this);
        pill.setOutlineProvider(new ViewOutlineProvider() { public void getOutline(View v, Outline o) {
            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), ph / 2);
        }});
        pill.setClipToOutline(true);
        pill.setElevation(0);   // no shadows: Mali GPU pays a lot for them
        pillGlass = new ImageView(this);
        pillGlass.setScaleType(ImageView.ScaleType.MATRIX);
        if (Build.VERSION.SDK_INT >= 31)
            pillGlass.setRenderEffect(null);   // blurred once on CPU (tinyBlur), GPU just scales it
        android.util.DisplayMetrics dm0 = getResources().getDisplayMetrics();
        pill.addView(pillGlass, new FrameLayout.LayoutParams(-1, -1));
        View ptint = new View(this);
        GradientDrawable ptg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x8C1C1C1E, 0x991C1C1E});
        ptg.setCornerRadius(ph / 2); ptg.setStroke((int) Math.max(1, dp(0.75f)), 0x1FFFFFFF);
        ptint.setBackground(ptg);
        pill.addView(ptint, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout prow = new LinearLayout(this);
        prow.setGravity(Gravity.CENTER_VERTICAL);
        prow.setPadding((int) dp(16), 0, (int) dp(2), 0);
        clock = new TextView(this);
        clock.setTextColor(0xF2FFFFFF); clock.setTextSize(15);
        clock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clock.setIncludeFontPadding(false);
        prow.addView(clock);
        View wave = new View(this);
        wave.setBackground(new Drawable() {
            final Paint wp = new Paint(Paint.ANTI_ALIAS_FLAG);
            final float[] hs = {0.35f, 0.6f, 0.85f, 1f, 0.85f, 0.6f, 0.35f};
            @Override public void draw(Canvas c) {
                Rect b = getBounds(); float bw = dp(1.6f), gap = dp(1.6f);
                wp.setColor(0xD9FFFFFF); wp.setStrokeWidth(bw); wp.setStrokeCap(Paint.Cap.ROUND);
                float x = b.left + bw / 2, cy = b.exactCenterY();
                for (float hh : hs) { float l = b.height() * hh / 2; c.drawLine(x, cy - l, x, cy + l, wp); x += bw + gap; }
            }
            @Override public void setAlpha(int al) {}
            @Override public void setColorFilter(ColorFilter cf) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        });
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams((int) dp(21), (int) dp(14));
        wlp.leftMargin = (int) dp(18); wlp.rightMargin = (int) dp(19);
        wlp.width = 0; wlp.leftMargin = (int) dp(12); wlp.rightMargin = 0;   // waveform removed: time + profile only
        prow.addView(wave, wlp);
        ImageView avatar = new ImageView(this);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setImageBitmap(asset("avatar.jpg"));
        avatar.setOutlineProvider(new ViewOutlineProvider() { public void getOutline(View v, Outline o) {
            o.setOval(0, 0, v.getWidth(), v.getHeight());
        }});
        avatar.setClipToOutline(true);
        prow.addView(avatar, new LinearLayout.LayoutParams((int) dp(32), (int) dp(32)));
        pill.addView(prow, new FrameLayout.LayoutParams(-2, -1));
        clock.setMinWidth((int) Math.ceil(clock.getPaint().measureText("12:59 PM")));
        prow.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(prow.getMeasuredWidth(), (int) ph, Gravity.TOP | Gravity.END);
        cp.setMargins(0, (int) dp(24), (int) dp(28), 0);
        root.addView(pill, cp);
        pill.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int rr, int b, int ol, int ot, int orr, int ob) {
                placeGlass(pillGlass, l, t);   // look through to the banner
            }});

        LinearLayout dock = new LinearLayout(this);
        dock.setClipChildren(false); dock.setClipToPadding(false);
        FrameLayout slab = new FrameLayout(this);
        slab.setClipChildren(false);
        final float sr = dp(27);
        FrameLayout glassClip = new FrameLayout(this);
        glassClip.setOutlineProvider(new ViewOutlineProvider() { public void getOutline(View v, Outline o) {
            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), sr);
        }});
        glassClip.setClipToOutline(true);
        glassClip.setElevation(0);   // no shadows: Mali GPU pays a lot for them
        glassImg = new ImageView(this);
        glassImg.setScaleType(ImageView.ScaleType.MATRIX);
        if (Build.VERSION.SDK_INT >= 31)
            glassImg.setRenderEffect(null);   // blurred once on CPU (tinyBlur), GPU just scales it
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        FrameLayout.LayoutParams gip = new FrameLayout.LayoutParams(dm.widthPixels, dm.heightPixels);
        gip.leftMargin = -(int) dp(18); gip.topMargin = -(int) dp(396);
        glassClip.addView(glassImg, new FrameLayout.LayoutParams(-1, -1));
        View tint = new View(this);
        GradientDrawable tg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x801C1C1E, 0x8C1C1C1E, 0x991C1C1E});
        tg.setCornerRadius(sr); tg.setStroke((int) Math.max(1, dp(0.75f)), 0x1FFFFFFF);
        tint.setBackground(tg);
        glassClip.addView(tint, new FrameLayout.LayoutParams(-1, -1));
        View sheen = new View(this);   // bright rim along the top edge, like a glass bevel
        GradientDrawable sh = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x14FFFFFF, 0x00FFFFFF});
        sh.setCornerRadii(new float[]{sr, sr, sr, sr, 0, 0, 0, 0});
        sheen.setBackground(sh);
        glassClip.addView(sheen, new FrameLayout.LayoutParams(-1, (int) dp(22)));
        slab.addView(glassClip, new FrameLayout.LayoutParams(-1, -1));
        dock.setPadding((int) dp(7), (int) dp(19.5f), (int) dp(7), (int) dp(19.5f));
        for (int i = 0; i < 6; i++) dock.addView(tile(i));
        FrameLayout.LayoutParams dkp = new FrameLayout.LayoutParams((int) dp(908), (int) dp(113), Gravity.TOP | Gravity.START);
        dkp.setMargins((int) dp(18), (int) dp(396), 0, 0);
        dock.setElevation(0);   // no shadows: Mali GPU pays a lot for them
        slab.addView(dock, new FrameLayout.LayoutParams(-1, -1));
        dimView = new View(this);
        dimView.setBackgroundColor(0x40000000); dimView.setAlpha(0f);
        root.addView(dimView, new FrameLayout.LayoutParams(-1, -1));
        grid = new FrameLayout(this);
        grid.setClipChildren(false); grid.setClipToPadding(false);
        root.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        grid.addView(slab, dkp);
        dockRow = dock;

        ccPill = pill; rootView = root;
        buildControlCenter(root);
        setContentView(root);
        initSounds();
        bootRoot = root; bootDock = slab;
        android.content.IntentFilter sf = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        sf.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screenRx, sf);
        if (!booted) { booted = true; boot(root, slab); }
        for (int row = 1; (row * 6) < apps.size(); row++) {
            LinearLayout rl = new LinearLayout(this);
            rl.setClipChildren(false); rl.setClipToPadding(false);
            rl.setPadding((int) dp(7), 0, (int) dp(7), 0);
            for (int k = row * 6; k < Math.min(row * 6 + 6, apps.size()); k++) rl.addView(tile(k));
            FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams((int) dp(908), (int) dp(120), Gravity.TOP | Gravity.START);
            rp.setMargins((int) dp(18), (int) rowTop(row), 0, 0);
            grid.addView(rl, rp);
            gridRows.add(rl);
        }
        dock.getChildAt(0).requestFocus();

        loadPosters();
    }

    // ---------- Control Center (tvOS style): Power Off, Wi-Fi, Do Not Disturb ----------
    private int ccFg, ccSub, tileRest, tileFocus;
    private View ccFirst; private TextView wifiSub, dndSub; private GradientDrawable dndDot;
    private void buildControlCenter(FrameLayout root) {
        cc = new FrameLayout(this);
        cc.setVisibility(View.GONE);
        cc.setClipChildren(false);
        boolean dark = isDark();
        ccFg = dark ? 0xFFFFFFFF : 0xFF1C1C1E; ccSub = dark ? 0x99EBEBF5 : 0x993C3C43;
        tileRest = dark ? 0x663A3A3C : 0xB3F2F2F7; tileFocus = dark ? 0xFF5A5A5E : 0xFFFFFFFF;
        final float P = dp(12), G = dp(8), T = dp(100), H = dp(46), R = dp(24);
        final float W = P * 2 + T * 2 + G;
        ccCard = new FrameLayout(this);
        ccCard.setClipChildren(false);
        ccGlass = new ImageView(this);
        ccGlass.setScaleType(ImageView.ScaleType.MATRIX);
        FrameLayout glassWrap = new FrameLayout(this);
        glassWrap.setOutlineProvider(new ViewOutlineProvider() { public void getOutline(View v, Outline o) {
            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), R); }});
        glassWrap.setClipToOutline(true);
        glassWrap.addView(ccGlass, new FrameLayout.LayoutParams(-1, -1));
        View tint = new View(this);
        GradientDrawable tg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, dark ? new int[]{0xB31C1C1E, 0xBF1C1C1E} : new int[]{0x8CE5E5EA, 0x99D1D1D6});
        tg.setCornerRadius(R); tg.setStroke((int) Math.max(1, dp(0.75f)), dark ? 0x26FFFFFF : 0x66FFFFFF);
        tint.setBackground(tg);
        glassWrap.addView(tint, new FrameLayout.LayoutParams(-1, -1));
        ccCard.addView(glassWrap, new FrameLayout.LayoutParams(-1, -1));
        // header: time, control-center toggle (active, white circle), avatar
        LinearLayout status = new LinearLayout(this);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding((int) dp(16), 0, (int) dp(2), 0);
        ccClock = new TextView(this);
        ccClock.setTextColor(ccFg); ccClock.setTextSize(15);
        ccClock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        status.addView(ccClock, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout tog = new FrameLayout(this);
        GradientDrawable tc = new GradientDrawable(); tc.setShape(GradientDrawable.OVAL); tc.setColor(0xFFFFFFFF);
        tog.setBackground(tc);
        View tgl = new View(this); tgl.setBackground(icon(3, 0xFF1C1C1E));
        tog.addView(tgl, new FrameLayout.LayoutParams((int) dp(16), (int) dp(14), Gravity.CENTER));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams((int) dp(32), (int) dp(32)); tl.rightMargin = (int) dp(8);
        status.addView(tog, tl);
        status.addView(avatarView(dp(32)), new LinearLayout.LayoutParams((int) dp(32), (int) dp(32)));
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-1, (int) dp(36)); sl.topMargin = (int) dp(2);
        ccCard.addView(status, sl);
        float top = dp(46);
        // Power Off: big square on the left
        FrameLayout power = tile(T, T);
        View pg = new View(this); pg.setBackground(icon(0, ccFg));
        FrameLayout.LayoutParams pgl = new FrameLayout.LayoutParams((int) dp(26), (int) dp(26), Gravity.TOP | Gravity.START);
        pgl.setMargins((int) dp(12), (int) dp(12), 0, 0); power.addView(pg, pgl);
        TextView pt = label("Power Off", ccFg, 12);
        FrameLayout.LayoutParams ptl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        ptl.setMargins((int) dp(12), 0, 0, (int) dp(10)); power.addView(pt, ptl);
        power.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { play(sClick); powerOff(); }});
        place(power, P, top, T, T);
        // Wi-Fi
        FrameLayout wifi = tile(T, H);
        FrameLayout wc = new FrameLayout(this);
        GradientDrawable wcd = new GradientDrawable(); wcd.setShape(GradientDrawable.OVAL); wcd.setColor(0xFF0A84FF); wc.setBackground(wcd);
        View wg = new View(this); wg.setBackground(icon(1, 0xFFFFFFFF));
        wc.addView(wg, new FrameLayout.LayoutParams((int) dp(16), (int) dp(14), Gravity.CENTER));
        FrameLayout.LayoutParams wcl = new FrameLayout.LayoutParams((int) dp(28), (int) dp(28), Gravity.CENTER_VERTICAL | Gravity.START);
        wcl.leftMargin = (int) dp(8); wifi.addView(wc, wcl);
        wifiSub = new TextView(this);
        wifi.addView(twoLine("Wi‑Fi", wifiSub), textLp());
        wifi.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            play(sClick);
            try { startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) {}
        }});
        place(wifi, P + T + G, top, T, H);
        // Do Not Disturb
        FrameLayout dnd = tile(T, H);
        FrameLayout dc = new FrameLayout(this);
        dndDot = new GradientDrawable(); dndDot.setShape(GradientDrawable.OVAL); dc.setBackground(dndDot);
        final View dg = new View(this); dg.setBackground(icon(2, ccFg));
        dc.addView(dg, new FrameLayout.LayoutParams((int) dp(14), (int) dp(14), Gravity.CENTER));
        FrameLayout.LayoutParams dcl = new FrameLayout.LayoutParams((int) dp(28), (int) dp(28), Gravity.CENTER_VERTICAL | Gravity.START);
        dcl.leftMargin = (int) dp(8); dnd.addView(dc, dcl);
        dndSub = new TextView(this);
        dnd.addView(twoLine("Do Not Disturb", dndSub), textLp());
        dnd.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { play(sClick); toggleDnd(); }});
        place(dnd, P + T + G, top + H + G, T, H);
        dnd.setTag(dg);
        // D-pad: power <-> right column
        power.setId(View.generateViewId()); wifi.setId(View.generateViewId()); dnd.setId(View.generateViewId());
        power.setNextFocusRightId(wifi.getId()); wifi.setNextFocusLeftId(power.getId()); dnd.setNextFocusLeftId(power.getId());
        power.setNextFocusUpId(power.getId()); power.setNextFocusDownId(power.getId());
        wifi.setNextFocusUpId(wifi.getId()); wifi.setNextFocusRightId(wifi.getId());
        dnd.setNextFocusDownId(dnd.getId()); dnd.setNextFocusRightId(dnd.getId());
        ccFirst = power;
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams((int) W, (int) (top + T + P), Gravity.TOP | Gravity.END);
        cardLp.setMargins(0, (int) dp(24), (int) dp(28), 0);
        cc.addView(ccCard, cardLp);
        ccCard.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int rr, int b, int ol, int ot, int orr, int ob) { placeGlass(ccGlass, l, t); }});
        root.addView(cc, new FrameLayout.LayoutParams(-1, -1));
        refreshCc();
    }

    private FrameLayout tile(float w, float h) {
        final FrameLayout t = new FrameLayout(this);
        final GradientDrawable bg = new GradientDrawable(); bg.setCornerRadius(dp(16)); bg.setColor(tileRest);
        t.setBackground(bg);
        t.setFocusable(true);
        t.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View v, boolean f) {
            if (f) play(sNav);
            bg.setColor(f ? tileFocus : tileRest);
            v.animate().scaleX(f ? 1.05f : 1f).scaleY(f ? 1.05f : 1f).setInterpolator(SOFT).setDuration(realMs(140)).start();
        }});
        return t;
    }
    private void place(View v, float x, float y, float w, float h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) w, (int) h, Gravity.TOP | Gravity.START);
        lp.setMargins((int) x, (int) y, 0, 0); ccCard.addView(v, lp);
    }
    private TextView label(String s, int color, float sp) {
        TextView t = new TextView(this); t.setText(s); t.setTextColor(color); t.setTextSize(sp);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END); return t;
    }
    private LinearLayout twoLine(String title, TextView sub) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        l.addView(label(title, ccFg, 10.5f));
        sub.setTextColor(ccSub); sub.setTextSize(9.5f); sub.setSingleLine(true); sub.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(sub); return l;
    }
    private FrameLayout.LayoutParams textLp() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL);
        lp.setMargins((int) dp(42), 0, (int) dp(6), 0); return lp;
    }

    private void refreshCc() {
        if (wifiSub == null) return;
        String ssid = null; boolean on = false, conn = false, eth = false;
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            on = wm.isWifiEnabled();
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            conn = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI);
            eth = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET);
            String s = wm.getConnectionInfo().getSSID();
            if (s != null && !s.contains("unknown ssid")) ssid = s.replace("\"", "");
        } catch (Exception e) {}
        wifiSub.setText(eth ? "Ethernet" : !on ? "Off" : conn ? (ssid != null ? ssid : "Connected") : "Not Connected");
        boolean d = dndOn();
        dndSub.setText(d ? "On" : "Off");
        dndDot.setColor(d ? 0xFF5E5CE6 : (isDark() ? 0x33FFFFFF : 0x1F000000));
        View dg = (View) ((View) dndSub.getParent().getParent()).getTag();
        if (dg != null) { dg.setBackground(icon(2, d ? 0xFFFFFFFF : ccFg)); }
    }
    private boolean dndOn() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        return nm.getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL;
    }
    private void toggleDnd() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (!nm.isNotificationPolicyAccessGranted()) {
            try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); } catch (Exception e) {}
            return;
        }
        nm.setInterruptionFilter(dndOn() ? NotificationManager.INTERRUPTION_FILTER_ALL : NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        refreshCc();
    }
    private void powerOff() {
        if (Power.inst != null) {
            toggleControlCenter();
            cc.postDelayed(new Runnable() { public void run() { Power.sleep(); }}, realMs(200));
            return;
        }
        // service not switched on yet: open Accessibility settings so "Home Power Off" can be enabled
        try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception e) {}
    }

    // 0 power, 1 wifi, 2 moon, 3 toggles
    private Drawable icon(final int kind, final int color) {
        final Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
        return new Drawable() {
            @Override public void draw(Canvas c) {
                Rect b = getBounds(); float w = b.width(), h = b.height(), cx = b.exactCenterX(), cy = b.exactCenterY();
                gp.setColor(color); gp.setStrokeCap(Paint.Cap.ROUND); gp.setStyle(Paint.Style.STROKE);
                if (kind == 0) {
                    gp.setStrokeWidth(w * 0.11f); float r = w * 0.36f;
                    c.drawArc(new RectF(cx - r, cy - r + h * 0.04f, cx + r, cy + r + h * 0.04f), -60, 300, false, gp);
                    c.drawLine(cx, b.top + h * 0.06f, cx, cy, gp);
                } else if (kind == 1) {
                    gp.setStrokeWidth(w * 0.12f); float by = b.bottom - h * 0.1f;
                    for (int i = 1; i <= 2; i++) { float r = w * (0.2f + 0.24f * i);
                        c.drawArc(new RectF(cx - r, by - r, cx + r, by + r), -135, 90, false, gp); }
                    gp.setStyle(Paint.Style.FILL); c.drawCircle(cx, by - h * 0.06f, w * 0.1f, gp);
                } else if (kind == 2) {
                    gp.setStyle(Paint.Style.FILL);
                    Path p = new Path(); p.addCircle(cx, cy, w * 0.45f, Path.Direction.CW);
                    Path q = new Path(); q.addCircle(cx + w * 0.26f, cy - h * 0.22f, w * 0.38f, Path.Direction.CW);
                    p.op(q, Path.Op.DIFFERENCE); c.drawPath(p, gp);
                } else {
                    gp.setStrokeWidth(dp(1.5f)); float ph = h * 0.4f;
                    c.drawRoundRect(new RectF(b.left + 1, b.top + 1, b.right - 1, b.top + 1 + ph), ph / 2, ph / 2, gp);
                    c.drawRoundRect(new RectF(b.left + 1, b.bottom - 1 - ph, b.right - 1, b.bottom - 1), ph / 2, ph / 2, gp);
                    gp.setStyle(Paint.Style.FILL);
                    c.drawCircle(b.left + 1 + ph / 2, b.top + 1 + ph / 2, ph * 0.3f, gp);
                    c.drawCircle(b.right - 1 - ph / 2, b.bottom - 1 - ph / 2, ph * 0.3f, gp);
                }
            }
            @Override public void setAlpha(int al) {}
            @Override public void setColorFilter(ColorFilter cf) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private View avatarView(float size) {
        ImageView av = new ImageView(this);
        av.setScaleType(ImageView.ScaleType.CENTER_CROP);
        av.setImageBitmap(asset("avatar.jpg"));
        av.setOutlineProvider(new ViewOutlineProvider() { public void getOutline(View v, Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }});
        av.setClipToOutline(true);
        return av;
    }

    // One profile bubble: circle + name, with a check (active) or + badge. Focus lifts it.
    private View profile(final String name, String kind, float D, boolean active) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setClipChildren(false);
        final FrameLayout bub = new FrameLayout(this);
        bub.setClipChildren(false);
        View face;
        if (kind.equals("me")) face = avatarView(D);
        else {
            TextView tv = new TextView(this);
            tv.setGravity(Gravity.CENTER);
            tv.setTextColor(Color.WHITE);
            GradientDrawable o = new GradientDrawable(); o.setShape(GradientDrawable.OVAL);
            if (kind.equals("pop")) { tv.setText("\uD83C\uDF7F"); tv.setTextSize(36); o.setColor(0xFFF5CF3D); }
            else if (kind.equals("+")) { tv.setText("+"); tv.setTextSize(40); tv.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL)); o.setColor(0x33FFFFFF); o.setStroke((int) dp(1), 0x40FFFFFF); }
            else { tv.setText(kind); tv.setTextSize(30); tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); o.setColor(kind.equals("GU") ? 0xFF8E8E93 : kind.equals("FA") ? 0xFF5E5CE6 : 0xFFFF6482); }
            tv.setBackground(o);
            face = tv;
        }
        face.setElevation(0);   // no shadows: Mali GPU pays a lot for them
        bub.addView(face, new FrameLayout.LayoutParams((int) D, (int) D));
        if (!kind.equals("+")) {
            TextView badge = new TextView(this);
            badge.setGravity(Gravity.CENTER);
            badge.setTextColor(Color.WHITE); badge.setTextSize(14);
            badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            GradientDrawable bg = new GradientDrawable(); bg.setShape(GradientDrawable.OVAL);
            badge.setBackground(bg);
            badge.setElevation(0);   // no shadows: Mali GPU pays a lot for them
            styleBadge(badge, active);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams((int) dp(24), (int) dp(24), Gravity.TOP | Gravity.END);
            blp.setMargins(0, (int) dp(2), (int) dp(2), 0);
            bub.addView(badge, blp);
            ccChecks.add(badge);
        }
        bub.setFocusable(true);
        final TextView label = new TextView(this);
        label.setText(name); label.setTextColor(0xCCFFFFFF); label.setTextSize(13);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        bub.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View v, boolean f) {
            if (f) play(sNav);
            v.animate().scaleX(f ? 1.1f : 1f).scaleY(f ? 1.1f : 1f).translationZ(f ? dp(16) : 0)
                .setInterpolator(f ? new OvershootInterpolator(1.4f) : new DecelerateInterpolator()).setDuration(f ? 300 : 200).start();
            label.animate().alpha(f ? 1f : 0.8f).translationY(f ? dp(4) : 0).setDuration(realMs(200)).start();
        }});
        final View badgeRef = bub.getChildCount() > 1 ? bub.getChildAt(1) : null;
        bub.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            play(sClick);
            if (badgeRef == null) return;            // Add Profile: just a placeholder
            for (View b : ccChecks) styleBadge((TextView) b, b == badgeRef);   // switch profile (cosmetic)
        }});
        cell.addView(bub, new LinearLayout.LayoutParams((int) D, (int) D));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = (int) dp(4);
        cell.addView(label, lp);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams((int) (dp(272) / 2), -2);
        cell.setLayoutParams(cl);
        return cell;
    }

    private void styleBadge(TextView b, boolean active) {
        b.setText(active ? "\u2713" : "+");
        ((GradientDrawable) b.getBackground()).setColor(active ? 0xFF34C759 : 0x66787880);
    }

    // Status glyphs: 0 waveform, 1 home, 2 toggles
    private Drawable glyph(final int kind) {
        final Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
        return new Drawable() {
            @Override public void draw(Canvas c) {
                Rect b = getBounds(); float w = b.width(), hh = b.height(), cx = b.exactCenterX(), cy = b.exactCenterY();
                gp.setColor(0xE6FFFFFF); gp.setStrokeCap(Paint.Cap.ROUND); gp.setStrokeJoin(Paint.Join.ROUND);
                gp.setStyle(Paint.Style.STROKE); gp.setStrokeWidth(dp(1.6f));
                if (kind == 0) {
                    float[] hs = {0.35f, 0.6f, 0.85f, 1f, 0.85f, 0.6f, 0.35f}; float x = b.left + dp(1);
                    for (float f : hs) { c.drawLine(x, cy - hh * f / 2.4f, x, cy + hh * f / 2.4f, gp); x += dp(3); }
                } else if (kind == 1) {
                    Path p = new Path();
                    p.moveTo(b.left + w * 0.1f, cy - hh * 0.02f); p.lineTo(cx, b.top + hh * 0.08f); p.lineTo(b.right - w * 0.1f, cy - hh * 0.02f);
                    p.moveTo(b.left + w * 0.22f, cy - hh * 0.12f); p.lineTo(b.left + w * 0.22f, b.bottom - hh * 0.06f);
                    p.lineTo(b.right - w * 0.22f, b.bottom - hh * 0.06f); p.lineTo(b.right - w * 0.22f, cy - hh * 0.12f);
                    c.drawPath(p, gp);
                    c.drawRoundRect(new RectF(cx - w * 0.1f, cy + hh * 0.12f, cx + w * 0.1f, b.bottom - hh * 0.06f), dp(1), dp(1), gp);
                } else {
                    float ph = hh * 0.36f;
                    c.drawRoundRect(new RectF(b.left + dp(1), b.top + dp(1), b.right - dp(1), b.top + dp(1) + ph), ph / 2, ph / 2, gp);
                    c.drawRoundRect(new RectF(b.left + dp(1), b.bottom - dp(1) - ph, b.right - dp(1), b.bottom - dp(1)), ph / 2, ph / 2, gp);
                    gp.setStyle(Paint.Style.FILL);
                    c.drawCircle(b.left + dp(1) + ph / 2, b.top + dp(1) + ph / 2, ph * 0.32f, gp);
                    c.drawCircle(b.right - dp(1) - ph / 2, b.bottom - dp(1) - ph / 2, ph * 0.32f, gp);
                }
            }
            @Override public void setAlpha(int al) {}
            @Override public void setColorFilter(ColorFilter cf) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private float ccPrevBlur;
    private void toggleControlCenter() {
        boolean open = cc.getVisibility() != View.VISIBLE;
        if (open) {
            ccReturn = getCurrentFocus();
            grid.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            refreshCc();
            cc.setVisibility(View.VISIBLE);
            cc.setAlpha(0f);
            ccCard.setPivotX(ccCard.getWidth()); ccCard.setPivotY(0);
            ccCard.setScaleX(0.96f); ccCard.setScaleY(0.96f);
            cc.animate().alpha(1f).setInterpolator(SOFT).setDuration(realMs(120)).start();
            ccCard.animate().scaleX(1f).scaleY(1f).setInterpolator(SOFT).setDuration(realMs(160)).start();
            ccPill.animate().alpha(0f).setDuration(realMs(100)).start();
            ccPrevBlur = blurAmt;
            if (blurAmt < 0.3f) setBackdropBlur(0.3f, 160);   // just a little blur, background stays
            ccFirst.requestFocus();
            play(sClick);
        } else {
            cc.animate().alpha(0f).setInterpolator(SOFT).setDuration(realMs(110)).withEndAction(new Runnable() { public void run() {
                cc.setVisibility(View.GONE);
            }}).start();
            grid.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            if (ccReturn != null) ccReturn.requestFocus();
            else ((ViewGroup) dockRow.getChildAt(lastDock)).getChildAt(0).requestFocus();
            if (gridRow == 0) ccPill.animate().alpha(1f).setDuration(realMs(140)).start();
            setBackdropBlur(ccPrevBlur, 160);
        }
    }

    // Row 1 peeks 10dp under the dock (as on the real box); rows are 130dp apart.
    private float rowTop(int row) { return dp(530 + (row - 1) * 130); }

    private void scrollToRow(int row) {
        if (row == gridRow) return;
        gridRow = row;
        float ty = row == 0 ? 0 : dp(28) - dp(396);   // dock settles 28dp from the top, as on tvOS   // scroll once; deeper rows don't push the dock further up
        grid.animate().translationY(ty).setDuration(realMs(420)).setInterpolator(new DecelerateInterpolator(2f))
            .setUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator va) {
                placeGlass(glassImg, dp(18), dp(396) + grid.getTranslationY());   // keep looking through to the banner
            }}).start();
        setBackdropBlur(row == 0 ? 0f : 1f);
        // more air between dock and rows while browsing (photo: ~35dp), but keep the peek on Home
        for (View rv : gridRows) rv.animate().translationY(row == 0 ? 0 : dp(14)).setDuration(realMs(420))
            .setInterpolator(new DecelerateInterpolator(2f)).start();
        nfShelf.animate().alpha(row == 0 && focusIndex >= 0 && apps.get(focusIndex).name.equals("Netflix") ? 1f : 0f).setDuration(realMs(300)).start();
        ((View) clock.getParent().getParent()).animate().alpha(row == 0 ? 1f : 0f).setDuration(realMs(250)).start();   // no clock while browsing apps
    }

    // Blur + dim the banner when browsing the grid, like tvOS.
    private void setBackdropBlur(float to) { setBackdropBlur(to, 380); }
    private void setBackdropBlur(float to, int ms) {
        if (blurAnim != null) blurAnim.cancel();
        blurAnim = ValueAnimator.ofFloat(blurAmt, to);
        blurAnim.setDuration(realMs(ms));
        blurAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator va) {
            blurAmt = (Float) va.getAnimatedValue();
            dimView.setAlpha(blurAmt);
            if (Build.VERSION.SDK_INT >= 31) {
                RenderEffect fx = blurAmt < 0.02f ? null : RenderEffect.createBlurEffect(dp(20) * blurAmt, dp(20) * blurAmt, Shader.TileMode.CLAMP);
                heroA.setRenderEffect(fx); heroB.setRenderEffect(fx);
            }
        }});
        blurAnim.start();
    }

    private Bitmap asset(String name) {
        try { InputStream in = getAssets().open(name); Bitmap b = BitmapFactory.decodeStream(in); in.close(); return b; }
        catch (IOException e) { return null; }
    }

    private FrameLayout shelfCard(View child) {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(0xFF3A3A3C);
        f.setOutlineProvider(new ViewOutlineProvider() { public void getOutline(View v, Outline o) {
            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(12));
        }});
        f.setClipToOutline(true);
        f.setElevation(0);   // no shadows: Mali GPU pays a lot for them
        f.addView(child, new FrameLayout.LayoutParams(-1, -1));
        return f;
    }

    private FrameLayout.LayoutParams cardLp(float x) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) dp(870), (int) dp(280), Gravity.TOP | Gravity.START);
        lp.setMargins((int) dp(x), (int) dp(45), 0, 0);
        return lp;
    }

    private ImageView hero() {
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        return v;
    }

    private void app(String n, String pkg, Intent explicit, int tileBg, int c1, int c2, String[] feeds) {
        App a = new App(); a.name = n; a.pkg = pkg; a.tileBg = tileBg; a.c1 = c1; a.c2 = c2; a.feeds = feeds;
        a.intent = explicit != null ? explicit : pkg != null ? launch(pkg) : null;
        apps.add(a);
    }

    private Intent launch(String pkg) {
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        return i != null ? i : pm.getLaunchIntentForPackage(pkg);
    }

    // ---------- posters ----------

    private void loadPosters() {
        final File cache = new File(getCacheDir(), "posters");
        cache.mkdirs();
        for (final App a : apps) {
            if (a.feeds.length == 0) continue;
            new Thread(new Runnable() { public void run() {
                List<String[]> items = new ArrayList<>();
                for (String ch : a.feeds) items.addAll(feed(ch, 4));
                // Interleave channels so the carousel mixes them.
                Collections.sort(items, new Comparator<String[]>() { public int compare(String[] x, String[] y) { return x[2].compareTo(y[2]); }});
                for (String[] it : items) {
                    Bitmap bm = thumb(it[0], cache);
                    if (bm == null) continue;
                    Poster p = new Poster(); p.title = it[1]; p.image = bm;
                    a.posters.add(p);
                    if (a.posters.size() == 1) h.post(new Runnable() { public void run() {
                        if (focusIndex >= 0 && apps.get(focusIndex) == a) showHero(a, true);
                    }});
                    if (a.posters.size() >= 6) break;
                }
            }}).start();
        }
    }

    private List<String[]> feed(String channel, int max) {
        List<String[]> out = new ArrayList<>();
        try {
            String xml = get("https://www.youtube.com/feeds/videos.xml?channel_id=" + channel);
            Matcher m = Pattern.compile("<entry>.*?<yt:videoId>([^<]+)</yt:videoId>.*?<title>([^<]*)</title>\\s*<link rel=\"alternate\" href=\"([^\"]+)\"", Pattern.DOTALL).matcher(xml);
            int n = 0;
            while (m.find() && n < max) {
                if (m.group(3).contains("/shorts/")) continue;   // vertical videos look bad as a backdrop
                String tt = Html.fromHtml(m.group(2)).toString().split(" \\| ")[0].trim();
                out.add(new String[]{m.group(1), tt, n + ":" + channel});
                n++;
            }
        } catch (Exception ignored) {}
        return out;
    }

    private Bitmap thumb(String id, File cache) {
        File f = new File(cache, id + ".jpg");
        try {
            if (!f.exists() || System.currentTimeMillis() - f.lastModified() > 6 * 3600_000L) {
                byte[] data = null;
                for (String q : new String[]{"maxresdefault", "sddefault", "hqdefault"}) {
                    try { data = bytes("https://i.ytimg.com/vi/" + id + "/" + q + ".jpg"); if (data.length > 5000) break; } catch (Exception ignored) {}
                }
                if (data == null) return null;
                FileOutputStream o = new FileOutputStream(f); o.write(data); o.close();
            }
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), opt);
            opt.inSampleSize = opt.outWidth > 1400 ? 2 : 1;   // ~960x540 keeps memory low
            opt.inJustDecodeBounds = false;
            opt.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(f.getPath(), opt);
        } catch (Exception e) { return null; }
    }

    private static String get(String url) throws IOException { return new String(bytes(url), "UTF-8"); }

    private static byte[] bytes(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000); c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 12) HomeLauncher");
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            return bo.toByteArray();
        } finally { c.disconnect(); }
    }

    // ---------- hero ----------

    private Drawable fallbackArt(App a) {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a.c1, a.c2, 0xFF000000});
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[]{(a.c1 & 0x00FFFFFF) | 0xCC000000, 0x00000000});
        glow.setGradientRadius(dp(700));
        glow.setGradientCenter(0.7f, 0.35f);
        return new LayerDrawable(new Drawable[]{base, glow});
    }

    private void showHero(App a, boolean animateTitle) {
        Poster p = a.posters.isEmpty() ? null : a.posters.get(a.posterIndex % a.posters.size());
        final ImageView in = heroFront ? heroB : heroA;
        final ImageView out = heroFront ? heroA : heroB;
        heroFront = !heroFront;
        boolean nf = a.name.equals("Netflix") && p != null;
        if (p != null && p.blur == null) p.blur = tinyBlur(p.image);
        if (nf) {
            in.setImageBitmap(nfBackdrop());   // plain light/dark backdrop, follows the system theme
            int n0 = a.posters.size();
            setNfCard(nfCard1, p.image);
            setNfCard(nfCard2, a.posters.get((a.posterIndex + 1) % n0).image);
        } else if (p != null) in.setImageBitmap(p.image); else in.setImageDrawable(fallbackArt(a));
        nfShelf.animate().alpha(nf && gridRow == 0 ? 1f : 0f).setDuration(realMs(400)).setInterpolator(SOFT).start();
        if (nf) glassBmp = nfBackdrop();
        else if (p != null) { if (p.blur == null) p.blur = tinyBlur(p.image); glassBmp = p.blur; }
        else {
            if (a.fallbackBlur == null) {
                a.fallbackBlur = Bitmap.createBitmap(120, 68, Bitmap.Config.ARGB_8888);
                Drawable fa = fallbackArt(a); fa.setBounds(0, 0, 120, 68); fa.draw(new Canvas(a.fallbackBlur));
            }
            glassBmp = a.fallbackBlur;
        }
        glassImg.setImageBitmap(glassBmp); pillGlass.setImageBitmap(glassBmp); ccGlass.setImageBitmap(glassBmp);
        placeGlass(glassImg, dp(18), dp(396) + grid.getTranslationY());
        placeGlass(pillGlass, ccPill.getLeft(), ccPill.getTop());
        placeGlass(ccGlass, ccCard.getLeft(), ccCard.getTop());
        int n = a.posters.size();
        if (n > 1) {
            peekL.setImageBitmap(a.posters.get((a.posterIndex + n - 1) % n).image);
            peekR.setImageBitmap(a.posters.get((a.posterIndex + 1) % n).image);
        } else { peekL.setImageDrawable(fallbackArt(a)); peekR.setImageDrawable(fallbackArt(a)); }
        in.animate().cancel();
        in.setAlpha(0f);
        in.setScaleX(1.08f); in.setScaleY(1.08f);
        in.animate().alpha(1f).setDuration(realMs(650)).setInterpolator(SOFT).start();
        ObjectAnimator kb = ObjectAnimator.ofPropertyValuesHolder(in,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f), PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f));
        kb.setDuration(realMs(9000)); kb.setInterpolator(new DecelerateInterpolator(3f)); kb.start();
        out.animate().cancel();
        out.animate().alpha(0f).setDuration(realMs(650)).setInterpolator(SOFT).start();

        final String k = p != null ? a.name : "";
        final String t = p != null ? p.title : a.name;
        if (!t.contentEquals(title.getText())) {
            title.animate().cancel();
            title.animate().alpha(0f).setDuration(realMs(140)).withEndAction(new Runnable() { public void run() {
                kicker.setText(k);
                title.setText(t);
                title.setTranslationX(dp(-14));
                title.animate().alpha(1f).translationX(0).setDuration(realMs(380)).setInterpolator(new DecelerateInterpolator()).start();
            }}).start();
        }
    }

    // ---------- tiles (tvOS-style layered icons) ----------
    // Each icon is three layers: background, floating logo, and a specular highlight.
    // While focused, the tile tilts; the logo moves more than the background (parallax)
    // and the highlight slides the opposite way, so the logo looks like it hovers.

    private View tile(final int index) {
        final App a = apps.get(index);
        final float r = dp(11);   // tvOS: ~14% of tile height

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setClipChildren(false); cell.setClipToPadding(false);

        final FrameLayout t = new FrameLayout(this);
        GradientDrawable bg;
        if (a.name.equals("Settings")) bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFE9EBEF, 0xFFA7ADB6});
        else if (a.name.equals("Spotify")) bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF141414, 0xFF000000});
        else if (a.name.equals("Play Store")) bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF1DC1FB, 0xFF1170EE});
        else bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFFFFF, 0xFFF1F1F1});
        bg.setCornerRadius(r);
        Bitmap kit = asset("tile_" + a.name.toLowerCase(Locale.ROOT).replace(" ", "") + ".png");
        if (kit != null && (a.name.equals("TV") || a.name.equals("Fitness"))) kit = deepenBlack(kit);
        if (kit != null) t.setBackground(new BitmapDrawable(getResources(), kit));
        else t.setBackground(bg);
        t.setOutlineProvider(new ViewOutlineProvider() { public void getOutline(View v, Outline o) {
            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
        }});
        t.setClipToOutline(true);
        t.setElevation(0);   // no shadows: Mali GPU pays a lot for them
        t.setCameraDistance(dp(2000));

        // Floating logo layer, with its own soft shadow.
        View logo;
        Bitmap art = a.name.equals("Spotify") ? asset("logo_spotify.png") : kit != null || !a.name.equals("YouTube") ? null : cleanLogo("logo_" + a.name.toLowerCase(Locale.ROOT) + ".webp");
        if (art != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(art);
            iv.setElevation(0);   // no shadows: Mali GPU pays a lot for them
            int pad = (int) dp(a.name.equals("Spotify") ? 15 : 8);
            iv.setPadding(pad, pad, pad, pad);
            logo = iv;
        } else if (kit != null) {
            logo = new View(this);
        } else {
            logo = new View(this);
            logo.setLayerType(View.LAYER_TYPE_SOFTWARE, null);  // needed for Paint shadow
            logo.setBackground(logoFor(a.name));
        }
        t.addView(logo, new FrameLayout.LayoutParams(-1, -1));

        // Specular highlight: a big soft white disc that slides across while focused.
        View spec = new View(this);
        GradientDrawable sg = new GradientDrawable();
        sg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        sg.setColors(new int[]{0x00FFFFFF, 0x00FFFFFF});   // no highlight: it greyed out dark tiles
        sg.setGradientRadius(dp(120));
        spec.setBackground(sg);
        spec.setAlpha(0f);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams((int) dp(240), (int) dp(240), Gravity.CENTER);
        t.addView(spec, slp);

        t.setTag(new View[]{logo, spec});
        while (tiles.size() <= index) tiles.add(null);
        tiles.set(index, t);
        t.setFocusable(true); t.setFocusableInTouchMode(true);

        final TextView name = new TextView(this);
        name.setText(a.name);
        name.setTextColor(0xF2FFFFFF);
        name.setTextSize(14);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setShadowLayer(dp(6), 0, dp(1), 0x99000000);
        name.setAlpha(0f);

        t.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View v, boolean f) {
            if (f) { if (soundsReady) play(sNav); soundsReady = true; focus(index, v, name); } else blur(v, name);
        }});
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { open(a, v); }});

        cell.addView(t, new LinearLayout.LayoutParams((int) dp(124), (int) dp(74)));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
        np.topMargin = (int) dp(12);
        name.setTextSize(12);
        if (index >= 6) { cell.addView(name, np); cell.setPadding(0, 0, 0, (int) dp(8)); name.setIncludeFontPadding(true); }
        

        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMargins((int) dp(12), 0, (int) dp(12), 0);
        cell.setLayoutParams(p);
        return cell;
    }

    // Loads a logo image and keeps only its coloured/dark ink: light greys and whites
    // (including a baked-in checkerboard) become transparent, then it's cropped tight.
    private Bitmap cleanLogo(String asset) {
        try {
            InputStream in = getAssets().open(asset);
            Bitmap src = BitmapFactory.decodeStream(in); in.close();
            if (src == null) return null;
            int w = src.getWidth(), hgt = src.getHeight();
            int[] px = new int[w * hgt];
            src.getPixels(px, 0, w, 0, 0, w, hgt);
            int minX = w, minY = hgt, maxX = -1, maxY = -1;
            for (int y = 0; y < hgt; y++) for (int x = 0; x < w; x++) {
                int c = px[y * w + x];
                if (((c >>> 24) & 255) < 128) { px[y * w + x] = 0; continue; }   // already transparent
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
                boolean background = (mx - mn) < 40 && mn > 150;   // white or light grey
                if (background) { px[y * w + x] = 0; continue; }
                if ((mx - mn) < 40 && mn > 110) {                    // soft anti-aliased edge
                    px[y * w + x] = (c & 0x00FFFFFF) | ((255 - (mn - 110) * 6) << 24);
                }
                boolean ink = (mx - mn) > 80 || mx < 110;   // only real logo pixels set the crop
                if (ink) {
                    if (x < minX) minX = x; if (x > maxX) maxX = x;
                    if (y < minY) minY = y; if (y > maxY) maxY = y;
                }
            }
            if (maxX < 0) return null;
            Bitmap out = Bitmap.createBitmap(px, w, hgt, Bitmap.Config.ARGB_8888);
            Bitmap crop = Bitmap.createBitmap(out, minX, minY, maxX - minX + 1, maxY - minY + 1);
            if (crop.getWidth() > 600) crop = Bitmap.createScaledBitmap(crop, 600, crop.getHeight() * 600 / crop.getWidth(), true);
            return crop;
        } catch (Exception e) { return null; }
    }

    // Logos drawn in code so they stay sharp at any size and can float as their own layer.
    private Drawable logoFor(final String app) {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        return new Drawable() {
            @Override public void draw(Canvas c) {
                Rect b = getBounds();
                float w = b.width(), hh = b.height(), cx = b.exactCenterX(), cy = b.exactCenterY();
                p.setShadowLayer(hh * 0.06f, 0, hh * 0.035f, 0x40000000);
                if (app.equals("YouTube")) {
                    // Red rounded play button + wordmark.
                    float bh = hh * 0.30f, bw = bh * 1.42f;
                    float total = bw + w * 0.04f + w * 0.40f;
                    float x0 = cx - total / 2f;
                    p.setColor(0xFFFF0033);
                    c.drawRoundRect(new RectF(x0, cy - bh / 2, x0 + bw, cy + bh / 2), bh * 0.28f, bh * 0.28f, p);
                    p.clearShadowLayer();
                    p.setColor(Color.WHITE);
                    float tx = x0 + bw * 0.40f, ts = bh * 0.40f;
                    path.reset();
                    path.moveTo(tx, cy - ts / 2); path.lineTo(tx + ts * 0.88f, cy); path.lineTo(tx, cy + ts / 2); path.close();
                    c.drawPath(path, p);
                    p.setShadowLayer(hh * 0.06f, 0, hh * 0.035f, 0x33000000);
                    p.setColor(0xFF0F0F0F);
                    p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
                    p.setTextSize(bh * 0.92f);
                    p.setLetterSpacing(-0.04f);
                    p.setTextAlign(Paint.Align.LEFT);
                    c.drawText("YouTube", x0 + bw + w * 0.035f, cy + bh * 0.32f, p);
                } else if (app.equals("Netflix")) {
                    p.setColor(0xFFE50914);
                    p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setLetterSpacing(0.02f);
                    p.setTextSize(hh * 0.36f);
                    p.setTextScaleX(0.92f);
                    c.drawText("NETFLIX", cx, cy + hh * 0.125f, p);
                } else if (app.equals("Spotify")) {
                    float R = hh * 0.30f;
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFF1ED760); c.drawCircle(cx, cy, R, p);
                    p.clearShadowLayer();
                    p.setColor(0xFF121212); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
                    c.save(); c.rotate(8, cx, cy);
                    float[] W = {0.20f, 0.155f, 0.12f}, RR = {1.10f, 0.92f, 0.76f}, SW = {64, 62, 60};
                    for (int i = 0; i < 3; i++) {
                        float ar = R * RR[i], top = cy - R * 0.40f + i * R * 0.29f;
                        p.setStrokeWidth(R * W[i]);
                        c.drawArc(new RectF(cx - ar, top, cx + ar, top + 2 * ar), 270 - SW[i] / 2, SW[i], false, p);
                    }
                    c.restore();
                    p.setStyle(Paint.Style.FILL);
                } else if (app.equals("Play Store")) {
                    // App Store-style glyph: white "A" of rounded strokes.
                    float s = hh * 0.52f;
                    p.setShadowLayer(hh * 0.04f, 0, hh * 0.02f, 0x33000000);
                    p.setColor(Color.WHITE); p.setStyle(Paint.Style.STROKE);
                    p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(s * 0.1f);
                    c.drawLine(cx + s * 0.08f, cy - s * 0.40f, cx - s * 0.26f, cy + s * 0.22f, p);
                    c.drawLine(cx - s * 0.08f, cy - s * 0.40f, cx + s * 0.32f, cy + s * 0.30f, p);
                    c.drawLine(cx - s * 0.40f, cy + s * 0.10f, cx + s * 0.20f, cy + s * 0.10f, p);
                    c.drawLine(cx - s * 0.34f, cy + s * 0.36f, cx - s * 0.30f, cy + s * 0.30f, p);
                    p.setStyle(Paint.Style.FILL);
                } else {
                    float R = hh * 0.28f;
                    p.setColor(0xFF4A505A);
                    for (int i = 0; i < 12; i++) {
                        c.save(); c.rotate(i * 30, cx, cy);
                        c.drawRoundRect(new RectF(cx - R * 0.12f, cy - R, cx + R * 0.12f, cy - R * 0.6f), R * 0.05f, R * 0.05f, p);
                        c.restore();
                    }
                    c.drawCircle(cx, cy, R * 0.72f, p);
                    p.clearShadowLayer();
                    p.setColor(0xFFD3D6DC); c.drawCircle(cx, cy, R * 0.48f, p);
                    p.setColor(0xFF4A505A); c.drawCircle(cx, cy, R * 0.2f, p);
                }
            }
            @Override public void setAlpha(int al) { p.setAlpha(al); }
            @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private void focus(int index, View v, TextView name) {
        App a = apps.get(index);
        float dir = index > lastIndex ? 1 : index < lastIndex ? -1 : 0;
        lastIndex = index;
        scrollToRow(index / 6);
        if (index >= 6) {
            name.animate().alpha(1f).setDuration(realMs(220)).start();
        } else lastDock = index;
        boolean heroApp = index < 6;
        if (heroApp) focusIndex = index;
        focusedTile = v;
        View[] layers = (View[]) v.getTag();
        focusedIcon = layers[0];
        focusedSpec = layers[1];
        floatStart = SystemClock.uptimeMillis();

        v.animate().cancel();
        v.animate().scaleX(1.15f).scaleY(1.15f).rotationY(0).translationZ(dp(14)).translationY(0)
            .setInterpolator(LIFT).setDuration(realMs(420)).withLayer().start();
        focusedSpec.animate().alpha(1f).setDuration(realMs(300)).start();




        if (heroApp) { showHero(a, true); h.removeCallbacks(rotate); h.postDelayed(rotate, 8000); }
    }

    private void blur(View v, TextView name) {
        if (v == focusedTile) { focusedTile = null; focusedIcon = null; focusedSpec = null; }
        name.animate().alpha(0f).translationY(0).setDuration(realMs(160)).start();
        View[] layers = (View[]) v.getTag();
        layers[0].animate().translationX(0).translationY(0).setDuration(realMs(220)).start();
        layers[1].animate().alpha(0f).setDuration(realMs(200)).start();

        v.animate().cancel();
        v.animate().scaleX(1f).scaleY(1f).rotationX(0).rotationY(0).translationZ(0).translationY(0)
            .setInterpolator(SOFT).setDuration(realMs(380)).withLayer().start();
    }

    // Real-time ms, independent of the TV's 0.25x animator scale.
    // Shrink to ~1/16 in steps; bilinear upscaling on draw turns it into a soft blur for free.
    private static Bitmap tinyBlur(Bitmap src) {
        Bitmap a = Bitmap.createScaledBitmap(src, 240, 135, true);
        Bitmap b = Bitmap.createScaledBitmap(a, 96, 54, true);
        Bitmap c = Bitmap.createScaledBitmap(b, 48, 27, true);
        Bitmap d = Bitmap.createScaledBitmap(c, 120, 68, true);   // re-expand once to smooth the steps
        a.recycle(); b.recycle(); c.recycle();
        return d;
    }

    // Kit's dark tiles use a grey gradient; tvOS shows them near-black. Darken only the neutral greys.
    private static Bitmap deepenBlack(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w * h]; src.getPixels(px, 0, w, 0, 0, w, h);
        for (int i = 0; i < px.length; i++) {
            int c = px[i], r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
            int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
            if (mx - mn < 18 && mx < 110) {
                float k = 0.3f;
                px[i] = (c & 0xFF000000) | ((int) (r * k) << 16) | ((int) (g * k) << 8) | (int) (b * k);
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    // Netflix top shelf, tvOS style: a heading and two large rounded cards over a blurred backdrop.
    private void buildNetflixShelf(FrameLayout root) {
        nfShelf = new FrameLayout(this);
        nfShelf.setAlpha(0f);
        TextView h = new TextView(this);
        h.setText("Popular on Netflix");
        h.setTextColor(isDark() ? 0x99FFFFFF : 0x8C000000); h.setTextSize(21);
        h.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        hp.setMargins((int) dp(37), (int) dp(55), 0, 0);
        nfShelf.addView(h, hp);
        nfCard1 = nfCard(nfShelf, 36); nfCard2 = nfCard(nfShelf, 501);
        root.addView(nfShelf, new FrameLayout.LayoutParams(-1, -1));
    }

    private ImageView nfCard(FrameLayout parent, float x) {
        ImageView c = new ImageView(this);
        c.setScaleType(ImageView.ScaleType.CENTER_CROP);
        c.setBackgroundColor(0xFF1C1C1E);
        c.setOutlineProvider(new ViewOutlineProvider() { public void getOutline(View v, Outline o) {
            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(10));
        }});
        c.setClipToOutline(true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) dp(434), (int) dp(244), Gravity.TOP | Gravity.START);
        lp.setMargins((int) dp(x), (int) dp(90), 0, 0);
        parent.addView(c, lp);
        return c;
    }

    private void setNfCard(ImageView c, Bitmap b) {
        if (c.getDrawable() instanceof BitmapDrawable && ((BitmapDrawable) c.getDrawable()).getBitmap() == b) return;
        c.setImageBitmap(b);
        c.setAlpha(0f);
        c.animate().alpha(1f).setDuration(realMs(500)).setInterpolator(SOFT).start();
    }

    private boolean isDark() {
        return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            != android.content.res.Configuration.UI_MODE_NIGHT_NO;
    }

    private Bitmap nfBack; private boolean nfBackDark;
    // Soft vertical gradient: light grey in light mode, near-black in dark mode (like tvOS).
    private Bitmap nfBackdrop() {
        boolean d = isDark();
        if (nfBack == null || nfBackDark != d) {
            nfBack = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(nfBack);
            Paint pt = new Paint();
            pt.setShader(new LinearGradient(0, 0, 0, 18, d ? 0xFF2C2C2E : 0xFFEDEDF2, d ? 0xFF161618 : 0xFFD9D9DF, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 32, 18, pt);
            nfBackDark = d;
        }
        return nfBack;
    }

    private Bitmap glassBmp;
    // Glass views are only as big as their container; a matrix maps the (tiny, blurred) banner
    // so it lines up with the real banner behind, as if seen through the glass.
    private void placeGlass(ImageView iv, float x, float y) {
        if (glassBmp == null) return;
        float W = rootView.getWidth(), H = rootView.getHeight();
        if (W == 0) { W = getResources().getDisplayMetrics().widthPixels; H = getResources().getDisplayMetrics().heightPixels; }
        float sc = Math.max(W / glassBmp.getWidth(), H / glassBmp.getHeight());
        Matrix m = new Matrix();
        m.setScale(sc, sc);
        m.postTranslate((W - glassBmp.getWidth() * sc) / 2f - x, (H - glassBmp.getHeight() * sc) / 2f - y);
        iv.setImageMatrix(m);
    }

    private float animScale = -1;
    private long realMs(long ms) {
        if (animScale < 0) animScale = Settings.Global.getFloat(getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        return animScale <= 0 ? ms : (long) (ms / animScale);
    }
    // Apple-like ease: quick start, long soft landing (close to a critically damped spring).
    private static final android.view.animation.PathInterpolator SOFT =
        new android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final android.view.animation.PathInterpolator LIFT =
        new android.view.animation.PathInterpolator(0.3f, 1.25f, 0.4f, 1f);   // tiny, gentle overshoot

    private Genie genie;

    private void genieOpen(final App a, View t) {
        // snapshot the tile with its rounded corners
        Bitmap b = Bitmap.createBitmap(Math.max(1, t.getWidth()), Math.max(1, t.getHeight()), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Path clip = new Path();
        clip.addRoundRect(new RectF(0, 0, b.getWidth(), b.getHeight()), dp(11), dp(11), Path.Direction.CW);
        c.clipPath(clip);
        float sx = t.getScaleX(), sy = t.getScaleY();
        // plain dark "window" grows out of the tile instead of a stretched, blurry icon
        c.drawColor(0xFF1C1C1E);
        int[] loc = new int[2]; t.getLocationOnScreen(loc);
        float w = t.getWidth() * sx, hgt = t.getHeight() * sy;
        RectF from = new RectF(loc[0], loc[1], loc[0] + w, loc[1] + hgt);
        if (genie == null) {
            genie = new Genie(this);
            genie.setElevation(dp(200));
            rootView.addView(genie, new FrameLayout.LayoutParams(-1, -1));
        }
        genie.setVisibility(View.VISIBLE);
        genie.start(b, from, new RectF(0, 0, rootView.getWidth(), rootView.getHeight()));
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(realMs(460));
        va.setInterpolator(new LinearInterpolator());
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator x) {
            genie.setProgress((Float) x.getAnimatedValue());
        }});
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                try {
                    startActivity(new Intent(a.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        ActivityOptions.makeCustomAnimation(Home.this, android.R.anim.fade_in, android.R.anim.fade_out).toBundle());
                } catch (Exception e) {
                    genie.setVisibility(View.GONE);
                    Toast.makeText(Home.this, "Can't open " + a.name, Toast.LENGTH_SHORT).show();
                }
            }});
        va.start();
    }

    private void open(final App a, final View v) {
        play(sClick);
        v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(realMs(90)).setInterpolator(new DecelerateInterpolator())
            .withEndAction(new Runnable() { public void run() {
                if (a.pkg == null && a.intent == null) return;   // placeholder icon
                if (a.intent == null) { Toast.makeText(Home.this, a.name + " isn't installed", Toast.LENGTH_SHORT).show(); return; }
                genieOpen(a, v);
            }}).start();
    }

    @Override protected void onResume() {
        super.onResume(); resumed = true;
        if (genie != null) genie.setVisibility(View.GONE);
        h.removeCallbacks(tick); tick.run();
        rootView.removeCallbacks(floater); rootView.postOnAnimation(floater);
        h.removeCallbacks(rotate); h.postDelayed(rotate, 8000);
        View f = getCurrentFocus();
        if (f != null) f.animate().scaleX(1.15f).scaleY(1.15f).setDuration(realMs(200)).start();
    }
    @Override protected void onPause() {
        super.onPause(); resumed = false; pausedAt = SystemClock.uptimeMillis();
        h.removeCallbacks(tick); rootView.removeCallbacks(floater); h.removeCallbacks(rotate);
    }
    // Up/Down move exactly one row of 6 (stock focus search skipped rows while the grid slid).
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int kc = e.getKeyCode();
        // hold Back (~0.5s) to open the Control Center; a quick tap still acts as Back
        if (kc == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) backHeld = false;
                else if (!backHeld && (e.isLongPress() || e.getEventTime() - e.getDownTime() > 450)) {
                    backHeld = true;
                    if (cc.getVisibility() != View.VISIBLE) toggleControlCenter();
                }
                return true;
            }
            if (e.getAction() == KeyEvent.ACTION_UP) {
                if (!backHeld && !e.isCanceled()) onBackPressed();
                backHeld = false;
                return true;
            }
        }
        if ((kc == KeyEvent.KEYCODE_DPAD_DOWN || kc == KeyEvent.KEYCODE_DPAD_UP) && focusedTile != null && cc.getVisibility() != View.VISIBLE) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                int i = tiles.indexOf(focusedTile), n = tiles.size(), t = -1;
                if (kc == KeyEvent.KEYCODE_DPAD_DOWN && (i / 6 + 1) * 6 < n) t = Math.min(i + 6, n - 1);
                if (kc == KeyEvent.KEYCODE_DPAD_UP && i >= 6) t = i - 6;
                if (t >= 0) tiles.get(t).requestFocus();
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);

    }

    @Override public void onBackPressed() {
        play(sBack);
        if (cc.getVisibility() == View.VISIBLE) { toggleControlCenter(); return; }
        if (gridRow > 0) ((ViewGroup) dockRow.getChildAt(lastDock)).getChildAt(0).requestFocus();
    }
    @Override protected void onDestroy() {
        super.onDestroy();
        if (sounds != null) sounds.release();
        if (bootPlayer != null) { bootPlayer.release(); bootPlayer = null; }
        try { unregisterReceiver(screenRx); } catch (Exception e) {}
    }
}
