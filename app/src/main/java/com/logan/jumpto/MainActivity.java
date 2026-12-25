package com.logan.jumpto;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * jumpTo：首次打开设置跳转目标，之后点图标直接跳转，不显示任何界面。
 *
 * 可选延时跳转（默认关闭）：开启后点图标先显示倒计时页（大取消按钮），
 * 延时秒数可自定义（如 0.05 秒），到时自动跳，点取消则不跳。
 *
 * 目标、延时和语言选择都保存在 cacheDir 里（而不是 SharedPreferences /
 * filesDir），所以在系统设置里「清除缓存」就能重设，清除数据当然也可以。
 * 代价：系统存储紧张或清理软件清缓存时，也会恢复到首次设置界面。
 *
 * 语言：默认按系统语言（中文系统显示中文，其余显示英文），
 * 设置页右上角地球图标可手动切换中/英文。
 * 明暗：跟随系统暗黑/明亮模式自动切换（Material 配色）。
 * 说明全部用图例：授权跳转、清理缓存重设，要点的地方统一标浅黄色小圆圈。
 */
public class MainActivity extends Activity {

    private static final String TARGET_FILE = "target.txt";
    private static final String LANG_FILE = "lang.txt";
    private static final String DELAY_FILE = "delay.txt";
    private static final Pattern PACKAGE_PATTERN =
            Pattern.compile("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$");
    private static final Pattern SCHEME_PATTERN =
            Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:.+", Pattern.DOTALL);
    private static final Pattern DOMAIN_PATTERN =
            Pattern.compile("^(www\\.)?[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)+(/\\S*)?$");

    private EditText input;
    private boolean delayOn = false;
    private boolean initialDelayOn = false;
    private String initialDelayText = null;
    private FrameLayout delayToggle;
    private View delayTrack;
    private View delayKnob;
    private EditText delayInput;
    private boolean zh = true;

    // 延时页状态
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable delayTick;
    private boolean delayShowing = false;
    private boolean delayTestMode = false;
    private String delayTarget = "";
    private String delayPreserveInput = "";
    private boolean returnedFromTest = false;

    /** 按当前语言取文案。 */
    private String t(String zhText, String enText) {
        return zh ? zhText : enText;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        zh = loadLanguage();

        if (isSetupIntent(getIntent())) {
            openSetupFromShortcut();
            return;
        }

        String saved = readCacheFile(TARGET_FILE);
        if (saved != null && !saved.trim().isEmpty()) {
            String target = saved.trim();
            float[] delay = loadDelay();
            if (delay[0] > 0 && delay[1] > 0) {
                // 延时开启：显示倒计时页 + 大取消按钮。
                showDelay(target, delay[1], false, "");
            } else {
                // 已设置且无延时：不 setContentView，直接跳，跳完立刻 finish。
                jumpNow(target, false);
                finish();
            }
            return;
        }

        showSetup("");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (isSetupIntent(intent)) {
            openSetupFromShortcut();
        }
    }

    /** 长按桌面图标弹出的「设置」快捷方式。 */
    private boolean isSetupIntent(Intent intent) {
        return intent != null
                && "com.logan.jumpto.action.SETUP".equals(intent.getAction());
    }

    private void openSetupFromShortcut() {
        String saved = readCacheFile(TARGET_FILE);
        float[] delay = loadDelay();
        initialDelayOn = delay[0] > 0;
        initialDelayText = formatSeconds(delay[1]);
        delayInput = null;
        showSetup(saved == null ? "" : saved.trim());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (returnedFromTest) {
            // 测试延时跳转后按返回键回来：回到设置页，输入保留。
            returnedFromTest = false;
            showSetup(delayPreserveInput);
        }
    }

    @Override
    protected void onDestroy() {
        stopDelayTick();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (delayShowing) {
            cancelDelay();
        } else {
            super.onBackPressed();
        }
    }

    private void jumpNow(String target, boolean forTest) {
        try {
            startActivity(buildIntent(target, forTest));
            overridePendingTransition(0, 0);
        } catch (Exception e) {
            Toast.makeText(this,
                    t("目标打不开，请清除 jumpTo 缓存后重设",
                            "Target can't be opened. Clear jumpTo's cache to reset."),
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---------- 语言 ----------

    private boolean loadLanguage() {
        String saved = readCacheFile(LANG_FILE);
        if (saved != null) {
            String s = saved.trim().toLowerCase(Locale.US);
            if (s.equals("zh")) return true;
            if (s.equals("en")) return false;
        }
        // 没手动选过：跟随系统语言，中文系统用中文，其余用英文。
        String lang = Locale.getDefault().getLanguage();
        return lang != null && lang.toLowerCase(Locale.US).startsWith("zh");
    }

    private void saveLanguage() {
        try {
            writeCacheFile(LANG_FILE, zh ? "zh" : "en");
        } catch (Exception ignored) {
        }
    }

    // ---------- 缓存文件存取 ----------

    private File cacheFile(String name) {
        return new File(getCacheDir(), name);
    }

    private String readCacheFile(String name) {
        File f = cacheFile(name);
        if (!f.isFile()) return null;
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            in.close();
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private void writeCacheFile(String name, String value) throws Exception {
        FileOutputStream out = new FileOutputStream(cacheFile(name));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.flush();
        out.close();
    }

    private void deleteCacheFile(String name) {
        try {
            cacheFile(name).delete();
        } catch (Exception ignored) {
        }
    }

    // ---------- 延时设置 ----------

    /** 返回 {是否开启(0/1), 秒数}，默认关闭、0.05 秒。 */
    private float[] loadDelay() {
        float[] result = new float[]{0f, 0.05f};
        String saved = readCacheFile(DELAY_FILE);
        if (saved != null) {
            String[] parts = saved.trim().split(":");
            if (parts.length == 2) {
                try {
                    result[0] = "1".equals(parts[0].trim()) ? 1f : 0f;
                    result[1] = Float.parseFloat(parts[1].trim());
                } catch (Exception ignored) {
                }
            }
        }
        if (result[1] <= 0 || result[1] > 60f) result[1] = 0.05f;
        return result;
    }

    private float parseDelaySeconds() {
        String s = delayInput == null ? "" : delayInput.getText().toString().trim();
        float seconds;
        try {
            seconds = Float.parseFloat(s);
        } catch (Exception e) {
            throw new IllegalArgumentException(t(
                    "延时秒数填数字，如 0.05、1、3",
                    "Delay must be a number, e.g. 0.05, 1, 3"));
        }
        if (seconds < 0.01f || seconds > 60f) {
            throw new IllegalArgumentException(t(
                    "延时秒数要在 0.01 到 60 秒之间",
                    "Delay must be between 0.01 and 60 seconds"));
        }
        return seconds;
    }

    private String formatSeconds(float seconds) {
        String s = String.format(Locale.US, "%.2f", seconds);
        if (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        return s;
    }

    // ---------- 把输入变成 Intent ----------

    /**
     * 支持的输入：
     *  - 应用内链/深链：taobao://…、alipays://…、任意 scheme://…
     *  - intent://…#Intent;…;end（按 Intent.parseUri 解析）
     *  - 网址：https://…、http://…，或直接填域名 example.com/path
     *  - 应用包名：com.tencent.mm（已安装且有桌面入口时优先按应用打开）
     *  - 强制前缀：pkg:com.example.app 按应用，url:example.com 按链接
     *  - tel:、sms:、mailto:、geo:、market:// 等系统 scheme
     *
     * @param forTest 测试跳转时不加 NEW_TASK，按返回键能回到设置界面。
     */
    private Intent buildIntent(String raw, boolean forTest) throws Exception {
        String s = raw.trim();
        if (s.isEmpty()) {
            throw new IllegalArgumentException(
                    t("先填要跳转的应用或链接", "Enter an app or link first"));
        }

        String lower = s.toLowerCase(Locale.US);

        if (lower.startsWith("pkg:") || lower.startsWith("app:")
                || lower.startsWith("package:")) {
            return packageIntent(s.substring(s.indexOf(':') + 1).trim(), forTest);
        }
        if (lower.startsWith("url:")) {
            return viewIntent(withSchemeIfNeeded(s.substring(4).trim()), forTest);
        }
        if (lower.startsWith("intent:")) {
            Intent intent = Intent.parseUri(s, Intent.URI_INTENT_SCHEME);
            if (!forTest) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return intent;
        }
        if (SCHEME_PATTERN.matcher(s).matches() && !s.contains(" ")) {
            return viewIntent(s, forTest);
        }
        // 已安装应用的包名优先（域名和包名长得像，靠是否已安装区分）
        if (PACKAGE_PATTERN.matcher(s).matches()
                && getPackageManager().getLaunchIntentForPackage(s) != null) {
            return packageIntent(s, forTest);
        }
        if (DOMAIN_PATTERN.matcher(s).matches()) {
            return viewIntent("https://" + s, forTest);
        }
        if (PACKAGE_PATTERN.matcher(s).matches()) {
            return packageIntent(s, forTest);
        }
        throw new IllegalArgumentException(t(
                "这个格式认不出来。填链接（如 https://… 或 taobao://…）、"
                        + "域名，或应用包名（如 com.tencent.mm）",
                "Unrecognized format. Enter a link (e.g. https://… or taobao://…), "
                        + "a domain, or a package name (e.g. com.tencent.mm)"));
    }

    private String withSchemeIfNeeded(String s) {
        return SCHEME_PATTERN.matcher(s).matches() ? s : "https://" + s;
    }

    private Intent packageIntent(String pkg, boolean forTest) {
        if (!PACKAGE_PATTERN.matcher(pkg).matches()) {
            throw new IllegalArgumentException(
                    t("包名格式不对：", "Invalid package name: ") + pkg);
        }
        if (pkg.equals(getPackageName())) {
            throw new IllegalArgumentException(t(
                    "不能把目标设成 jumpTo 自己，会无限跳转",
                    "Target can't be jumpTo itself (it would loop forever)"));
        }
        Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent == null) {
            // 包可见性可能让上面查不到；直接按包名发 MAIN/LAUNCHER，
            // 只要对方有桌面入口就能打开，没有则抛 ActivityNotFoundException。
            intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            intent.setPackage(pkg);
        }
        if (forTest) {
            intent.setFlags(intent.getFlags() & ~Intent.FLAG_ACTIVITY_NEW_TASK);
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        }
        return intent;
    }

    private Intent viewIntent(String url, boolean forTest) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        if (!forTest) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    // ---------- 界面基础（Material 明暗跟随系统） ----------

    private boolean isNight() {
        int mode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int c(String hex) {
        return Color.parseColor(hex);
    }

    private GradientDrawable rounded(int fillColor, int strokeColor, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) d.setStroke(dp(1), strokeColor);
        return d;
    }

    private GradientDrawable circleDrawable(int fillColor, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        if (strokeColor != 0) d.setStroke(dp(2), strokeColor);
        return d;
    }

    private TextView text(String value, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLineSpacing(0, 1.25f);
        return tv;
    }

    private LinearLayout.LayoutParams matchWrap(int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMarginDp);
        return lp;
    }

    private LinearLayout.LayoutParams wrapWrap(int leftMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(leftMarginDp);
        return lp;
    }

    /** 要点的地方统一标记：浅黄色小圆圈。 */
    private View tapDot() {
        View dot = new View(this);
        dot.setBackground(circleDrawable(c("#FDEFA0"), c("#FDE047")));
        return dot;
    }

    /** 给一个 View 右上角叠加浅黄色小圆圈。 */
    private FrameLayout withTapDot(View child) {
        FrameLayout frame = new FrameLayout(this);
        frame.addView(child, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(14), dp(14));
        dotLp.gravity = Gravity.TOP | Gravity.END;
        dotLp.topMargin = -dp(5);
        dotLp.rightMargin = -dp(4);
        frame.addView(tapDot(), dotLp);
        frame.setClipChildren(false);
        frame.setClipToPadding(false);
        return frame;
    }

    private TextView badge(String num, int bgColor) {
        TextView b = text(num, 12, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(circleDrawable(bgColor, 0));
        return b;
    }

    private void applySystemBars(int bg, boolean night) {
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        View decor = getWindow().getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (night) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
    }

    /** 顶栏：logo + jumpTo + 语言切换（地球图标）。onToggle 处理切换后的重绘。 */
    private LinearLayout header(int fg, int chipBg, int chipStroke, boolean night,
                                final Runnable onToggle) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView logo = text("↗", 20, Color.WHITE, true);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(rounded(c("#2563EB"), 0, 10));
        header.addView(logo, new LinearLayout.LayoutParams(dp(38), dp(38)));

        TextView title = text("jumpTo", 26, fg, true);
        header.addView(title, wrapWrap(10));

        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout langPill = new LinearLayout(this);
        langPill.setOrientation(LinearLayout.HORIZONTAL);
        langPill.setGravity(Gravity.CENTER_VERTICAL);
        langPill.setPadding(dp(12), dp(7), dp(14), dp(7));
        langPill.setBackground(rounded(chipBg, chipStroke, 999));
        ImageView globe = new ImageView(this);
        globe.setImageResource(R.drawable.ic_language);
        globe.setColorFilter(night ? c("#A8C7FA") : c("#1E40AF"));
        langPill.addView(globe, new LinearLayout.LayoutParams(dp(19), dp(19)));
        TextView langLabel = text(zh ? "EN" : "中文", 14,
                night ? c("#A8C7FA") : c("#1E40AF"), true);
        langPill.addView(langLabel, wrapWrap(6));
        langPill.setContentDescription(t("切换语言", "Switch language"));
        langPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                zh = !zh;
                saveLanguage();
                onToggle.run();
            }
        });
        header.addView(langPill);
        return header;
    }

    // ---------- 首次设置界面（一页，图例说明） ----------

    private void showSetup(final String preserveInput) {
        stopDelayTick();
        delayShowing = false;
        final boolean night = isNight();
        final int bg = night ? c("#131314") : Color.WHITE;
        final int fg = night ? c("#E3E3E3") : c("#111827");
        final int sub = night ? c("#C4C7C5") : c("#475569");
        final int muted = night ? c("#9AA0A6") : c("#94A3B8");
        final int surface = night ? c("#1E1F20") : c("#F8FAFC");
        final int border = night ? c("#444746") : c("#E2E8F0");
        final int primary = c("#2563EB");
        final int primaryBtn = night ? c("#A8C7FA") : primary;
        final int primaryBtnText = night ? c("#062E6F") : Color.WHITE;
        final int inputStroke = night ? c("#A8C7FA") : primary;
        applySystemBars(bg, night);

        // 保留延时开关/秒数（语言切换重绘时不丢）
        final boolean keepDelayOn = delayInput != null ? delayOn : initialDelayOn;
        final String keepDelayText = delayInput != null
                ? delayInput.getText().toString() : initialDelayText;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        root.setPadding(dp(22), dp(16), dp(22), dp(14));
        root.setClipChildren(false);
        root.setClipToPadding(false);

        root.addView(header(fg, surface, border, night, new Runnable() {
            @Override
            public void run() {
                String current = input == null ? preserveInput
                        : input.getText().toString();
                showSetup(current);
            }
        }), matchWrap(0));

        // 副标题
        TextView subtitle = text("", 15, sub, false);
        String subFull = t("设置跳转目标，保存后点图标直接跳转。",
                "Pick a destination. Tap the icon, go straight there.");
        String subBold = t("设置跳转目标", "Pick a destination.");
        SpannableString subSpan = new SpannableString(subFull);
        int boldEnd = subFull.indexOf(subBold);
        if (boldEnd >= 0) {
            subSpan.setSpan(new StyleSpan(Typeface.BOLD), boldEnd,
                    boldEnd + subBold.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            subSpan.setSpan(new ForegroundColorSpan(fg), boldEnd,
                    boldEnd + subBold.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        subtitle.setText(subSpan);
        root.addView(subtitle, matchWrap(14));

        // 输入框（重点）
        input = new EditText(this);
        input.setHint(t("粘贴链接 / 内链，或填应用包名\n例：https://maps.app.goo.gl/…\n例：waze://?navigate=yes",
                "Paste a link, deep link or package name\n"
                        + "e.g. https://maps.app.goo.gl/…\n"
                        + "e.g. waze://?navigate=yes"));
        input.setText(preserveInput);
        if (preserveInput != null && !preserveInput.isEmpty()) {
            input.setSelection(preserveInput.length());
        }
        input.setTextSize(15);
        input.setTextColor(fg);
        input.setHintTextColor(muted);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setPadding(dp(14), dp(11), dp(14), dp(11));
        GradientDrawable inputBg = rounded(surface, inputStroke, 14);
        inputBg.setStroke(dp(2), inputStroke);
        input.setBackground(inputBg);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout.LayoutParams inputLp = matchWrap(12);
        inputLp.height = dp(82);
        root.addView(input, inputLp);

        // 次要按钮行：选择应用 / 测试跳转
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button pickBtn = secondaryButton(t("选择应用", "Choose app"), surface, fg, border);
        pickBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAppPicker();
            }
        });
        Button testBtn = secondaryButton(t("测试跳转", "Test it"), surface, fg, border);
        testBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                testJump();
            }
        });
        row.addView(pickBtn, new LinearLayout.LayoutParams(0, dp(46), 1f));
        LinearLayout.LayoutParams halfLp2 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        halfLp2.leftMargin = dp(12);
        row.addView(testBtn, halfLp2);
        root.addView(row, matchWrap(12));

        // 主按钮
        Button saveBtn = new Button(this);
        saveBtn.setText(t("保存并启用 ↗", "Save & enable ↗"));
        saveBtn.setTextSize(17);
        saveBtn.setTypeface(Typeface.DEFAULT_BOLD);
        saveBtn.setTextColor(primaryBtnText);
        saveBtn.setAllCaps(false);
        saveBtn.setMinHeight(0);
        saveBtn.setMinimumHeight(0);
        saveBtn.setPadding(0, 0, 0, 0);
        saveBtn.setBackground(rounded(primaryBtn, 0, 14));
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveAndJump();
            }
        });
        LinearLayout.LayoutParams saveLp = matchWrap(10);
        saveLp.height = dp(52);
        root.addView(saveBtn, saveLp);

        // 延时跳转行：默认关闭，秒数可自定义
        LinearLayout delayRow = new LinearLayout(this);
        delayRow.setOrientation(LinearLayout.HORIZONTAL);
        delayRow.setGravity(Gravity.CENTER_VERTICAL);
        delayRow.setPadding(dp(14), dp(9), dp(12), dp(9));
        delayRow.setBackground(rounded(surface, border, 16));

        ImageView clock = new ImageView(this);
        clock.setImageResource(R.drawable.ic_clock);
        clock.setColorFilter(muted);
        delayRow.addView(clock, new LinearLayout.LayoutParams(dp(26), dp(26)));

        LinearLayout delayLabels = new LinearLayout(this);
        delayLabels.setOrientation(LinearLayout.VERTICAL);
        delayLabels.addView(text(t("延时跳转", "Jump delay"), 15, fg, true));
        delayLabels.addView(text(t("默认关闭", "Off by default"), 11.5f, muted, false));
        delayRow.addView(delayLabels, wrapWrap(10));

        View delaySpacer = new View(this);
        delayRow.addView(delaySpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        // 自绘开关：Material 尺寸 52x32 轨道 + 24 圆钮，触控区 60x48
        delayToggle = new FrameLayout(this);
        delayToggle.setContentDescription(t("延时跳转开关", "Delay switch"));
        delayTrack = new View(this);
        FrameLayout.LayoutParams trackLp = new FrameLayout.LayoutParams(dp(52), dp(32));
        trackLp.gravity = Gravity.CENTER;
        delayToggle.addView(delayTrack, trackLp);
        delayKnob = new View(this);
        delayKnob.setElevation(dp(2));
        delayToggle.addView(delayKnob, new FrameLayout.LayoutParams(dp(24), dp(24)));
        delayRow.addView(delayToggle, new LinearLayout.LayoutParams(dp(60), dp(48)));

        LinearLayout secsBox = new LinearLayout(this);
        secsBox.setOrientation(LinearLayout.HORIZONTAL);
        secsBox.setGravity(Gravity.CENTER_VERTICAL);
        secsBox.setPadding(dp(10), dp(4), dp(10), dp(4));
        secsBox.setBackground(rounded(bg, border, 10));
        delayInput = new EditText(this);
        delayInput.setText(keepDelayText != null && !keepDelayText.isEmpty()
                ? keepDelayText : "0.05");
        delayInput.setTextSize(15);
        delayInput.setTypeface(Typeface.DEFAULT_BOLD);
        delayInput.setTextColor(muted);
        delayInput.setGravity(Gravity.CENTER);
        delayInput.setPadding(0, 0, 0, 0);
        delayInput.setBackground(null);
        delayInput.setSingleLine(true);
        delayInput.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        delayInput.setSelectAllOnFocus(true);
        secsBox.addView(delayInput, new LinearLayout.LayoutParams(dp(44),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        secsBox.addView(text("s ✎", 12, muted, true));
        LinearLayout.LayoutParams secsLp = wrapWrap(10);
        delayRow.addView(secsBox, secsLp);

        // 开关样式刷新 + 点击整行/开关切换；点秒数框自动开启延时
        final Runnable refreshDelayStyle = new Runnable() {
            @Override
            public void run() {
                delayTrack.setBackground(rounded(
                        delayOn ? primary : (night ? c("#444746") : c("#E2E8F0")),
                        delayOn ? 0 : (night ? c("#5F6368") : c("#CBD5E1")), 999));
                delayKnob.setBackground(circleDrawable(
                        delayOn || !night ? Color.WHITE : c("#E3E3E3"),
                        delayOn ? 0 : c("#94A3B8")));
                FrameLayout.LayoutParams knobLp = new FrameLayout.LayoutParams(
                        dp(24), dp(24));
                knobLp.gravity = Gravity.CENTER_VERTICAL
                        | (delayOn ? Gravity.END : Gravity.START);
                knobLp.leftMargin = dp(8);
                knobLp.rightMargin = dp(8);
                delayKnob.setLayoutParams(knobLp);
                delayInput.setTextColor(delayOn ? fg : muted);
            }
        };
        View.OnClickListener toggleDelay = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                delayOn = !delayOn;
                refreshDelayStyle.run();
            }
        };
        delayToggle.setOnClickListener(toggleDelay);
        delayRow.setOnClickListener(toggleDelay);
        delayInput.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus && !delayOn) {
                    delayOn = true;
                    refreshDelayStyle.run();
                }
            }
        });
        delayOn = keepDelayOn;
        refreshDelayStyle.run();
        root.addView(delayRow, matchWrap(10));

        // 图例 1：授权跳转
        root.addView(authDiagram(night, fg, sub, muted, primary), matchWrap(10));

        // 图例 2：清理缓存重设
        root.addView(resetDiagram(night, fg, surface, border), matchWrap(10));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        scroll.setFillViewport(true);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
    }

    /** 图例 1：jumpTo → 目标应用，系统弹窗选「一直允许」（浅黄小圆圈标记）。 */
    private LinearLayout authDiagram(boolean night, int fg, int sub, int muted,
                                     int primary) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(10), dp(14), dp(12));
        card.setBackground(rounded(night ? c("#2A2110") : c("#FFFBEB"),
                night ? c("#5C4A1F") : c("#FDE68A"), 16));
        card.setClipChildren(false);
        card.setClipToPadding(false);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(badge("1", c("#F59E0B")),
                new LinearLayout.LayoutParams(dp(20), dp(20)));
        titleRow.addView(text(t("授权跳转", "First-time permission"), 14.5f, fg, true),
                wrapWrap(8));
        card.addView(titleRow);


        // 系统弹窗示意（深色）
        LinearLayout dialog = new LinearLayout(this);
        dialog.setOrientation(LinearLayout.VERTICAL);
        dialog.setPadding(dp(12), dp(10), dp(12), dp(10));
        dialog.setBackground(rounded(c("#262626"), c("#333333"), 14));
        dialog.setClipChildren(false);
        dialog.setClipToPadding(false);
        TextView dialogTitle = text(
                t("允许 jumpTo 打开目标应用？", "Open with jumpTo?"),
                13, Color.WHITE, true);
        dialogTitle.setGravity(Gravity.CENTER);
        dialog.addView(dialogTitle);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setClipChildren(false);
        btnRow.setClipToPadding(false);
        btnRow.addView(dialogBtn(t("拒绝", "Deny"), c("#333333"), c("#A3A3A3"), false),
                new LinearLayout.LayoutParams(0, dp(32), 1f));
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(0, dp(32), 1f);
        midLp.leftMargin = dp(8);
        btnRow.addView(dialogBtn(t("允许一次", "Just once"), c("#333333"), c("#A3A3A3"), false),
                midLp);
        TextView always = dialogBtn(t("✓ 一直允许", "✓ Always allow"),
                primary, Color.WHITE, true);
        LinearLayout.LayoutParams alwaysLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        alwaysLp.leftMargin = dp(8);
        FrameLayout alwaysFrame = withTapDot(always);
        alwaysFrame.getChildAt(0).setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));
        btnRow.addView(alwaysFrame, alwaysLp);
        dialog.addView(btnRow, matchWrap(8));
        card.addView(dialog, matchWrap(8));
        return card;
    }

    private LinearLayout flowTile(boolean isJumpTo, String label, int sub, int primary) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        if (isJumpTo) {
            TextView icon = text("↗", 17, Color.WHITE, true);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(rounded(primary, 0, 9));
            tile.addView(icon, new LinearLayout.LayoutParams(dp(32), dp(32)));
        } else {
            FrameLayout iconBox = new FrameLayout(this);
            iconBox.setBackground(rounded(c("#E2E8F0"), 0, 9));
            ImageView apps = new ImageView(this);
            apps.setImageResource(R.drawable.ic_apps);
            apps.setColorFilter(c("#64748B"));
            FrameLayout.LayoutParams appsLp = new FrameLayout.LayoutParams(dp(20), dp(20));
            appsLp.gravity = Gravity.CENTER;
            iconBox.addView(apps, appsLp);
            tile.addView(iconBox, new LinearLayout.LayoutParams(dp(32), dp(32)));
        }
        TextView labelView = text(label, 11, sub, false);
        labelView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = dp(3);
        tile.addView(labelView, labelLp);
        return tile;
    }

    private TextView dialogBtn(String label, int bg, int fg, boolean bold) {
        TextView b = text(label, 12, fg, bold);
        b.setGravity(Gravity.CENTER);
        b.setBackground(rounded(bg, 0, 9));
        return b;
    }

    /** 图例 2：长按图标点 ⓘ → 底部 Clear data → 选 Clear cache（浅黄小圆圈标记）。 */
    private LinearLayout resetDiagram(boolean night, int fg, int surface, int border) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(10), dp(14), dp(12));
        card.setBackground(rounded(surface, border, 16));
        card.setClipChildren(false);
        card.setClipToPadding(false);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(badge("2", c("#DC2626")),
                new LinearLayout.LayoutParams(dp(20), dp(20)));
        titleRow.addView(text(t("修改设置 或 重置", "Change settings or start over"), 14.5f, fg, true),
                wrapWrap(8));
        card.addView(titleRow);

        LinearLayout screens = new LinearLayout(this);
        screens.setOrientation(LinearLayout.HORIZONTAL);
        screens.setGravity(Gravity.CENTER_VERTICAL);
        screens.setClipChildren(false);
        screens.setClipToPadding(false);
        screens.addView(homeMini(), new LinearLayout.LayoutParams(0, dp(150), 1f));
        TextView orBadge = text(t("或", "OR"), 12, Color.WHITE, true);
        orBadge.setGravity(Gravity.CENTER);
        orBadge.setBackground(circleDrawable(c("#DC2626"), 0));
        LinearLayout.LayoutParams orLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        orLp.leftMargin = dp(6);
        orLp.rightMargin = dp(6);
        screens.addView(orBadge, orLp);
        screens.addView(clearPopupMini(), new LinearLayout.LayoutParams(0, dp(150), 1f));
        card.addView(screens, matchWrap(10));
        return card;
    }

    private LinearLayout miniScreen() {
        LinearLayout mini = new LinearLayout(this);
        mini.setOrientation(LinearLayout.VERTICAL);
        mini.setPadding(dp(8), dp(8), dp(8), dp(8));
        mini.setBackground(rounded(c("#0A0A0A"), c("#262626"), 14));
        mini.setClipChildren(false);
        mini.setClipToPadding(false);
        return mini;
    }

    /** 桌面长按 jumpTo，点 ⓘ。 */
    private LinearLayout homeMini() {
        LinearLayout mini = miniScreen();
        TextView pathLabel = text(t("✎ 修改设置", "✎ Change settings"), 11,
                Color.WHITE, true);
        pathLabel.setGravity(Gravity.CENTER);
        mini.addView(pathLabel, matchWrap(0));
        LinearLayout popup = new LinearLayout(this);
        popup.setOrientation(LinearLayout.HORIZONTAL);
        popup.setGravity(Gravity.CENTER);
        popup.setPadding(dp(6), dp(6), dp(6), dp(6));
        popup.setBackground(rounded(c("#2B2B2B"), 0, 12));
        popup.setClipChildren(false);
        popup.setClipToPadding(false);
        TextView info = text("i", 13, Color.WHITE, true);
        info.setGravity(Gravity.CENTER);
        GradientDrawable infoBg = circleDrawable(Color.TRANSPARENT, Color.WHITE);
        info.setBackground(infoBg);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        info.setLayoutParams(infoLp);
        popup.addView(info);
        TextView remove = text("−", 13, Color.WHITE, true);
        remove.setGravity(Gravity.CENTER);
        remove.setBackground(circleDrawable(Color.TRANSPARENT, Color.WHITE));
        LinearLayout.LayoutParams removeLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        removeLp.leftMargin = dp(14);
        popup.addView(remove, removeLp);
        mini.addView(popup, matchWrap(8));

        LinearLayout settingsRow = new LinearLayout(this);
        settingsRow.setOrientation(LinearLayout.HORIZONTAL);
        settingsRow.setGravity(Gravity.CENTER_VERTICAL);
        settingsRow.setPadding(dp(8), dp(7), dp(8), dp(7));
        settingsRow.setBackground(rounded(c("#2B2B2B"), 0, 12));
        settingsRow.setClipChildren(false);
        settingsRow.setClipToPadding(false);
        TextView gear = text("⚙", 12, Color.WHITE, true);
        gear.setGravity(Gravity.CENTER);
        gear.setBackground(circleDrawable(c("#2563EB"), 0));
        settingsRow.addView(gear, new LinearLayout.LayoutParams(dp(22), dp(22)));
        settingsRow.addView(text(t("设置", "Settings"), 12, Color.WHITE, true),
                wrapWrap(7));
        FrameLayout settingsFrame = withTapDot(settingsRow);
        mini.addView(settingsFrame, matchWrap(0));

        View spacer = new View(this);
        mini.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        LinearLayout app = new LinearLayout(this);
        app.setOrientation(LinearLayout.VERTICAL);
        app.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView icon = text("↗", 17, Color.WHITE, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rounded(c("#2563EB"), 0, 9));
        app.addView(icon, new LinearLayout.LayoutParams(dp(32), dp(32)));
        TextView label = text("jumpTo", 9.5f, Color.WHITE, false);
        label.setGravity(Gravity.CENTER);
        app.addView(label, matchWrap(3));
        mini.addView(app, matchWrap(0));
        return mini;
    }

    /** 应用信息页，点底部 Clear data。 */
    private LinearLayout appInfoMini() {
        LinearLayout mini = miniScreen();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = text("↗", 11, Color.WHITE, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rounded(c("#2563EB"), 0, 6));
        head.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(text("jumpTo", 10.5f, Color.WHITE, true));
        names.addView(text("Version: 1.10", 7.5f, c("#A3A3A3"), false));
        head.addView(names, wrapWrap(6));
        mini.addView(head);

        LinearLayout infoCard = new LinearLayout(this);
        infoCard.setOrientation(LinearLayout.VERTICAL);
        infoCard.setPadding(dp(8), dp(4), dp(8), dp(4));
        infoCard.setBackground(rounded(c("#242424"), 0, 10));
        infoCard.addView(miniRow(t("存储", "Storage"), "76 KB ›"));
        infoCard.addView(miniRow(t("电量", "Power"), "0.0% ›"));
        mini.addView(infoCard, matchWrap(8));

        View spacer = new View(this);
        mini.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(6), dp(5), dp(6), dp(5));
        pill.setBackground(rounded(c("#2B2B2B"), 0, 999));
        pill.setClipChildren(false);
        pill.setClipToPadding(false);
        TextView force = text("✕", 11, c("#D4D4D4"), true);
        force.setGravity(Gravity.CENTER);
        pill.addView(force, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView trash = new ImageView(this);
        trash.setImageResource(R.drawable.ic_trash);
        LinearLayout.LayoutParams trashLp = new LinearLayout.LayoutParams(0, dp(15), 1f);
        pill.addView(trash, trashLp);
        TextView clearData = text(t("清除数据", "Clear data"), 8, Color.WHITE, true);
        clearData.setGravity(Gravity.CENTER);
        FrameLayout clearFrame = withTapDot(clearData);
        pill.addView(clearFrame, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
        mini.addView(pill, matchWrap(0));
        return mini;
    }

    private LinearLayout miniRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(4), 0, dp(4));
        row.addView(text(label, 9, c("#E5E5E5"), false));
        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        row.addView(text(value, 8, c("#A3A3A3"), false));
        return row;
    }

    /** 弹窗选 Clear cache（不要选 Clear all data）。 */
    private LinearLayout clearPopupMini() {
        LinearLayout mini = miniScreen();
        TextView pathLabel = text(t("↺ 重置 · 清缓存", "↺ Reset the app"), 11,
                Color.WHITE, true);
        pathLabel.setGravity(Gravity.CENTER);
        mini.addView(pathLabel, matchWrap(0));
        View topSpacer = new View(this);
        mini.addView(topSpacer, new LinearLayout.LayoutParams(1, 0, 1f));
        LinearLayout popup = new LinearLayout(this);
        popup.setOrientation(LinearLayout.VERTICAL);
        popup.setPadding(dp(8), dp(10), dp(8), dp(10));
        popup.setBackground(rounded(c("#262626"), 0, 12));
        popup.setClipChildren(false);
        popup.setClipToPadding(false);
        TextView title = text(t("清除数据", "Clear data"), 10.5f, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        popup.addView(title);
        TextView clearCache = text(t("✓ 清除缓存", "✓ Clear cache"), 9.5f,
                Color.WHITE, true);
        clearCache.setGravity(Gravity.CENTER);
        clearCache.setPadding(dp(4), dp(7), dp(4), dp(7));
        clearCache.setBackground(rounded(c("#2563EB"), 0, 9));
        FrameLayout cacheFrame = withTapDot(clearCache);
        popup.addView(cacheFrame, matchWrap(8));
        TextView clearAll = text(t("清除全部数据", "Clear all data"), 9,
                c("#8A8A8A"), false);
        clearAll.setGravity(Gravity.CENTER);
        clearAll.setPadding(dp(4), dp(7), dp(4), dp(7));
        clearAll.setBackground(rounded(c("#333333"), 0, 9));
        popup.addView(clearAll, matchWrap(6));
        mini.addView(popup, matchWrap(0));
        View bottomSpacer = new View(this);
        mini.addView(bottomSpacer, new LinearLayout.LayoutParams(1, 0, 1f));
        return mini;
    }

    private Button secondaryButton(String label, int bg, int fg, int stroke) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(fg);
        b.setAllCaps(false);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(rounded(bg, stroke, 12));
        return b;
    }

    // ---------- 延时页：倒计时 + 大取消按钮 ----------

    private void showDelay(final String target, final float seconds,
                           final boolean testMode, final String preserveInput) {
        stopDelayTick();
        delayShowing = true;
        delayTestMode = testMode;
        delayTarget = target;
        delayPreserveInput = preserveInput;
        final boolean night = isNight();
        final int bg = night ? c("#131314") : Color.WHITE;
        final int fg = night ? c("#E3E3E3") : c("#111827");
        final int sub = night ? c("#C4C7C5") : c("#475569");
        final int surface = night ? c("#1E1F20") : c("#F8FAFC");
        final int border = night ? c("#444746") : c("#E2E8F0");
        applySystemBars(bg, night);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        root.setPadding(dp(22), dp(16), dp(22), dp(22));

        root.addView(header(fg, surface, border, night, new Runnable() {
            @Override
            public void run() {
                showDelay(target, seconds, testMode, preserveInput);
            }
        }), matchWrap(0));

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout flow = new LinearLayout(this);
        flow.setOrientation(LinearLayout.HORIZONTAL);
        flow.setGravity(Gravity.CENTER);
        TextView fromIcon = text("↗", 26, Color.WHITE, true);
        fromIcon.setGravity(Gravity.CENTER);
        fromIcon.setBackground(rounded(c("#2563EB"), 0, 14));
        flow.addView(fromIcon, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView arrow = text("──➜", 20, c("#F59E0B"), true);
        LinearLayout.LayoutParams arrowLp = wrapWrap(14);
        arrowLp.rightMargin = dp(14);
        flow.addView(arrow, arrowLp);
        FrameLayout toBox = new FrameLayout(this);
        toBox.setBackground(rounded(night ? c("#333333") : c("#E2E8F0"), 0, 14));
        ImageView apps = new ImageView(this);
        apps.setImageResource(R.drawable.ic_apps);
        apps.setColorFilter(night ? c("#C4C7C5") : c("#64748B"));
        FrameLayout.LayoutParams appsLp = new FrameLayout.LayoutParams(dp(30), dp(30));
        appsLp.gravity = Gravity.CENTER;
        toBox.addView(apps, appsLp);
        flow.addView(toBox, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout.LayoutParams flowLp = matchWrap(64);
        center.addView(flow, flowLp);

        final TextView countdown = text("", 15, sub, false);
        countdown.setGravity(Gravity.CENTER);
        center.addView(countdown, matchWrap(40));


        root.addView(center, matchWrap(0));

        View spacer = new View(this);
        root.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        // 大取消按钮
        TextView cancel = new TextView(this);
        String cancelText = "✕\n" + t("取消", "Cancel");
        SpannableString cancelSpan = new SpannableString(cancelText);
        cancelSpan.setSpan(new AbsoluteSizeSpan(dp(44)), 0, 1,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        cancelSpan.setSpan(new StyleSpan(Typeface.BOLD), 0, cancelText.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        cancel.setText(cancelSpan);
        cancel.setTextSize(34);
        cancel.setTextColor(Color.WHITE);
        cancel.setGravity(Gravity.CENTER);
        cancel.setLineSpacing(0, 1.15f);
        cancel.setBackground(rounded(c("#C5221F"), 0, 24));
        cancel.setContentDescription(t("取消跳转", "Cancel jump"));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelDelay();
            }
        });
        LinearLayout.LayoutParams cancelLp = matchWrap(0);
        cancelLp.height = dp(150);
        root.addView(cancel, cancelLp);

        setContentView(root);

        final long totalMs = Math.max(1L, Math.round(seconds * 1000f));
        final long endAt = SystemClock.uptimeMillis() + totalMs;
        delayTick = new Runnable() {
            @Override
            public void run() {
                if (!delayShowing) return;
                long remainMs = endAt - SystemClock.uptimeMillis();
                if (remainMs <= 0) {
                    fireDelayJump();
                    return;
                }
                if (seconds >= 1f) {
                    long remainSec = (remainMs + 999) / 1000;
                    countdown.setText(zh ? remainSec + " 秒后跳转"
                            : "Jumping in " + remainSec + "s");
                }
                handler.postDelayed(this, 200);
            }
        };
        if (seconds >= 1f) {
            long firstSec = (long) Math.ceil(seconds);
            countdown.setText(zh ? firstSec + " 秒后跳转"
                    : "Jumping in " + firstSec + "s");
        } else {
            countdown.setVisibility(View.GONE);
        }
        handler.post(delayTick);
    }

    private void stopDelayTick() {
        if (delayTick != null) {
            handler.removeCallbacks(delayTick);
            delayTick = null;
        }
    }

    private void cancelDelay() {
        stopDelayTick();
        delayShowing = false;
        if (delayTestMode) {
            showSetup(delayPreserveInput);
        } else {
            finish();
        }
    }

    private void fireDelayJump() {
        stopDelayTick();
        delayShowing = false;
        if (delayTestMode) {
            returnedFromTest = true;
            jumpNow(delayTarget, true);
        } else {
            jumpNow(delayTarget, false);
            finish();
        }
    }

    // ---------- 测试 / 保存 ----------

    private void testJump() {
        String raw = input.getText().toString().trim();
        if (raw.isEmpty()) {
            Toast.makeText(this, t("先填要跳转的应用或链接", "Enter an app or link first"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            // 先验证格式，再决定是否走延时页预览
            buildIntent(raw, true);
            if (delayOn) {
                showDelay(raw, parseDelaySeconds(), true, raw);
                return;
            }
            startActivity(buildIntent(raw, true));
        } catch (ActivityNotFoundException e) {
            showError(t("没有应用能打开这个目标。检查链接是否完整，或确认目标应用已经安装。",
                    "No app can open this target. Check the link, "
                            + "or make sure the target app is installed."));
        } catch (Exception e) {
            showError(messageOf(e));
        }
    }

    private void saveAndJump() {
        String raw = input.getText().toString().trim();
        if (raw.isEmpty()) {
            Toast.makeText(this, t("先填要跳转的应用或链接", "Enter an app or link first"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            boolean delayEnabled = delayOn;
            float seconds = delayEnabled ? parseDelaySeconds() : 0.05f;
            Intent intent = buildIntent(raw, false);
            writeCacheFile(TARGET_FILE, raw);
            writeCacheFile(DELAY_FILE,
                    (delayEnabled ? "1" : "0") + ":" + formatSeconds(seconds));
            try {
                startActivity(intent);
                overridePendingTransition(0, 0);
            } catch (Exception e) {
                // 跳不过去就不保存，避免一保存就锁死在坏目标上。
                deleteCacheFile(TARGET_FILE);
                deleteCacheFile(DELAY_FILE);
                throw e;
            }
            finish();
        } catch (ActivityNotFoundException e) {
            showError(t("没有应用能打开这个目标，未保存。检查链接是否完整，或确认目标应用已经安装。",
                    "No app can open this target, nothing saved. Check the link, "
                            + "or make sure the target app is installed."));
        } catch (Exception e) {
            showError(messageOf(e));
        }
    }

    private String messageOf(Exception e) {
        String m = e.getMessage();
        return (m == null || m.trim().isEmpty())
                ? t("跳转失败：", "Jump failed: ") + e : m;
    }

    private void showError(String message) {
        new AlertDialog.Builder(this)
                .setTitle("jumpTo")
                .setMessage(message)
                .setPositiveButton(t("知道了", "OK"), null)
                .show();
    }

    // ---------- 选择已安装应用 ----------

    private void showAppPicker() {
        PackageManager pm = getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(launcher, 0);

        final List<String> items = new ArrayList<String>();
        Set<String> seen = new HashSet<String>();
        for (ResolveInfo info : infos) {
            String pkg = info.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
            CharSequence label = info.loadLabel(pm);
            items.add((label == null ? pkg : label.toString()) + "\n" + pkg);
        }
        Collections.sort(items, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return a.compareToIgnoreCase(b);
            }
        });

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);

        EditText search = new EditText(this);
        search.setHint(t("搜索应用名或包名", "Search app name or package"));
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.addView(search);

        ListView list = new ListView(this);
        final ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_1, items);
        list.setAdapter(adapter);
        box.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(420)));

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(t("选择要打开的应用", "Choose an app to open"))
                .setView(box)
                .setNegativeButton(t("取消", "Cancel"), null)
                .create();

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                adapter.getFilter().filter(s);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view,
                                    int position, long id) {
                String item = adapter.getItem(position);
                if (item != null) {
                    int split = item.lastIndexOf('\n');
                    String pkg = split >= 0 ? item.substring(split + 1) : item;
                    input.setText(pkg);
                    input.setSelection(pkg.length());
                }
                dialog.dismiss();
            }
        });

        dialog.show();
    }
}
