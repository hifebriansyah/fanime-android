package id.situs.fanime;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

public class PlayerActivity extends Activity {
    private static class SkipSection {
        String type;
        int startMs;
        int endMs;
    }

    private int mediaId, idMal, currentEp;
    private int early; // the episode that is still being downloaded, or 0
    private String animeTitle;
    private ArrayList<Integer> downloadedEps;
    private VideoView videoView;
    private FrameLayout controlsOverlay;
    private LinearLayout actionWrap;
    private TextView titleTv, timeTv, speedBtn, jumpLeftTv, jumpRightTv;
    private SeekBar seekBar;
    private ImageView playPauseBtn, prevEpBtn, nextEpBtn;
    private FrameLayout root;
    private MediaPlayer mediaPlayer;
    private float playbackSpeed = 1.0f;
    private static final float[] SPEEDS = {1.0f, 1.25f, 1.5f, 2.0f, 0.75f};
    private int speedIdx = 0;
    private int videoW = 0, videoH = 0;
    private boolean fillScreen = false;
    private final List<SkipSection> skipSections = new ArrayList<>();
    private int countdownSec = 0;
    private boolean isDestroyed = false;
    private boolean seeking = false;
    private double partHere = 1; // of the playing episode, less than 1 while it is still being downloaded

    private final Runnable hideControlsTask = () -> {
        if (!isDestroyed && videoView.isPlaying() && controlsOverlay != null) {
            controlsOverlay.setVisibility(View.GONE);
        }
    };

    private final Runnable tickTask = new Runnable() {
        @Override
        public void run() {
            if (isDestroyed) return;
            updateProgressUI();
            updateSkipButtons();
            ApiClient.MAIN.postDelayed(this, 500);
        }
    };

    /** How much of an unfinished episode is on the server. Stops when the download is over. */
    private final Runnable partTask = new Runnable() {
        @Override
        public void run() {
            if (isDestroyed || partHere >= 1) return;
            int ep = currentEp;
            ApiClient.EXEC.execute(() -> {
                try {
                    JSONObject answer = ApiClient.getJson(PlayerActivity.this, "/api/downloads");
                    JSONObject j = answer.optJSONObject("active");
                    boolean ours = j != null && j.optInt("mediaId") == mediaId && j.optInt("episode") == ep && j.optLong("totalBytes") > 0;
                    final double now = ours ? Math.min(0.999, j.optDouble("downloadedBytes") / j.optLong("totalBytes")) : 1;
                    ApiClient.MAIN.post(() -> { if (currentEp == ep) partHere = now; });
                } catch (Exception ignored) {} // the next round asks again
            });
            ApiClient.MAIN.postDelayed(this, 2000);
        }
    };

    private final Runnable countdownTask = new Runnable() {
        @Override
        public void run() {
            if (isDestroyed || countdownSec <= 0) return;
            countdownSec--;
            if (countdownSec <= 0) {
                playEpisode(currentEp + 1);
            } else {
                showNextCountdownUI();
                ApiClient.MAIN.postDelayed(this, 1000);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);

        mediaId = getIntent().getIntExtra("id", 0);
        idMal = getIntent().getIntExtra("idMal", 0);
        animeTitle = getIntent().getStringExtra("title");
        currentEp = getIntent().getIntExtra("ep", 1);
        downloadedEps = getIntent().getIntegerArrayListExtra("downloadedEps");
        early = getIntent().getIntExtra("early", 0);
        if (downloadedEps == null) downloadedEps = new ArrayList<>();

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        videoView = new VideoView(this);
        root.addView(videoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER));

        // Double-tap (-5s / +5s) feedback labels
        jumpLeftTv = makeJumpPill("-5s");
        FrameLayout.LayoutParams jlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.START);
        jlp.setMargins(dp(48), 0, 0, 0);
        root.addView(jumpLeftTv, jlp);

        jumpRightTv = makeJumpPill("+5s");
        FrameLayout.LayoutParams jrp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.END);
        jrp.setMargins(0, 0, dp(48), 0);
        root.addView(jumpRightTv, jrp);

        // Controls overlay (title shows only when controls are visible)
        controlsOverlay = new FrameLayout(this);
        controlsOverlay.setBackgroundColor(Color.argb(115, 0, 0, 0));

        // Top bar: Close button + Title
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        ImageView closeBtn = new ImageView(this);
        closeBtn.setImageResource(R.drawable.ic_x);
        closeBtn.setColorFilter(Color.WHITE);
        int cp = dp(10);
        closeBtn.setPadding(cp, cp, cp, cp);
        GradientDrawable cBg = new GradientDrawable();
        cBg.setShape(GradientDrawable.OVAL);
        cBg.setColor(Color.argb(160, 16, 15, 18));
        closeBtn.setBackground(cBg);
        closeBtn.setOnClickListener(v -> finish());
        topBar.addView(closeBtn, new LinearLayout.LayoutParams(dp(42), dp(42)));

        titleTv = new TextView(this);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(15f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleTv.setPadding(dp(12), 0, dp(16), 0);
        topBar.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        tlp.setMargins(dp(18), dp(16), dp(18), 0);
        controlsOverlay.addView(topBar, tlp);

        // Center controls: Previous Ep | Play/Pause | Next Ep
        LinearLayout centerBar = new LinearLayout(this);
        centerBar.setOrientation(LinearLayout.HORIZONTAL);
        centerBar.setGravity(Gravity.CENTER);

        prevEpBtn = makeCircleIconBtn(R.drawable.ic_prev, 52, 13);
        prevEpBtn.setOnClickListener(v -> {
            if (hasPrevEp()) playEpisode(currentEp - 1);
            scheduleAutoHide();
        });
        centerBar.addView(prevEpBtn);

        playPauseBtn = makeCircleIconBtn(R.drawable.ic_pause, 62, 15);
        LinearLayout.LayoutParams pplp = (LinearLayout.LayoutParams) playPauseBtn.getLayoutParams();
        pplp.setMargins(dp(24), 0, dp(24), 0);
        playPauseBtn.setOnClickListener(v -> {
            if (videoView.isPlaying()) {
                videoView.pause();
                playPauseBtn.setImageResource(R.drawable.ic_play);
                ApiClient.MAIN.removeCallbacks(hideControlsTask);
            } else {
                videoView.start();
                playPauseBtn.setImageResource(R.drawable.ic_pause);
                scheduleAutoHide();
            }
        });
        centerBar.addView(playPauseBtn);

        nextEpBtn = makeCircleIconBtn(R.drawable.ic_next, 52, 13);
        nextEpBtn.setOnClickListener(v -> {
            if (hasNextEp()) playEpisode(currentEp + 1);
            scheduleAutoHide();
        });
        centerBar.addView(nextEpBtn);

        controlsOverlay.addView(centerBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // Bottom time + seekbar + speed
        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setPadding(dp(18), dp(10), dp(18), dp(16));

        timeTv = new TextView(this);
        timeTv.setText("00:00 / 00:00");
        timeTv.setTextColor(Color.WHITE);
        timeTv.setTextSize(12f);
        timeTv.setPadding(0, 0, dp(10), 0);
        bottomBar.addView(timeTv);

        seekBar = new SeekBar(this);
        seekBar.setProgressTintList(ColorStateList.valueOf(Color.parseColor("#0AA86D")));
        seekBar.setSecondaryProgressTintList(ColorStateList.valueOf(Color.WHITE)); // what is on the server
        seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.WHITE));
        seekBar.getThumb().setColorFilter(Color.parseColor("#0AA86D"), PorterDuff.Mode.SRC_IN);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) timeTv.setText(fmtTime(progress) + " / " + fmtTime(sb.getMax()));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {
                seeking = true;
                ApiClient.MAIN.removeCallbacks(hideControlsTask);
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                seeking = false;
                seekTo(sb.getProgress());
                scheduleAutoHide();
            }
        });
        bottomBar.addView(seekBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        speedBtn = new TextView(this);
        speedBtn.setText("1x");
        speedBtn.setTextColor(Color.WHITE);
        speedBtn.setTextSize(12f);
        speedBtn.setTypeface(Typeface.DEFAULT_BOLD);
        speedBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable sBg = new GradientDrawable();
        sBg.setColor(Color.argb(165, 16, 15, 18));
        sBg.setCornerRadius(dp(8));
        sBg.setStroke(dp(1), Color.argb(90, 255, 255, 255));
        speedBtn.setBackground(sBg);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(dp(10), 0, 0, 0);
        speedBtn.setOnClickListener(v -> {
            speedIdx = (speedIdx + 1) % SPEEDS.length;
            playbackSpeed = SPEEDS[speedIdx];
            speedBtn.setText(fmtSpeed(playbackSpeed));
            applyPlaybackSpeed();
            scheduleAutoHide();
        });
        bottomBar.addView(speedBtn, slp);

        controlsOverlay.addView(bottomBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        root.addView(controlsOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Skip Intro / Outro / Next Ep overlay
        actionWrap = new LinearLayout(this);
        actionWrap.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams ap = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        ap.setMargins(0, 0, dp(20), dp(64));
        root.addView(actionWrap, ap);

        // Gesture detector for single-tap toggle & YouTube double-tap -5s / +5s
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (controlsOverlay.getVisibility() == View.VISIBLE) {
                    controlsOverlay.setVisibility(View.GONE);
                    ApiClient.MAIN.removeCallbacks(hideControlsTask);
                } else {
                    controlsOverlay.setVisibility(View.VISIBLE);
                    scheduleAutoHide();
                }
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                int dur = videoView.getDuration();
                int pos = videoView.getCurrentPosition();
                if (dur <= 0) return true;
                if (e.getX() < root.getWidth() / 2f) {
                    seekTo(pos - 5000);
                    flashJump(jumpLeftTv);
                } else {
                    seekTo(pos + 5000);
                    flashJump(jumpRightTv);
                }
                updateProgressUI();
                return true;
            }
        });

        final ScaleGestureDetector sgd = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float sf = detector.getScaleFactor();
                if (sf > 1.12f && !fillScreen) {
                    applyFillMode(true);
                } else if (sf < 0.88f && fillScreen) {
                    applyFillMode(false);
                }
                return true;
            }
        });

        root.setOnTouchListener((v, ev) -> {
            sgd.onTouchEvent(ev);
            if (!sgd.isInProgress()) {
                gd.onTouchEvent(ev);
            }
            return true;
        });

        setContentView(root);
        ApiClient.applyFullscreen(this);
        playEpisode(currentEp);
    }

    private String fmtSpeed(float s) {
        if (s == 1.0f) return "1x";
        if (s == 2.0f) return "2x";
        return s + "x";
    }

    private void applyPlaybackSpeed() {
        if (mediaPlayer == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        try {
            boolean wasPlaying = videoView.isPlaying();
            PlaybackParams params = mediaPlayer.getPlaybackParams();
            params.setSpeed(playbackSpeed);
            mediaPlayer.setPlaybackParams(params);
            if (!wasPlaying) {
                videoView.pause();
            }
        } catch (Exception ignored) {}
    }

    private void flashJump(TextView tv) {
        tv.setVisibility(View.VISIBLE);
        tv.setAlpha(1f);
        tv.animate().alpha(0f).setDuration(600).withEndAction(() -> tv.setVisibility(View.GONE)).start();
    }

    private TextView makeJumpPill(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(16f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(180, 16, 15, 18));
        bg.setCornerRadius(dp(99));
        tv.setBackground(bg);
        tv.setVisibility(View.GONE);
        return tv;
    }

    private void applyFillMode(boolean fill) {
        fillScreen = fill;
        if (!fill) {
            videoView.animate().scaleX(1f).scaleY(1f).setDuration(180).start();
            return;
        }
        float rw = root.getWidth();
        float rh = root.getHeight();
        float vw = videoView.getWidth();
        float vh = videoView.getHeight();
        float scale = 1.25f;
        if (rw > 0 && rh > 0 && vw > 0 && vh > 0) {
            scale = Math.max(rw / vw, rh / vh);
            if (scale < 1.05f && videoW > 0 && videoH > 0) {
                float screenAspect = rw / rh;
                float videoAspect = (float) videoW / videoH;
                scale = screenAspect > videoAspect ? screenAspect / videoAspect : videoAspect / screenAspect;
            }
        }
        videoView.animate().scaleX(scale).scaleY(scale).setDuration(180).start();
    }

    private ImageView makeCircleIconBtn(int resId, int sizeDp, int padDp) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setColorFilter(Color.WHITE);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = dp(padDp);
        iv.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.argb(165, 16, 15, 18));
        bg.setStroke(dp(1), Color.argb(90, 255, 255, 255));
        iv.setBackground(bg);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    private void scheduleAutoHide() {
        ApiClient.MAIN.removeCallbacks(hideControlsTask);
        if (videoView.isPlaying()) {
            ApiClient.MAIN.postDelayed(hideControlsTask, 3000);
        }
    }

    private boolean hasPrevEp() {
        return downloadedEps.contains(currentEp - 1);
    }

    private boolean hasNextEp() {
        return downloadedEps.contains(currentEp + 1);
    }

    private void updateEpNavButtons() {
        prevEpBtn.setAlpha(hasPrevEp() ? 1f : 0.35f);
        prevEpBtn.setEnabled(hasPrevEp());
        nextEpBtn.setAlpha(hasNextEp() ? 1f : 0.35f);
        nextEpBtn.setEnabled(hasNextEp());
    }

    private void playEpisode(int ep) {
        countdownSec = 0;
        ApiClient.MAIN.removeCallbacks(countdownTask);
        currentEp = ep;
        if (titleTv != null) {
            titleTv.setText((animeTitle != null ? animeTitle : "") + " - Ep " + ep);
        }
        actionWrap.removeAllViews();
        skipSections.clear();
        updateEpNavButtons();
        playPauseBtn.setImageResource(R.drawable.ic_pause);
        controlsOverlay.setVisibility(View.VISIBLE);

        try {
            String encoded = URLEncoder.encode(animeTitle, "UTF-8");
            String url = ApiClient.getBaseUrl(this) + "/video/" + mediaId + "/" + ep + "?title=" + encoded;
            partHere = ep == early ? 0 : 1;
            ApiClient.MAIN.removeCallbacks(partTask);
            ApiClient.MAIN.post(partTask);
            videoView.setVideoURI(Uri.parse(url));
            videoView.setOnPreparedListener(mp -> {
                mediaPlayer = mp;
                videoW = mp.getVideoWidth();
                videoH = mp.getVideoHeight();
                if (fillScreen) applyFillMode(true);
                videoView.start();
                if (playbackSpeed != 1.0f) applyPlaybackSpeed();
                playPauseBtn.setImageResource(R.drawable.ic_pause);
                scheduleAutoHide();
            });
            videoView.setOnCompletionListener(mp -> {
                playPauseBtn.setImageResource(R.drawable.ic_play);
                if (hasNextEp()) {
                    countdownSec = 5;
                    showNextCountdownUI();
                    ApiClient.MAIN.postDelayed(countdownTask, 1000);
                }
            });
        } catch (Exception ignored) {}

        if (idMal > 0) {
            ApiClient.EXEC.execute(() -> {
                try {
                    JSONObject res = ApiClient.getJson(this, "/api/skip-times?malId=" + idMal + "&ep=" + ep);
                    JSONArray arr = res.optJSONArray("results");
                    List<SkipSection> list = new ArrayList<>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            JSONObject iv = o.optJSONObject("interval");
                            if (iv == null) continue;
                            SkipSection s = new SkipSection();
                            String t = o.optString("skipType", "");
                            s.type = "op".equals(t) ? "Intro" : "ed".equals(t) ? "Outro" : t.toUpperCase();
                            s.startMs = (int) (iv.optDouble("startTime", 0) * 1000);
                            s.endMs = (int) (iv.optDouble("endTime", 0) * 1000);
                            if (s.endMs > s.startMs) list.add(s);
                        }
                    }
                    ApiClient.MAIN.post(() -> {
                        skipSections.clear();
                        skipSections.addAll(list);
                    });
                } catch (Exception ignored) {}
            });
        }
    }

    /** While the episode is still being downloaded, only the part that is on the server can be reached. */
    private void seekTo(int ms) {
        int end = videoView.getDuration();
        if (partHere < 1) end = Math.max(videoView.getCurrentPosition(), (int) (end * partHere) - 30000);
        videoView.seekTo(Math.max(0, Math.min(ms, end)));
    }

    private void updateProgressUI() {
        if (seeking) return;
        int dur = videoView.getDuration();
        int pos = videoView.getCurrentPosition();
        if (dur > 0) {
            seekBar.setMax(dur);
            seekBar.setProgress(pos);
            seekBar.setSecondaryProgress(partHere < 1 ? (int) (dur * partHere) : 0);
            timeTv.setText(fmtTime(pos) + " / " + fmtTime(dur));
        }
    }

    private String fmtTime(int ms) {
        int sec = Math.max(0, ms / 1000);
        int m = sec / 60;
        int s = sec % 60;
        return String.format("%02d:%02d", m, s);
    }

    private void updateSkipButtons() {
        if (countdownSec > 0 || !videoView.isPlaying()) return;
        int pos = videoView.getCurrentPosition();
        int dur = videoView.getDuration();
        SkipSection active = null;
        for (SkipSection s : skipSections) {
            if (pos >= s.startMs && pos < s.endMs - 1000) {
                active = s;
                break;
            }
        }
        actionWrap.removeAllViews();
        if (active == null) return;

        boolean hasPostCredits = "Outro".equals(active.type) && dur > 0 && active.endMs < dur - 10000;
        boolean showNext = "Outro".equals(active.type) && hasNextEp();
        boolean showSkip = !"Outro".equals(active.type) || hasPostCredits || !hasNextEp();

        if (showSkip) {
            final int target = active.endMs;
            Button sb = makePill("Skip " + active.type + " →");
            sb.setOnClickListener(v -> seekTo(target));
            actionWrap.addView(sb);
        }
        if (showNext) {
            Button nb = makePill("Next Ep " + (currentEp + 1) + " →");
            nb.setOnClickListener(v -> playEpisode(currentEp + 1));
            actionWrap.addView(nb);
        }
    }

    private void showNextCountdownUI() {
        actionWrap.removeAllViews();
        Button playNow = makePill("Next: Ep " + (currentEp + 1) + " (" + countdownSec + "s) — Play");
        playNow.setOnClickListener(v -> playEpisode(currentEp + 1));
        actionWrap.addView(playNow);

        Button cancel = makePill("Cancel");
        cancel.setOnClickListener(v -> {
            countdownSec = 0;
            ApiClient.MAIN.removeCallbacks(countdownTask);
            actionWrap.removeAllViews();
        });
        actionWrap.addView(cancel);
    }

    private Button makePill(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.argb(220, 16, 15, 18));
        g.setCornerRadius(dp(10));
        g.setStroke(dp(1), Color.parseColor("#0AA86D"));
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), 0, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    @Override
    protected void onResume() {
        super.onResume();
        ApiClient.applyFullscreen(this);
        ApiClient.MAIN.post(tickTask);
        ApiClient.MAIN.post(partTask);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ApiClient.MAIN.removeCallbacks(tickTask);
        ApiClient.MAIN.removeCallbacks(partTask);
        ApiClient.MAIN.removeCallbacks(countdownTask);
        ApiClient.MAIN.removeCallbacks(hideControlsTask);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isDestroyed = true;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
