package id.situs.fanime;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.view.animation.LinearInterpolator;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static class AnimeItem {
        int id;
        String title;
        String cover;
        int episodes;
        int mp4Count;
    }

    private final List<AnimeItem> myList = new ArrayList<>();
    private final List<AnimeItem> todayList = new ArrayList<>();
    private final List<AnimeItem> weekList = new ArrayList<>();
    private int activeTab = 0; // 0=My List, 1=Today, 2=This Week

    private AnimeGridAdapter adMy, adToday, adWeek;
    private PullToRefreshLayout prMy, prToday, prWeek;
    private SwipePager pager;
    private TextView tabMy, tabToday, tabWeek, diskBadge, statusText;
    private ImageView loaderView, castBtn;
    private ObjectAnimator loaderAnim;
    private String diskTooltip = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ApiClient.applyFullscreen(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#100F12"));

        // Top Bar (seamless with background)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#100F12"));
        topBar.setPadding(dp(16), dp(14), dp(10), dp(12));

        ImageView logoView = new ImageView(this);
        logoView.setImageResource(R.mipmap.ic_launcher);
        logoView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ApiClient.clipRounded(logoView, dp(8));
        topBar.addView(logoView, new LinearLayout.LayoutParams(dp(32), dp(32)));

        View titleSpacer = new View(this);
        topBar.addView(titleSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        diskBadge = new TextView(this);
        diskBadge.setText("--%");
        diskBadge.setTextColor(Color.parseColor("#F3F2F7"));
        diskBadge.setTextSize(11f);
        diskBadge.setTypeface(Typeface.DEFAULT_BOLD);
        diskBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable dBg = new GradientDrawable();
        dBg.setColor(Color.TRANSPARENT);
        dBg.setCornerRadius(dp(99));
        dBg.setStroke(dp(1), Color.parseColor("#0AA86D"));
        diskBadge.setBackground(dBg);
        diskBadge.setOnClickListener(v -> {
            if (!diskTooltip.isEmpty()) Toast.makeText(this, diskTooltip, Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.setMargins(0, 0, dp(6), 0);
        topBar.addView(diskBadge, dLp);

        castBtn = makeIconBtn(R.drawable.ic_cast);
        castBtn.setContentDescription("Remote control");
        castBtn.setOnClickListener(v -> startActivity(new Intent(this,
                Remote.code(this) != null ? RemoteActivity.class : ScanActivity.class)));
        topBar.addView(castBtn);

        ImageView gearBtn = makeIconBtn(R.drawable.ic_settings);
        gearBtn.setOnClickListener(v -> showSettingsDialog());
        topBar.addView(gearBtn);

        ImageView searchBtn = makeIconBtn(R.drawable.ic_search);
        searchBtn.setOnClickListener(v -> {
            startActivity(new Intent(this, SearchActivity.class));
            overridePendingTransition(R.anim.slide_in_bottom, R.anim.hold);
        });
        topBar.addView(searchBtn);

        root.addView(topBar);

        // Tabs
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(12), dp(4), dp(12), dp(6));
        tabMy = makeTab("My List", 0);
        tabToday = makeTab("Today", 1);
        tabWeek = makeTab("This Week", 2);
        tabs.addView(tabMy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabs.addView(tabToday, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabs.addView(tabWeek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(tabs);

        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#9893A5"));
        statusText.setTextSize(12f);
        statusText.setPadding(dp(14), dp(4), dp(14), dp(4));
        statusText.setVisibility(View.GONE);
        root.addView(statusText);

        pager = new SwipePager(this);
        adMy = new AnimeGridAdapter(myList);
        adToday = new AnimeGridAdapter(todayList);
        adWeek = new AnimeGridAdapter(weekList);
        prMy = makeTabPage(myList, adMy);
        prToday = makeTabPage(todayList, adToday);
        prWeek = makeTabPage(weekList, adWeek);
        pager.addView(prMy);
        pager.addView(prToday);
        pager.addView(prWeek);
        pager.setOnPageChangeListener(page -> {
            activeTab = page;
            updateTabsUI();
        });
        FrameLayout contentWrap = new FrameLayout(this);
        contentWrap.addView(pager, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        loaderView = new ImageView(this);
        loaderView.setImageResource(R.drawable.ic_loader);
        loaderView.setColorFilter(Color.parseColor("#0AA86D"));
        loaderView.setVisibility(View.GONE);
        contentWrap.addView(loaderView, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER));

        loaderAnim = ObjectAnimator.ofFloat(loaderView, "rotation", 0f, 360f);
        loaderAnim.setDuration(850);
        loaderAnim.setRepeatCount(ValueAnimator.INFINITE);
        loaderAnim.setInterpolator(new LinearInterpolator());

        root.addView(contentWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        ApiClient.applyFullscreen(this);
        updateTabsUI();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        castBtn.setColorFilter(Color.parseColor(Remote.code(this) != null ? "#0AA86D" : "#F3F2F7"));
        loadAll();
    }

    private PullToRefreshLayout makeTabPage(List<AnimeItem> list, AnimeGridAdapter ad) {
        GridView grid = new GridView(this);
        grid.setNumColumns(2);
        grid.setHorizontalSpacing(dp(10));
        grid.setVerticalSpacing(dp(12));
        grid.setPadding(dp(12), dp(8), dp(12), dp(12));
        grid.setClipToPadding(false);
        grid.setAdapter(ad);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            AnimeItem it = list.get(pos);
            Intent intent = new Intent(this, AnimeActivity.class);
            intent.putExtra("id", it.id);
            intent.putExtra("title", it.title);
            intent.putExtra("cover", it.cover);
            startActivity(intent);
        });
        return new PullToRefreshLayout(this, grid, this::loadAll);
    }

    private TextView makeTab(String label, int idx) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(8), dp(8), dp(8), dp(8));
        tv.setTextSize(13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setOnClickListener(v -> {
            activeTab = idx;
            updateTabsUI();
            pager.setCurrentPage(idx, true);
        });
        return tv;
    }

    private void updateTabsUI() {
        TextView[] arr = {tabMy, tabToday, tabWeek};
        for (int i = 0; i < arr.length; i++) {
            boolean act = (i == activeTab);
            arr[i].setTextColor(act ? Color.WHITE : Color.parseColor("#9893A5"));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(8));
            bg.setColor(act ? Color.parseColor("#0AA86D") : Color.TRANSPARENT);
            arr[i].setBackground(bg);
        }
    }

    private void refreshShown() {
        adMy.notifyDataSetChanged();
        adToday.notifyDataSetChanged();
        adWeek.notifyDataSetChanged();
    }

    private void showLoader(boolean show) {
        if (show) {
            loaderView.setVisibility(View.VISIBLE);
            if (!loaderAnim.isRunning()) loaderAnim.start();
        } else {
            loaderAnim.cancel();
            loaderView.setVisibility(View.GONE);
        }
    }

    private void loadAll() {
        statusText.setVisibility(View.GONE);
        if (myList.isEmpty() && todayList.isEmpty() && weekList.isEmpty()) {
            showLoader(true);
        }
        ApiClient.EXEC.execute(() -> {
            try {
                JSONObject res = ApiClient.getJson(this, "/api/lists");
                JSONObject disk = ApiClient.getJson(this, "/api/disk");

                List<AnimeItem> m = parseArray(res.optJSONArray("myList"));
                List<AnimeItem> t = parseArray(res.optJSONArray("today"));
                List<AnimeItem> w = parseArray(res.optJSONArray("trending"));

                int pct = disk.optInt("freePercent", 0);
                double freeGB = disk.optDouble("freeBytes", 0) / (1024.0 * 1024.0 * 1024.0);
                double totGB = disk.optDouble("totalBytes", 0) / (1024.0 * 1024.0 * 1024.0);
                String tip = String.format("HDD Free: %.1f / %.1f GB (%d%%)", freeGB, totGB, pct);

                ApiClient.MAIN.post(() -> {
                    myList.clear(); myList.addAll(m);
                    todayList.clear(); todayList.addAll(t);
                    weekList.clear(); weekList.addAll(w);
                    diskBadge.setText(pct + "%");
                    diskTooltip = tip;
                    int borderCol = pct < 10 ? Color.parseColor("#EF4444") : pct < 30 ? Color.parseColor("#F59E0B") : Color.parseColor("#0AA86D");
                    int txtCol = pct < 10 ? Color.parseColor("#FCA5A5") : pct < 30 ? Color.parseColor("#FCD34D") : Color.parseColor("#F3F2F7");
                    GradientDrawable dBg2 = new GradientDrawable();
                    dBg2.setColor(Color.TRANSPARENT);
                    dBg2.setCornerRadius(dp(99));
                    dBg2.setStroke(dp(1), borderCol);
                    diskBadge.setBackground(dBg2);
                    diskBadge.setTextColor(txtCol);
                    showLoader(false);
                    statusText.setVisibility(View.GONE);
                    prMy.setRefreshing(false);
                    prToday.setRefreshing(false);
                    prWeek.setRefreshing(false);
                    refreshShown();
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> {
                    showLoader(false);
                    prMy.setRefreshing(false);
                    prToday.setRefreshing(false);
                    prWeek.setRefreshing(false);
                    statusText.setText("Error: " + e.getMessage());
                    statusText.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    private List<AnimeItem> parseArray(JSONArray arr) {
        List<AnimeItem> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            AnimeItem it = new AnimeItem();
            it.id = o.optInt("id");
            it.title = o.optString("title", "Anime " + it.id);
            it.cover = o.optString("cover", "");
            it.episodes = o.optInt("airedEpisodes", o.optInt("episodes", 0));
            JSONArray dl = o.optJSONArray("downloadedEps");
            it.mp4Count = dl != null ? dl.length() : 0;
            out.add(it);
        }
        return out;
    }

    private void showSettingsDialog() {
        ApiClient.EXEC.execute(() -> {
            JSONObject cfg = null;
            try { cfg = ApiClient.getJson(this, "/api/settings"); } catch (Exception ignored) {}
            final JSONObject fCfg = cfg;
            ApiClient.MAIN.post(() -> {
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                int pad = dp(20);
                box.setPadding(pad, dp(12), pad, 0);

                TextView l1 = new TextView(this); l1.setText("Server URL"); box.addView(l1);
                EditText urlIn = new EditText(this);
                urlIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                urlIn.setText(ApiClient.getBaseUrl(this));
                box.addView(urlIn);

                TextView l3 = new TextView(this); l3.setText("Speed Limit"); box.addView(l3);
                Spinner rateSpin = new Spinner(this);
                String[] labels = {"500 KB/s", "1 MB/s (Default)", "2 MB/s", "Unlimited"};
                final int[] vals = {512, 1024, 2048, 0};
                rateSpin.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
                int curRate = fCfg != null ? fCfg.optInt("rateLimitKBps", 1024) : 1024;
                for (int i = 0; i < vals.length; i++) if (vals[i] == curRate) rateSpin.setSelection(i);
                box.addView(rateSpin);

                CheckBox autoChk = new CheckBox(this);
                autoChk.setText("Auto-download every 30m");
                autoChk.setChecked(fCfg == null || fCfg.optBoolean("autoDlEnabled", true));
                box.addView(autoChk);

                new AlertDialog.Builder(this)
                        .setTitle("FA Settings")
                        .setView(box)
                        .setPositiveButton("Save", (d, w) -> {
                            String u = urlIn.getText().toString().trim();
                            if (!u.isEmpty()) ApiClient.setBaseUrl(this, u);
                            int r = vals[rateSpin.getSelectedItemPosition()];
                            boolean en = autoChk.isChecked();
                            ApiClient.EXEC.execute(() -> {
                                try {
                                    JSONObject patch = new JSONObject();
                                    patch.put("rateLimitKBps", r);
                                    patch.put("autoDlEnabled", en);
                                    ApiClient.postJson(this, "/api/settings", patch);
                                } catch (Exception ignored) {}
                                ApiClient.MAIN.post(this::loadAll);
                            });
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            });
        });
    }

    private ImageView makeIconBtn(int resId) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setColorFilter(Color.parseColor("#F3F2F7"));
        int p = dp(8);
        iv.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(36));
        lp.setMargins(dp(4), 0, 0, 0);
        iv.setLayoutParams(lp);
        return iv;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private class AnimeGridAdapter extends BaseAdapter {
        private final List<AnimeItem> items;
        AnimeGridAdapter(List<AnimeItem> items) { this.items = items; }
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int pos) { return items.get(pos); }
        @Override public long getItemId(int pos) { return items.get(pos).id; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            AnimeItem it = items.get(pos);
            FrameLayout card = new FrameLayout(MainActivity.this);
            card.setBackground(ApiClient.roundedBg(Color.parseColor("#18171C"), dp(12)));
            ApiClient.clipRounded(card, dp(12));

            ImageView iv = new ImageView(MainActivity.this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(Color.parseColor("#222028"));
            card.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(275)));
            ApiClient.loadImage(it.cover, iv);

            View grad = new View(MainActivity.this);
            GradientDrawable scrim = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00000000, 0xCC000000});
            grad.setBackground(scrim);
            card.addView(grad, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(96), Gravity.BOTTOM));

            TextView tv = new TextView(MainActivity.this);
            tv.setText(it.title);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(13.5f);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setMaxLines(2);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(dp(10), dp(8), dp(10), dp(10));
            card.addView(tv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM));

            if (it.mp4Count > 0) {
                TextView badge = new TextView(MainActivity.this);
                badge.setText(String.valueOf(it.mp4Count));
                badge.setTextColor(Color.WHITE);
                badge.setTextSize(11f);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                badge.setPadding(dp(7), dp(3), dp(7), dp(3));
                badge.setBackground(ApiClient.roundedBg(Color.parseColor("#0AA86D"), dp(6)));
                FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP | Gravity.START);
                bp.setMargins(dp(8), dp(8), 0, 0);
                card.addView(badge, bp);
            }

            return card;
        }
    }
}
